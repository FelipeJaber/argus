#!/usr/bin/env bash
# Teste de fumaça da aplicação no ar (por exemplo, depois de "docker compose up"): telas, segurança,
# o fluxo completo de tickets, o catálogo de modelos, a gestão de usuários, a troca de senha e a sessão, com os
# usuários de demonstração.
#
# Uso:  scripts/smoke-test.sh [url]                     padrão: http://localhost:8080
#       EXPECT_PERSISTED=1 scripts/smoke-test.sh        também confere que os agentes criados numa
#                                                       execução anterior continuam no banco
# Requer curl e jq.
set -euo pipefail

BASE="${1:-http://localhost:8080}"
PASSWORD="${SEED_PASSWORD:-Argus@2026}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
EXTRA=()

ok()   { printf '  ok  %s\n' "$*"; }
fail() { printf '\nFALHOU: %s\n' "$*" >&2; exit 1; }

# call <status esperado> <método> <caminho> [token] [json]  →  corpo da resposta em $BODY
call() {
  local expected=$1 method=$2 path=$3 token=${4:-} json=${5:-} status
  local args=(-sS -o "$WORK/body" -w '%{http_code}' -X "$method")
  [[ -n $token ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n $json ]] && args+=(-H 'Content-Type: application/json' --data "$json")
  status=$(curl "${args[@]}" ${EXTRA[@]+"${EXTRA[@]}"} "$BASE$path") || fail "$method $path: sem resposta"
  BODY=$(cat "$WORK/body")
  [[ $status == "$expected" ]] || fail "$method $path: esperado HTTP $expected, veio $status ${BODY:0:400}"
}

# login <usuário>  →  token de acesso em $TOKEN; cookie do refresh token em $WORK/<usuário>.jar
login() {
  local json
  json=$(jq -nc --arg e "$1@empresa.exemplo" --arg p "$PASSWORD" '{email: $e, password: $p}')
  EXTRA=(-c "$WORK/$1.jar"); call 200 POST /api/auth/v1/login "" "$json"; EXTRA=()
  TOKEN=$(jq -r '.accessToken' <<<"$BODY")
  [[ -n $TOKEN && $TOKEN != null ]] || fail "login de $1 sem token"
}

# Ticket aberto do agente $AGENT, visto pelo revisor
open_ticket() {
  call 200 GET '/api/tickets/v1?status=open&type=agent' "$KAREN"
  jq -r --arg a "$AGENT" '.[] | select(.agent.id == $a) | .id' <<<"$BODY"
}

echo "Argus em $BASE"

# O servidor responde um instante antes de os dados de demonstração existirem: espera o login funcionar.
ready_json=$(jq -nc --arg p "$PASSWORD" '{email: "karen@empresa.exemplo", password: $p}')
for attempt in $(seq 1 60); do
  status=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' \
    --data "$ready_json" "$BASE/api/auth/v1/login" || true)
  [[ $status == 200 ]] && break
  (( attempt == 60 )) && fail "a aplicação não ficou pronta em 60 s (último status do login: $status)"
  sleep 1
done

echo "Telas e documentação"
call 200 GET /
grep -q '/assets/js/app.js' <<<"$BODY" || fail "index.html não carrega o app.js"
for asset in /assets/js/app.js /assets/css/argus.css /favicon.svg; do call 200 GET "$asset"; done
ok "página inicial e arquivos estáticos"
call 200 GET /api-docs
jq -e '.paths["/api/agents/v1"]' <<<"$BODY" >/dev/null || fail "OpenAPI sem /api/agents/v1"
ok "documentação OpenAPI"

echo "Segurança"
call 401 GET /api/agents/v1
ok "API exige login"
call 401 POST /api/auth/v1/login "" '{"email": "marya@empresa.exemplo", "password": "senha-errada"}'
ok "senha incorreta recusada"

echo "Dados de demonstração"
login karen; KAREN=$TOKEN
call 200 GET /api/agents/v1 "$KAREN"
seeded=$(jq '[.[] | select(.name == "Suporte de TI")] | length' <<<"$BODY")
[[ $seeded == 1 ]] || fail "o agente de demonstração 'Suporte de TI' aparece $seeded vez(es); esperado 1"
ok "criados uma única vez"
if [[ -n ${EXPECT_PERSISTED:-} ]]; then
  previous=$(jq '[.[] | select(.name | startswith("Agente de teste"))] | length' <<<"$BODY")
  (( previous >= EXPECT_PERSISTED )) || fail "esperava $EXPECT_PERSISTED agente(s) de execuções anteriores, achou $previous"
  ok "dados persistidos no PostgreSQL ($previous agente(s) de execuções anteriores)"
fi

echo "Fluxo de tickets"
login marya; MARYA=$TOKEN
call 200 GET /api/auth/v1/me "$MARYA"
[[ $(jq -r '.role' <<<"$BODY") == USER ]] || fail "marya deveria ser USER"
call 200 GET /api/models/v1 "$MARYA"
MODEL=$(jq -r '.[] | select(.name == "GPT-5") | .id' <<<"$BODY")
[[ -n $MODEL ]] || fail "modelo de demonstração GPT-5 não encontrado"

