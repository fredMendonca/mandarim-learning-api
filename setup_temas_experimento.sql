-- ============================================================
-- Setup de temas para os 10 conteúdos do experimento de validação.
-- Cria os temas que faltam e associa cada conteúdo ao seu tema.
-- Idempotente: pode rodar mais de uma vez sem duplicar.
-- Rodar com: psql ... -f setup_temas_experimento.sql
-- ============================================================

SET search_path TO mandarim;

-- 1) Cria os temas que ainda não existem (os já existentes sao ignorados)
INSERT INTO temas (nome, descricao) VALUES
    ('Transporte', 'Meios de transporte'),
    ('Objetos',    'Objetos do cotidiano'),
    ('Animais',    'Animais e bichos'),
    ('Pessoas',    'Relacoes e pessoas')
ON CONFLICT (nome) DO NOTHING;

-- 2) Associa cada conteudo do experimento ao seu tema.
--    Os temas 'Familia' e 'Numeros' JA EXISTEM no banco com acento
--    ('Família', 'Números'), por isso sao buscados via unaccent-like.
INSERT INTO conteudo_temas (conteudo_id, tema_id)
SELECT v.cid, t.id
FROM (VALUES
    (14, 'Familia'),
    (15, 'Familia'),
    (20, 'Comida'),
    (42, 'Transporte'),
    (43, 'Numeros'),
    (44, 'Tempo'),
    (45, 'Tempo'),
    (46, 'Pessoas'),
    (47, 'Objetos'),
    (48, 'Animais')
) AS v(cid, tema)
JOIN temas t
    -- compara ignorando acentos: troca as vogais acentuadas usadas nos nomes
    ON translate(t.nome, 'áéíóúãõâêôçÁÉÍÓÚÃÕÂÊÔÇ', 'aeiouaoaeocAEIOUAOAEOC') = v.tema
ON CONFLICT (conteudo_id, tema_id) DO NOTHING;

-- 3) Conferencia
SELECT c.id, c.hanzi, c.traducao, t.nome AS tema
FROM conteudos c
JOIN conteudo_temas ct ON ct.conteudo_id = c.id
JOIN temas t ON t.id = ct.tema_id
WHERE c.id IN (14,15,20,42,43,44,45,46,47,48)
ORDER BY c.id;
