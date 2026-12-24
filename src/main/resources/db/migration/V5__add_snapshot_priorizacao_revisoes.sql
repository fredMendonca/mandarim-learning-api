-- ============================================
-- V5: Snapshot da priorização inicial (T0) na tabela revisoes
-- Congela o score/faixa de prioridade no momento em que a revisão
-- é criada (primeiro estudo), permitindo validação empírica:
-- comparar o preditor inicial (T0) com o desempenho posterior (T1).
-- ============================================

SET search_path TO mandarim;

ALTER TABLE revisoes
    ADD COLUMN IF NOT EXISTS score_inicial INTEGER,
    ADD COLUMN IF NOT EXISTS faixa_inicial VARCHAR(10),
    ADD COLUMN IF NOT EXISTS prob_esquecimento_inicial NUMERIC(5,2),
    ADD COLUMN IF NOT EXISTS data_snapshot TIMESTAMP;
