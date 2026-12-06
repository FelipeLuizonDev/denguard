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

Os mesmos arquivos definem o servidor das imagens de fundo do mapa:

| Chave | Valor no protótipo | Regra |
|---|---|---|
| `mapTileUrl` | `https://tile.openstreetmap.org/{z}/{x}/{y}.png` | servidor de mapas padrão do OpenStreetMap; trocar por um provedor com contrato antes de uso real |
| `mapAttribution` | `© OpenStreetMap contributors` | aparece sempre no canto do mapa |

O servidor de mapas nunca recebe o token nem dados do agente: só os pedidos das imagens. Ele vê o IP do navegador e a área do mapa aberta. Sem acesso a ele, regiões, pontos e tabela continuam funcionando sobre fundo neutro.

## Organização

```
src/app/core/api/        leitura do erro padrão da API e endereço base
src/app/core/auth/       sessão, AuthService, interceptor e guards
src/app/core/reports/    status e rótulos, transições permitidas, nota, filtro da fila e ReportApi
src/app/core/map/        regiões e pontos do mapa público (PublicMapApi), contagens e servidor de mapas
src/app/core/analysis/   AnalysisApi, rótulos, formato dos indicadores e acompanhamento do job
src/app/features/login/  tela de login
src/app/features/panel/  casca do painel
src/app/features/reports/ fila, detalhe, foto, mudança de status e histórico
src/app/features/map/    mapa (MapView, o único componente que usa o Leaflet) e tabela por região
src/app/features/analysis/ pedido, acompanhamento e resultado da análise de região
src/app/shared/          página não encontrada e formatação de data
src/app/testing/         apoio dos testes (sessão de agente, dados fictícios)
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

## Atendimento

- A fila (`/panel/reports`) mostra as denúncias das mais antigas para as mais novas, 20 por página, com filtro por um status. Filtro e página ficam na URL.
- O detalhe (`/panel/reports/:id`) mostra os dados, a foto, o formulário de mudança de status e o histórico.
- A foto é baixada com o token e mostrada por uma URL de objeto, liberada ao sair da tela; nada fica guardado no navegador.
- O formulário só oferece as mudanças permitidas pela máquina de status. A observação é obrigatória (até 500 caracteres) e **é lida pelo cidadão**.
- Se outra pessoa mudou a denúncia antes (409), a tela recarrega os dados e mantém a observação digitada.
- "Não procedente" pede confirmação, porque encerra a denúncia.

## Mapa e análise de região

- O mapa (`/panel/map`) mostra as regiões e as denúncias em aberto, com os mesmos dados do mapa público: ponto aproximado (3 casas), região e status. Sem descrição, foto, autor ou data.
- O painel busca até 10 páginas de 100 pontos. Se houver mais, avisa quantos mostra.
- A tabela "Denúncias em aberto por região" é a alternativa ao mapa para teclado e leitor de tela: tudo o que o mapa mostra está nela ou na legenda.
- O Leaflet (1.9.4) e o CSS dele só são baixados ao abrir o mapa.
- O pedido de análise (`/panel/analyses/new`) escolhe a região e a janela (7, 14 ou 30 dias). A análise roda no worker de IA, fora do painel.
- O acompanhamento (`/panel/analyses/:id`) consulta o job a cada 3 segundos, um pedido por vez, até `COMPLETED` ou `FAILED`. Para ao sair da tela, depois de 10 minutos ou depois de 3 falhas seguidas de rede; os botões "Atualizar" e "Tentar de novo" voltam a acompanhar.
- O resultado é uma classificação experimental baseada nas denúncias. Ele não é previsão epidemiológica e não tem porcentagem de confiança.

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

3. Para as telas de análise, suba também o worker de IA, com o Ollama e o modelo `qwen3:4b-instruct` (veja o README de `ai-agent`). A API precisa da mesma `WORKER_KEY` do worker, com 32 caracteres ou mais: acrescente `$env:WORKER_KEY = "chave-do-worker-de-desenvolvimento-32-ou-mais"` antes do `spring-boot:run`. Sem o worker, as análises ficam "Na fila".

   ```powershell
   cd ai-agent
   $env:WORKER_KEY = "chave-do-worker-de-desenvolvimento-32-ou-mais"
   .\.venv\Scripts\python.exe -m denguard_agent
   ```

4. Em mais um terminal, suba o painel:

   ```sh
   cd frontend
   npm ci
   npm start
   ```

5. Abra `http://localhost:4200`.

