-- ============================================
-- V7: Estado de memória do FSRS-4.5 na tabela revisoes
-- estabilidade (S, em dias) e dificuldade (D, em [1, 10]) substituem o fator de
-- facilidade do SM-2 como estado da revisão espaçada. As colunas antigas
-- (intervalo_dias, facilidade) são mantidas por compatibilidade e histórico.
-- ============================================

SET search_path TO mandarim;

ALTER TABLE revisoes
    ADD COLUMN IF NOT EXISTS estabilidade DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS dificuldade_memoria DOUBLE PRECISION;

ALTER TABLE revisoes
    DROP CONSTRAINT IF EXISTS ck_revisoes_dificuldade_memoria;
ALTER TABLE revisoes
    ADD CONSTRAINT ck_revisoes_dificuldade_memoria
    CHECK (dificuldade_memoria IS NULL OR (dificuldade_memoria >= 1 AND dificuldade_memoria <= 10));
