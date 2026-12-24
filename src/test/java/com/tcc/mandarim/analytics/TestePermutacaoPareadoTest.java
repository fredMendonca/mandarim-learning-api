package com.tcc.mandarim.analytics;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

@DisplayName("TestePermutacaoPareado")
class TestePermutacaoPareadoTest {

    @Test
    @DisplayName("todas as diferenças positivas com n = 6 ⇒ p mínimo = 2/64")
    void pMinimo() {
        var r = TestePermutacaoPareado.calcular(new double[]{10, 5, 15, 20, 5, 10});
        assertThat(r.combinacoes()).isEqualTo(64);
        assertThat(r.pBilateral()).isCloseTo(2.0 / 64, within(1e-12));
        assertThat(r.mediaDiferenca()).isCloseTo(65.0 / 6, within(1e-12));
    }

    @Test
    @DisplayName("diferenças nulas ⇒ p = 1 e d_z indefinido")
    void semEfeito() {
        var r = TestePermutacaoPareado.calcular(new double[]{0, 0, 0, 0});
        assertThat(r.pBilateral()).isEqualTo(1.0);
        assertThat(r.dz()).isNull();
    }

    @Test
    @DisplayName("diferenças simétricas ⇒ média 0 e p = 1")
    void simetrico() {
        var r = TestePermutacaoPareado.calcular(new double[]{5, -5, 10, -10});
        assertThat(r.mediaDiferenca()).isCloseTo(0.0, within(1e-12));
        assertThat(r.pBilateral()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("caso calculado à mão: d = {1, 2, 3} ⇒ p = 2/8; d_z = 2")
    void casoManual() {
        // Somas com sinais: ±1 ±2 ±3 ∈ {6,4,2,0,0,-2,-4,-6}; |s| ≥ 6 em 2 das 8
        var r = TestePermutacaoPareado.calcular(new double[]{1, 2, 3});
        assertThat(r.pBilateral()).isCloseTo(0.25, within(1e-12));
        assertThat(r.desvioPadrao()).isCloseTo(1.0, within(1e-12));
        assertThat(r.dz()).isCloseTo(2.0, within(1e-12));
    }

    @Test
    @DisplayName("rejeita vetor vazio e n acima do limite exato")
    void limites() {
        assertThatThrownBy(() -> TestePermutacaoPareado.calcular(new double[0]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TestePermutacaoPareado.calcular(new double[21]))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
