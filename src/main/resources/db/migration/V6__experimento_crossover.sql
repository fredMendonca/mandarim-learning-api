-- ============================================
-- V6: Infraestrutura do experimento intrassujeito contrabalanceado (crossover)
--
-- Cada participante estuda duas listas inéditas (X e Y): uma na condição
-- ADAPTATIVA (revisão espaçada + priorização) e outra na condição CONTROLE
-- (ordem fixa, sem agendamento). Metade dos participantes recebe X adaptativa,
-- a outra metade Y adaptativa. Ambas as condições são medidas com o mesmo
-- instrumento (testes PRE, POS e RETENCAO, sem feedback).
-- ============================================

SET search_path TO mandarim;

-- Conteúdos aos quais algum usuário já foi exposto em etapas anteriores (piloto).
-- Usado para sortear listas inéditas mesmo após a limpeza dos dados antigos.
CREATE TABLE IF NOT EXISTS conteudos_expostos_piloto (
    usuario_id  UUID   NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    conteudo_id BIGINT NOT NULL REFERENCES conteudos(id) ON DELETE CASCADE,
    PRIMARY KEY (usuario_id, conteudo_id)
);

INSERT INTO conteudos_expostos_piloto (usuario_id, conteudo_id)
SELECT DISTINCT r.usuario_id, e.conteudo_id
FROM respostas r JOIN exercicios e ON e.id = r.exercicio_id
WHERE e.conteudo_id IS NOT NULL
UNION
SELECT DISTINCT v.usuario_id, v.conteudo_id FROM revisoes v
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS experimentos (
    id                 BIGSERIAL PRIMARY KEY,
    nome               VARCHAR(120) NOT NULL,
    fase               VARCHAR(20)  NOT NULL DEFAULT 'PREPARACAO',
    palavras_por_lista INTEGER      NOT NULL DEFAULT 20,
    dias_estudo        INTEGER      NOT NULL DEFAULT 10,
    dias_retencao      INTEGER      NOT NULL DEFAULT 7,
    semente            BIGINT       NOT NULL,
    criado_em          TIMESTAMP    NOT NULL DEFAULT NOW(),
    fase_alterada_em   TIMESTAMP,
    CONSTRAINT ck_experimento_fase CHECK (fase IN
        ('PREPARACAO','PRE','ESTUDO','POS','INTERVALO','RETENCAO','ENCERRADO'))
);

CREATE TABLE IF NOT EXISTS experimento_itens (
    id             BIGSERIAL PRIMARY KEY,
    experimento_id BIGINT  NOT NULL REFERENCES experimentos(id) ON DELETE CASCADE,
    conteudo_id    BIGINT  NOT NULL REFERENCES conteudos(id),
    lista          VARCHAR(1) NOT NULL CHECK (lista IN ('X','Y')),
    ordem          INTEGER NOT NULL,
    par            INTEGER NOT NULL,
    CONSTRAINT uk_experimento_item UNIQUE (experimento_id, conteudo_id)
);

CREATE TABLE IF NOT EXISTS experimento_participantes (
    id                BIGSERIAL PRIMARY KEY,
    experimento_id    BIGINT     NOT NULL REFERENCES experimentos(id) ON DELETE CASCADE,
    usuario_id        UUID       NOT NULL REFERENCES usuarios(id),
    codigo            VARCHAR(10) NOT NULL,
    lista_adaptativa  VARCHAR(1) NOT NULL CHECK (lista_adaptativa IN ('X','Y')),
    criado_em         TIMESTAMP  NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_experimento_participante UNIQUE (experimento_id, usuario_id),
    CONSTRAINT uk_experimento_codigo UNIQUE (experimento_id, codigo)
);

CREATE TABLE IF NOT EXISTS experimento_testes (
    id              BIGSERIAL PRIMARY KEY,
    participante_id BIGINT      NOT NULL REFERENCES experimento_participantes(id) ON DELETE CASCADE,
    conteudo_id     BIGINT      NOT NULL REFERENCES conteudos(id),
    fase            VARCHAR(10) NOT NULL CHECK (fase IN ('PRE','POS','RETENCAO')),
    resposta        TEXT,
    correta         BOOLEAN     NOT NULL,
    tempo_segundos  INTEGER,
    respondido_em   TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_experimento_teste UNIQUE (participante_id, conteudo_id, fase)
);

CREATE TABLE IF NOT EXISTS experimento_estudos (
    id              BIGSERIAL PRIMARY KEY,
    participante_id BIGINT      NOT NULL REFERENCES experimento_participantes(id) ON DELETE CASCADE,
    conteudo_id     BIGINT      NOT NULL REFERENCES conteudos(id),
    condicao        VARCHAR(12) NOT NULL CHECK (condicao IN ('ADAPTATIVA','CONTROLE')),
    resposta        TEXT,
    correta         BOOLEAN     NOT NULL,
    tempo_segundos  INTEGER,
    respondido_em   TIMESTAMP   NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_exp_testes_participante ON experimento_testes(participante_id);
CREATE INDEX IF NOT EXISTS idx_exp_estudos_participante ON experimento_estudos(participante_id, respondido_em);
