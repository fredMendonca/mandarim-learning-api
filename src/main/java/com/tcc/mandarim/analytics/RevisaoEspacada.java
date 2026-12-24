package com.tcc.mandarim.analytics;

import com.tcc.mandarim.entity.Revisao;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Ponte entre a entidade {@link Revisao} e o modelo de memória FSRS-4.5 ({@link Fsrs}).
 * Todos os fluxos que registram respostas (quiz, revisão inteligente, endpoint de
 * revisão e experimento) usam exclusivamente estes métodos, garantindo uma única
 * regra de revisão espaçada na plataforma.
 */
public final class RevisaoEspacada {

    private RevisaoEspacada() {}

    /**
     * Estado FSRS da revisão. Revisões criadas antes da V7 (sem estado) são convertidas
     * usando a estabilidade S que reproduz o intervalo programado, isto é, I(r, S) = I, e
     * D = D₀(Good).
     */
    public static Fsrs.Estado estadoDe(Revisao r) {
        int intervalo = Math.max(1, r.getIntervaloDias() != null ? r.getIntervaloDias() : 1);
        double s = r.getEstabilidade() != null && r.getEstabilidade() > 0
                ? r.getEstabilidade()
                : Fsrs.estabilidadeParaIntervalo(intervalo, Fsrs.RETENCAO_DESEJADA);
        double d = r.getDificuldadeMemoria() != null
                ? Math.min(10, Math.max(1, r.getDificuldadeMemoria()))
                : Fsrs.dificuldadeInicial(Fsrs.NOTA_GOOD);
        return new Fsrs.Estado(s, d);
    }

    /** Grava o estado, o intervalo I(0,9; S) e a próxima revisão (hoje + I). */
    public static void gravar(Revisao r, Fsrs.Estado e, LocalDateTime agora) {
        int intervalo = Fsrs.intervalo(e.estabilidade());
        r.setEstabilidade(e.estabilidade());
        r.setDificuldadeMemoria(e.dificuldade());
        r.setIntervaloDias(intervalo);
        r.setUltimaRevisao(agora);
        r.setProximaRevisao(agora.toLocalDate().plusDays(intervalo));
        r.setAtualizadoEm(agora);
    }

    /** Primeira resposta a um conteúdo: estado inicial S₀(G), D₀(G). */
    public static void iniciar(Revisao r, boolean correta, LocalDateTime agora) {
        r.setRepeticoes(correta ? 1 : 0);
        r.setLapsos(correta ? 0 : 1);
        gravar(r, Fsrs.inicial(Fsrs.notaDe(correta)), agora);
    }

    /**
     * Aplica uma resposta a uma revisão existente. O tempo de resposta não entra no
     * FSRS (a nota vem só do acerto); o parâmetro é mantido por compatibilidade.
     */
    public static void aplicarResposta(Revisao r, boolean correta, Integer tempoRespostaSeg, LocalDateTime agora) {
        long dias = r.getUltimaRevisao() != null
                ? Math.max(0, ChronoUnit.DAYS.between(r.getUltimaRevisao().toLocalDate(), agora.toLocalDate()))
                : 0;
        Fsrs.Estado novo = Fsrs.atualizar(estadoDe(r), Fsrs.notaDe(correta), dias);
        int rep = r.getRepeticoes() != null ? Math.max(0, r.getRepeticoes()) : 0;
        int lap = r.getLapsos() != null ? Math.max(0, r.getLapsos()) : 0;
        r.setRepeticoes(correta ? rep + 1 : 0);
        r.setLapsos(correta ? lap : lap + 1);
        gravar(r, novo, agora);
    }

    /** proximaRevisao − hoje, em dias (negativo = atrasada). Sem data agendada ⇒ 0 (vence hoje). */
    public static long diasAteProximaRevisao(Revisao r, LocalDate hoje) {
        return r.getProximaRevisao() != null ? ChronoUnit.DAYS.between(hoje, r.getProximaRevisao()) : 0;
    }

    /** Dias desde a última revisão; null se nunca revisado. */
    public static Long diasDesdeUltimaRevisao(Revisao r, LocalDate hoje) {
        return r.getUltimaRevisao() != null
                ? Math.max(0, ChronoUnit.DAYS.between(r.getUltimaRevisao().toLocalDate(), hoje))
                : null;
    }

    /** Recuperabilidade R(t, S) ∈ (0, 1]; null se o conteúdo nunca foi revisado. */
    public static Double recuperabilidade(Revisao r, LocalDate hoje) {
        Long d = diasDesdeUltimaRevisao(r, hoje);
        return d == null ? null : Fsrs.recuperabilidade(d, estadoDe(r).estabilidade());
    }

    public static boolean isDominado(Revisao r) {
        return FormulasAprendizagem.isDominado(nz(r.getRepeticoes()), nz(r.getLapsos()));
    }

    public static boolean isCritico(Revisao r) {
        return FormulasAprendizagem.isCritico(nz(r.getLapsos()));
    }

    public static boolean isPendente(Revisao r, LocalDate hoje) {
        return r.getProximaRevisao() != null && !r.getProximaRevisao().isAfter(hoje);
    }

    /** Risco de esquecimento em %: 100·(1 − R); conteúdo nunca revisado ⇒ 100. */
    public static double risco(Revisao r, LocalDate hoje) {
        return FormulasAprendizagem.riscoEsquecimento(recuperabilidade(r, hoje));
    }

    /**
     * Prioridade de revisão ∈ [0, 100]: o risco de esquecimento arredondado, de modo que
     * as revisões são ordenadas da menor para a maior recuperabilidade. Os demais
     * parâmetros são mantidos por compatibilidade e não entram no cálculo.
     */
    public static int score(Revisao r, LocalDate hoje, Double taxaAcertoConteudo,
                            Double tempoMedioConteudo, Double tempoMedioUsuario) {
        return FormulasAprendizagem.prioridade(recuperabilidade(r, hoje));
    }

    private static int nz(Integer v) { return v != null ? v : 0; }
}