### 2. Telas e o que conferir

| Tela | Endereço | Como chegar | O que conferir |
|---|---|---|---|
| Login | `/login` | Abra `/` sem ter entrado | Título "Entrar \| Denguard" na aba; campos E-mail e Senha com rótulo; botão Entrar |
| Erros do formulário | `/login` | Clique em Entrar com os campos vazios; depois digite um e-mail sem `@` | "Informe o e-mail." e "Informe a senha." abaixo dos campos; o foco vai para o primeiro campo com erro; nenhuma chamada à API (aba Rede do navegador) |
| Credenciais erradas | `/login` | Entre com a senha errada | "E-mail ou senha incorretos." em vermelho; a senha é apagada e o e-mail fica |
| Muitas tentativas | `/login` | Erre a senha 5 vezes com o mesmo e-mail e tente uma sexta | "Muitas tentativas de entrar. Tente novamente mais tarde." A trava dura até 15 minutos; reiniciar a API também a libera |
| Painel | `/panel/reports` | Entre com `agente@denguard.example` | Cabeçalho "Denguard: painel do agente" com o e-mail e o botão Sair; a fila de denúncias abaixo |
| Recarregar | `/panel/reports` | Aperte F5 no painel | Continua no painel, sem pedir login |
| Já logado | `/login` | Com o painel aberto, digite `/login` na barra | Volta para `/panel/reports` |
| Sair | `/login` | Clique em Sair | Volta ao login com "Você saiu. Por segurança, as sessões em outros aparelhos também foram encerradas." |
| Rota protegida | `/login?returnUrl=%2Fpanel%2Freports` | Depois de sair, abra `/panel` | Vai para o login; ao entrar, volta para a fila |
| Página não encontrada | qualquer outro endereço | Abra `/qualquer-coisa` | "Página não encontrada" e o link "Voltar ao início" |
| Cidadão recusado | `/login` | Cadastre um cidadão (abaixo) e entre com ele | "Esta área é só para agentes de saúde. Cidadãos usam o aplicativo Denguard no celular." e continua no login |
| Sessão expirada | `/login` | Espere 30 minutos com o painel aberto, ou use o atalho abaixo | Volta ao login com "Sua sessão expirou. Entre novamente." |
| Servidor fora do ar | `/login` | Pare a API e tente entrar | "Não foi possível falar com o servidor. Verifique a conexão e tente de novo." |

Para cadastrar um cidadão de teste com dados fictícios (PowerShell):

```powershell
$body = @{ name = "Cidada Teste"; email = "cidada@denguard.example"; password = "cidada-dev-123"; purposeTermAccepted = $true; termVersion = "2026-12-v1" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/auth/register -ContentType "application/json" -Body $body
```

### Telas de atendimento

Primeiro, crie denúncias de teste com a cidadã fictícia acima. A foto precisa ser um JPEG ou PNG real de até 5 MB; use qualquer imagem sua sem pessoas nem endereço. Exemplo em PowerShell 7 (o `-Form` não existe no Windows PowerShell 5.1; ali, use o Git Bash com o `curl` do segundo exemplo):

