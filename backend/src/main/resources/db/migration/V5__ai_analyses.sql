-- Jobs de análise de região pela IA (T1.10, RF09, ADR 0006). A própria tabela é a fila: o worker pega o job
-- pendente mais antigo com FOR UPDATE SKIP LOCKED. O snapshot guarda só números agregados, nunca texto livre.
CREATE TABLE ai_analyses (
    id               UUID PRIMARY KEY,
    region_id        UUID         NOT NULL REFERENCES regions(id),
    requested_by     UUID         NOT NULL REFERENCES users(id),
    window_days      INTEGER      NOT NULL CHECK (window_days IN (7, 14, 30)),
    window_start     TIMESTAMPTZ  NOT NULL,
    window_end       TIMESTAMPTZ  NOT NULL,
    status           VARCHAR(20)  NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED')),
    attempts         INTEGER      NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    requested_at     TIMESTAMPTZ  NOT NULL,
    lease_token      UUID,
    lease_expires_at TIMESTAMPTZ,
    data_snapshot    JSONB,
    result           JSONB,
    model            VARCHAR(100),
    prompt_version   VARCHAR(50),
    generated_at     TIMESTAMPTZ,
    completed_at     TIMESTAMPTZ,
    failure_code     VARCHAR(40),
    failure_message  VARCHAR(300),
    version          BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_ai_analyses_window CHECK (window_start < window_end),
    CONSTRAINT ck_ai_analyses_lease CHECK ((lease_token IS NULL) = (lease_expires_at IS NULL))
);

-- Fila: pendentes e em execução, do pedido mais antigo para o mais novo.
CREATE INDEX ix_ai_analyses_claim ON ai_analyses (status, requested_at, id);

-- No máximo um job em andamento por região e janela (P5 da T1.10), mesmo com pedidos simultâneos.
CREATE UNIQUE INDEX uq_ai_analyses_in_progress ON ai_analyses (region_id, window_days)
    WHERE status IN ('PENDING', 'RUNNING');
