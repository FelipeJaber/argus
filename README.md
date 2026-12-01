# Argus AI

[![CI](https://github.com/FelipeJaber/argus/actions/workflows/ci.yml/badge.svg)](https://github.com/FelipeJaber/argus/actions/workflows/ci.yml)

Plataforma de governança de agentes e modelos de inteligência artificial. Os usuários propõem os agentes e os sites/modelos de IA que querem usar, os revisores avaliam cada proposta, e só o que foi validado fica disponível para a empresa toda.

![Fluxo do sistema](docs/fluxo/fluxo-do-sistema.png)

## Como funciona

Há três perfis: **Usuário** (quem propõe), **Revisor** (a equipe de governança) e **Administrador** (quem gerencia os acessos).

- **Agentes:** o usuário envia o agente com nome, descrição, modelo de IA e instruções (digitadas ou carregadas de um arquivo `.md`). O envio abre um **ticket** na fila dos revisores.
- **Sites e modelos:** o usuário propõe o modelo (por exemplo, OpenAI · GPT-5) e conta para que a área vai usá-lo. A proposta passa pela mesma curadoria, e só os modelos validados podem ser escolhidos nos agentes.
- **Validado:** o item fica liberado para todos os usuários, com ressalvas se houver.
- **Vetado:** o revisor marca um ou mais motivos alinhados às características de IA confiável do [NIST AI RMF](https://www.nist.gov/itl/ai-risk-management-framework): validade e confiabilidade, risco de dano, segurança e resiliência, transparência e responsabilização, explicabilidade, privacidade e LGPD, viés e discriminação, ou "Outro". A explicação é obrigatória e as ressalvas são opcionais. O revisor também decide se o usuário pode editar e reenviar, o que abre um novo ticket.
- **Visibilidade:** itens em revisão ou vetados só aparecem para quem enviou e para os revisores. Cada ticket fica no histórico com a decisão, os motivos, a explicação e quem revisou.
- **Cadastros:** o administrador disponibiliza o acesso de novas pessoas, com nome, e-mail, perfil e uma senha inicial, e encerra o cadastro de quem não deve mais entrar.
  - Um cadastro encerrado não consegue mais entrar, e as sessões abertas caem na hora.
  - Os agentes, os modelos e os tickets da pessoa continuam no histórico, e o cadastro pode ser reativado.
  - O administrador não participa da curadoria: ele só vê a tela de usuários.
- **Configurações:** em qualquer perfil, a pessoa vê os próprios dados e troca a própria senha.
  - A troca exige a senha atual, e as tentativas erradas contam para o bloqueio, como no login.
  - Ao trocar, as sessões abertas em outros dispositivos são encerradas e a atual continua.

As capturas de todas as telas e interações dos três perfis estão em [docs/telas](docs/telas): [acesso](docs/telas/acesso), [usuário](docs/telas/usuario), [revisor](docs/telas/revisor) e [administrador](docs/telas/administrador), em 2880 px de largura.

## Como rodar

Há duas formas: com Docker, que é a recomendada e já sobe o PostgreSQL, ou direto com o Java, usando um banco H2 em memória. Nas duas, a aplicação fica em http://localhost:8080 e já vem com [usuários e dados de demonstração](#usuários-de-demonstração).

### Opção 1: Docker (recomendado)

**Pré-requisitos:** [Docker Desktop](https://www.docker.com/products/docker-desktop/) no Windows ou no macOS, ou Docker Engine com o plugin Compose no Linux. Não é preciso ter Java nem Maven: o projeto é compilado dentro do contêiner. No Windows, o Docker Desktop precisa da virtualização ligada na BIOS e do WSL 2 (veja [Problemas comuns](#problemas-comuns)).

1. Baixe o projeto:

   ```bash
   git clone https://github.com/FelipeJaber/argus.git
   cd argus
   ```

2. Suba a aplicação e o banco:

   ```bash
   docker compose up --build
   ```

   Na primeira vez, o Docker baixa as imagens e as dependências do Maven, o que leva alguns minutos. As próximas subidas são rápidas.

3. Abra http://localhost:8080 e entre com um dos [usuários de demonstração](#usuários-de-demonstração).

Comandos úteis:

| Para | Comando |
|---|---|
| Subir em segundo plano | `docker compose up --build -d` |
| Acompanhar os logs da aplicação | `docker compose logs -f app` |
| Parar (os dados continuam no volume `argus-db`) | `docker compose down` |
| Parar e apagar o banco (volta aos dados de demonstração) | `docker compose down -v` |

**Configuração:** os padrões do `docker-compose.yml` servem para rodar na sua máquina. Para mudar a porta, as senhas, a chave dos tokens ou os dados de demonstração, copie [.env.example](.env.example) para `.env` e ajuste. Fora da sua máquina, defina sempre `JWT_SECRET` e `DB_PASSWORD`, e use `COOKIE_SECURE=true` atrás de HTTPS.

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
- **Console do H2:** http://localhost:8080/h2-console, com JDBC URL `jdbc:h2:mem:argus`, usuário `sa` e senha vazia.
- **Swagger (documentação da API):** http://localhost:8080/api/swagger.

### Usuários de demonstração

A senha de todos é `Argus@2026`.

| E-mail | Perfil | O que já tem nos dados de demonstração |
|---|---|---|
| marya@empresa.exemplo | Usuário | Um agente em revisão, um agente vetado que pode ser reenviado, um modelo liberado e um modelo em revisão |
| breno@empresa.exemplo | Usuário | Um agente liberado, um agente vetado sem nova revisão, dois modelos liberados e um site vetado que pode ser reenviado |
| karen@empresa.exemplo | Revisor | Um ticket de agente e um de modelo aguardando revisão |
| felipe@empresa.exemplo | Revisor | Os mesmos tickets da Karen |
| admin@empresa.exemplo | Administrador | Os cadastros acima e um cadastro encerrado (otavio@empresa.exemplo), que não consegue entrar até ser reativado |

### Problemas comuns

- **O Docker Desktop não inicia ("Virtualization support not detected" ou erro do WSL 2).** Ligue a virtualização do processador na BIOS: *Intel Virtualization Technology* (VT-x) ou *SVM Mode* (AMD-V). Depois, num PowerShell como administrador, rode `wsl --install --no-distribution` e reinicie o computador.
- **A porta 8080 já está em uso.**
  - Com Docker: defina `APP_PORT=8081` no `.env`.
  - Sem Docker: rode `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"`.
- **O login falha logo depois de subir.** Os dados de demonstração são criados um instante depois de o servidor começar a responder. Espere alguns segundos e tente de novo.
- **O `admin@empresa.exemplo` não entra no Docker.** O banco foi criado por uma versão anterior ao perfil de administrador, e os dados de demonstração só são criados num banco vazio. Rode `docker compose down -v` para recriar o banco.
- **Troquei `DB_PASSWORD` e a aplicação não conecta.** A senha do PostgreSQL só é definida quando o volume é criado. Rode `docker compose down -v` para recriar o banco.
- **Erro de versão do Java ao compilar.** O projeto precisa do JDK 21 ou mais novo. No IntelliJ, confira o SDK em *Project Structure*.

## Testes

```powershell
.\mvnw.cmd verify
```

No Linux ou no macOS, use `./mvnw verify`. São 33 testes, quase todos de integração: sobem a aplicação completa num H2 em memória e cobrem segurança, agentes, curadoria de modelos, tickets, gestão de usuários e troca de senha.

A cada push, a [CI](.github/workflows/ci.yml) faz três verificações:

1. Roda os testes no H2.
2. Roda os mesmos testes num PostgreSQL de verdade.
3. Parte de um Docker vazio, sem imagens, volumes nem cache, e executa `docker compose up --build`. Depois passa o [teste de fumaça](scripts/smoke-test.sh), que cobre:
   - telas, login e sessão;
   - o fluxo de tickets dos agentes, com os motivos do veto;
   - a curadoria de sites e modelos;
   - a gestão de usuários: criar, encerrar e reativar cadastros;
   - a troca da própria senha.

   Por fim, reinicia os contêineres para conferir que os dados continuam no banco.

O teste de fumaça também roda contra a aplicação na sua máquina com `scripts/smoke-test.sh http://localhost:8080`. Ele precisa de bash, `curl` e `jq`. No Windows, use o Git Bash e instale o `jq` à parte, por exemplo com `winget install jqlang.jq`.

## API

A documentação completa fica no Swagger (http://localhost:8080/api/swagger). As rotas principais são:

| Rota | Quem usa |
|---|---|
| `POST /api/auth/v1/login`, `/refresh`, `/logout` | Todos |
| `GET /api/auth/v1/me`, `POST /api/auth/v1/password` | Todos: ver os próprios dados e trocar a própria senha |
| `GET /api/agents/v1` | Todos. O usuário vê os próprios agentes e os liberados |
| `POST /api/agents/v1`, `PUT /api/agents/v1/{id}` | Usuário: enviar, ou editar e reenviar |
| `GET /api/models/v1` | Todos. O usuário vê as próprias propostas e os modelos liberados |
| `POST /api/models/v1`, `PUT /api/models/v1/{id}` | Usuário: propor, ou editar e reenviar |
| `DELETE /api/models/v1/{id}` | Revisor: remover um modelo que nenhum agente usa |
| `GET /api/tickets/v1?status=open\|answered&type=agent\|model` | Todos. O usuário vê só os próprios tickets |
| `POST /api/tickets/v1/{id}/answer` | Revisor: validar ou vetar |
| `GET /api/users/v1`, `POST /api/users/v1` | Administrador: listar e criar cadastros |
| `POST /api/users/v1/{id}/deactivate`, `/activate` | Administrador: encerrar ou reativar um cadastro |

## Tecnologias

- **Backend:** Java 21, Spring Boot 4, Spring Security e Spring Data JPA.
  - Autenticação com JWT de acesso, refresh token rotativo e sessões revogáveis.
  - Bancos: PostgreSQL no Docker e H2 no perfil `dev` e nos testes.
- **Frontend:** HTML, CSS e JavaScript, servidos pela própria aplicação.
- **Infraestrutura:** Docker com Docker Compose, e CI no GitHub Actions.

```
src/main/java/com/felipejaber/argus
├── domain/          entidades e regras
│   ├── review/      ticket de revisão, status e motivos do NIST (comuns a agentes e modelos)
│   ├── agent/       agente
│   ├── aimodel/     site/modelo de IA
│   └── user/, auth/ usuários e sessões
├── application/     casos de uso
├── infra/           segurança, persistência, configuração e dados de demonstração
└── presentation/    controllers, DTOs e tratamento de erros
src/main/resources/static   telas
scripts/smoke-test.sh       teste de fumaça
```

---

Projeto acadêmico de Engenharia de Software: Breno Cardoso Vieira, Karen Quézia Oliveira, Felipe Jaber Andrade e Marya Laura Menezes.
