package com.tcc.mandarim.analytics;

import com.tcc.mandarim.analytics.FormulasAprendizagem.Faixa;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static com.tcc.mandarim.analytics.FormulasAprendizagem.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Testes do modelo de memória FSRS-4.5 e dos indicadores derivados.
 * Os testes "Cenário n" correspondem à Tabela 4.1 da monografia; os valores de
 * referência foram calculados à mão a partir das fórmulas publicadas. Os demais
 * verificam propriedades matemáticas com entradas aleatórias de semente fixa.
 */
@DisplayName("FormulasAprendizagem e FSRS-4.5")
class FormulasAprendizagemTest {

    private static final long SEED = 20261113L;

    // ═══════════════════════════════════════════════════════════════════════
    // Cenários da Tabela 4.1
    // ═══════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Cenários da avaliação funcional (Tabela 4.1)")
    class Cenarios {

        @Test
        @DisplayName("Cenário 1: primeira resposta correta ⇒ S₀ = 3,7145, D₀ = 5,1618 e próxima revisão em 2 dias (retenção-alvo 95%)")
        void cenario1_primeiroAcerto() {
            Fsrs.Estado e = Fsrs.inicial(Fsrs.notaDe(true));
            assertThat(e.estabilidade()).isEqualTo(3.7145);
            assertThat(e.dificuldade()).isCloseTo(5.1618, within(1e-12));
            assertThat(Fsrs.intervalo(e.estabilidade())).isEqualTo(2);        // round(0,4606 · 3,7145)
            assertThat(Fsrs.intervalo(e.estabilidade(), 0.9)).isEqualTo(4);   // com o padrão de 90%
        }

        @Test
        @DisplayName("Cenário 2: primeira resposta errada ⇒ S₀ = 0,4872, D₀ = 7,6214 e revisão no dia seguinte")
        void cenario2_primeiroErro() {
            Fsrs.Estado e = Fsrs.inicial(Fsrs.notaDe(false));
            assertThat(e.estabilidade()).isEqualTo(0.4872);
            assertThat(e.dificuldade()).isCloseTo(7.6214, within(1e-9));
            assertThat(Fsrs.intervalo(e.estabilidade())).isEqualTo(1);
        }

        @Test
        @DisplayName("Cenário 3: acerto no dia agendado (t = 2, R ≈ 0,942) ⇒ S' ≈ 9,57 e intervalo de 4 dias")
        void cenario3_acertoNoPrazo() {
            Fsrs.Estado e = Fsrs.inicial(Fsrs.NOTA_GOOD);
            assertThat(Fsrs.recuperabilidade(2, e.estabilidade())).isCloseTo(0.9423, within(0.0005));
            Fsrs.Estado n = Fsrs.atualizar(e, Fsrs.NOTA_GOOD, 2);
            assertThat(n.estabilidade()).isCloseTo(9.575, within(0.01));
            assertThat(n.dificuldade()).isCloseTo(5.1618, within(1e-9));   // Good não altera D₀(3)
            assertThat(Fsrs.intervalo(n.estabilidade())).isEqualTo(4);
        }

        @Test
        @DisplayName("Cenário 4: erro 4 dias após o primeiro acerto ⇒ S' ≈ 1,43, revisão no dia seguinte e D maior")
        void cenario4_erroAposAcerto() {
            Fsrs.Estado e = Fsrs.inicial(Fsrs.NOTA_GOOD);
            Fsrs.Estado n = Fsrs.atualizar(e, Fsrs.NOTA_AGAIN, 4);
            assertThat(n.estabilidade()).isCloseTo(1.433, within(0.01));
            assertThat(Fsrs.intervalo(n.estabilidade())).isEqualTo(1);
            assertThat(n.dificuldade()).isGreaterThan(e.dificuldade());
        }

        @Test
        @DisplayName("Cenário 5: quando R atinge a retenção-alvo (0,95) ⇒ risco 5 ⇒ faixa MÉDIA (revisão devida)")
        void cenario5_revisaoDevida() {
            double s = 7;
            // t contínuo em que R(t, S) = 0,95: t = S·(0,95^(1/DECAIMENTO) − 1)/FATOR ≈ 0,4606·S
            double t = s * (Math.pow(Fsrs.RETENCAO_DESEJADA, 1 / Fsrs.DECAIMENTO) - 1) / Fsrs.FATOR;
            double r = Fsrs.recuperabilidade(t, s);
            assertThat(r).isCloseTo(0.95, within(1e-12));
            assertThat(prioridade(r)).isEqualTo(5);
            assertThat(classificar(prioridade(r))).isEqualTo(Faixa.MEDIA);
            assertThat(classificar(prioridade(Fsrs.recuperabilidade(s, s)))).isEqualTo(Faixa.MEDIA);   // R = 0,90
        }

