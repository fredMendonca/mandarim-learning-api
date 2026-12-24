package com.tcc.mandarim.analytics;

import com.tcc.mandarim.entity.Conteudo;
import com.tcc.mandarim.entity.enums.FaseExperimento;

import java.util.*;

/**
 * Sorteios do experimento crossover. Funções puras e determinísticas a partir de
 * uma semente, para que o desenho possa ser reproduzido e auditado.
 *
 * <ul>
 *   <li>{@link #sortearListas}: sorteia 2n conteúdos inéditos, ordena-os por
 *       nível HSK, dificuldade e número de caracteres, forma pares consecutivos
 *       (itens semelhantes) e envia, ao acaso, um item de cada par para X e o
 *       outro para Y — listas emparelhadas.</li>
 *   <li>{@link #contrabalancear}: embaralha os participantes e alterna a lista
 *       estudada na condição adaptativa (X, Y, X, Y...), garantindo metade em
 *       cada sequência.</li>
 *   <li>{@link #ordemTeste}: ordem aleatória (mas estável) dos itens em cada
 *       teste, distinta por participante e fase.</li>
 * </ul>
 */
public final class SorteioExperimento {

    private SorteioExperimento() {}

    public record ItemSorteado(Long conteudoId, String lista, int ordem, int par) {}

    public record Atribuicao(UUID usuarioId, String codigo, String listaAdaptativa) {}

    private static final Comparator<Conteudo> SIMILARIDADE = Comparator
            .comparing((Conteudo c) -> c.getNivelHsk() != null ? c.getNivelHsk() : 0)
            .thenComparing(c -> c.getDificuldade() != null ? (int) c.getDificuldade() : 0)
            .thenComparing(c -> c.getHanzi() != null ? c.getHanzi().codePointCount(0, c.getHanzi().length()) : 0);

    public static List<ItemSorteado> sortearListas(List<Conteudo> candidatos, int palavrasPorLista, long semente) {
        if (palavrasPorLista < 1) {
            throw new IllegalArgumentException("A lista precisa ter ao menos 1 palavra.");
        }
        int necessarios = 2 * palavrasPorLista;
        if (candidatos.size() < necessarios) {
            throw new IllegalArgumentException(String.format(
                    "Conteúdos inéditos insuficientes: %d disponíveis, %d necessários.",
                    candidatos.size(), necessarios));
        }
        Random rnd = new Random(semente);

        List<Conteudo> pool = new ArrayList<>(candidatos);
        pool.sort(Comparator.comparing(Conteudo::getId)); // independe da ordem de entrada
        Collections.shuffle(pool, rnd);
        List<Conteudo> selecionados = new ArrayList<>(pool.subList(0, necessarios));
        selecionados.sort(SIMILARIDADE); // ordenação estável: empates mantêm a ordem sorteada

        List<Conteudo> x = new ArrayList<>();
        List<Conteudo> y = new ArrayList<>();
        Map<Long, Integer> parDe = new HashMap<>();
        for (int i = 0; i < palavrasPorLista; i++) {
            Conteudo a = selecionados.get(2 * i);
            Conteudo b = selecionados.get(2 * i + 1);
            if (rnd.nextBoolean()) { Conteudo t = a; a = b; b = t; }
            x.add(a);
            y.add(b);
            parDe.put(a.getId(), i + 1);
            parDe.put(b.getId(), i + 1);
        }
        Collections.shuffle(x, rnd);
        Collections.shuffle(y, rnd);

        List<ItemSorteado> itens = new ArrayList<>(necessarios);
        for (int i = 0; i < x.size(); i++) {
            itens.add(new ItemSorteado(x.get(i).getId(), "X", i + 1, parDe.get(x.get(i).getId())));
        }
        for (int i = 0; i < y.size(); i++) {
            itens.add(new ItemSorteado(y.get(i).getId(), "Y", i + 1, parDe.get(y.get(i).getId())));
        }
        return itens;
    }

    public static List<Atribuicao> contrabalancear(List<UUID> usuarios, long semente) {
        if (usuarios.size() < 2) {
            throw new IllegalArgumentException("O desenho contrabalanceado exige ao menos 2 participantes.");
        }
        if (new HashSet<>(usuarios).size() != usuarios.size()) {
            throw new IllegalArgumentException("Participante repetido na lista.");
        }
        List<UUID> ordem = new ArrayList<>(usuarios);
        ordem.sort(Comparator.naturalOrder()); // independe da ordem de entrada
        Collections.shuffle(ordem, new Random(semente + 1));
        List<Atribuicao> res = new ArrayList<>(ordem.size());
        for (int i = 0; i < ordem.size(); i++) {
            res.add(new Atribuicao(ordem.get(i), String.format("P%02d", i + 1), i % 2 == 0 ? "X" : "Y"));
        }
        return res;
    }

    public static List<Long> ordemTeste(Collection<Long> conteudoIds, long semente, long participanteId,
                                        FaseExperimento fase) {
        List<Long> ids = new ArrayList<>(conteudoIds);
        Collections.sort(ids);
        long s = semente * 1_000_003L + participanteId * 7_919L + fase.ordinal();
        Collections.shuffle(ids, new Random(s));
        return ids;
    }
}
