#!/usr/bin/env bash
# Teste de fumaça da aplicação no ar (por exemplo, depois de "docker compose up"), com os usuários de demonstração:
# telas, segurança (MFA por e-mail), a solicitação e o parecer dos agentes, os modelos homologados, o painel e a
# trilha de auditoria, a gestão de usuários, a troca de senha e as sessões abertas.
#
# Uso:  scripts/smoke-test.sh [url]                     padrão: http://localhost:8080
#       EXPECT_PERSISTED=1 scripts/smoke-test.sh        também confere que os agentes criados numa
#                                                       execução anterior continuam no banco
#       MAILPIT_URL=http://localhost:8025               onde ler os códigos de acesso (MFA) enviados por e-mail
#                                                       (padrão; só é usado com o MFA ligado)
# Requer curl e jq.
set -euo pipefail

BASE="${1:-http://localhost:8080}"
MAILPIT="${MAILPIT_URL:-http://localhost:8025}"
PASSWORD="${SEED_PASSWORD:-Argus@2026}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
EXTRA=()
MFA=0

ok()   { printf '  ok  %s\n' "$*"; }
fail() { printf '\nFALHOU: %s\n' "$*" >&2; exit 1; }

# call <status esperado> <método> <caminho> [token] [json]  →  corpo da resposta em $BODY
# As rotas de login têm limite de tentativas por minuto e por IP (HTTP 429): se o teste bater nele, espera o tempo
# do Retry-After e repete.
call() {
  local expected=$1 method=$2 path=$3 token=${4:-} json=${5:-} status wait attempt
  local args=(-sS -o "$WORK/body" -D "$WORK/headers" -w '%{http_code}' -X "$method")
  [[ -n $token ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n $json ]] && args+=(-H 'Content-Type: application/json' --data "$json")
  for attempt in 1 2 3; do
    status=$(curl "${args[@]}" ${EXTRA[@]+"${EXTRA[@]}"} "$BASE$path") || fail "$method $path: sem resposta"
    [[ $status == 429 && $expected != 429 ]] || break
    wait=$(tr -d '\r' < "$WORK/headers" | awk 'tolower($1) == "retry-after:" {print $2}')
    printf '  ..  limite de tentativas de login: aguardando %ss\n' "${wait:-60}"
    sleep "${wait:-60}"
  done
  BODY=$(cat "$WORK/body")
  [[ $status == "$expected" ]] || fail "$method $path: esperado HTTP $expected, veio $status ${BODY:0:400}"
}

# expect_code <código>  →  confere o campo "code" do erro em $BODY
expect_code() {
  [[ $(jq -r '.code' <<<"$BODY") == "$1" ]] || fail "esperado o erro $1, veio ${BODY:0:300}"
}

# --- códigos de acesso (MFA) no Mailpit ---

# E-mails recebidos por um endereço, os mais recentes primeiro
inbox() {
  curl -sS --get "$MAILPIT/api/v1/search" --data-urlencode "query=to:$1" --data-urlencode 'limit=50' \
    || fail "Mailpit fora do ar em $MAILPIT"
}

# Apaga os e-mails de um endereço, para o próximo código lido ser o do login atual
clear_inbox() {
  local ids
  ids=$(inbox "$1" | jq -c '[.messages[]?.ID]')
  if [[ $ids != '[]' ]]; then
    curl -sS -o /dev/null -X DELETE -H 'Content-Type: application/json' --data "{\"IDs\": $ids}" \
      "$MAILPIT/api/v1/messages" || fail "não foi possível limpar a caixa de $1 no Mailpit"
  fi
}

# Código de 6 dígitos do último e-mail de acesso (assunto "Argus: seu código de acesso é 123456")
mail_code() {
  local code="" try
  for try in $(seq 1 20); do
    code=$(inbox "$1" | jq -r '.messages[0].Subject // ""' | grep -oE '[0-9]{6}$' || true)
    [[ -n $code ]] && break
    sleep 0.5
  done
  [[ -n $code ]] || fail "o código de acesso de $1 não chegou no Mailpit ($MAILPIT)"
  printf '%s' "$code"
}

