package com.tcc.mandarim.analytics;

import com.tcc.mandarim.entity.Conteudo;
import com.tcc.mandarim.entity.enums.FaseExperimento;
import com.tcc.mandarim.entity.enums.TipoConteudo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("SorteioExperimento")
class SorteioExperimentoTest {

    private static List<Conteudo> candidatos(int n) {
        return LongStream.rangeClosed(1, n).mapToObj(i -> Conteudo.builder()
                .id(i).tipo(TipoConteudo.PALAVRA)
                .hanzi(i % 3 == 0 ? "字字" : "字")
                .traducao("t" + i).nivelHsk(1).dificuldade((short) 1).build()).toList();
    }

    @Test
    @DisplayName("sorteia n itens por lista, sem repetição, com ordens 1..n e pares completos")
    void listasDisjuntasEEmparelhadas() {
        var itens = SorteioExperimento.sortearListas(candidatos(100), 20, 42L);

        assertThat(itens).hasSize(40);
        assertThat(itens.stream().map(SorteioExperimento.ItemSorteado::conteudoId).distinct()).hasSize(40);
        for (String lista : List.of("X", "Y")) {
            var daLista = itens.stream().filter(i -> i.lista().equals(lista)).toList();
            assertThat(daLista).hasSize(20);
            assertThat(daLista.stream().map(SorteioExperimento.ItemSorteado::ordem).sorted().toList())
                    .isEqualTo(java.util.stream.IntStream.rangeClosed(1, 20).boxed().toList());
        }
        // Cada par tem exatamente um item em X e um em Y
        Map<Integer, Set<String>> listasPorPar = itens.stream().collect(Collectors.groupingBy(
                SorteioExperimento.ItemSorteado::par,
                Collectors.mapping(SorteioExperimento.ItemSorteado::lista, Collectors.toSet())));
        assertThat(listasPorPar).hasSize(20);
        assertThat(listasPorPar.values()).allSatisfy(s -> assertThat(s).containsExactlyInAnyOrder("X", "Y"));
    }

    @Test
    @DisplayName("pares emparelhados têm o mesmo número de caracteres quando possível")
    void paresSemelhantes() {
        List<Conteudo> base = candidatos(100);
        Map<Long, Integer> tamanho = base.stream().collect(Collectors.toMap(Conteudo::getId,
                c -> c.getHanzi().length()));
        var itens = SorteioExperimento.sortearListas(base, 20, 7L);
        Map<Integer, List<Integer>> tamanhosPorPar = itens.stream().collect(Collectors.groupingBy(
                SorteioExperimento.ItemSorteado::par,
                Collectors.mapping(i -> tamanho.get(i.conteudoId()), Collectors.toList())));
        long desiguais = tamanhosPorPar.values().stream().filter(l -> !l.get(0).equals(l.get(1))).count();
        assertThat(desiguais).isLessThanOrEqualTo(1); // no máximo o par da fronteira entre grupos
    }

    @Test
    @DisplayName("é reprodutível pela semente e independe da ordem de entrada")
    void reprodutivel() {
        List<Conteudo> base = candidatos(60);
        List<Conteudo> invertida = new ArrayList<>(base);
        Collections.reverse(invertida);
        assertThat(SorteioExperimento.sortearListas(base, 10, 123L))
                .isEqualTo(SorteioExperimento.sortearListas(invertida, 10, 123L));
        assertThat(SorteioExperimento.sortearListas(base, 10, 123L))
                .isNotEqualTo(SorteioExperimento.sortearListas(base, 10, 124L));
    }

    @Test
    @DisplayName("falha quando não há conteúdos inéditos suficientes")
    void insuficientes() {
        assertThatThrownBy(() -> SorteioExperimento.sortearListas(candidatos(39), 20, 1L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("39 disponíveis");
    }

    @Test
    @DisplayName("contrabalanceamento: 6 participantes ⇒ 3 com X adaptativa e 3 com Y adaptativa")
    void contrabalanceia() {
        List<UUID> us = java.util.stream.IntStream.range(0, 6).mapToObj(i -> UUID.randomUUID()).toList();
        var atr = SorteioExperimento.contrabalancear(us, 99L);
        assertThat(atr).hasSize(6);
        assertThat(atr.stream().filter(a -> a.listaAdaptativa().equals("X"))).hasSize(3);
        assertThat(atr.stream().filter(a -> a.listaAdaptativa().equals("Y"))).hasSize(3);
        assertThat(atr.stream().map(SorteioExperimento.Atribuicao::codigo).toList())
                .containsExactly("P01", "P02", "P03", "P04", "P05", "P06");
        assertThat(atr.stream().map(SorteioExperimento.Atribuicao::usuarioId).collect(Collectors.toSet()))
                .containsExactlyInAnyOrderElementsOf(us);
    }

    @Test
    @DisplayName("contrabalanceamento rejeita participantes repetidos ou menos de 2")
    void contrabalanceiaInvalido() {
        UUID u = UUID.randomUUID();
        assertThatThrownBy(() -> SorteioExperimento.contrabalancear(List.of(u), 1L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SorteioExperimento.contrabalancear(List.of(u, u), 1L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("ordem do teste é estável, contém todos os itens e muda por fase")
    void ordemTeste() {
        List<Long> ids = LongStream.rangeClosed(1, 40).boxed().toList();
        var pre = SorteioExperimento.ordemTeste(ids, 5L, 1L, FaseExperimento.PRE);
        assertThat(pre).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(SorteioExperimento.ordemTeste(ids, 5L, 1L, FaseExperimento.PRE)).isEqualTo(pre);
        assertThat(SorteioExperimento.ordemTeste(ids, 5L, 1L, FaseExperimento.POS)).isNotEqualTo(pre);
    }
}
