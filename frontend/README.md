# Denguard: painel web

Painel do agente de saúde, em Angular 22 (componentes standalone, sem `zone.js`, Reactive Forms). Fala só com a API REST do backend, pelo contrato em `api/openapi.yaml`, e não guarda nenhuma credencial do banco.

## Pré-requisitos

- Node.js 24 (ou 22.22+) e npm 11
- Backend rodando em `http://localhost:8080` para usar as telas (ver o README da raiz)

## Comandos

```sh
npm ci              # instala as dependências exatas do package-lock.json
npm start           # painel em http://localhost:4200, recarregando a cada mudança
npm test            # testes (Vitest) em modo de observação
npm run test:ci     # testes uma vez, com cobertura (mínimo de 80% das linhas em src/app/core)
npm run lint        # angular-eslint, incluindo regras de acessibilidade nos templates
npm run build       # build de produção em dist/denguard-web
```

O relatório HTML da cobertura fica em `coverage/`.

## Configuração

O endereço da API fica em `src/environments/`:

| Arquivo | Uso | `apiBaseUrl` |
|---|---|---|
| `environment.ts` | `npm start` e testes | `http://localhost:8080` |
| `environment.production.ts` | `npm run build` | definido na publicação |

O endereço não é segredo, mas a origem do painel precisa estar em `CORS_ORIGINS` do backend. O padrão já libera `http://localhost:4200`.

## Organização

```
src/app/core/api/        leitura do erro padrão da API e endereço base
src/app/core/auth/       sessão, AuthService, interceptor e guards
src/app/features/login/  tela de login
src/app/features/panel/  casca do painel e início
src/app/shared/          página não encontrada
```

- Os componentes não chamam o `HttpClient` direto: usam os serviços de `core`.
- Testes de unidade ficam ao lado do código, em `*.spec.ts`, e levam o ID do cenário no nome (por exemplo, `scn_rf02_10_invalidFormSendsNoRequest`).

## Sessão

- Depois do login, o painel guarda `{token, expiresAt, role, email}` no `sessionStorage` da aba: recarregar a página mantém a sessão; fechar a aba encerra. A senha nunca é guardada.
- O token vale 30 minutos. No horário de `expiresAt`, a sessão termina sozinha e a tela volta ao login.
- O token só é enviado para `apiBaseUrl`, nunca para outro host.
- Uma resposta 401 da API encerra a sessão e leva ao login, guardando a página para voltar depois.
- Só o perfil `AGENT` entra no painel. Um cidadão que tenta entrar recebe um aviso, e as sessões dele no celular continuam valendo.
- "Sair" encerra a sessão na API, o que vale para todos os aparelhos do agente, e limpa a sessão local mesmo se a API não responder.

## Guia de telas

Roteiro para conferir cada tela à mão. Ele cresce a cada tarefa do painel.

### 1. Subir tudo

1. Na raiz do repositório, suba o banco:

   ```sh
   docker compose up -d
   ```

2. Em outro terminal, suba a API com a conta de agente inicial. Use valores fictícios: a senha precisa ter de 8 a 72 caracteres e ser diferente do e-mail.

   PowerShell:

   ```powershell
   cd backend
   $env:JWT_SECRET = "segredo-de-desenvolvimento-com-32-caracteres-ou-mais"
   $env:AGENT_EMAIL = "agente@denguard.example"
   $env:AGENT_PASSWORD = "agente-dev-123"
   .\mvnw.cmd spring-boot:run
   ```

   Bash:

   ```sh
   cd backend
   JWT_SECRET=segredo-de-desenvolvimento-com-32-caracteres-ou-mais \
   AGENT_EMAIL=agente@denguard.example AGENT_PASSWORD=agente-dev-123 ./mvnw spring-boot:run
   ```

3. Em um terceiro terminal, suba o painel:

   ```sh
   cd frontend
   npm ci
   npm start
   ```

4. Abra `http://localhost:4200`.

### 2. Telas e o que conferir

| Tela | Endereço | Como chegar | O que conferir |
|---|---|---|---|
| Login | `/login` | Abra `/` sem ter entrado | Título "Entrar \| Denguard" na aba; campos E-mail e Senha com rótulo; botão Entrar |
| Erros do formulário | `/login` | Clique em Entrar com os campos vazios; depois digite um e-mail sem `@` | "Informe o e-mail." e "Informe a senha." abaixo dos campos; o foco vai para o primeiro campo com erro; nenhuma chamada à API (aba Rede do navegador) |
| Credenciais erradas | `/login` | Entre com a senha errada | "E-mail ou senha incorretos." em vermelho; a senha é apagada e o e-mail fica |
| Muitas tentativas | `/login` | Erre a senha 5 vezes com o mesmo e-mail e tente uma sexta | "Muitas tentativas de entrar. Tente novamente mais tarde." A trava dura até 15 minutos; reiniciar a API também a libera |
| Painel | `/panel` | Entre com `agente@denguard.example` | Cabeçalho "Denguard: painel do agente" com o e-mail e o botão Sair; "As denúncias aparecem aqui na próxima etapa." |
| Recarregar | `/panel` | Aperte F5 no painel | Continua no painel, sem pedir login |
| Já logado | `/login` | Com o painel aberto, digite `/login` na barra | Volta para `/panel` |
| Sair | `/login` | Clique em Sair | Volta ao login com "Você saiu. Por segurança, as sessões em outros aparelhos também foram encerradas." |
| Rota protegida | `/login?returnUrl=%2Fpanel` | Depois de sair, abra `/panel` | Vai para o login; ao entrar, volta para o painel |
| Página não encontrada | qualquer outro endereço | Abra `/qualquer-coisa` | "Página não encontrada" e o link "Voltar ao início" |
| Cidadão recusado | `/login` | Cadastre um cidadão (abaixo) e entre com ele | "Esta área é só para agentes de saúde. Cidadãos usam o aplicativo Denguard no celular." e continua no login |
| Sessão expirada | `/login` | Espere 30 minutos com o painel aberto, ou use o atalho abaixo | Volta ao login com "Sua sessão expirou. Entre novamente." |
| Servidor fora do ar | `/login` | Pare a API e tente entrar | "Não foi possível falar com o servidor. Verifique a conexão e tente de novo." |

Para cadastrar um cidadão de teste com dados fictícios (PowerShell):

```powershell
$body = @{ name = "Cidadã Teste"; email = "cidada@denguard.example"; password = "cidada-dev-123"; purposeTermAccepted = $true; termVersion = "2026-12-v1" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/auth/register -ContentType "application/json" -Body $body
```

Atalho para a sessão expirada, sem esperar 30 minutos:

1. Com o painel aberto, abra as ferramentas do navegador (F12).
2. Em Aplicativo (ou Armazenamento), abra Armazenamento da sessão e edite `denguard.session`: troque `expiresAt` por uma data passada, como `2020-01-01T00:00:00Z`.
3. Recarregue a página. A sessão vencida é descartada e a tela volta ao login, sem mensagem.

### 3. Tamanhos de tela

Nas ferramentas do navegador, use o modo de dispositivo com as larguras 360, 768 e 1366 px. Em todas, o login e o painel aparecem sem rolagem horizontal.

Com a tecla Tab, o foco deve ficar sempre visível: um contorno azul. No painel, o primeiro Tab mostra o link "Pular para o conteúdo".