```powershell
$login = @{ email = "cidada@denguard.example"; password = "cidada-dev-123" } | ConvertTo-Json
$token = (Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/auth/login -ContentType "application/json" -Body $login).token
Set-Content -Path denuncia.json -Encoding utf8NoBOM -Value '{"description":"Pneus com agua parada no terreno ao lado da escola.","latitude":-22.739,"longitude":-47.331}'
curl.exe -H "Authorization: Bearer $token" -F "data=@denuncia.json;type=application/json" -F "photo=@foto.png;type=image/png" http://localhost:8080/api/reports
```

Git Bash:

```sh
TOKEN=$(curl -s -H 'Content-Type: application/json' -d '{"email":"cidada@denguard.example","password":"cidada-dev-123"}' http://localhost:8080/api/auth/login | sed 's/.*"token":"\([^"]*\)".*/\1/')
echo '{"description":"Pneus com agua parada no terreno ao lado da escola.","latitude":-22.739,"longitude":-47.331}' > denuncia.json
curl -H "Authorization: Bearer $TOKEN" -F "data=@denuncia.json;type=application/json" -F "photo=@foto.png;type=image/png" http://localhost:8080/api/reports
```

Repita com outra descrição para ter duas ou três denúncias. A coordenada precisa estar dentro da região de desenvolvimento (Americana).

| Tela | Endereço | Como chegar | O que conferir |
|---|---|---|---|
| Fila | `/panel/reports` | Entre como agente | Tabela com data, região, status em texto e início da descrição; "N denúncias encontradas."; "Página 1 de N" |
| Filtro | `/panel/reports?status=REGISTERED` | Escolha "Registrada" em Status | A URL muda; só aparecem denúncias com esse status; F5 mantém o filtro |
| Filtro sem resultado | `/panel/reports?status=RESOLVED` | Escolha "Resolvida" antes de resolver alguma | "Nenhuma denúncia com este status." |
| Endereço inválido | `/panel/reports?status=FOO&page=-1` | Digite na barra | Volta para `/panel/reports` com a fila completa |
| Detalhe | `/panel/reports/<id>` | Clique em "Abrir" | Título "Denúncia de <data>"; status, região, descrição, coordenadas, datas e a foto; "Voltar para a fila" mantém o filtro |
| Formulário vazio | detalhe | Clique em Salvar sem escolher nada | "Escolha o novo status." e "Escreva uma observação para o cidadão."; nenhuma chamada à API |
| Mudar status | detalhe | Escolha "Em análise", escreva uma nota e salve | "Salvando…", depois "Status alterado para Em análise."; novas opções (Em atendimento, Não procedente); a mudança aparece no Histórico |
| Contador | detalhe | Escreva mais de 500 caracteres | "N de 500" em vermelho; ao salvar, "A observação pode ter até 500 caracteres." |
| Não procedente | detalhe de denúncia "Em análise" | Escolha "Não procedente" e salve | Pergunta de confirmação; Cancelar não muda nada; OK encerra a denúncia |
| Encerrada | detalhe de denúncia Resolvida ou Não procedente | Abra pela fila | "Esta denúncia está encerrada e não muda mais de status."; sem formulário |
| Conflito | detalhe | Abra a mesma denúncia em duas abas; mude o status na primeira; na segunda, escolha uma opção, escreva e salve | "Outra pessoa alterou esta denúncia enquanto você a via…"; dados e histórico atualizados; a nota digitada continua no campo |
| Não encontrada | `/panel/reports/00000000-0000-0000-0000-000000000000` | Digite na barra | "Denúncia não encontrada." com link para a fila |
| Nota para o cidadão | API | Com o token da cidadã, abra `GET /api/reports/<id>/history` | As notas escritas no painel aparecem, sem o ID do agente |

Atalho para a sessão expirada, sem esperar 30 minutos:

1. Com o painel aberto, abra as ferramentas do navegador (F12).
2. Em Aplicativo (ou Armazenamento), abra Armazenamento da sessão e edite `denguard.session`: troque `expiresAt` por uma data passada, como `2020-01-01T00:00:00Z`.
3. Recarregue a página. A sessão vencida é descartada e a tela volta ao login, sem mensagem.