# login_as <e-mail> <senha> [cookie]  →  token de acesso em $TOKEN; cookie do refresh token no arquivo indicado.
# Com o MFA ligado, a senha certa só gera o código: o teste lê o código no Mailpit e confirma em /login/verify.
login_as() {
  local email=$1 pass=$2 jar=${3:-$WORK/session.jar} challenge code
  if (( MFA )); then clear_inbox "$email"; fi
  EXTRA=(-c "$jar")
  call 200 POST /api/auth/v1/login "" "$(jq -nc --arg e "$email" --arg p "$pass" '{email: $e, password: $p}')"
  if (( MFA )); then
    [[ $(jq -r '.mfaRequired' <<<"$BODY") == true ]] || fail "o login de $email deveria pedir o código (MFA)"
    challenge=$(jq -r '.challengeId' <<<"$BODY")
    code=$(mail_code "$email")
    call 200 POST /api/auth/v1/login/verify "" "$(jq -nc --arg c "$challenge" --arg k "$code" '{challengeId: $c, code: $k}')"
  fi
  EXTRA=()
  TOKEN=$(jq -r '.accessToken' <<<"$BODY")
  [[ -n $TOKEN && $TOKEN != null ]] || fail "login de $email sem token"
}

# login <usuário de demonstração>
login() { login_as "$1@empresa.exemplo" "$PASSWORD" "$WORK/$1.jar"; }

# Ticket aberto do agente $AGENT, visto pelo revisor
open_ticket() {
  call 200 GET '/api/tickets/v1?status=open' "$KAREN"
  jq -r --arg a "$AGENT" '.[] | select(.agent.id == $a) | .id' <<<"$BODY"
}

echo "Argus em $BASE"

# O servidor responde um instante antes de os dados de demonstração existirem: espera o login funcionar (a cada 2 s,
# para não passar do limite de tentativas por minuto).
ready_json=$(jq -nc --arg p "$PASSWORD" '{email: "karen@empresa.exemplo", password: $p}')
for attempt in $(seq 1 60); do
  status=$(curl -s -o "$WORK/ready" -w '%{http_code}' -X POST -H 'Content-Type: application/json' \
    --data "$ready_json" "$BASE/api/auth/v1/login" || true)
  [[ $status == 200 ]] && break
  (( attempt == 60 )) && fail "a aplicação não ficou pronta em 2 min (último status do login: $status)"
  sleep 2
done
[[ $(jq -r '.mfaRequired // false' "$WORK/ready") == true ]] && MFA=1

echo "Telas e documentação"
call 200 GET /
grep -q '/assets/js/app.js' <<<"$BODY" || fail "index.html não carrega o app.js"
for asset in /assets/js/app.js /assets/js/views/agents.js /assets/js/views/dashboard.js /assets/js/views/audit.js \
    /assets/css/argus.css /favicon.svg; do
  call 200 GET "$asset"
done
ok "página inicial e arquivos estáticos"
call 200 GET /api-docs
jq -e '.paths["/api/agents/v1"] and .paths["/api/dashboard/v1"] and .paths["/api/audit/v1"]' <<<"$BODY" >/dev/null \
  || fail "OpenAPI sem as rotas de agentes, painel e auditoria"
ok "documentação OpenAPI"

