package com.tcc.mandarim.analytics;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.tcc.mandarim.dto.response.ConteudoIaResponse.ConteudoGeradoIA;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Critérios objetivos e automáticos para avaliação de conteúdos gerados por IA.
 *
 * <p>Cada item recebe uma lista de verificações. Verificações de severidade
 * {@link Severidade#ERRO} reprovam o item automaticamente (ele não pode ser aprovado);
 * verificações {@link Severidade#ALERTA} não bloqueiam, mas são exibidas ao revisor humano.</p>
 *
 * <table>
 *   <tr><th>Código</th><th>Critério</th><th>Severidade</th></tr>
 *   <tr><td>C1</td><td>hanzi presente e composto apenas por caracteres chineses (CJK) e pontuação</td><td>ERRO</td></tr>
 *   <tr><td>C2</td><td>pinyin presente, só com letras latinas/diacríticos de tom, com ao menos uma marca de tom</td><td>ERRO</td></tr>
 *   <tr><td>C3</td><td>nº de marcas de tom do pinyin ≤ nº de caracteres do hanzi (uma sílaba por caractere)</td><td>ERRO</td></tr>
 *   <tr><td>C4</td><td>tradução presente e sem caracteres chineses</td><td>ERRO</td></tr>
 *   <tr><td>C5</td><td>hanzi inédito: não existe na base nem se repete no mesmo lote</td><td>ERRO</td></tr>
 *   <tr><td>C6</td><td>dificuldade inteira entre 1 e 5</td><td>ALERTA</td></tr>
 *   <tr><td>C7</td><td>frase de exemplo presente e contendo o próprio hanzi</td><td>ALERTA</td></tr>
 *   <tr><td>C8</td><td>tamanho compatível com o tipo (PALAVRA ≤ 4 caracteres)</td><td>ALERTA</td></tr>
 * </table>
 *
 * <p>No nível do lote, verifica-se também se a quantidade gerada é igual à solicitada (L1, ALERTA).</p>
 */
public final class ValidadorConteudoIa {

    private ValidadorConteudoIa() {}

    public enum Severidade { ERRO, ALERTA }

    public record Verificacao(String codigo, String descricao, boolean aprovado, Severidade severidade) {}

    public record ResultadoItem(int indice, String hanzi, List<Verificacao> verificacoes) {
        @JsonProperty("aprovado")
        public boolean aprovadoAutomaticamente() {
            return verificacoes.stream().noneMatch(v -> !v.aprovado() && v.severidade() == Severidade.ERRO);
        }
        @JsonProperty("alertas")
        public long alertas() {
            return verificacoes.stream().filter(v -> !v.aprovado() && v.severidade() == Severidade.ALERTA).count();
        }
    }

    public record ResultadoLote(int quantidadeSolicitada, int quantidadeGerada, boolean quantidadeConforme,
                                List<ResultadoItem> itens) {
        @JsonProperty("itensValidos")
        public long itensValidos() { return itens.stream().filter(ResultadoItem::aprovadoAutomaticamente).count(); }
        /** Taxa de conformidade automática do lote, em %. */
        @JsonProperty("taxaConformidade")
        public double taxaConformidade() {
            return itens.isEmpty() ? 0.0 : itensValidos() * 100.0 / itens.size();
        }
    }

    public static final int MAX_CARACTERES_PALAVRA = 4;

    private static final Pattern CJK = Pattern.compile("\\p{IsHan}");
    private static final Pattern HANZI_VALIDO = Pattern.compile("^[\\p{IsHan}\\s，。！？、：；“”‘’（）…·,.!?:;\"'()A-Ba-b-]+$");
    private static final String TONS = "āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜĀÁǍÀĒÉĚÈĪÍǏÌŌÓǑÒŪÚǓÙ";
    private static final Pattern PINYIN_VALIDO = Pattern.compile("^[a-zA-ZüÜ" + TONS + "\\s'’,.!?\\-]+$");

    public static ResultadoLote validarLote(List<ConteudoGeradoIA> itens, Integer quantidadeSolicitada,
                                            String tipo, Collection<String> hanziExistentes) {
        Set<String> existentes = new HashSet<>();
        if (hanziExistentes != null) hanziExistentes.forEach(h -> { if (h != null) existentes.add(normalizarHanzi(h)); });

        List<ResultadoItem> resultados = new ArrayList<>();
        Set<String> vistosNoLote = new HashSet<>();
        List<ConteudoGeradoIA> lista = itens != null ? itens : List.of();
        for (int i = 0; i < lista.size(); i++) {
            resultados.add(validarItem(i, lista.get(i), tipo, existentes, vistosNoLote));
        }
        int solicitada = quantidadeSolicitada != null ? quantidadeSolicitada : lista.size();
        return new ResultadoLote(solicitada, lista.size(), solicitada == lista.size(), resultados);
    }

    static ResultadoItem validarItem(int indice, ConteudoGeradoIA item, String tipo,
                                     Set<String> existentes, Set<String> vistosNoLote) {
        String hanzi = trim(item.getHanzi());
        String pinyin = trim(item.getPinyin());
        String traducao = trim(item.getTraducao());
        List<Verificacao> v = new ArrayList<>();

        boolean c1 = !hanzi.isEmpty() && CJK.matcher(hanzi).find() && HANZI_VALIDO.matcher(hanzi).matches();
        v.add(new Verificacao("C1", "Hanzi presente e composto por caracteres chineses", c1, Severidade.ERRO));

        int nHan = contarHan(hanzi);
        // Um único caractere pode ter tom neutro (ex.: 吗 "ma"); a partir de dois, exige-se ao menos uma marca.
        boolean c2 = !pinyin.isEmpty() && PINYIN_VALIDO.matcher(pinyin).matches()
                && (contarTons(pinyin) > 0 || nHan == 1);
        v.add(new Verificacao("C2", "Pinyin presente, alfabético e com marcas de tom", c2, Severidade.ERRO));

        boolean c3 = c1 && c2 && contarTons(pinyin) <= nHan;
        v.add(new Verificacao("C3", "Pinyin compatível com o número de caracteres (tons ≤ caracteres)", c3, Severidade.ERRO));

        boolean c4 = !traducao.isEmpty() && !CJK.matcher(traducao).find();
        v.add(new Verificacao("C4", "Tradução presente e no idioma de destino", c4, Severidade.ERRO));

        String chave = normalizarHanzi(hanzi);
        boolean c5 = !chave.isEmpty() && !existentes.contains(chave) && vistosNoLote.add(chave);
        v.add(new Verificacao("C5", "Hanzi inédito (não existe na base nem se repete no lote)", c5, Severidade.ERRO));

        Integer dif = item.getDificuldade();
        boolean c6 = dif != null && dif >= 1 && dif <= 5;
        v.add(new Verificacao("C6", "Dificuldade inteira entre 1 e 5", c6, Severidade.ALERTA));

        String exemplo = trim(item.getExemploHanzi());
        boolean c7 = !exemplo.isEmpty() && !hanzi.isEmpty() && exemplo.contains(hanzi);
        v.add(new Verificacao("C7", "Frase de exemplo presente e contendo o hanzi", c7, Severidade.ALERTA));

        boolean c8 = !"PALAVRA".equalsIgnoreCase(tipo) || (nHan > 0 && nHan <= MAX_CARACTERES_PALAVRA);
        v.add(new Verificacao("C8", "Tamanho compatível com o tipo (palavra ≤ 4 caracteres)", c8, Severidade.ALERTA));

        return new ResultadoItem(indice, hanzi, v);
    }

    // ─── utilitários ────────────────────────────────────────────────────────

    static int contarTons(String pinyin) {
        int n = 0;
        String nfc = Normalizer.normalize(pinyin, Normalizer.Form.NFC);
        for (char ch : nfc.toCharArray()) if (TONS.indexOf(ch) >= 0) n++;
        return n;
    }

    static int contarHan(String s) {
        return (int) s.codePoints().filter(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN).count();
    }

    static String normalizarHanzi(String h) {
        StringBuilder sb = new StringBuilder();
        h.codePoints().filter(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN).forEach(sb::appendCodePoint);
        return sb.toString();
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }
}