### Telas de mapa e análise

Crie denúncias em pelo menos duas regiões e deixe outra sem nenhuma. As regiões de desenvolvimento são quatro quadrantes de Americana, divididos na latitude -22,735 e na longitude -47,32: por exemplo, -22,739 / -47,331 cai em Americana Sudoeste e -22,72 / -47,34 em Americana Noroeste.

| Tela | Endereço | Como chegar | O que conferir |
|---|---|---|---|
| Navegação | qualquer tela do painel | Entre como agente | "Denúncias", "Mapa" e "Análise de região" abaixo do cabeçalho; o item da tela atual fica destacado |
| Mapa | `/panel/map` | Clique em "Mapa" | Os quatro retângulos das regiões enquadrados; um círculo por denúncia em aberto, com cor por status; legenda com os nomes dos status; "N denúncias em aberto no mapa."; atribuição do OpenStreetMap no canto |
| Balões | `/panel/map` | Clique num ponto e num retângulo | Ponto: "Status: …" e "Região: …", sem descrição nem foto; retângulo: "Região: …" |
| Tabela por região | `/panel/map` | Role abaixo do mapa | Uma linha por região com total e contagem por status; regiões sem denúncia com zeros |
| Escolher região | `/panel/map` | Clique num retângulo ou em "Escolher" na tabela | O retângulo fica destacado; "Região escolhida: …" com o link "Analisar esta região" |
| Pedido | `/panel/analyses/new?regionId=…` | Clique em "Analisar esta região" | A região vem escolhida e a janela em 30 dias; sem região, "Escolha a região." e nenhuma chamada à API |
| Acompanhamento | `/panel/analyses/<id>` | Clique em "Pedir análise" | O aviso fixo sobre a classificação experimental; "Na fila.", depois "Em execução, tentativa N."; F5 retoma o acompanhamento |
| Resultado | `/panel/analyses/<id>` | Espere o worker terminar (na CPU, alguns minutos) | "Nível de atenção estimado: …"; justificativa; tabela de evidências; limitações; recomendações; procedência (região, janela, data, modelo e versão do prompt); "Dados usados na análise" ao abrir; link "Pedir nova análise desta região" |
| Região sem denúncias | `/panel/analyses/<id>` | Peça a análise de uma região vazia | "Nível de atenção estimado: Dados insuficientes", em cor neutra |
| Pedido repetido | `/panel/analyses/<id>` | Peça de novo a mesma região e janela enquanto a primeira ainda não terminou | "Já havia uma análise desta região e janela em andamento; acompanhe-a abaixo." |
| Worker parado | `/panel/analyses/<id>` | Pare o worker (Ctrl+C) e peça uma análise | Fica "Na fila."; depois de 10 minutos, "A análise ainda não terminou…" com o botão "Atualizar" |
| Falha | `/panel/analyses/<id>` | Pare o Ollama e peça uma análise; o worker tenta 3 vezes | "A análise não pôde ser concluída.", o motivo ("Modelo indisponível") e "Pedir de novo" |
| Não encontrada | `/panel/analyses/00000000-0000-0000-0000-000000000000` | Digite na barra | "Análise não encontrada." com o link para pedir uma nova |

### 3. Tamanhos de tela

Nas ferramentas do navegador, use o modo de dispositivo com as larguras 360, 768 e 1366 px. Em todas, o login, a fila, o detalhe, o mapa e as telas de análise aparecem sem rolagem horizontal. Em 360 px, cada linha da fila e da tabela por região vira um cartão; até 768 px, o detalhe fica em uma coluna. O mapa ocupa a largura da tela, com pelo menos 20rem de altura.

Com a tecla Tab, o foco deve ficar sempre visível: um contorno azul. No painel, o primeiro Tab mostra o link "Pular para o conteúdo".