NAME="Agente de teste $(date +%s)"
# agent_json <instruções> [id do modelo]
agent_json() {
  jq -nc --arg n "$NAME" --arg m "${2:-$MODEL}" --arg i "$1" \
    '{name: $n, description: "Criado pelo teste de fumaça.", instructions: $i, modelId: $m}'
}
call 201 POST /api/agents/v1 "$MARYA" "$(agent_json $'# Teste\n\n- Inclua os dados de contato do cliente.')"
AGENT=$(jq -r '.id' <<<"$BODY")
[[ $(jq -r '.status' <<<"$BODY") == IN_REVIEW ]] || fail "agente novo deveria estar IN_REVIEW"
ok "usuário envia o agente e abre um ticket"

call 200 GET '/api/tickets/v1?status=open&type=agent' "$MARYA"
jq -e --arg a "$AGENT" 'any(.[]; .agent.id == $a)' <<<"$BODY" >/dev/null || fail "usuário não vê o próprio ticket aberto"
TICKET=$(open_ticket)
[[ -n $TICKET ]] || fail "revisor não vê o ticket aberto"
ok "ticket #$TICKET na fila do revisor"

call 422 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" '{"decision": "VETOED", "explanation": "Sem motivo.", "allowResubmission": true}'
call 422 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" '{"decision": "VETOED", "reasons": ["PRIVACY"], "allowResubmission": true}'
ok "veto sem motivo (NIST) ou sem explicação recusado"
call 200 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" \
  '{"decision": "VETOED", "reasons": ["PRIVACY"], "explanation": "Pede dados de clientes.", "reservations": "Use só dados internos.", "allowResubmission": true}'
call 409 POST "/api/tickets/v1/$TICKET/answer" "$KAREN" '{"decision": "VALIDATED"}'
ok "revisor veta com motivo e permite nova revisão; ticket respondido não muda"

call 200 GET "/api/agents/v1/$AGENT" "$MARYA"
[[ $(jq -r '"\(.status) \(.resubmissionAllowed)"' <<<"$BODY") == "VETOED true" ]] || fail "agente deveria estar VETOED com nova revisão permitida"
[[ $(jq -c '.lastTicket.reasons' <<<"$BODY") == '["PRIVACY"]' ]] || fail "o usuário deveria ver o motivo do veto"
call 200 PUT "/api/agents/v1/$AGENT" "$MARYA" "$(agent_json $'# Teste\n\n- Use somente dados internos.')"
TICKET2=$(open_ticket)
[[ -n $TICKET2 && $TICKET2 != "$TICKET" ]] || fail "o reenvio deveria abrir um novo ticket"
ok "usuário edita e reenvia (ticket #$TICKET2)"

call 200 POST "/api/tickets/v1/$TICKET2/answer" "$KAREN" \
  '{"decision": "VALIDATED", "explanation": "Ajustado.", "reservations": "Revise os relatórios."}'
login breno; BRENO=$TOKEN
call 200 GET /api/agents/v1 "$BRENO"
jq -e --arg a "$AGENT" 'any(.[]; .id == $a and .status == "VALIDATED")' <<<"$BODY" >/dev/null \
  || fail "outro usuário deveria ver o agente validado"
ok "revisor valida e o agente fica liberado para todos"

call 200 GET '/api/tickets/v1?status=answered&type=agent' "$KAREN"
[[ $(jq --arg a "$AGENT" '[.[] | select(.agent.id == $a)] | length' <<<"$BODY") == 2 ]] \
  || fail "o histórico deveria ter os dois tickets do agente"
ok "histórico com os dois tickets"

echo "Curadoria de sites e modelos"
model_json=$(jq -nc --arg s "Site de teste $(date +%s)" \
  '{site: $s, name: "Modelo de teste", url: "https://exemplo.com", description: "Criado pelo teste de fumaça."}')
call 403 POST /api/models/v1 "$KAREN" "$model_json"
ok "revisor não propõe modelos"
call 201 POST /api/models/v1 "$MARYA" "$model_json"
NEW_MODEL=$(jq -r '.id' <<<"$BODY")
[[ $(jq -r '.status' <<<"$BODY") == IN_REVIEW ]] || fail "modelo proposto deveria estar IN_REVIEW"
call 409 POST /api/models/v1 "$MARYA" "$model_json"
call 422 POST /api/agents/v1 "$MARYA" "$(agent_json '# Teste' "$NEW_MODEL")"
ok "usuário propõe; duplicado recusado e modelo em revisão fora dos agentes"

