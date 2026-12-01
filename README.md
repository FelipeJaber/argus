# Argus AI

[![CI](https://github.com/FelipeJaber/argus/actions/workflows/ci.yml/badge.svg)](https://github.com/FelipeJaber/argus/actions/workflows/ci.yml)

Governança de agentes de inteligência artificial. O usuário envia um agente (nome, descrição, modelo de IA e instruções), e o envio abre um **ticket**. Um revisor responde o ticket:

- **Validado:** o agente fica liberado para todos os usuários, com ressalvas se houver.
- **Vetado:** o revisor marca um ou mais motivos alinhados às características de IA confiável do [NIST AI RMF](https://www.nist.gov/itl/ai-risk-management-framework) (privacidade, viés, segurança, transparência e outros, ou "Outro"). A explicação é obrigatória e as ressalvas são opcionais. O revisor decide se o usuário pode editar o agente e reenviá-lo, o que abre um novo ticket.

Os sites e modelos de IA passam pela mesma curadoria: o usuário propõe o modelo e conta para que a área vai usá-lo, o revisor valida ou veta, e só os modelos validados podem ser escolhidos nos agentes.

![Fluxo do sistema](docs/fluxo/fluxo-do-sistema.png)

As capturas de cada tela, das duas roles, estão em [docs/telas](docs/telas).

## Rodar com Docker

Só precisa do Docker. O build compila o projeto dentro do contêiner, sem Java nem Maven na sua máquina.

```bash
docker compose up --build
```

Abra http://localhost:8080. O PostgreSQL sobe junto, e os dados ficam no volume `argus-db`.

Usuários de demonstração (senha `Argus@2026`):

| E-mail | Perfil |
|---|---|
| marya@empresa.exemplo | Usuário |
| breno@empresa.exemplo | Usuário |
| karen@empresa.exemplo | Revisor |
| felipe@empresa.exemplo | Revisor |

Para parar, use `docker compose down`. Para apagar também o banco, use `docker compose down -v`.

Os padrões do `docker-compose.yml` servem para rodar na sua máquina. Para mudar a porta, as senhas, a chave dos tokens ou os dados de demonstração, copie [.env.example](.env.example) para `.env` e ajuste. Fora da sua máquina, defina sempre `JWT_SECRET` e `DB_PASSWORD`, e use `COOKIE_SECURE=true` atrás de HTTPS.

## Rodar sem Docker

É preciso ter o Java 21. O perfil `dev` usa H2 em memória, cria os mesmos dados de demonstração e expõe o console do banco em `/h2-console`.

```bash
./mvnw spring-boot:run
```

A documentação da API (Swagger) fica em http://localhost:8080/api/swagger.

## Testes

```bash
./mvnw verify
```

A cada push, a [CI](.github/workflows/ci.yml) faz três verificações:

1. Roda os testes no H2.
2. Roda os mesmos testes num PostgreSQL de verdade.
3. Parte de um Docker vazio (sem imagens, volumes nem cache) e executa `docker compose up --build`. Depois passa o [teste de fumaça](scripts/smoke-test.sh), que cobre telas, login, o fluxo de tickets, o catálogo de modelos e a sessão. Por fim, reinicia os contêineres para conferir que os dados continuam no banco.

O teste de fumaça também roda contra a aplicação na sua máquina: `scripts/smoke-test.sh http://localhost:8080` (precisa de `curl` e `jq`).

## Tecnologias

Java 21, Spring Boot 4, Spring Security (JWT de acesso, refresh token rotativo e sessões revogáveis), Spring Data JPA, PostgreSQL e H2. O frontend é HTML, CSS e JavaScript, servido pela própria aplicação.

```
src/main/java/com/felipejaber/argus
├── domain/          entidades e regras (usuário, sessão, agente, ticket, modelo)
├── application/     casos de uso
├── infra/           segurança, persistência e configuração
└── presentation/    controllers, DTOs e tratamento de erros
src/main/resources/static   telas
```

---

Projeto acadêmico de Engenharia de Software: Breno Cardoso Vieira, Karen Quézia Oliveira, Felipe Jaber Andrade e Marya Laura Menezes.
