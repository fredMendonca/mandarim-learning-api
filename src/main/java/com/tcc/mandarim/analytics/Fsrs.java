package com.tcc.mandarim.analytics;

/**
 * FSRS-4.5 (Free Spaced Repetition Scheduler), modelo DSR de memória
 * (Dificuldade, Estabilidade, Recuperabilidade).
 *
 * <p>Fórmulas e parâmetros padrão conforme a documentação oficial do FSRS
 * (open-spaced-repetition, "The Algorithm", seção FSRS-4.5) e a implementação de
 * referência py-fsrs; origem acadêmica em Ye, Su e Cao (2022, ACM KDD) e Su et al.
 * (2023, IEEE TKDE). Os 17 parâmetros padrão foram ajustados pelos autores sobre
 * grandes bases de revisões reais.</p>
 *
 * <ul>
 *   <li>Recuperabilidade: R(t, S) = (1 + FATOR·t/S)^DECAIMENTO, DECAIMENTO = −0,5,
 *       FATOR = 0,9^(1/DECAIMENTO) − 1 = 19/81, de modo que R(S, S) = 0,9.</li>
 *   <li>Intervalo: I(r, S) = S/FATOR · (r^(1/DECAIMENTO) − 1); para r = 0,9, I = S; para
 *       r = 0,95 (valor usado na plataforma), I ≈ 0,4606·S.</li>
 *   <li>Estado inicial: S₀(G) = max(w[G−1], 0,1); D₀(G) = w₄ − w₅·(G − 3), limitada a [1, 10].</li>
 *   <li>Dificuldade: D' = w₇·w₄ + (1 − w₇)·(D − w₆·(G − 3)), limitada a [1, 10].</li>
 *   <li>Estabilidade após acerto: S' = S·(1 + e^w₈·(11 − D)·S^−w₉·(e^(w₁₀·(1 − R)) − 1)·pen(G)·bôn(G)).</li>
 *   <li>Estabilidade após erro: S' = w₁₁·D^−w₁₂·((S + 1)^w₁₃ − 1)·e^(w₁₄·(1 − R)).</li>
 * </ul>
 *
 * <p>Adaptações declaradas: (i) as respostas da plataforma são corretas ou incorretas,
 * mapeadas para as notas 3 (Good) e 1 (Again); (ii) o estudo é diário e não há etapas
 * intradiárias de aprendizado, de modo que o primeiro intervalo é obtido diretamente
 * de S₀; (iii) os parâmetros padrão não foram recalibrados com os dados da amostra.</p>
 */
public final class Fsrs {

    private Fsrs() {}

    /** Parâmetros padrão do FSRS-4.5 (17 valores, w₀ … w₁₆). */
    public static final double[] W = {
            0.4872, 1.4003, 3.7145, 13.8206, 5.1618, 1.2298, 0.8975, 0.031,
            1.6474, 0.1367, 1.0461, 2.1072, 0.0793, 0.3246, 1.587, 0.2272, 2.8755
    };

    public static final double DECAIMENTO = -0.5;
    public static final double FATOR = Math.pow(0.9, 1.0 / DECAIMENTO) - 1.0;   // 19/81
    /**
     * Retenção desejada (request retention): a revisão é agendada para quando R cai a este
     * valor. O FSRS adota 0,90 por padrão e deixa o valor à escolha do usuário; a plataforma
     * usa 0,95, o que produz intervalos ≈ 0,46·S e permite revisões espaçadas em um
     * experimento curto. Os 17 parâmetros w continuam os padrão.
     */
    public static final double RETENCAO_DESEJADA = 0.95;
    public static final int INTERVALO_MAXIMO = 36500;

    public static final int NOTA_AGAIN = 1;
    public static final int NOTA_HARD = 2;
    public static final int NOTA_GOOD = 3;
    public static final int NOTA_EASY = 4;

    /** Estado de memória de um par (estudante, conteúdo). */
    public record Estado(double estabilidade, double dificuldade) {
        public Estado {
            if (!(estabilidade > 0)) throw new IllegalArgumentException("estabilidade deve ser > 0");
            if (dificuldade < 1 || dificuldade > 10) throw new IllegalArgumentException("dificuldade deve estar em [1, 10]");
        }
    }

