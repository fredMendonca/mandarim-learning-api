package com.tcc.mandarim.analytics;

/**
 * Teste de permutação exato para dados pareados (inversão de sinais).
 *
 * <p>Sob H0 (condições equivalentes), o sinal de cada diferença intrassujeito
 * d_i = adaptativa_i − controle_i é intercambiável. O valor-p bilateral é a
 * proporção das 2^n combinações de sinais cuja |média| é maior ou igual à
 * |média| observada. Adequado a amostras muito pequenas (n = 6 ⇒ 64
 * combinações; menor p possível = 2/64 = 0,031).</p>
 *
 * <p>Tamanho de efeito: d_z = média(d) / desvio-padrão amostral(d).</p>
 */
public final class TestePermutacaoPareado {

    private TestePermutacaoPareado() {}

    /** Limite para enumeração exata (2^20 ≈ 1 milhão de combinações). */
    public static final int N_MAX_EXATO = 20;

    public record Resultado(int n, double mediaDiferenca, Double desvioPadrao, Double dz,
                            double pBilateral, int combinacoes) {}

    public static Resultado calcular(double[] diferencas) {
        int n = diferencas.length;
        if (n == 0) {
            throw new IllegalArgumentException("Sem diferenças pareadas.");
        }
        if (n > N_MAX_EXATO) {
            throw new IllegalArgumentException("n acima do limite do teste exato (" + N_MAX_EXATO + ").");
        }
        double soma = 0;
        for (double d : diferencas) soma += d;
        double media = soma / n;

        Double dp = null;
        Double dz = null;
        if (n > 1) {
            double ss = 0;
            for (double d : diferencas) ss += (d - media) * (d - media);
            dp = Math.sqrt(ss / (n - 1));
            dz = dp > 0 ? media / dp : null;
        }

        double alvo = Math.abs(soma) - 1e-9;
        int total = 1 << n;
        int extremos = 0;
        for (int mask = 0; mask < total; mask++) {
            double s = 0;
            for (int i = 0; i < n; i++) {
                s += ((mask >> i) & 1) == 1 ? -diferencas[i] : diferencas[i];
            }
            if (Math.abs(s) >= alvo) extremos++;
        }
        return new Resultado(n, media, dp, dz, (double) extremos / total, total);
    }
}
