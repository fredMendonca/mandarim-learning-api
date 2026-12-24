package com.tcc.mandarim.dto.response;

import com.tcc.mandarim.analytics.TestePermutacaoPareado;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Respostas do módulo de experimento crossover. */
public final class ExperimentoDtos {

    private ExperimentoDtos() {}

    // ─── Administração ──────────────────────────────────────────────────────

    public record Resumo(Long id, String nome, String fase, String proximaFase,
                         Integer palavrasPorLista, Integer diasEstudo, Integer diasRetencao,
                         Long semente, LocalDateTime criadoEm, LocalDateTime faseAlteradaEm) {}

    public record Item(Long conteudoId, String hanzi, String pinyin, String traducao,
                       String lista, Integer ordem, Integer par) {}

    public record Participante(Long id, String codigo, UUID usuarioId, String nome, String email,
                               String listaAdaptativa, String sequencia,
                               int totalItensTeste, int respondidosPre, int respondidosPos,
                               int respondidosRetencao, int estudosAdaptativa, int estudosControle,
                               int diasComEstudo, LocalDateTime ultimoEstudo) {}

    public record Detalhe(Resumo experimento, List<Item> itens, List<Participante> participantes) {}

    /** Percentual de acerto por condição e fase de um participante (null = teste incompleto). */
    public record LinhaResultado(String codigo, String listaAdaptativa,
                                 Double preAdaptativa, Double posAdaptativa, Double retencaoAdaptativa,
                                 Double preControle, Double posControle, Double retencaoControle) {}

    public record Comparacao(String medida, String descricao, int n, double mediaAdaptativa,
                             double mediaControle, TestePermutacaoPareado.Resultado teste) {}

    public record Analise(Resumo experimento, List<LinhaResultado> participantes,
                          List<Comparacao> comparacoes, String observacao) {}

    // ─── Participante ───────────────────────────────────────────────────────

    public record MeuExperimento(boolean participando, Long experimentoId, String nome, String fase,
                                 String codigo, int testeTotal, int testeRestantes,
                                 int bloco1RestantesHoje, int bloco2RestantesHoje, String mensagem) {}

    public record ItemTeste(Long conteudoId, String hanzi, String pinyin, int indice, int total) {}

    public record TesteRegistrado(int restantes) {}

    /** Bloco 1 = lista X, Bloco 2 = lista Y (rótulo neutro, sem revelar a condição). */
    public record ItemEstudo(Long conteudoId, String hanzi, String pinyin, int bloco, int restantesHoje) {}

    public record FeedbackEstudo(boolean correta, String traducao, String pinyin, int restantesHoje) {}
}