    /** Mapeamento da resposta da plataforma: acerto ⇒ Good (3); erro ⇒ Again (1). */
    public static int notaDe(boolean correta) {
        return correta ? NOTA_GOOD : NOTA_AGAIN;
    }

    // ─── Curva de esquecimento e intervalo ──────────────────────────────────

    /** R(t, S) = (1 + FATOR·t/S)^DECAIMENTO, com t em dias (t ≥ 0). */
    public static double recuperabilidade(double diasDecorridos, double estabilidade) {
        double t = Math.max(0, diasDecorridos);
        return Math.pow(1 + FATOR * t / estabilidade, DECAIMENTO);
    }

    /** I(r, S) arredondado e limitado a [1, INTERVALO_MAXIMO] dias. */
    public static int intervalo(double estabilidade, double retencaoDesejada) {
        double i = estabilidade / FATOR * (Math.pow(retencaoDesejada, 1.0 / DECAIMENTO) - 1);
        return (int) Math.min(Math.max(Math.round(i), 1), INTERVALO_MAXIMO);
    }

    public static int intervalo(double estabilidade) {
        return intervalo(estabilidade, RETENCAO_DESEJADA);
    }

    /** Estabilidade S para a qual I(r, S) = intervalo (inversa contínua de I). */
    public static double estabilidadeParaIntervalo(double intervaloDias, double retencaoDesejada) {
        return intervaloDias * FATOR / (Math.pow(retencaoDesejada, 1.0 / DECAIMENTO) - 1);
    }

    // ─── Estado inicial ─────────────────────────────────────────────────────

    public static double estabilidadeInicial(int nota) {
        validarNota(nota);
        return Math.max(W[nota - 1], 0.1);
    }

    public static double dificuldadeInicial(int nota) {
        validarNota(nota);
        return limitarDificuldade(W[4] - W[5] * (nota - 3));
    }

    public static Estado inicial(int nota) {
        return new Estado(estabilidadeInicial(nota), dificuldadeInicial(nota));
    }

    // ─── Transição ──────────────────────────────────────────────────────────

    public static double proximaDificuldade(double d, int nota) {
        validarNota(nota);
        double dLinha = d - W[6] * (nota - 3);
        return limitarDificuldade(W[7] * W[4] + (1 - W[7]) * dLinha);   // reversão à média para D₀(3) = w₄
    }

    public static double estabilidadeAposAcerto(double d, double s, double r, int nota) {
        double penalidade = nota == NOTA_HARD ? W[15] : 1;
        double bonus = nota == NOTA_EASY ? W[16] : 1;
        return s * (1 + Math.exp(W[8]) * (11 - d) * Math.pow(s, -W[9])
                * (Math.exp((1 - r) * W[10]) - 1) * penalidade * bonus);
    }

    public static double estabilidadeAposErro(double d, double s, double r) {
        return W[11] * Math.pow(d, -W[12]) * (Math.pow(s + 1, W[13]) - 1) * Math.exp((1 - r) * W[14]);
    }

    /**
     * Atualiza o estado após uma revisão feita {@code diasDecorridos} dias depois da anterior.
     * Como na implementação de referência, a nova estabilidade usa a dificuldade anterior.
     */
    public static Estado atualizar(Estado e, int nota, double diasDecorridos) {
        validarNota(nota);
        double r = recuperabilidade(diasDecorridos, e.estabilidade());
        double novaS = nota == NOTA_AGAIN
                ? estabilidadeAposErro(e.dificuldade(), e.estabilidade(), r)
                : estabilidadeAposAcerto(e.dificuldade(), e.estabilidade(), r, nota);
        double novaD = proximaDificuldade(e.dificuldade(), nota);
        return new Estado(Math.max(novaS, 0.01), novaD);
    }

    private static double limitarDificuldade(double d) {
        return Math.min(Math.max(d, 1), 10);
    }

    private static void validarNota(int nota) {
        if (nota < NOTA_AGAIN || nota > NOTA_EASY) throw new IllegalArgumentException("nota deve estar em [1, 4]");
    }
}
