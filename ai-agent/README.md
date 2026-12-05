# Denguard: worker de IA

Worker Python que analisa regiões para o RF09. Ele pega jobs da fila do backend pela API interna, conversa com um modelo local no [Ollama](https://ollama.com) e devolve um **nível de atenção estimado** (`LOW`, `MODERATE`, `HIGH` ou `INSUFFICIENT`), com justificativa, evidências, limitações e recomendações.

É uma classificação experimental baseada em denúncias, não uma previsão epidemiológica.

## Como funciona

1. Pede um job em `POST /api/internal/analyses/claim`, com o cabeçalho `X-Worker-Key`.
2. Conversa com o modelo em até 5 rodadas.
   - O **modelo escolhe** quais ferramentas chamar: `get_region_summary`, `compare_periods` ou `get_indicators`.
   - As ferramentas não têm argumentos; cada nome leva a uma rota fixa da API, com o job e o lease do claim.
   - O modelo nunca monta URL nem consulta.
3. Valida a resposta com Pydantic.
   - Recusa campos extras, como uma "porcentagem de confiança".
   - Confere cada evidência com os números que as ferramentas devolveram.
   - Se houver erro, devolve a lista ao modelo como correção. A última rodada vai sem ferramentas e com o esquema JSON do resultado.
4. Entrega o resultado, com o modelo e a versão do prompt, ou relata a falha:

| Situação | Código | Nova tentativa |
|---|---|---|
| Ollama fora do ar, com erro ou sem o modelo | `MODEL_UNAVAILABLE` | sim |
| Prazo estourado (orçamento ou lease) | `TIMEOUT` | sim |
| Sem resultado válido ao fim das rodadas | `INVALID_OUTPUT` | sim |
| Erro inesperado no worker | `WORKER_ERROR` | não |

O worker não acessa o banco. Ele só recebe números agregados da região (contagens e razões), sem descrição, foto, coordenada nem autor das denúncias.

## Requisitos

- Python 3.11 ou superior.
- Ollama com o modelo baixado: `ollama pull qwen3:4b-instruct` (cerca de 2,5 GB). O `qwen3:4b` comum sempre
  raciocina antes de responder, ignora `OLLAMA_THINK=false` e, na CPU, estoura o orçamento de tempo.
- Backend rodando com `WORKER_KEY` definida (veja o README da raiz).

## Instalação

```sh
cd ai-agent
python -m venv .venv
.venv/Scripts/activate        # Windows; no Linux/macOS: source .venv/bin/activate
pip install -e ".[dev]"
```

## Configuração

Por variáveis de ambiente (valores fictícios em `.env.example`, na raiz):

| Variável | Padrão | Regra |
|---|---|---|
| `WORKER_KEY` | (obrigatória) | a mesma do backend, com no mínimo 32 caracteres |
| `DENGUARD_API_URL` | `http://localhost:8080` | `https`, exceto para `localhost` e `127.0.0.1` |
| `OLLAMA_URL` | `http://localhost:11434` | mesma regra |
| `OLLAMA_MODEL` | `qwen3:4b-instruct` | nome do modelo no Ollama |
| `ANALYSIS_MAX_ROUNDS` | `5` | de 2 a 10 |
| `ANALYSIS_TIME_BUDGET` | `240` | segundos por job; o worker também respeita o lease do backend menos 15 s |
| `ANALYSIS_TEMPERATURE` | `0.2` | de 0 a 1 |
| `OLLAMA_THINK` | `false` | modo de raciocínio, para modelos que permitem ligá-lo; na CPU, multiplica o tempo |
| `POLL_INTERVAL` | `5` | segundos de espera com a fila vazia |
| `LOG_FORMAT` | vazio | `json` para um evento por linha |

Configuração inválida encerra o worker na subida, com todas as mensagens juntas. Os logs registram o ID do job, a tentativa, as rodadas, as ferramentas e o desfecho. Nunca registram a chave, o token de lease, o prompt nem o texto do modelo. Saem sempre em UTF-8, inclusive no Windows.

## Executar

```sh
python -m denguard_agent
```

`Ctrl+C` encerra depois do job atual. Códigos de saída:
- `0`: parado normalmente;
- `2`: configuração inválida;
- `3`: a API recusou a chave do worker.

Com a API fora do ar, o worker espera 5, 10, 20, 40 e até 60 s entre as tentativas, sem encerrar.

## Testes

```sh
ruff check .
pytest --cov
```

Os testes não precisam de rede, backend nem modelo: a API e o Ollama são simulados. A cobertura mínima é de 80%.

## Prompt

O prompt fica em `src/denguard_agent/agent/prompts/`. Uma versão usada nunca muda: texto novo é arquivo novo (`v2.md`) e `PROMPT_VERSION` novo. Um teste guarda o hash de cada versão. A versão vai em `promptVersion` no resultado, para cada análise ficar rastreável ao prompt que a gerou.
