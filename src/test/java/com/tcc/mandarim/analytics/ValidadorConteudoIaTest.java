package com.tcc.mandarim.analytics;

import com.tcc.mandarim.analytics.ValidadorConteudoIa.ResultadoItem;
import com.tcc.mandarim.analytics.ValidadorConteudoIa.ResultadoLote;
import com.tcc.mandarim.analytics.ValidadorConteudoIa.Verificacao;
import com.tcc.mandarim.dto.response.ConteudoIaResponse.ConteudoGeradoIA;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Critérios objetivos C1–C8 e L1 para conteúdos gerados por IA.
 * Os casos "reais" reproduzem saídas do LLM registradas na tabela conteudos_ia.
 */
@DisplayName("ValidadorConteudoIa")
class ValidadorConteudoIaTest {

    private static ConteudoGeradoIA item(String hanzi, String pinyin, String traducao, Integer dif, String exemplo) {
        return ConteudoGeradoIA.builder().hanzi(hanzi).pinyin(pinyin).traducao(traducao)
                .dificuldade(dif).exemploHanzi(exemplo).build();
    }

    private static Verificacao criterio(ResultadoItem r, String codigo) {
        return r.verificacoes().stream().filter(v -> v.codigo().equals(codigo)).findFirst().orElseThrow();
    }

    private static ResultadoLote validar(List<ConteudoGeradoIA> itens, int qtd, List<String> existentes) {
        return ValidadorConteudoIa.validarLote(itens, qtd, "PALAVRA", existentes);
    }

    @Test
    @DisplayName("Item correto passa em todos os critérios")
    void itemCorreto() {
        ResultadoLote lote = validar(List.of(item("朋友", "péngyǒu", "amigo", 1, "他是我的朋友。")), 1, List.of());
        ResultadoItem r = lote.itens().get(0);
        assertThat(r.aprovadoAutomaticamente()).isTrue();
        assertThat(r.alertas()).isZero();
        assertThat(lote.taxaConformidade()).isEqualTo(100.0);
    }

    @Test
    @DisplayName("Caso real (lotes 2–14): hanzi vazio ⇒ reprovado em C1")
    void hanziVazio() {
        ResultadoItem r = validar(List.of(item("", "māma", "mãe", 1, "")), 1, List.of()).itens().get(0);
        assertThat(criterio(r, "C1").aprovado()).isFalse();
        assertThat(r.aprovadoAutomaticamente()).isFalse();
    }

    @Test
    @DisplayName("Caso real (lote 13): pedidos 10, gerados 13 ⇒ L1 não conforme")
    void quantidadeDivergente() {
        List<ConteudoGeradoIA> itens = new ArrayList<>();
        String[] h = {"米饭", "酱油", "鱼", "肉", "水果", "冰", "饺子", "馒头", "糕", "猪肉", "茶", "汤", "面"};
        for (String x : h) itens.add(item(x, "mǐfàn", "x", 1, x));
        ResultadoLote lote = validar(itens, 10, List.of());
        assertThat(lote.quantidadeGerada()).isEqualTo(13);
        assertThat(lote.quantidadeConforme()).isFalse();
    }

    @Test
    @DisplayName("Caso real (lote 13): tradução ausente ⇒ reprovado em C4")
    void traducaoAusente() {
        ResultadoItem r = validar(List.of(item("糕", "gāo", null, 1, "我喜欢糕。")), 1, List.of()).itens().get(0);
        assertThat(criterio(r, "C4").aprovado()).isFalse();
        assertThat(r.aprovadoAutomaticamente()).isFalse();
    }

    @Test
    @DisplayName("Pinyin sem tom em palavra de 2+ caracteres ⇒ C2 reprova; tom neutro em 1 caractere é aceito")
    void pinyinSemTom() {
        ResultadoItem semTom = validar(List.of(item("朋友", "pengyou", "amigo", 1, "朋友")), 1, List.of()).itens().get(0);
        assertThat(criterio(semTom, "C2").aprovado()).isFalse();
        ResultadoItem neutro = validar(List.of(item("吗", "ma", "partícula interrogativa", 1, "你好吗？")), 1, List.of()).itens().get(0);
        assertThat(criterio(neutro, "C2").aprovado()).isTrue();
    }

    @Test
    @DisplayName("Mais marcas de tom que caracteres ⇒ C3 reprova (pinyin não corresponde ao hanzi)")
    void tonsExcedentes() {
        ResultadoItem r = validar(List.of(item("书", "shū běn", "livro", 1, "书")), 1, List.of()).itens().get(0);
        assertThat(criterio(r, "C3").aprovado()).isFalse();
    }

    @Test
    @DisplayName("Hanzi já existente na base ou repetido no lote ⇒ C5 reprova")
    void duplicatas() {
        ResultadoLote lote = validar(List.of(
                item("米饭", "mǐfàn", "arroz", 1, "米饭"),
                item("茶", "chá", "chá", 1, "茶"),
                item("茶", "chá", "chá", 1, "茶")), 3, List.of("米饭"));
        assertThat(criterio(lote.itens().get(0), "C5").aprovado()).isFalse();
        assertThat(criterio(lote.itens().get(1), "C5").aprovado()).isTrue();
        assertThat(criterio(lote.itens().get(2), "C5").aprovado()).isFalse();
        assertThat(lote.itensValidos()).isEqualTo(1);
    }

    @Test
    @DisplayName("Alertas (C6–C8) não bloqueiam a aprovação, mas são contabilizados")
    void alertasNaoBloqueiam() {
        ResultadoItem r = validar(List.of(item("公共汽车站", "gōnggòng qìchē zhàn", "ponto de ônibus", 9, null)),
                1, List.of()).itens().get(0);
        assertThat(criterio(r, "C6").aprovado()).isFalse();
        assertThat(criterio(r, "C7").aprovado()).isFalse();
        assertThat(criterio(r, "C8").aprovado()).isFalse();
        assertThat(r.alertas()).isEqualTo(3);
        assertThat(r.aprovadoAutomaticamente()).isTrue();
    }

    @Test
    @DisplayName("Tradução contendo hanzi ⇒ C4 reprova (não está no idioma de destino)")
    void traducaoEmChines() {
        ResultadoItem r = validar(List.of(item("猫", "māo", "猫", 1, "猫")), 1, List.of()).itens().get(0);
        assertThat(criterio(r, "C4").aprovado()).isFalse();
    }

    @Test
    @DisplayName("Lote vazio ⇒ conformidade 0% e L1 não conforme")
    void loteVazio() {
        ResultadoLote lote = validar(List.of(), 5, List.of());
        assertThat(lote.taxaConformidade()).isZero();
        assertThat(lote.quantidadeConforme()).isFalse();
    }
}
