package com.tcc.mandarim.analytics;

import java.util.Collection;
import java.util.Objects;

/**
 * Fonte única dos indicadores de aprendizagem da plataforma.
 *
 * <p>O modelo de memória (agendamento, recuperabilidade e intervalo) é o FSRS-4.5,
 * implementado em {@link Fsrs}. Esta classe deriva dele os indicadores exibidos e
 * usados na priorização. Todas as funções são puras e verificadas por testes.</p>
 *
 * <h2>Resumo formal</h2>
 * <ul>
 *   <li><b>Taxa de acerto</b> a = 100·acertos/respostas (frequência relativa; estimador
 *       de máxima verossimilhança de uma proporção de Bernoulli).</li>
 *   <li><b>Risco de esquecimento</b> ρ = 100·(1 − R), com R a recuperabilidade do FSRS;
 *       conteúdo nunca revisado ⇒ ρ = 100.</li>
 *   <li><b>Prioridade</b> P = round(ρ): as revisões são ordenadas da menor para a maior
 *       recuperabilidade, como na ordenação por recuperabilidade do Anki com FSRS.</li>
 *   <li><b>Faixas</b>: MÉDIA quando R ≤ 0,95 (retenção desejada atingida, isto é,
 *       revisão devida), ALTA quando R ≤ 0,80 e BAIXA caso contrário.</li>
 *   <li><b>Retenção estimada</b> = 100·média(Rᵢ): número esperado de conteúdos lembrados
 *       hoje dividido pelo total (linearidade da esperança de variáveis de Bernoulli).</li>
 *   <li><b>Conteúdo dominado</b>: pelo menos 3 recuperações corretas consecutivas
 *       (RAWSON; DUNLOSKY, 2011) e no máximo 1 lapso.</li>
 * </ul>
 */
public final class FormulasAprendizagem {

    private FormulasAprendizagem() {}

    // ─── Classificação de conteúdos ─────────────────────────────────────────
    public static final int REPETICOES_DOMINIO = 3;
    public static final int LAPSOS_MAX_DOMINIO = 1;
    public static final int LAPSOS_CRITICO = 2;
    public static final double LIMIAR_ACERTO_BAIXO = 70.0;

    // ─── Faixas de prioridade (em pontos de risco = 100·(1 − R)) ────────────
    /** R ≤ 0,80 ⇒ ALTA (parâmetro de exibição). */
    public static final int LIMIAR_ALTA = 20;
    /** R ≤ retenção desejada (0,95) ⇒ revisão devida (MÉDIA); risco ≥ 5. */
    public static final int LIMIAR_MEDIA = (int) Math.round(100 * (1 - Fsrs.RETENCAO_DESEJADA));

    public enum Faixa { ALTA, MEDIA, BAIXA }

    // ═══════════════════════════════════════════════════════════════════════
    // 1. Classificação de conteúdos
    // ═══════════════════════════════════════════════════════════════════════

    /** Dominado: pelo menos 3 acertos consecutivos (n zera no erro) e no máximo 1 lapso acumulado. */
    public static boolean isDominado(int repeticoes, int lapsos) {
        return repeticoes >= REPETICOES_DOMINIO && lapsos <= LAPSOS_MAX_DOMINIO;
    }

    /** Crítico: 2 ou mais lapsos acumulados. */
    public static boolean isCritico(int lapsos) {
        return lapsos >= LAPSOS_CRITICO;
    }

    /** Vencida: a data da próxima revisão é hoje ou já passou (diasAteVencimento ≤ 0). */
    public static boolean isVencida(long diasAteProximaRevisao) {
        return diasAteProximaRevisao <= 0;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 2. Risco, prioridade e faixas (derivados do FSRS)
    // ═══════════════════════════════════════════════════════════════════════

    /** ρ = 100·(1 − R) ∈ [0, 100); R nulo (nunca revisado) ⇒ 100. */
    public static double riscoEsquecimento(Double recuperabilidade) {
        if (recuperabilidade == null) return 100.0;
        double r = Math.min(1, Math.max(0, recuperabilidade));
        return 100.0 * (1 - r);
    }

    /** Prioridade P = round(ρ) ∈ [0, 100]. */
    public static int prioridade(Double recuperabilidade) {
        return (int) Math.round(riscoEsquecimento(recuperabilidade));
    }

    public static Faixa classificar(int prioridade) {
        if (prioridade >= LIMIAR_ALTA) return Faixa.ALTA;
        if (prioridade >= LIMIAR_MEDIA) return Faixa.MEDIA;
        return Faixa.BAIXA;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 3. Indicadores agregados
    // ═══════════════════════════════════════════════════════════════════════

    /** Taxa de acerto em %: acertos/total·100; 0 quando não há respostas. */
    public static double taxaAcerto(long acertos, long total) {
        return total > 0 ? acertos * 100.0 / total : 0.0;
    }

    /** Retenção operacional em %: conteúdos dominados / conteúdos em revisão · 100. */
    public static double taxaRetencaoOperacional(long dominados, long totalRevisoes) {
        return totalRevisoes > 0 ? dominados * 100.0 / totalRevisoes : 0.0;
    }

    /**
     * Retenção estimada em %: 100·média das recuperabilidades. Conteúdos nunca revisados
     * (R nulo) contam como R = 0. Coleção vazia ⇒ 0.
     */
    public static double retencaoEstimada(Collection<Double> recuperabilidades) {
        if (recuperabilidades == null || recuperabilidades.isEmpty()) return 0.0;
        double soma = recuperabilidades.stream()
                .mapToDouble(r -> Objects.isNull(r) ? 0.0 : Math.min(1, Math.max(0, r)))
                .sum();
        return 100.0 * soma / recuperabilidades.size();
    }

    public static String rotuloIndice(double indice) {
        if (indice >= 80) return "Excelente";
        if (indice >= 60) return "Bom";
        if (indice >= 40) return "Regular";
        return "Precisa melhorar";
    }

    // ─── utilitários ────────────────────────────────────────────────────────

    public static double arred1(double v) { return Math.round(v * 10.0) / 10.0; }

    public static double arred2(double v) { return Math.round(v * 100.0) / 100.0; }
}
