package com.tcc.mandarim.service;

import com.tcc.mandarim.analytics.FormulasAprendizagem;
import com.tcc.mandarim.analytics.RevisaoEspacada;
import com.tcc.mandarim.entity.Conteudo;
import com.tcc.mandarim.entity.Resposta;
import com.tcc.mandarim.entity.Revisao;
import com.tcc.mandarim.entity.Usuario;
import com.tcc.mandarim.repository.ConteudoRepository;
import com.tcc.mandarim.repository.ExercicioRepository;
import com.tcc.mandarim.repository.RespostaRepository;
import com.tcc.mandarim.repository.RevisaoRepository;
import com.tcc.mandarim.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Gera um dataset unificado (um arquivo CSV) para validação empírica da
 * heurística de priorização.
 *
 * Cada linha corresponde a um par (usuário × conteúdo em revisão) e contém:
 *  - a variável PREDITORA: score de prioridade e faixa calculados pela heurística;
 *  - as variáveis de DESFECHO: taxa de acerto, nº de respostas, acertos, erros,
 *    tempo médio e lapsos observados para aquele conteúdo.
 *
 * Com esse arquivo é possível verificar (ex.: em planilha) se os conteúdos
 * classificados como ALTA prioridade apresentam de fato desempenho pior,
 * conforme sugerido na avaliação do trabalho.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExportacaoService {

    private final UsuarioRepository usuarioRepository;
    private final RevisaoRepository revisaoRepository;
    private final RespostaRepository respostaRepository;
    private final ExercicioRepository exercicioRepository;
    private final ConteudoRepository conteudoRepository;

    private static final String CABECALHO = String.join(";",
            "usuario_id",
            "usuario_nome",
            "usuario_email",
            "usuario_role",
            "conteudo_id",
            "hanzi",
            "pinyin",
            "traducao",
            "nivel_hsk",
            "tema",
            // ─── T0: snapshot da priorização inicial (congelado na criação) ───
            "score_inicial",
            "faixa_inicial",
            "prob_esquecimento_inicial",
            "data_snapshot",
            // ─── Atual: priorização recalculada ao vivo ───
            "score_prioridade",
            "faixa_prioridade",
            "probabilidade_esquecimento",
            "vencida",
            "dias_desde_ultima_revisao",
            "intervalo_dias",
            "repeticoes",
            "lapsos",
            "total_respostas",
            "acertos",
            "erros",
            "taxa_acerto_pct",
            "tempo_medio_resposta_seg",
            // ─── Séries por dia (1 série = 1 dia de atividade por aluno/conteúdo) ───
            // s1 = T0 (primeiro estudo), s2 = T1 (após esquecimento), s3 = T2 (após revisão)
            "s1_data",
            "s1_respostas",
            "s1_acerto_pct",
            "s1_tempo_medio_seg",
            "s2_data",
            "s2_respostas",
            "s2_acerto_pct",
            "s2_tempo_medio_seg",
            "s3_data",
            "s3_respostas",
            "s3_acerto_pct",
            "s3_tempo_medio_seg",
            // Evolução: ganho de acerto entre a 1ª e a 3ª série (T2 - T0)
            "delta_acerto_s1_s3",
            // Evolução parcial: ganho entre 1ª e 2ª série (T1 - T0)
            "delta_acerto_s1_s2",
            "qtd_series"
    );

    @Transactional(readOnly = true)
    public String gerarCsvValidacao() {
        StringBuilder sb = new StringBuilder();
        sb.append(CABECALHO).append("\n");

        List<Usuario> usuarios = usuarioRepository.findAll();

        for (Usuario usuario : usuarios) {
            List<Revisao> revisoes = revisaoRepository.findByUsuarioId(usuario.getId());
            List<Resposta> respostasUsuario = respostaRepository.findByUsuarioId(usuario.getId());

            LocalDate hoje = LocalDate.now();

            // Tempo médio de resposta do usuário (null quando não há tempos registrados)
            OptionalDouble mu = respostasUsuario.stream()
                    .filter(r -> r.getTempoRespostaSegundos() != null)
                    .mapToInt(Resposta::getTempoRespostaSegundos)
                    .average();
            Double tempoMedioUsuario = mu.isPresent() ? mu.getAsDouble() : null;

            for (Revisao revisao : revisoes) {
                Conteudo conteudo = revisao.getConteudo();
                if (conteudo == null) {
                    conteudo = conteudoRepository.findById(revisao.getConteudoId()).orElse(null);
                }
                if (conteudo == null) continue;

                // Respostas relacionadas a este conteúdo (via exercícios do conteúdo)
                List<Long> exercicioIds = exercicioRepository.findByConteudoId(revisao.getConteudoId())
                        .stream().map(e -> e.getId()).collect(Collectors.toList());

                List<Resposta> respostasConteudo = respostasUsuario.stream()
                        .filter(r -> exercicioIds.contains(r.getExercicioId()))
                        .collect(Collectors.toList());

                long totalRespostas = respostasConteudo.size();
                long acertos = respostasConteudo.stream()
                        .filter(r -> Boolean.TRUE.equals(r.getCorreta())).count();
                long erros = totalRespostas - acertos;
                Double taxaAcertoScore = totalRespostas > 0
                        ? FormulasAprendizagem.taxaAcerto(acertos, totalRespostas) : null;
                double taxaAcerto = taxaAcertoScore != null ? taxaAcertoScore : 0.0;

                OptionalDouble mc = respostasConteudo.stream()
                        .filter(r -> r.getTempoRespostaSegundos() != null)
                        .mapToInt(Resposta::getTempoRespostaSegundos)
                        .average();
                Double tempoMedioConteudoScore = mc.isPresent() ? mc.getAsDouble() : null;
                double tempoMedioConteudo = tempoMedioConteudoScore != null ? tempoMedioConteudoScore : 0.0;

                Long diasDesde = RevisaoEspacada.diasDesdeUltimaRevisao(revisao, hoje);
                String diasDesdeUltimaRevisao = diasDesde != null ? String.valueOf(diasDesde) : "";

                boolean vencida = RevisaoEspacada.isPendente(revisao, hoje);

                int score = RevisaoEspacada.score(revisao, hoje, taxaAcertoScore,
                        tempoMedioConteudoScore, tempoMedioUsuario);
                String faixa = FormulasAprendizagem.classificar(score).name();

                double probEsquecimento = RevisaoEspacada.risco(revisao, hoje);

                String tema = "";
                if (conteudo.getTemas() != null && !conteudo.getTemas().isEmpty()) {
                    tema = conteudo.getTemas().iterator().next().getNome();
                }

                // ─── Agrupa as respostas deste conteúdo por dia (cada dia = 1 série) ───
                List<Serie> series = agruparPorSerie(respostasConteudo);
                Serie s1 = series.size() > 0 ? series.get(0) : null;
                Serie s2 = series.size() > 1 ? series.get(1) : null;
                Serie s3 = series.size() > 2 ? series.get(2) : null;

                // Deltas de evolução (só quando as séries envolvidas existem)
                String deltaS1S3 = (s1 != null && s3 != null)
                        ? String.valueOf(arredondar(s3.acertoPct() - s1.acertoPct())) : "";
                String deltaS1S2 = (s1 != null && s2 != null)
                        ? String.valueOf(arredondar(s2.acertoPct() - s1.acertoPct())) : "";

                sb.append(csv(usuario.getId()))
                        .append(csv(usuario.getNome()))
                        .append(csv(usuario.getEmail()))
                        .append(csv(usuario.getRole() != null ? usuario.getRole().name() : ""))
                        .append(csv(conteudo.getId()))
                        .append(csv(conteudo.getHanzi()))
                        .append(csv(conteudo.getPinyin()))
                        .append(csv(conteudo.getTraducao()))
                        .append(csv(conteudo.getNivelHsk()))
                        .append(csv(tema))
                        .append(csv(revisao.getScoreInicial()))
                        .append(csv(revisao.getFaixaInicial()))
                        .append(csv(revisao.getProbEsquecimentoInicial()))
                        .append(csv(revisao.getDataSnapshot()))
                        .append(csv(score))
                        .append(csv(faixa))
                        .append(csv(arredondar(probEsquecimento)))
                        .append(csv(vencida ? "SIM" : "NAO"))
                        .append(csv(diasDesdeUltimaRevisao))
                        .append(csv(revisao.getIntervaloDias()))
                        .append(csv(revisao.getRepeticoes()))
                        .append(csv(revisao.getLapsos()))
                        .append(csv(totalRespostas))
                        .append(csv(acertos))
                        .append(csv(erros))
                        .append(csv(arredondar(taxaAcerto)))
                        .append(csv(arredondar(tempoMedioConteudo)))
                        // Série 1 (T0)
                        .append(csv(s1 != null ? s1.data() : ""))
                        .append(csv(s1 != null ? s1.total() : ""))
                        .append(csv(s1 != null ? arredondar(s1.acertoPct()) : ""))
                        .append(csv(s1 != null ? arredondar(s1.tempoMedio()) : ""))
                        // Série 2 (T1)
                        .append(csv(s2 != null ? s2.data() : ""))
                        .append(csv(s2 != null ? s2.total() : ""))
                        .append(csv(s2 != null ? arredondar(s2.acertoPct()) : ""))
                        .append(csv(s2 != null ? arredondar(s2.tempoMedio()) : ""))
                        // Série 3 (T2)
                        .append(csv(s3 != null ? s3.data() : ""))
                        .append(csv(s3 != null ? s3.total() : ""))
                        .append(csv(s3 != null ? arredondar(s3.acertoPct()) : ""))
                        .append(csv(s3 != null ? arredondar(s3.tempoMedio()) : ""))
                        // Deltas e contagem de séries
                        .append(csv(deltaS1S3))
                        .append(csv(deltaS1S2))
                        .append(csvLast(series.size()))
                        .append("\n");
            }
        }

        return sb.toString();
    }

    // Score, faixa e risco vêm de FormulasAprendizagem (fonte única), via RevisaoEspacada.

    // ─── Séries por dia ─────────────────────────────────────────────────────
    // Protocolo do experimento: cada aluno faz no máximo UMA série por dia.
    // Portanto, cada data distinta de resposta corresponde a uma série
    // (s1 = primeiro dia = T0, s2 = segundo dia = T1, s3 = terceiro dia = T2).

    /** Resumo de desempenho de uma série (um dia de atividade). */
    private record Serie(String data, long total, double acertoPct, double tempoMedio) {}

    /**
     * Agrupa as respostas de um conteúdo por data (ordem cronológica crescente)
     * e devolve o resumo de cada série. A 1ª posição é a série mais antiga (T0).
     */
    private List<Serie> agruparPorSerie(List<Resposta> respostasConteudo) {
        // TreeMap ordena as datas cronologicamente (chave = data ISO yyyy-MM-dd)
        Map<LocalDate, List<Resposta>> porDia = new TreeMap<>();
        for (Resposta r : respostasConteudo) {
            if (r.getRespondidoEm() == null) continue;
            LocalDate dia = r.getRespondidoEm().toLocalDate();
            porDia.computeIfAbsent(dia, k -> new ArrayList<>()).add(r);
        }

        List<Serie> series = new ArrayList<>();
        for (Map.Entry<LocalDate, List<Resposta>> entry : porDia.entrySet()) {
            List<Resposta> doDia = entry.getValue();
            long total = doDia.size();
            long acertos = doDia.stream().filter(r -> Boolean.TRUE.equals(r.getCorreta())).count();
            double acertoPct = total > 0 ? (acertos * 100.0 / total) : 0.0;
            double tempoMedio = doDia.stream()
                    .filter(r -> r.getTempoRespostaSegundos() != null)
                    .mapToInt(Resposta::getTempoRespostaSegundos)
                    .average().orElse(0.0);
            series.add(new Serie(entry.getKey().toString(), total, acertoPct, tempoMedio));
        }
        return series;
    }

    // ─── Utilitários CSV ────────────────────────────────────────────────────

    private double arredondar(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private String csv(Object valor) {
        return escapar(valor) + ";";
    }

    private String csvLast(Object valor) {
        return escapar(valor);
    }

    private String escapar(Object valor) {
        if (valor == null) return "";
        String s = String.valueOf(valor);
        // Escapa aspas e envolve em aspas se contiver separador/quebra/aspas
        if (s.contains("\"") || s.contains(";") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
