# Argus AI

[![CI](https://github.com/FelipeJaber/argus/actions/workflows/ci.yml/badge.svg)](https://github.com/FelipeJaber/argus/actions/workflows/ci.yml)

Plataforma de governança de agentes de inteligência artificial. Os usuários solicitam a liberação dos agentes que criaram, com as instruções num arquivo `.md`. Os revisores dão o parecer dentro de um prazo (SLA). Só o que recebe parecer favorável fica disponível para a empresa toda, e os agentes só podem usar os modelos de IA homologados pela empresa.

![Fluxo do sistema](docs/fluxo/fluxo-do-sistema.png)

## Como funciona

Há três perfis:

- **Usuário:** usa os agentes liberados e solicita a liberação de novos.
- **Revisor:** é a equipe de governança. Dá os pareceres e registra os modelos homologados.
- **Administrador:** gerencia os cadastros e acompanha o painel. É o único que vê a trilha de auditoria, com os logins e os IPs. Não participa da curadoria.

### Agentes

- **Catálogo:** a primeira aba é **Liberados para todos**, com busca e filtro por departamento. Cada agente mostra o departamento, o modelo, quem solicitou, as condicionantes de uso (se houver), o arquivo `.md` para baixar e o histórico.
- **Solicitação de liberação:** nome, departamento, descrição, modelo homologado e o **arquivo `.md` com as instruções, que é obrigatório**.
  - A tela oferece um modelo de arquivo para baixar e dicas de como escrever.
  - O arquivo precisa ter pelo menos um título (`# Nome do agente`) e até 20.000 caracteres.
  - A solicitação abre um **ticket** na fila dos revisores, com prazo de resposta (SLA) de 5 dias corridos.
- **Parecer do revisor:**
  - **Favorável:** o agente fica liberado para todos.
  - **Favorável com condicionantes:** também libera, mas com as condições de uso escritas pelo revisor (por exemplo, "só com dados internos"). As condicionantes são obrigatórias e aparecem para todos.
  - **Vetado:** o revisor marca um ou mais motivos alinhados às características de IA confiável do [NIST AI RMF](https://www.nist.gov/itl/ai-risk-management-framework): validade e confiabilidade, risco de dano, segurança e resiliência, transparência e responsabilização, explicabilidade, privacidade e LGPD, viés e discriminação, ou "Outro". A justificativa no parecer é obrigatória. O revisor também decide se o usuário pode corrigir e reenviar, o que abre um novo ticket.
- **Histórico:** cada agente guarda as solicitações e os pareceres: quem solicitou e quando, o prazo, quem revisou e quando, a decisão e se a resposta saiu dentro do SLA.
- **Visibilidade:** agentes em revisão ou vetados só aparecem para quem solicitou e para os revisores.

### Modelos homologados

Na solicitação, só aparecem os modelos homologados pela empresa. Novos modelos não são pedidos no Argus, porque seguem o fluxo corporativo de contratação:

1. demanda para a Arquitetura de TI;
2. avaliação da Segurança da Informação e do Jurídico;
3. POC e orçamento.

Com tudo aprovado, o revisor registra o modelo com a referência da homologação. Um modelo usado por algum agente não pode ser retirado.

### Painel e SLA

O revisor e o administrador acompanham:

- **Indicadores do ano ou do mês:** solicitações, taxa de aprovação, tempo médio de resposta, porcentagem respondida no prazo e tickets atrasados agora.
- **Gráficos:**
  - solicitações por mês, separadas pela decisão (clicar num mês filtra o painel);
  - tempo médio de resposta por mês, com a linha do SLA;
  - solicitações por departamento;
  - motivos de veto.
- **Tabelas:** desempenho de cada revisor e os tickets fora do prazo.

Os filtros são ano, mês, revisor, departamento e status, e cada gráfico tem também a visão em tabela. O prazo do SLA é configurável (`SLA_DAYS`).

### Trilha de auditoria

Só o administrador consulta, porque a trilha guarda os logins, os IPs e os dados das contas. Ela registra tudo o que aconteceu:

- **Acessos:** logins, falhas, códigos errados, bloqueios, trocas de senha e sessões encerradas.
- **Cadastros:** criação, encerramento, reativação e exclusão.
- **Agentes:** solicitações, reenvios e pareceres.
- **Modelos:** registros e retiradas.

Cada registro tem quem fez, sobre o quê, quando e de qual IP. Dá para filtrar por categoria, buscar por texto e exportar a página em CSV. Os registros são gravados na mesma transação da ação, e a aplicação não oferece como alterá-los.

### Segurança

- **Login em duas etapas (MFA):** depois da senha, a pessoa recebe por e-mail um código de 6 dígitos.
  - O código vale 5 minutos e aceita até 5 tentativas.
  - Códigos errados contam para o bloqueio da conta.
- **Onde chega o código:**
  - **Docker:** no [Mailpit](http://localhost:8025), uma caixa de e-mails de teste. Nada sai para a internet.
  - **Perfil `dev`:** no console da aplicação, na linha `[MFA DEV]`.
- **Bloqueio da conta:** depois de 5 tentativas erradas, a conta fica bloqueada por 15 minutos (1 minuto no perfil `dev`).
- **Limite por IP:** 30 tentativas por minuto nas rotas de login, código e troca de senha. Acima disso, a resposta é HTTP 429.
- **Sessão:** JWT de acesso, refresh token rotativo em cookie HttpOnly e sessões revogáveis.

### Cadastros e configurações

- **Cadastros:** o administrador disponibiliza o acesso de novas pessoas, com nome, e-mail, perfil e uma senha inicial. As abas são Ativos, Nunca entraram e Encerrados.
  - **Encerrar:** a pessoa não entra mais e as sessões abertas caem na hora. O histórico continua, e o cadastro pode ser reativado.
  - **Excluir:** limpa a base. Só vale para quem nunca entrou e não tem histórico.
- **Configurações:** em qualquer perfil, a pessoa vê os próprios dados, troca a própria senha e acompanha as sessões abertas.
  - A troca exige a senha atual, e as tentativas erradas contam para o bloqueio.
  - Ao trocar, as sessões em outros dispositivos são encerradas e a atual continua.
  - **Sessões abertas:** mostram o navegador e o sistema (por exemplo, "Chrome no Windows"), o IP, quando a sessão foi aberta e a última atividade. A pessoa pode encerrar qualquer outra sessão, como um computador esquecido logado, e ela perde o acesso na hora. O encerramento fica na trilha de auditoria.

As capturas das telas e interações dos três perfis estão em [docs/telas](docs/telas): [acesso](docs/telas/acesso), [usuário](docs/telas/usuario), [revisor](docs/telas/revisor) e [administrador](docs/telas/administrador), em 2880 px de largura.

## Como rodar

Há duas formas: com Docker, que é a recomendada e já sobe o PostgreSQL e o Mailpit, ou direto com o Java, usando um banco H2 em memória. Nas duas, a aplicação fica em http://localhost:8080 e já vem com [usuários e dados de demonstração](#usuários-de-demonstração).

### Opção 1: Docker (recomendado)

**Pré-requisitos:** [Docker Desktop](https://www.docker.com/products/docker-desktop/) no Windows ou no macOS, ou Docker Engine com o plugin Compose no Linux. Não é preciso ter Java nem Maven: o projeto é compilado dentro do contêiner. No Windows, o Docker Desktop precisa da virtualização ligada na BIOS e do WSL 2 (veja [Problemas comuns](#problemas-comuns)).

1. Baixe o projeto:

   ```bash
   git clone https://github.com/FelipeJaber/argus.git
   cd argus
   ```

2. Suba a aplicação, o banco e o Mailpit:

   ```bash
   docker compose up --build
   ```

   Na primeira vez, o Docker baixa as imagens e as dependências do Maven, o que leva alguns minutos. As próximas subidas são rápidas.

3. Abra http://localhost:8080 e entre com um dos [usuários de demonstração](#usuários-de-demonstração).
4. Pegue o código de acesso em http://localhost:8025.

Comandos úteis:

| Para | Comando |
|---|---|
| Subir em segundo plano | `docker compose up --build -d` |
| Acompanhar os logs da aplicação | `docker compose logs -f app` |
| Parar (os dados continuam no volume `argus-db-v2`) | `docker compose down` |
| Parar e apagar o banco (volta aos dados de demonstração) | `docker compose down -v` |
| Apagar o banco de uma versão anterior, que ficou sem uso | `docker volume rm argus_argus-db` |

**Configuração:** os padrões do `docker-compose.yml` servem para rodar na sua máquina. Para mudar alguma configuração, copie [.env.example](.env.example) para `.env` e ajuste. Dá para mudar a porta, as senhas, a chave dos tokens, o MFA, o servidor de e-mail, o prazo do SLA e os dados de demonstração.

Fora da sua máquina:

- defina sempre `JWT_SECRET` e `DB_PASSWORD`;
- use `COOKIE_SECURE=true` atrás de HTTPS;
- aponte `MAIL_HOST` para o servidor de e-mail da empresa.

### Opção 2: Sem Docker (Java 21)

**Pré-requisitos:** JDK 21 ou mais novo (confira com `java -version`). Não é preciso instalar o Maven: o projeto traz o Maven Wrapper (`mvnw`).

No terminal, na pasta do projeto:

```powershell
.\mvnw.cmd spring-boot:run
```

No Linux ou no macOS, use `./mvnw spring-boot:run`.

**Pelo IntelliJ IDEA:** abra a pasta do projeto, que é reconhecida como projeto Maven. Em *File › Project Structure › Project*, escolha um SDK 21 ou mais novo. Depois rode a classe `ArgusApplication`.

Esse modo usa o perfil `dev`:

- **Banco:** H2 em memória, recriado com os dados de demonstração a cada início.
- **Código de acesso (MFA):** aparece no console da aplicação, na linha `[MFA DEV]`.
- **Console do H2:** http://localhost:8080/h2-console, com JDBC URL `jdbc:h2:mem:argus`, usuário `sa` e senha vazia.
- **Swagger (documentação da API):** http://localhost:8080/api/swagger.

### Usuários de demonstração

A senha de todos é `Argus@2026`. Os dados cobrem cerca de 200 solicitações nos últimos 12 meses, com:

- reenvios depois de vetos;
- três revisores;
- respostas fora do prazo;
- mais de 400 registros de auditoria;
- sessões abertas em outros dispositivos (celular, outro computador) para o admin, a Karen, o Breno, a Marya e o Felipe.

| E-mail | Perfil | O que mostrar |
|---|---|---|
| marya@empresa.exemplo | Usuário | "Conciliação de notas fiscais" aguardando revisão com o SLA estourado, "Assistente de RH" recém-solicitado e "Redator de comunicados" vetado, que pode ser corrigido e reenviado |
| breno@empresa.exemplo | Usuário | "Suporte de TI" liberado com condicionantes e "Triagem de currículos" vetado, sem nova revisão |
| karen@empresa.exemplo | Revisor | A fila de solicitações abertas, o painel e, nas configurações, uma sessão esquecida num computador com Windows para encerrar |
| felipe@empresa.exemplo, renata@empresa.exemplo | Revisor | Outros revisores do histórico (a Renata entrou no meio do ano) |
| admin@empresa.exemplo | Administrador | Os cadastros, um cadastro encerrado (otavio@empresa.exemplo), dois que nunca entraram (julia e paulo), que podem ser excluídos, e a trilha de auditoria |

Também há outros solicitantes do histórico: ana, carlos, daniela, eduardo, fernanda, gustavo e helena, todos `@empresa.exemplo`.

### Problemas comuns

- **O Docker Desktop não inicia ("Virtualization support not detected" ou erro do WSL 2).** Ligue a virtualização do processador na BIOS: *Intel Virtualization Technology* (VT-x) ou *SVM Mode* (AMD-V). Depois, num PowerShell como administrador, rode `wsl --install --no-distribution` e reinicie o computador.
- **Atualizei o projeto: preciso apagar o banco antigo?** Não. Quando o esquema do banco muda de um jeito que a atualização automática não consegue migrar, o volume ganha um nome novo, como `argus-db-v2` no 7º período. Assim o `docker compose up --build` já começa com um banco novo e com os dados de demonstração. O volume antigo fica sem uso e pode ser apagado com `docker volume rm argus_argus-db`.
- **Faltam dados novos de demonstração no Docker.** Eles só são criados num banco vazio. Rode `docker compose down -v` para recriar o banco.
- **Não recebi o código de acesso.**
  - Com Docker: abra http://localhost:8025.
  - Sem Docker: procure a linha `[MFA DEV]` no console da aplicação.
  - O código vale 5 minutos. Use **Enviar outro código** se ele expirar.
- **A porta 8080 já está em uso.**
  - Com Docker: defina `APP_PORT=8081` no `.env`.
  - Sem Docker: rode `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"`.
- **O login falha logo depois de subir.** Os dados de demonstração são criados um instante depois de o servidor começar a responder. Espere alguns segundos e tente de novo.
- **Troquei `DB_PASSWORD` e a aplicação não conecta.** A senha do PostgreSQL só é definida quando o volume é criado. Rode `docker compose down -v` para recriar o banco.
- **Erro de versão do Java ao compilar.** O projeto precisa do JDK 21 ou mais novo. No IntelliJ, confira o SDK em *Project Structure*.

## Testes

```powershell
.\mvnw.cmd verify
```

No Linux ou no macOS, use `./mvnw verify`. São 47 testes, quase todos de integração: sobem a aplicação completa num H2 em memória e cobrem:

- segurança, MFA e limite de tentativas;
- solicitação e parecer dos agentes, com o SLA;
- modelos homologados;
- painel e trilha de auditoria, só para o administrador;
- gestão de usuários, troca de senha e sessões abertas.

A cada push, a [CI](.github/workflows/ci.yml) faz três verificações:

1. Roda os testes no H2.
2. Roda os mesmos testes num PostgreSQL de verdade.
3. Parte de um Docker vazio, sem imagens, volumes nem cache, e executa `docker compose up --build`. Depois passa o [teste de fumaça](scripts/smoke-test.sh), que cobre:
   - telas, login com o código lido no Mailpit e sessão;
   - a solicitação e as três decisões do parecer, com o histórico do agente;
   - os modelos homologados;
   - o painel e a trilha de auditoria, que só o administrador vê;
   - a gestão de usuários: criar, encerrar, reativar e excluir cadastros;
   - a troca da própria senha e o encerramento de uma sessão aberta.

   Por fim, reinicia os contêineres para conferir que os dados continuam no banco.

O teste de fumaça também roda contra a aplicação na sua máquina com `scripts/smoke-test.sh http://localhost:8080`. Ele precisa de bash, `curl` e `jq`, e, com o MFA ligado, do Mailpit em http://localhost:8025 (outro endereço vai em `MAILPIT_URL`). No Windows, use o Git Bash e instale o `jq` à parte, por exemplo com `winget install jqlang.jq`.

## API

A documentação completa fica no Swagger (http://localhost:8080/api/swagger). As rotas principais são:

| Rota | Quem usa |
|---|---|
| `POST /api/auth/v1/login`, `/login/verify` | Todos: senha e, com o MFA, o código recebido por e-mail |
| `POST /api/auth/v1/refresh`, `/logout` | Todos: renovar e encerrar a sessão |
| `GET /api/auth/v1/me`, `POST /api/auth/v1/password` | Todos: ver os próprios dados e trocar a própria senha |
| `GET /api/auth/v1/sessions`, `DELETE /api/auth/v1/sessions/{id}` | Todos: ver as próprias sessões abertas e encerrar uma delas |
| `GET /api/agents/v1`, `/{id}`, `/{id}/history` | Usuário e revisor. O usuário vê os próprios agentes e os liberados |
| `POST /api/agents/v1`, `PUT /api/agents/v1/{id}` | Usuário: solicitar, ou corrigir e reenviar |
| `GET /api/tickets/v1?status=open\|answered` | Usuário e revisor. O usuário vê só os próprios tickets |
| `POST /api/tickets/v1/{id}/answer` | Revisor: favorável, favorável com condicionantes ou vetado |
| `GET /api/models/v1` | Usuário e revisor: modelos homologados |
| `POST /api/models/v1`, `DELETE /api/models/v1/{id}` | Revisor: registrar ou retirar um modelo homologado |
| `GET /api/dashboard/v1?year=&month=&reviewerId=&department=&status=` | Revisor e administrador: painel e SLA |
| `GET /api/audit/v1?category=&q=&page=` | Administrador: trilha de auditoria |
| `GET /api/users/v1`, `POST /api/users/v1` | Administrador: listar e criar cadastros |
| `POST /api/users/v1/{id}/deactivate`, `/activate`, `DELETE /api/users/v1/{id}` | Administrador: encerrar, reativar ou excluir um cadastro |

## Tecnologias

- **Backend:** Java 21, Spring Boot 4, Spring Security, Spring Data JPA e Spring Mail.
  - Autenticação com JWT de acesso, refresh token rotativo, sessões revogáveis e MFA por e-mail.
  - Bancos: PostgreSQL no Docker e H2 no perfil `dev` e nos testes.
- **Frontend:** HTML, CSS e JavaScript, servidos pela própria aplicação. Os gráficos do painel são SVG, sem biblioteca externa.
- **Infraestrutura:** Docker com Docker Compose (aplicação, PostgreSQL e Mailpit), e CI no GitHub Actions.

```
src/main/java/com/felipejaber/argus
├── domain/          entidades e regras
│   ├── review/      ticket de revisão, decisões, SLA e motivos do NIST
│   ├── agent/       agente e departamentos
│   ├── aimodel/     modelo homologado
│   ├── audit/       trilha de auditoria
│   └── user/, auth/ usuários, sessões e códigos de acesso (MFA)
├── application/     casos de uso, incluindo o painel e o SLA
├── infra/           segurança (JWT, limite de tentativas), e-mail, persistência e dados de demonstração
└── presentation/    controllers, DTOs e tratamento de erros
src/main/resources/static   telas
scripts/smoke-test.sh       teste de fumaça
```

## Trabalhos futuros (8º período)

O que ficou fora do MVP do 7º período e é a evolução natural do Argus:

- **Ciclo de vida do agente liberado:**
  - revogar ou suspender um agente;
  - dar prazo de validade ao parecer, com reavaliação periódica;
  - guardar as versões do arquivo `.md`, com a diferença entre os reenvios.
- **Notificações:** avisar quem solicitou quando sai o parecer, e alertar o revisor antes de o SLA estourar (e-mail ou Teams).
- **SLA em dias úteis:** com o calendário de feriados da empresa e prazos diferentes por departamento ou por risco.
- **Integração com o fluxo corporativo de modelos:** abrir no Argus a demanda para a Arquitetura e acompanhar a POC, o orçamento e a homologação.
- **Pré-análise do arquivo `.md`:** checklist automático antes da revisão, por exemplo dados pessoais citados ou ausência de limites e de supervisão humana.
- **Identidade corporativa:**
  - SSO com o provedor da empresa (OIDC ou SAML);
  - MFA por aplicativo autenticador (TOTP) ou passkeys.
- **Uso e incidentes:** inventário de quem usa cada agente, métricas de uso e registro de incidentes.
- **Observabilidade e auditoria:**
  - métricas e logs estruturados (Prometheus e Grafana);
  - relatórios do painel em PDF e Excel;
  - trilha de auditoria à prova de adulteração (registros encadeados por hash), com política de retenção.
- **Escala:**
  - limite de tentativas compartilhado entre instâncias (Redis);
  - implantação em nuvem com HTTPS.

---

Projeto acadêmico de Engenharia de Software: Breno Cardoso Vieira, Karen Quézia Oliveira, Felipe Jaber Andrade e Marya Laura Menezes.