echo "Segurança"
call 401 GET /api/agents/v1
ok "API exige login"
call 401 POST /api/auth/v1/login "" '{"email": "marya@empresa.exemplo", "password": "senha-errada"}'
ok "senha incorreta recusada"
if (( MFA )); then
  clear_inbox karen@empresa.exemplo
  call 200 POST /api/auth/v1/login "" "$ready_json"
  jq -e '.mfaRequired == true and .accessToken == null and .sentTo == "ka***@empresa.exemplo"' <<<"$BODY" >/dev/null \
    || fail "a senha certa deveria só gerar o código, sem token, com o e-mail mascarado: ${BODY:0:300}"
  challenge=$(jq -r '.challengeId' <<<"$BODY")
  code=$(mail_code karen@empresa.exemplo)
  wrong=$(printf '%06d' $(( (10#$code + 1) % 1000000 )))
  call 401 POST /api/auth/v1/login/verify "" "{\"challengeId\": \"$challenge\", \"code\": \"$wrong\"}"
  expect_code INVALID_MFA_CODE
  EXTRA=(-c "$WORK/karen.jar")
  call 200 POST /api/auth/v1/login/verify "" "{\"challengeId\": \"$challenge\", \"code\": \"$code\"}"
  EXTRA=()
  KAREN=$(jq -r '.accessToken' <<<"$BODY")
  call 401 POST /api/auth/v1/login/verify "" "{\"challengeId\": \"$challenge\", \"code\": \"$code\"}"
  expect_code MFA_CODE_EXPIRED
  ok "MFA: a senha certa só envia o código por e-mail; errado recusado, o certo abre a sessão e não vale de novo"
else
  login karen; KAREN=$TOKEN
  ok "MFA desligado (MFA_ENABLED=false): login só com a senha"
fi

echo "Dados de demonstração"
call 200 GET /api/agents/v1 "$KAREN"
seeded=$(jq '[.[] | select(.name == "Suporte de TI")] | length' <<<"$BODY")
[[ $seeded == 1 ]] || fail "o agente de demonstração 'Suporte de TI' aparece $seeded vez(es); esperado 1"
total=$(jq 'length' <<<"$BODY")
(( total >= 150 )) || fail "esperava o histórico de demonstração (150+ agentes), achou $total"
ok "criados uma única vez ($total agentes)"
if [[ -n ${EXPECT_PERSISTED:-} ]]; then
  previous=$(jq '[.[] | select(.name | startswith("Agente de teste"))] | length' <<<"$BODY")
  (( previous >= EXPECT_PERSISTED )) || fail "esperava $EXPECT_PERSISTED agente(s) de execuções anteriores, achou $previous"
  ok "dados persistidos no PostgreSQL ($previous agente(s) de execuções anteriores)"
fi

echo "Solicitação e parecer de agentes"
login marya; MARYA=$TOKEN
call 200 GET /api/auth/v1/me "$MARYA"
[[ $(jq -r '.role' <<<"$BODY") == USER ]] || fail "marya deveria ser USER"
call 200 GET /api/models/v1 "$MARYA"
MODEL=$(jq -r '.[] | select(.name == "GPT-5") | .id' <<<"$BODY")
[[ -n $MODEL ]] || fail "modelo homologado de demonstração GPT-5 não encontrado"

STAMP=$(date +%s)
NAME="Agente de teste $STAMP"
# agent_json <instruções> [arquivo] [id do modelo]
agent_json() {
  jq -nc --arg n "$NAME" --arg i "$1" --arg f "${2:-agente-de-teste.md}" --arg m "${3:-$MODEL}" \
    '{name: $n, description: "Criado pelo teste de fumaça.", department: "HR", instructions: $i,
      instructionsFileName: $f, modelId: $m}'
}
call 400 POST /api/agents/v1 "$MARYA" "$(agent_json '# Teste' agente.txt)"
call 422 POST /api/agents/v1 "$MARYA" "$(agent_json 'Sem título nenhum.')"
expect_code INSTRUCTIONS_WITHOUT_TITLE
call 422 POST /api/agents/v1 "$MARYA" "$(agent_json '# Teste' agente.md 00000000-0000-0000-0000-000000000000)"
expect_code MODEL_NOT_HOMOLOGATED
ok "arquivo .md obrigatório e com título; só modelos homologados"

call 201 POST /api/agents/v1 "$MARYA" "$(agent_json $'# Teste\n\n- Inclua os dados de contato do cliente.')"
AGENT=$(jq -r '.id' <<<"$BODY")
jq -e '.status == "IN_REVIEW" and .department == "HR" and .lastTicket.dueAt != null' <<<"$BODY" >/dev/null \
  || fail "solicitação nova deveria estar IN_REVIEW, do RH, com prazo (SLA): ${BODY:0:300}"
ok "usuário solicita a liberação: ticket aberto com prazo de resposta (SLA)"

call 200 GET '/api/tickets/v1?status=open' "$MARYA"
jq -e --arg a "$AGENT" 'any(.[]; .agent.id == $a)' <<<"$BODY" >/dev/null || fail "usuário não vê o próprio ticket aberto"
TICKET=$(open_ticket)
[[ -n $TICKET ]] || fail "revisor não vê o ticket aberto"
ok "ticket #$TICKET na fila do revisor"

call 422 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" '{"decision": "APPROVED_WITH_CONDITIONS", "opinion": "Ok."}'
expect_code CONDITIONS_REQUIRED
call 422 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" '{"decision": "VETOED", "opinion": "Sem motivo.", "allowResubmission": true}'
expect_code REASON_REQUIRED
call 422 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" '{"decision": "VETOED", "reasons": ["PRIVACY"], "allowResubmission": true}'
expect_code OPINION_REQUIRED
ok "favorável com condicionantes exige as condicionantes; veto exige motivo (NIST AI RMF) e parecer"
call 200 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" \
  '{"decision": "VETOED", "reasons": ["PRIVACY"], "opinion": "Pede dados de clientes.", "allowResubmission": true}'
call 409 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" '{"decision": "APPROVED"}'
ok "revisor veta com motivo e permite nova revisão; ticket respondido não muda"

call 200 GET "/api/agents/v1/$AGENT" "$MARYA"
[[ $(jq -r '"\(.status) \(.resubmissionAllowed)"' <<<"$BODY") == "VETOED true" ]] || fail "agente deveria estar VETOED com nova revisão permitida"
[[ $(jq -c '.lastTicket.reasons' <<<"$BODY") == '["PRIVACY"]' ]] || fail "o usuário deveria ver o motivo do veto"
call 200 PUT "/api/agents/v1/$AGENT" "$MARYA" "$(agent_json $'# Teste\n\n- Use somente dados internos.')"
TICKET2=$(open_ticket)
[[ -n $TICKET2 && $TICKET2 != "$TICKET" ]] || fail "o reenvio deveria abrir um novo ticket"
ok "usuário corrige e reenvia (ticket #$TICKET2)"

call 200 POST "/api/tickets/v1/$TICKET2/answer" "$KAREN" \
  '{"decision": "APPROVED_WITH_CONDITIONS", "opinion": "Ajustado.", "conditions": "Revisão humana dos relatórios."}'
login breno; BRENO=$TOKEN
call 200 GET /api/agents/v1 "$BRENO"
jq -e --arg a "$AGENT" 'any(.[]; .id == $a and .status == "APPROVED" and .lastTicket.conditions != null)' <<<"$BODY" \
  >/dev/null || fail "outro usuário deveria ver o agente liberado, com as condicionantes"
ok "favorável com condicionantes: liberado para todos, com as condicionantes à vista"

call 200 GET "/api/agents/v1/$AGENT/history" "$BRENO"
jq -e 'length == 2 and .[0].decision == "VETOED" and .[1].decision == "APPROVED_WITH_CONDITIONS"
  and .[1].reviewer.name != null and .[0].openedAt != null and .[1].answeredAt != null' <<<"$BODY" >/dev/null \
  || fail "o histórico do agente deveria ter a solicitação vetada e o reenvio aprovado: ${BODY:0:400}"
ok "histórico do agente: quem solicitou, quem revisou e quando"

echo "Modelos homologados"
model_json=$(jq -nc --arg n "Modelo de teste $STAMP" \
  '{site: "Provedor de teste", name: $n, url: "https://exemplo.com", description: "Criado pelo teste de fumaça.",
    reference: "SMOKE-1"}')
call 403 POST /api/models/v1 "$MARYA" "$model_json"
ok "usuário não registra modelos (novos modelos seguem o fluxo corporativo)"
call 201 POST /api/models/v1 "$KAREN" "$model_json"
NEW_MODEL=$(jq -r '.id' <<<"$BODY")
[[ $(jq -r '.registeredBy.name' <<<"$BODY") != null ]] || fail "o modelo deveria guardar quem registrou"
call 409 POST /api/models/v1 "$KAREN" "$model_json"
expect_code MODEL_ALREADY_EXISTS
call 200 GET /api/models/v1 "$MARYA"
jq -e --arg m "$NEW_MODEL" 'any(.[]; .id == $m)' <<<"$BODY" >/dev/null || fail "usuário deveria ver o modelo registrado"
ok "revisor registra o modelo homologado; duplicado recusado; usuários já podem escolhê-lo"
call 409 DELETE "/api/models/v1/$MODEL" "$KAREN"
expect_code MODEL_IN_USE
call 204 DELETE "/api/models/v1/$NEW_MODEL" "$KAREN"
ok "revisor retira o modelo; modelo em uso recusado"

echo "Painel e SLA"
call 200 GET /api/dashboard/v1 "$KAREN"
jq -e '.slaDays > 0 and (.months | length) == 12 and .kpis.requests > 0 and (.reviewers | length) > 0' <<<"$BODY" \
  >/dev/null || fail "painel incompleto: ${BODY:0:300}"
call 200 GET '/api/dashboard/v1?status=VETOED&department=HR' "$KAREN"
jq -e '.kpis.open == 0 and .kpis.approved == 0 and .kpis.vetoed == .kpis.requests' <<<"$BODY" >/dev/null \
  || fail "o filtro de status do painel não foi aplicado"
call 400 GET '/api/dashboard/v1?month=13' "$KAREN"
call 403 GET /api/dashboard/v1 "$MARYA"
ok "painel com indicadores, os 12 meses e filtros; usuário comum não acessa"
call 403 GET /api/audit/v1 "$KAREN"
call 403 GET /api/audit/v1 "$MARYA"
ok "a trilha de auditoria (com logins e IPs) fica fora do alcance do revisor e do usuário"

echo "Gestão de usuários"
login admin; ADMIN=$TOKEN
call 200 GET /api/auth/v1/me "$ADMIN"
[[ $(jq -r '.role' <<<"$BODY") == ADMIN ]] || fail "admin deveria ser ADMIN"
ADMIN_ID=$(jq -r '.id' <<<"$BODY")
call 403 GET /api/users/v1 "$KAREN"
call 403 GET /api/agents/v1 "$ADMIN"
call 200 GET /api/dashboard/v1 "$ADMIN"
call 200 GET '/api/audit/v1?category=ACCESS' "$ADMIN"
call 200 GET "/api/audit/v1?category=AGENTS&q=$STAMP" "$ADMIN"
actions=$(jq -r '[.items[].action] | sort | join(",")' <<<"$BODY")
[[ $actions == "AGENT_RESUBMITTED,AGENT_SUBMITTED,TICKET_APPROVED_WITH_CONDITIONS,TICKET_VETOED" ]] \
  || fail "a trilha deveria ter a solicitação, o veto, o reenvio e o parecer; veio: $actions"
call 200 GET /api/users/v1 "$ADMIN"
jq -e 'any(.[]; .email == "otavio@empresa.exemplo" and .active == false)' <<<"$BODY" >/dev/null \
  || fail "o cadastro encerrado de demonstração deveria aparecer como inativo"
ok "só o administrador gerencia os cadastros e vê a trilha de auditoria (solicitação, veto, reenvio e parecer)"

# E-mails novos a cada execução: o teste roda de novo sobre o mesmo banco depois do restart.
NEW_EMAIL="teste-$STAMP-$RANDOM@empresa.exemplo"
user_json=$(jq -nc --arg e "$NEW_EMAIL" '{name: "Pessoa de teste", email: $e, role: "USER", password: "Fumaca2026"}')
new_login=$(jq -nc --arg e "$NEW_EMAIL" '{email: $e, password: "Fumaca2026"}')
call 201 POST /api/users/v1 "$ADMIN" "$user_json"
NEW_USER=$(jq -r '.id' <<<"$BODY")
call 409 POST /api/users/v1 "$ADMIN" "$user_json"
login_as "$NEW_EMAIL" Fumaca2026; NEW_TOKEN=$TOKEN
ok "administrador disponibiliza o cadastro e a pessoa entra; e-mail repetido recusado"

GHOST_EMAIL="nunca-entrou-$STAMP-$RANDOM@empresa.exemplo"
call 201 POST /api/users/v1 "$ADMIN" \
  "$(jq -nc --arg e "$GHOST_EMAIL" '{name: "Nunca entrou", email: $e, role: "USER", password: "Fumaca2026"}')"
GHOST=$(jq -r '.id' <<<"$BODY")
call 204 DELETE "/api/users/v1/$GHOST" "$ADMIN"
call 409 DELETE "/api/users/v1/$NEW_USER" "$ADMIN"
expect_code USER_HAS_HISTORY
call 422 DELETE "/api/users/v1/$ADMIN_ID" "$ADMIN"
ok "saneamento: exclui quem nunca entrou; quem já entrou só pode ser encerrado"

call 200 POST "/api/users/v1/$NEW_USER/deactivate" "$ADMIN"
call 401 GET /api/auth/v1/me "$NEW_TOKEN"
call 401 POST /api/auth/v1/login "" "$new_login"
ok "cadastro encerrado: a sessão cai na hora e o login é recusado"
call 200 POST "/api/users/v1/$NEW_USER/activate" "$ADMIN"
login_as "$NEW_EMAIL" Fumaca2026; NEW_TOKEN=$TOKEN
call 422 POST "/api/users/v1/$ADMIN_ID/deactivate" "$ADMIN"
ok "cadastro reativado; o administrador não encerra o próprio cadastro"

echo "Configurações: trocar a própria senha"
call 422 POST /api/auth/v1/password "$NEW_TOKEN" '{"currentPassword": "senha-errada1", "newPassword": "Fumaca2027"}'
call 400 POST /api/auth/v1/password "$NEW_TOKEN" '{"currentPassword": "Fumaca2026", "newPassword": "curta"}'
ok "senha atual errada e senha nova fora da regra recusadas"
call 204 POST /api/auth/v1/password "$NEW_TOKEN" '{"currentPassword": "Fumaca2026", "newPassword": "Fumaca2027"}'
call 200 GET /api/auth/v1/me "$NEW_TOKEN"
call 401 POST /api/auth/v1/login "" "$new_login"
login_as "$NEW_EMAIL" Fumaca2027
ok "a pessoa troca a senha, continua logada e passa a entrar só com a nova"

echo "Configurações: sessões abertas"
LATEST=$TOKEN
call 200 GET /api/auth/v1/sessions "$NEW_TOKEN"
jq -e 'length == 2 and .[0].current == true and .[1].current == false' <<<"$BODY" >/dev/null \
  || fail "deveria listar as duas sessões abertas, com a atual primeiro: ${BODY:0:300}"
OTHER_SESSION=$(jq -r '.[1].id' <<<"$BODY")
call 204 DELETE "/api/auth/v1/sessions/$OTHER_SESSION" "$NEW_TOKEN"
call 401 GET /api/auth/v1/me "$LATEST"
call 200 GET /api/auth/v1/me "$NEW_TOKEN"
call 404 DELETE "/api/auth/v1/sessions/$OTHER_SESSION" "$NEW_TOKEN"
call 200 GET "/api/audit/v1?category=ACCESS&q=$NEW_EMAIL" "$ADMIN"
jq -e 'any(.items[]; .action == "SESSION_ENDED")' <<<"$BODY" >/dev/null \
  || fail "o encerramento da sessão deveria estar na trilha de auditoria"
ok "a pessoa vê as próprias sessões e encerra outra, que perde o acesso na hora (registrado na auditoria)"

echo "Sessão"
EXTRA=(-b "$WORK/marya.jar" -c "$WORK/marya.jar"); call 200 POST /api/auth/v1/refresh; EXTRA=()
MARYA=$(jq -r '.accessToken' <<<"$BODY")
call 200 GET /api/auth/v1/me "$MARYA"
ok "refresh token renova o acesso"
EXTRA=(-b "$WORK/marya.jar" -c "$WORK/marya.jar"); call 204 POST /api/auth/v1/logout; EXTRA=()
call 401 GET /api/auth/v1/me "$MARYA"
ok "logout revoga a sessão na hora"

echo "Tudo certo."