        @Test
        @DisplayName("Cenário 6: revisão muito atrasada (R ≤ 0,80) ⇒ faixa ALTA; recém-revisada ⇒ BAIXA")
        void cenario6_atrasoEDia() {
            double r = Fsrs.recuperabilidade(3, 1);              // t = 3·S
            assertThat(r).isLessThan(0.8);
            assertThat(classificar(prioridade(r))).isEqualTo(Faixa.ALTA);
            assertThat(classificar(prioridade(Fsrs.recuperabilidade(0, 1)))).isEqualTo(Faixa.BAIXA);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // FSRS: propriedades do modelo
    // ═══════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("FSRS-4.5: propriedades")
    class Fsrs45 {

        @Test
        @DisplayName("FATOR = 19/81 e R(S, S) = 0,9 para qualquer S")
        void fatorEMeiaRetencao() {
            assertThat(Fsrs.FATOR).isCloseTo(19.0 / 81.0, within(1e-12));
            Random rnd = new Random(SEED);
            for (int i = 0; i < 1_000; i++) {
                double s = 0.1 + rnd.nextDouble() * 500;
                assertThat(Fsrs.recuperabilidade(s, s)).isCloseTo(0.9, within(1e-12));
            }
        }

        @Test
        @DisplayName("R(0, S) = 1, R ∈ (0, 1] e R é estritamente decrescente em t")
        void curvaDeEsquecimento() {
            Random rnd = new Random(SEED);
            for (int i = 0; i < 2_000; i++) {
                double s = 0.1 + rnd.nextDouble() * 300;
                assertThat(Fsrs.recuperabilidade(0, s)).isEqualTo(1.0);
                double anterior = 1.0;
                for (int t = 1; t <= 120; t += 7) {
                    double r = Fsrs.recuperabilidade(t, s);
                    assertThat(r).isGreaterThan(0).isLessThan(anterior);
                    anterior = r;
                }
            }
        }

        @Test
        @DisplayName("Intervalo: retenção de 90% ⇒ round(S); 95% ⇒ round(0,4606·S); mínimo de 1 dia; cresce com S")
        void intervalo() {
            assertThat(Fsrs.intervalo(0.3, 0.9)).isEqualTo(1);
            assertThat(Fsrs.intervalo(12.4, 0.9)).isEqualTo(12);
            assertThat(Fsrs.intervalo(12.6, 0.9)).isEqualTo(13);
            assertThat(Fsrs.RETENCAO_DESEJADA).isEqualTo(0.95);
            assertThat(Fsrs.intervalo(10)).isEqualTo(5);                 // 0,4606 · 10 = 4,61
            assertThat(Fsrs.estabilidadeParaIntervalo(Fsrs.intervalo(20.0, 0.9), 0.9)).isCloseTo(20.0, within(1e-9));
            int anterior = 0;
            for (double s = 0.1; s < 400; s += 0.7) {
                int i = Fsrs.intervalo(s);
                assertThat(i).isGreaterThanOrEqualTo(anterior).isGreaterThanOrEqualTo(1);
                anterior = i;
            }
            assertThat(Fsrs.intervalo(10, 0.8)).isGreaterThan(Fsrs.intervalo(10, 0.9));   // menos retenção ⇒ intervalo maior
            assertThat(Fsrs.intervalo(10, 0.95)).isLessThan(Fsrs.intervalo(10, 0.9));    // mais retenção ⇒ intervalo menor
        }

        @Test
        @DisplayName("Acerto nunca reduz a estabilidade (SInc ≥ 1), e o aumento é maior quando R é menor")
        void acertoAumentaEstabilidade() {
            Random rnd = new Random(SEED);
            for (int i = 0; i < 10_000; i++) {
                double s = 0.1 + rnd.nextDouble() * 200;
                double d = 1 + rnd.nextDouble() * 9;
                double r1 = 0.5 + rnd.nextDouble() * 0.49;
                double r2 = r1 + (0.999 - r1) * rnd.nextDouble();
                double s1 = Fsrs.estabilidadeAposAcerto(d, s, r1, Fsrs.NOTA_GOOD);
                double s2 = Fsrs.estabilidadeAposAcerto(d, s, r2, Fsrs.NOTA_GOOD);
                assertThat(s1).isGreaterThanOrEqualTo(s);
                assertThat(s1).isGreaterThanOrEqualTo(s2);   // efeito de espaçamento
            }
        }

        @Test
        @DisplayName("Dificuldade permanece em [1, 10] em 10.000 sequências aleatórias de 30 respostas")
        void dificuldadeLimitada() {
            Random rnd = new Random(SEED);
            for (int k = 0; k < 10_000; k++) {
                Fsrs.Estado e = Fsrs.inicial(rnd.nextBoolean() ? Fsrs.NOTA_GOOD : Fsrs.NOTA_AGAIN);
                for (int i = 0; i < 30; i++) {
                    int nota = rnd.nextInt(4) + 1;
                    e = Fsrs.atualizar(e, nota, rnd.nextInt(60));
                    assertThat(e.dificuldade()).isBetween(1.0, 10.0);
                    assertThat(e.estabilidade()).isGreaterThan(0);
                }
            }
        }

        @Test
        @DisplayName("Material mais difícil (D maior) ganha menos estabilidade no acerto")
        void dificuldadeReduzGanho() {
            double sFacil = Fsrs.estabilidadeAposAcerto(2, 10, 0.9, Fsrs.NOTA_GOOD);
            double sDificil = Fsrs.estabilidadeAposAcerto(9, 10, 0.9, Fsrs.NOTA_GOOD);
            assertThat(sFacil).isGreaterThan(sDificil);
        }

        @Test
        @DisplayName("Notas fora de [1, 4] são rejeitadas; mapeamento acerto ⇒ 3 e erro ⇒ 1")
        void notas() {
            assertThat(Fsrs.notaDe(true)).isEqualTo(3);
            assertThat(Fsrs.notaDe(false)).isEqualTo(1);
            assertThatThrownBy(() -> Fsrs.inicial(0)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> Fsrs.inicial(5)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Indicadores derivados
    // ═══════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Indicadores derivados")
    class Indicadores {

        @Test
        @DisplayName("Risco = 100·(1 − R); nunca revisado ⇒ 100; risco ∈ [0, 100]")
        void risco() {
            assertThat(riscoEsquecimento(null)).isEqualTo(100.0);
            assertThat(riscoEsquecimento(1.0)).isEqualTo(0.0);
            assertThat(riscoEsquecimento(0.9)).isCloseTo(10.0, within(1e-9));
            assertThat(riscoEsquecimento(1.7)).isEqualTo(0.0);
            assertThat(riscoEsquecimento(-0.2)).isEqualTo(100.0);
        }

        @ParameterizedTest(name = "prioridade {0} ⇒ {1}")
        @CsvSource({"0, BAIXA", "4, BAIXA", "5, MEDIA", "19, MEDIA", "20, ALTA", "100, ALTA"})
        @DisplayName("Faixas: MÉDIA a partir de R ≤ 0,95 (retenção desejada) e ALTA a partir de R ≤ 0,80")
        void faixas(int p, Faixa esperada) {
            assertThat(LIMIAR_MEDIA).isEqualTo(5);
            assertThat(classificar(p)).isEqualTo(esperada);
        }

        @Test
        @DisplayName("Retenção estimada = 100·média(R); nunca revisado conta como 0; vazio ⇒ 0")
        void retencaoEstimadaReferencia() {
            assertThat(retencaoEstimada(List.of(1.0, 0.5))).isCloseTo(75.0, within(1e-9));
            assertThat(retencaoEstimada(Arrays.asList(1.0, null))).isCloseTo(50.0, within(1e-9));
            assertThat(retencaoEstimada(List.of())).isEqualTo(0.0);
        }

        @Test
        @DisplayName("Retenção estimada ∈ [0, 100] e invariante à escala (duplicar a lista não muda o valor)")
        void retencaoEstimadaPropriedades() {
            Random rnd = new Random(SEED);
            for (int k = 0; k < 2_000; k++) {
                List<Double> rs = new ArrayList<>();
                int n = 1 + rnd.nextInt(50);
                for (int i = 0; i < n; i++) rs.add(rnd.nextDouble());
                double v = retencaoEstimada(rs);
                assertThat(v).isBetween(0.0, 100.0);
                List<Double> dobro = new ArrayList<>(rs);
                dobro.addAll(rs);
                assertThat(retencaoEstimada(dobro)).isCloseTo(v, within(1e-9));
            }
        }

        @Test
        @DisplayName("Taxa de acerto e retenção operacional: casos de referência e divisão por zero")
        void taxas() {
            assertThat(taxaAcerto(7, 10)).isEqualTo(70.0);
            assertThat(taxaAcerto(0, 0)).isEqualTo(0.0);
            assertThat(taxaRetencaoOperacional(1, 4)).isEqualTo(25.0);
            assertThat(taxaRetencaoOperacional(0, 0)).isEqualTo(0.0);
        }

        @Test
        @DisplayName("Dominado exige 3 acertos consecutivos e no máximo 1 lapso; crítico a partir de 2 lapsos")
        void dominadoCritico() {
            assertThat(isDominado(3, 1)).isTrue();
            assertThat(isDominado(2, 0)).isFalse();
            assertThat(isDominado(5, 2)).isFalse();
            assertThat(isCritico(2)).isTrue();
            assertThat(isCritico(1)).isFalse();
        }
    }
}