call 200 GET '/api/tickets/v1?status=open&type=model' "$KAREN"
MODEL_TICKET=$(jq -r --arg m "$NEW_MODEL" '.[] | select(.model.id == $m) | .id' <<<"$BODY")
[[ -n $MODEL_TICKET ]] || fail "revisor não vê o ticket do modelo proposto"
call 200 POST "/api/tickets/v1/$MODEL_TICKET/answer" "$KAREN" '{"decision": "VALIDATED", "explanation": "Ok."}'
call 200 GET /api/models/v1 "$BRENO"
jq -e --arg m "$NEW_MODEL" 'any(.[]; .id == $m and .status == "VALIDATED")' <<<"$BODY" >/dev/null \
  || fail "outro usuário deveria ver o modelo validado"
ok "revisor valida (ticket #$MODEL_TICKET) e o modelo fica liberado para todos"

call 409 DELETE "/api/models/v1/$MODEL" "$KAREN"
call 204 DELETE "/api/models/v1/$NEW_MODEL" "$KAREN"
ok "revisor remove; modelo em uso recusado"

echo "Gestão de usuários"
login admin; ADMIN=$TOKEN
call 200 GET /api/auth/v1/me "$ADMIN"
[[ $(jq -r '.role' <<<"$BODY") == ADMIN ]] || fail "admin deveria ser ADMIN"
ADMIN_ID=$(jq -r '.id' <<<"$BODY")
call 403 GET /api/users/v1 "$KAREN"
call 403 GET /api/agents/v1 "$ADMIN"
call 200 GET /api/users/v1 "$ADMIN"
jq -e 'any(.[]; .email == "otavio@empresa.exemplo" and .active == false)' <<<"$BODY" >/dev/null \
  || fail "o cadastro encerrado de demonstração deveria aparecer como inativo"
ok "só o administrador gerencia os cadastros, e ele fica fora da curadoria"

# E-mail novo a cada execução: o teste roda de novo sobre o mesmo banco depois do restart.
NEW_EMAIL="teste-$(date +%s)-$RANDOM@empresa.exemplo"
user_json=$(jq -nc --arg e "$NEW_EMAIL" '{name: "Pessoa de teste", email: $e, role: "USER", password: "Fumaca2026"}')
new_login=$(jq -nc --arg e "$NEW_EMAIL" '{email: $e, password: "Fumaca2026"}')
call 201 POST /api/users/v1 "$ADMIN" "$user_json"
NEW_USER=$(jq -r '.id' <<<"$BODY")
call 409 POST /api/users/v1 "$ADMIN" "$user_json"
call 200 POST /api/auth/v1/login "" "$new_login"
NEW_TOKEN=$(jq -r '.accessToken' <<<"$BODY")
ok "administrador disponibiliza o cadastro e a pessoa entra; e-mail repetido recusado"

call 200 POST "/api/users/v1/$NEW_USER/deactivate" "$ADMIN"
call 401 GET /api/auth/v1/me "$NEW_TOKEN"
call 401 POST /api/auth/v1/login "" "$new_login"
ok "cadastro encerrado: a sessão cai na hora e o login é recusado"
call 200 POST "/api/users/v1/$NEW_USER/activate" "$ADMIN"
call 200 POST /api/auth/v1/login "" "$new_login"
NEW_TOKEN=$(jq -r '.accessToken' <<<"$BODY")
call 422 POST "/api/users/v1/$ADMIN_ID/deactivate" "$ADMIN"
ok "cadastro reativado; o administrador não encerra o próprio cadastro"

echo "Configurações: trocar a própria senha"
call 422 POST /api/auth/v1/password "$NEW_TOKEN" '{"currentPassword": "senha-errada1", "newPassword": "Fumaca2027"}'
call 400 POST /api/auth/v1/password "$NEW_TOKEN" '{"currentPassword": "Fumaca2026", "newPassword": "curta"}'
ok "senha atual errada e senha nova fora da regra recusadas"
call 204 POST /api/auth/v1/password "$NEW_TOKEN" '{"currentPassword": "Fumaca2026", "newPassword": "Fumaca2027"}'
call 200 GET /api/auth/v1/me "$NEW_TOKEN"
call 401 POST /api/auth/v1/login "" "$new_login"
call 200 POST /api/auth/v1/login "" "$(jq -nc --arg e "$NEW_EMAIL" '{email: $e, password: "Fumaca2027"}')"
ok "a pessoa troca a senha, continua logada e passa a entrar só com a nova"

echo "Sessão"
EXTRA=(-b "$WORK/marya.jar" -c "$WORK/marya.jar"); call 200 POST /api/auth/v1/refresh; EXTRA=()
MARYA=$(jq -r '.accessToken' <<<"$BODY")
call 200 GET /api/auth/v1/me "$MARYA"
ok "refresh token renova o acesso"
EXTRA=(-b "$WORK/marya.jar" -c "$WORK/marya.jar"); call 204 POST /api/auth/v1/logout; EXTRA=()
call 401 GET /api/auth/v1/me "$MARYA"
ok "logout revoga a sessão na hora"

echo "Tudo certo."
