# Denguard

Plataforma de apoio à prevenção da dengue: cidadão registra denúncias (Android), agente de saúde atende (Angular) e um agente de IA local (Python + Ollama) analisa regiões.

Projeto Integrador da FATEC Americana (Análise e Desenvolvimento de Sistemas, AMS/IBM).

**Situação atual:** backend da fase 1 (cadastro, login, denúncias, atendimento, mapa público, análises de IA e conteúdo de prevenção), worker de IA e o painel web do agente (login, fila de denúncias, detalhe com foto, mudança de status e histórico, mapa das denúncias em aberto e análise de região com IA). Prevenção e app Android em andamento.

## Estrutura

| Pasta | Conteúdo |
|---|---|
| `backend/` | Spring Boot 4.2, Java 21, Flyway, PostgreSQL 16 |
| `frontend/` | Painel web do agente em Angular 22 (ver `frontend/README.md`) |
| `android/` | App Android em Java (reservado) |
| `ai-agent/` | Worker de IA em Python + Ollama (ver `ai-agent/README.md`) |
| `api/` | Contrato OpenAPI único, consumido por web e Android |
| `.github/` | Template de PR e workflow de CI |
| `docker-compose.yml`, `.env.example` | PostgreSQL local e variáveis fictícias |

## Pré-requisitos

- JDK 21
- Docker (para o banco local e para os testes de integração com Testcontainers)
- Node.js 24 e npm 11, para o painel web (e para validar mensagens de commit localmente)

## Como rodar

```sh
# 1. Banco local (PostgreSQL 16)
docker compose up -d

# 2. Build e testes (os testes sobem um PostgreSQL próprio via Testcontainers)
cd backend
./mvnw verify          # Windows: mvnw.cmd verify

# 3. Aplicação local: defina JWT_SECRET (ver .env.example) e rode
./mvnw spring-boot:run
```

Para o painel web, com a API rodando:

```sh
cd frontend
npm ci
npm start              # http://localhost:4200
```

O `frontend/README.md` traz o guia para conferir cada tela, incluindo como subir a API com a conta de agente inicial.

O Spring Boot não lê o `.env` sozinho: exporte as variáveis no terminal ou na IDE. Sem `JWT_SECRET` (mínimo 32 caracteres) a aplicação não sobe, de propósito. O `docker-compose.yml` usa credenciais fixas de desenvolvimento (`denguard` / `denguard_dev`); se mudar `DB_PASSWORD`, mude também o compose.

### Operação

- Health check público: `GET http://localhost:8080/actuator/health` → `{"status":"UP"}` (503 com `DOWN` se o banco cair).
- Toda resposta traz `X-Request-Id`. O cliente pode enviar o seu; ele aparece nos logs e no corpo de erro.
- Erros seguem sempre o formato `{status, code, message, fields, requestId}` (ver `api/openapi.yaml`).
- Logs em texto por padrão. Para JSON (um evento por linha, formato ECS), defina `LOG_FORMAT=ecs`; o perfil `neon` já usa JSON. Os logs não registram corpo, query string, IP nem dados do usuário.

### Conta de agente inicial

Contas de agente de saúde não são criadas pelo cadastro público. Até existir a administração de contas, a API cria uma conta de agente ao subir, a partir de `AGENT_EMAIL` e `AGENT_PASSWORD`:

- com `AGENT_EMAIL` vazio, nada é criado;
- a senha segue a mesma regra do cadastro (8 a 72 caracteres, diferente do e-mail); configuração inválida impede a API de subir;
- se a conta de agente já existe, nada muda, nem a senha. Para trocar a senha, apague a conta no banco e reinicie a API;
- se o e-mail já for de um cidadão, a API não sobe: um cidadão nunca é promovido a agente por configuração.

Use credenciais fictícias e fora do Git, como as demais variáveis.

### Worker de IA e fila de análises

O agente pede uma análise de região em `POST /api/analyses` e recebe 202 com o job; o worker de IA pega os jobs pela API interna (`/api/internal/**`), que só aceita o cabeçalho `X-Worker-Key`:

- a chave vem de `WORKER_KEY` (mínimo 32 caracteres). Vazia, a API sobe, mas a API interna responde sempre 401;
- token JWT de usuário, de qualquer papel, não abre a API interna;
- `denguard.analysis.lease-duration` (padrão 5 min), `max-attempts` (3) e `min-reports` (3) ajustam o lease, as tentativas e o mínimo de denúncias para um nível diferente de `INSUFFICIENT`.
- o worker fica em `ai-agent/`: instalação, configuração, execução e avaliação em `ai-agent/README.md` (Python 3.11+ e Ollama com `qwen3:4b-instruct`).

No perfil padrão, a área de desenvolvimento "Americana" é dividida em quatro regiões fictícias (Sudoeste, Noroeste, Nordeste e Sudeste), só para testar comparações; os limites reais continuam pendentes.

### Conteúdo de prevenção

Os artigos de prevenção (`GET /api/public/prevention` e `GET /api/public/prevention/{slug}`) vêm de um pacote JSON versionado com o código, em `backend/src/main/resources/prevention/<versão>.json`. Não há banco nem editor: o conteúdo só muda com uma nova versão da aplicação, e as respostas podem ficar uma hora em cache.

- O texto é puro, organizado em seções com título, parágrafos e itens. Nenhum campo aceita `<` ou `>`.
- Cada artigo de saúde cita ao menos uma fonte oficial em `https` (`gov.br`, `paho.org` ou `who.int`). Um artigo sobre o próprio sistema pode citar a equipe do projeto, sem URL.
- O campo interno `category` (`HEALTH` ou `PLATFORM`) decide essa regra e não aparece na API.
- O pacote é conferido na subida: se o arquivo não existir, se o JSON for inválido ou se alguma regra falhar, a API não sobe, e a mensagem lista todos os problemas. As regras também cobrem datas futuras, limites de tamanho e `slug` repetido.

Para publicar uma nova versão:

1. Copie o pacote vigente para um arquivo com o novo nome, por exemplo `2027-03-v1.json`.
2. Ajuste `contentVersion` para o mesmo nome.
3. Revise o texto, as fontes e as datas `accessedAt` e `reviewedAt`.
4. Aponte `denguard.prevention.content-version` (ou `DENGUARD_PREVENTION_CONTENT_VERSION`) para o novo nome.

Mantenha os arquivos anteriores, para poder voltar de versão.

### Migrations

- `backend/src/main/resources/db/migration`: schema, aplicado em todos os ambientes.
- `backend/src/main/resources/db/dev`: dados de desenvolvimento, carregados só no perfil padrão e nos testes; o perfil `neon` não os aplica.
- Migrations aplicadas são imutáveis; correções entram em nova versão.

## Contribuição

- Uma tarefa por branch (`<tipo>/<ID>-<slug>`), merge por PR para `main`, sem squash.
- Commits em [Conventional Commits](https://www.conventionalcommits.org/pt-br/v1.0.0/): `tipo(escopo): descrição` no imperativo, em minúsculas, sem ponto final, até 72 caracteres, com rodapé `Refs: <tarefa>`.
  - Tipos: `feat`, `fix`, `test`, `refactor`, `docs`, `build`, `ci`, `chore`, `perf`, `style`.
  - Escopos: `backend`, `frontend`, `android`, `ai-agent`, `api`, `db`, `ci`, `repo`.
- O CI valida build, testes e mensagens de commit em cada PR. Para validar antes, ative o hook local:

```sh
git config core.hooksPath .githooks
```
