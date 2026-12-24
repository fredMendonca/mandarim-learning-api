package com.tcc.mandarim.service;

import com.tcc.mandarim.analytics.FormulasAprendizagem;
import com.tcc.mandarim.analytics.RevisaoEspacada;
import com.tcc.mandarim.dto.request.RegistrarRespostaRevisaoRequest;
import com.tcc.mandarim.dto.response.IndicadoresRevisaoResponse;
import com.tcc.mandarim.dto.response.RevisaoInteligenteResponse;
import com.tcc.mandarim.entity.Conteudo;
import com.tcc.mandarim.entity.Resposta;
import com.tcc.mandarim.entity.Revisao;
import com.tcc.mandarim.exception.BusinessException;
import com.tcc.mandarim.exception.ResourceNotFoundException;
import com.tcc.mandarim.repository.ConteudoRepository;
import com.tcc.mandarim.repository.ExercicioRepository;
import com.tcc.mandarim.repository.ExperimentoItemRepository;
import com.tcc.mandarim.repository.RespostaRepository;
import com.tcc.mandarim.repository.RevisaoRepository;
import com.tcc.mandarim.util.RespostaValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RevisaoInteligenteService {

    private final RevisaoRepository revisaoRepository;
    private final RespostaRepository respostaRepository;
    private final ConteudoRepository conteudoRepository;
    private final ExercicioRepository exercicioRepository;
    private final ExperimentoItemRepository experimentoItemRepository;

    // ─── Revisões Inteligentes (priorizadas) ─────────────────────────────────

    @Transactional(readOnly = true)
    public List<RevisaoInteligenteResponse> buscarRevisoesInteligentes(UUID usuarioId) {
        // Palavras de experimento em andamento ficam fora das revisões comuns
        Set<Long> reservados = experimentoItemRepository.findConteudoIdsReservados();
        List<Revisao> todasRevisoes = revisaoRepository.findByUsuarioId(usuarioId).stream()
                .filter(r -> !reservados.contains(r.getConteudoId()))
                .collect(Collectors.toList());
        List<Resposta> todasRespostas = respostaRepository.findByUsuarioId(usuarioId);

        LocalDate hoje = LocalDate.now();

        // Tempo médio do usuário (null quando não há tempos registrados)
        OptionalDouble mediaUsuario = todasRespostas.stream()
                .filter(r -> r.getTempoRespostaSegundos() != null)
                .mapToInt(Resposta::getTempoRespostaSegundos)
                .average();
        Double tempoMedioUsuario = mediaUsuario.isPresent() ? mediaUsuario.getAsDouble() : null;

        List<RevisaoInteligenteResponse> resultado = new ArrayList<>();

        for (Revisao revisao : todasRevisoes) {
            Conteudo conteudo = revisao.getConteudo();
            if (conteudo == null) {
                conteudo = conteudoRepository.findById(revisao.getConteudoId()).orElse(null);
            }
            if (conteudo == null) continue;

            // Busca respostas relacionadas a este conteúdo
            List<Long> exercicioIds = exercicioRepository.findByConteudoId(revisao.getConteudoId())
                    .stream().map(e -> e.getId()).collect(Collectors.toList());

            List<Resposta> respostasConteudo = todasRespostas.stream()
                    .filter(r -> exercicioIds.contains(r.getExercicioId()))
                    .collect(Collectors.toList());

            // Taxa de acerto do conteúdo (null quando ainda não há respostas)
            long totalRespostas = respostasConteudo.size();
            long acertos = respostasConteudo.stream().filter(r -> Boolean.TRUE.equals(r.getCorreta())).count();
            Double taxaAcerto = totalRespostas > 0 ? FormulasAprendizagem.taxaAcerto(acertos, totalRespostas) : null;

            // Tempo médio de resposta para este conteúdo (null quando não há tempos)
            OptionalDouble mediaConteudo = respostasConteudo.stream()
                    .filter(r -> r.getTempoRespostaSegundos() != null)
                    .mapToInt(Resposta::getTempoRespostaSegundos)
                    .average();
            Double tempoMedioConteudo = mediaConteudo.isPresent() ? mediaConteudo.getAsDouble() : null;

            Long diasDesdeUltimaRevisao = RevisaoEspacada.diasDesdeUltimaRevisao(revisao, hoje);
            long diasAteProxima = RevisaoEspacada.diasAteProximaRevisao(revisao, hoje);

            double probabilidadeEsquecimento = RevisaoEspacada.risco(revisao, hoje);
            int score = RevisaoEspacada.score(revisao, hoje, taxaAcerto, tempoMedioConteudo, tempoMedioUsuario);
            String prioridade = FormulasAprendizagem.classificar(score).name();

            String motivo = gerarMotivo(revisao, diasAteProxima, taxaAcerto, tempoMedioConteudo,
                    tempoMedioUsuario, diasDesdeUltimaRevisao);

            // Tema (do primeiro tema associado ao conteúdo)
            String tema = null;
            if (conteudo.getTemas() != null && !conteudo.getTemas().isEmpty()) {
                tema = conteudo.getTemas().iterator().next().getNome();
            }

            resultado.add(RevisaoInteligenteResponse.builder()
                    .revisaoId(revisao.getId())
                    .conteudoId(conteudo.getId())
                    .hanzi(conteudo.getHanzi())
                    .pinyin(conteudo.getPinyin())
                    .traducao(conteudo.getTraducao())
                    .nivelHsk(conteudo.getNivelHsk())
                    .tema(tema)
                    .ultimaRevisao(revisao.getUltimaRevisao() != null
                            ? revisao.getUltimaRevisao().toLocalDate().toString() : null)
                    .proximaRevisao(revisao.getProximaRevisao() != null
                            ? revisao.getProximaRevisao().toString() : null)
                    .repeticoes(revisao.getRepeticoes())
                    .lapsos(revisao.getLapsos())
                    .taxaAcerto(taxaAcerto != null ? FormulasAprendizagem.arred2(taxaAcerto) : null)
                    .tempoMedioResposta(tempoMedioConteudo != null ? FormulasAprendizagem.arred1(tempoMedioConteudo) : null)
                    .probabilidadeEsquecimento(FormulasAprendizagem.arred1(probabilidadeEsquecimento))
                    .scorePrioridade(score)
                    .prioridade(prioridade)
                    .motivo(motivo)
                    .build());
        }

        // Ordena por score descrescente (alta prioridade primeiro)
        resultado.sort(Comparator.comparingInt(RevisaoInteligenteResponse::getScorePrioridade).reversed());

        return resultado;
    }

    // ─── Indicadores para BI ─────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public IndicadoresRevisaoResponse calcularIndicadores(UUID usuarioId) {
        List<Revisao> revisoes = revisaoRepository.findByUsuarioId(usuarioId);
        List<Resposta> respostas = respostaRepository.findByUsuarioId(usuarioId);

        LocalDate hoje = LocalDate.now();

        // Revisões pendentes hoje
        int pendentes = (int) revisoes.stream().filter(r -> RevisaoEspacada.isPendente(r, hoje)).count();

        // Taxa de acerto em revisões (respostas dos últimos 30 dias)
        LocalDateTime limite30Dias = LocalDateTime.now().minusDays(30);
        List<Resposta> respostasRecentes = respostas.stream()
                .filter(r -> r.getRespondidoEm() != null && r.getRespondidoEm().isAfter(limite30Dias))
                .collect(Collectors.toList());

        long totalRecentes = respostasRecentes.size();
        long acertosRecentes = respostasRecentes.stream()
                .filter(r -> Boolean.TRUE.equals(r.getCorreta())).count();
        double taxaAcertoRevisoes = FormulasAprendizagem.taxaAcerto(acertosRecentes, totalRecentes);

        // Conteúdos críticos: lapsos >= 2
        int criticos = (int) revisoes.stream().filter(RevisaoEspacada::isCritico).count();

        // Tempo médio de resposta
        double tempoMedio = respostas.stream()
                .filter(r -> r.getTempoRespostaSegundos() != null)
                .mapToInt(Resposta::getTempoRespostaSegundos)
                .average()
                .orElse(0.0);

        // Retenção operacional = dominados / conteúdos em revisão × 100
        int dominados = (int) revisoes.stream().filter(RevisaoEspacada::isDominado).count();
        int emAprendizado = revisoes.size() - dominados;
        double taxaRetencao = FormulasAprendizagem.taxaRetencaoOperacional(dominados, revisoes.size());

        // Índice de aprendizagem = retenção estimada (média da recuperabilidade FSRS, ∈ [0, 100])
        double indice = FormulasAprendizagem.retencaoEstimada(revisoes.stream()
                .map(r -> RevisaoEspacada.recuperabilidade(r, hoje))
                .collect(Collectors.toList()));

        // Evolução da retenção nos últimos 14 dias
        List<IndicadoresRevisaoResponse.EvolucaoRetencao> evolucaoRetencaoList = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            LocalDate dia = LocalDate.now().minusDays(i);
            long revisoesNaoVencidas = revisoes.stream()
                    .filter(r -> r.getProximaRevisao() != null && r.getProximaRevisao().isAfter(dia))
                    .count();
            double retDia = revisoes.isEmpty() ? 0.0 : (revisoesNaoVencidas * 100.0 / revisoes.size());
            evolucaoRetencaoList.add(IndicadoresRevisaoResponse.EvolucaoRetencao.builder()
                    .data(dia.toString())
                    .retencao(Math.round(retDia * 10.0) / 10.0)
                    .build());
        }

        // Evolução de desempenho nos últimos 30 dias (taxa acerto + tempo médio por dia)
        List<IndicadoresRevisaoResponse.EvolucaoDesempenho> evolucaoDesempenho = new ArrayList<>();
        for (int i = 29; i >= 0; i--) {
            LocalDate dia = LocalDate.now().minusDays(i);
            List<Resposta> doDia = respostas.stream()
                    .filter(r -> r.getRespondidoEm() != null && r.getRespondidoEm().toLocalDate().equals(dia))
                    .collect(Collectors.toList());
            double taxaDia = 0.0;
            double tempoDia = 0.0;
            if (!doDia.isEmpty()) {
                long acertosDia = doDia.stream().filter(r -> Boolean.TRUE.equals(r.getCorreta())).count();
                taxaDia = Math.round((acertosDia * 100.0 / doDia.size()) * 10.0) / 10.0;
                tempoDia = doDia.stream()
                        .filter(r -> r.getTempoRespostaSegundos() != null)
                        .mapToInt(Resposta::getTempoRespostaSegundos)
                        .average().orElse(0.0);
                tempoDia = Math.round(tempoDia * 10.0) / 10.0;
            }
            evolucaoDesempenho.add(IndicadoresRevisaoResponse.EvolucaoDesempenho.builder()
                    .data(dia.toString())
                    .taxaAcerto(taxaDia)
                    .tempoMedio(tempoDia)
                    .build());
        }

        // Revisões por prioridade
        List<RevisaoInteligenteResponse> inteligentes = buscarRevisoesInteligentes(usuarioId);
        Map<String, Integer> porPrioridade = new LinkedHashMap<>();
        porPrioridade.put("ALTA", (int) inteligentes.stream().filter(r -> "ALTA".equals(r.getPrioridade())).count());
        porPrioridade.put("MEDIA", (int) inteligentes.stream().filter(r -> "MEDIA".equals(r.getPrioridade())).count());
        porPrioridade.put("BAIXA", (int) inteligentes.stream().filter(r -> "BAIXA".equals(r.getPrioridade())).count());

        // Erros por tema (formato array)
        Map<String, Integer> errosPorTemaMap = calcularErrosPorTema(respostas);
        List<IndicadoresRevisaoResponse.ErroPorTema> errosPorTemaList = errosPorTemaMap.entrySet().stream()
                .map(e -> IndicadoresRevisaoResponse.ErroPorTema.builder()
                        .tema(e.getKey())
                        .quantidade(e.getValue())
                        .build())
                .collect(Collectors.toList());

        // Probabilidade de esquecimento (top 10 conteúdos com maior risco)
        List<IndicadoresRevisaoResponse.ProbabilidadeEsquecimento> probEsquecimento = inteligentes.stream()
                .filter(r -> r.getProbabilidadeEsquecimento() != null && r.getProbabilidadeEsquecimento() > 0)
                .sorted(Comparator.comparingDouble(RevisaoInteligenteResponse::getProbabilidadeEsquecimento).reversed())
                .limit(10)
                .map(r -> IndicadoresRevisaoResponse.ProbabilidadeEsquecimento.builder()
                        .conteudo(r.getHanzi())
                        .pinyin(r.getPinyin())
                        .probabilidade(r.getProbabilidadeEsquecimento())
                        .build())
                .collect(Collectors.toList());

        // Acertos vs erros total
        long totalAcertos = respostas.stream().filter(r -> Boolean.TRUE.equals(r.getCorreta())).count();
        long totalErros = respostas.stream().filter(r -> Boolean.FALSE.equals(r.getCorreta())).count();

        return IndicadoresRevisaoResponse.builder()
                .revisoesPendentes(pendentes)
                .conteudosCriticos(criticos)
                .taxaRetencao(Math.round(taxaRetencao * 10.0) / 10.0)
                .taxaAcertoRevisoes(Math.round(taxaAcertoRevisoes * 10.0) / 10.0)
                .tempoMedioResposta(Math.round(tempoMedio * 10.0) / 10.0)
                .conteudosDominados(dominados)
                .conteudosEmAprendizado(emAprendizado)
                .indiceAprendizagem(FormulasAprendizagem.arred1(indice))
                .indiceRotulo(FormulasAprendizagem.rotuloIndice(indice))
                .evolucaoDesempenho(evolucaoDesempenho)
                .evolucaoRetencao(evolucaoRetencaoList)
                .errosPorTema(errosPorTemaList)
                .revisoesPorPrioridade(porPrioridade)
                .probabilidadeEsquecimento(probEsquecimento)
                .acertosVsErros(IndicadoresRevisaoResponse.AcertosErros.builder().acertos(totalAcertos).erros(totalErros).build())
                .build();
    }

    // ─── Registrar resposta de revisão ───────────────────────────────────────

    @Transactional
    public RevisaoInteligenteResponse registrarResposta(RegistrarRespostaRevisaoRequest request) {
        Revisao revisao = revisaoRepository.findById(request.getRevisaoId())
                .orElseThrow(() -> new ResourceNotFoundException("Revisão", request.getRevisaoId()));
        if (experimentoItemRepository.findConteudoIdsReservados().contains(revisao.getConteudoId())) {
            throw new BusinessException("Este conteúdo está reservado ao experimento em andamento.");
        }

        Conteudo conteudo = conteudoRepository.findById(revisao.getConteudoId())
                .orElseThrow(() -> new ResourceNotFoundException("Conteúdo", revisao.getConteudoId()));

        // Verifica se resposta está correta usando validação flexível
        log.info("[Revisão] Validando: usuario='{}' vs esperada='{}' (conteudo={})",
                request.getRespostaUsuario(), conteudo.getTraducao(), conteudo.getHanzi());
        boolean correta = RespostaValidator.isRespostaCorreta(
                request.getRespostaUsuario(), conteudo.getTraducao());

        // Salva a resposta na tabela respostas
        // Busca um exercício associado a este conteúdo para vincular
        Long exercicioId = exercicioRepository.findByConteudoId(conteudo.getId())
                .stream().findFirst().map(e -> e.getId()).orElse(null);

        if (exercicioId != null) {
            Resposta resposta = Resposta.builder()
                    .usuarioId(request.getUsuarioId())
                    .exercicioId(exercicioId)
                    .respostaUsuario(request.getRespostaUsuario())
                    .correta(correta)
                    .tempoRespostaSegundos(request.getTempoRespostaSegundos())
                    .build();
            respostaRepository.save(resposta);
        }

        // Atualiza a revisão espaçada com a regra única (FSRS-4.5, via RevisaoEspacada)
        LocalDateTime agora = LocalDateTime.now();
        RevisaoEspacada.aplicarResposta(revisao, correta, request.getTempoRespostaSegundos(), agora);
        revisaoRepository.save(revisao);

        log.info("[Revisão] Resposta registrada para revisao={}, conteudo='{}', correta={}",
                revisao.getId(), conteudo.getHanzi(), correta);

        // Recalcula score e risco com o estado atualizado (mesmas fórmulas da listagem)
        LocalDate hoje = agora.toLocalDate();
        List<Long> exercicioIds = exercicioRepository.findByConteudoId(conteudo.getId())
                .stream().map(e -> e.getId()).collect(Collectors.toList());
        List<Resposta> respostasUsuario = respostaRepository.findByUsuarioId(request.getUsuarioId());
        List<Resposta> respostasConteudo = respostasUsuario.stream()
                .filter(r -> exercicioIds.contains(r.getExercicioId()))
                .collect(Collectors.toList());
        long acertos = respostasConteudo.stream().filter(r -> Boolean.TRUE.equals(r.getCorreta())).count();
        Double taxa = respostasConteudo.isEmpty() ? null
                : FormulasAprendizagem.taxaAcerto(acertos, respostasConteudo.size());
        Double tempoConteudo = media(respostasConteudo);
        Double tempoUsuario = media(respostasUsuario);
        int score = RevisaoEspacada.score(revisao, hoje, taxa, tempoConteudo, tempoUsuario);

        return RevisaoInteligenteResponse.builder()
                .revisaoId(revisao.getId())
                .conteudoId(conteudo.getId())
                .hanzi(conteudo.getHanzi())
                .pinyin(conteudo.getPinyin())
                .traducao(conteudo.getTraducao())
                .nivelHsk(conteudo.getNivelHsk())
                .ultimaRevisao(hoje.toString())
                .proximaRevisao(revisao.getProximaRevisao().toString())
                .repeticoes(revisao.getRepeticoes())
                .lapsos(revisao.getLapsos())
                .taxaAcerto(taxa != null ? FormulasAprendizagem.arred2(taxa) : null)
                .tempoMedioResposta(tempoConteudo != null ? FormulasAprendizagem.arred1(tempoConteudo) : null)
                .probabilidadeEsquecimento(FormulasAprendizagem.arred1(RevisaoEspacada.risco(revisao, hoje)))
                .scorePrioridade(score)
                .prioridade(FormulasAprendizagem.classificar(score).name())
                .motivo(correta
                        ? "Resposta correta! Próxima revisão em " + revisao.getIntervaloDias() + " dia(s)."
                        : "Resposta incorreta. Revisão agendada para amanhã.")
                .build();
    }

    private static Double media(List<Resposta> respostas) {
        OptionalDouble m = respostas.stream()
                .filter(r -> r.getTempoRespostaSegundos() != null)
                .mapToInt(Resposta::getTempoRespostaSegundos)
                .average();
        return m.isPresent() ? m.getAsDouble() : null;
    }

    // ─── Justificativas (espelham os critérios do score) ─────────────────────

    private String gerarMotivo(Revisao revisao, long diasAteProxima, Double taxaAcerto,
                               Double tempoMedioConteudo, Double tempoMedioUsuario,
                               Long diasDesdeUltimaRevisao) {
        List<String> motivos = new ArrayList<>();
        int intervalo = revisao.getIntervaloDias() != null && revisao.getIntervaloDias() > 0
                ? revisao.getIntervaloDias() : 1;
        int lapsos = revisao.getLapsos() != null ? revisao.getLapsos() : 0;

        if (FormulasAprendizagem.isVencida(diasAteProxima)) {
            motivos.add("Conteúdo vencido para revisão");
        }
        if (-diasAteProxima >= intervalo) {
            motivos.add(String.format("Atrasada há %d dia(s), mais que o intervalo de %d dia(s)", -diasAteProxima, intervalo));
        }
        if (taxaAcerto != null && taxaAcerto < FormulasAprendizagem.LIMIAR_ACERTO_BAIXO) {
            motivos.add(String.format("Taxa de acerto abaixo de 70%% (%.0f%%)", taxaAcerto));
        }
        if (FormulasAprendizagem.isCritico(lapsos)) {
            motivos.add(String.format("Você errou este conteúdo %d vezes", lapsos));
        }
        if (tempoMedioConteudo != null && tempoMedioUsuario != null && tempoMedioConteudo > tempoMedioUsuario) {
            motivos.add("Tempo médio de resposta acima da sua média");
        }
        if (motivos.isEmpty()) {
            motivos.add(diasDesdeUltimaRevisao == null
                    ? "Conteúdo ainda não revisado"
                    : "Revisão de manutenção programada");
        }
        return String.join(". ", motivos) + ".";
    }

    // ─── Helpers para Gráficos ───────────────────────────────────────────────

    // Helper method removed — logic inlined in calcularIndicadores

    private Map<String, Integer> calcularErrosPorTema(List<Resposta> respostas) {
        Map<String, Integer> errosPorTema = new LinkedHashMap<>();

        List<Resposta> erros = respostas.stream()
                .filter(r -> Boolean.FALSE.equals(r.getCorreta()))
                .collect(Collectors.toList());

        for (Resposta erro : erros) {
            // Busca conteúdo via exercício
            exercicioRepository.findById(erro.getExercicioId()).ifPresent(exercicio -> {
                Conteudo conteudo = exercicio.getConteudo();
                if (conteudo != null && conteudo.getTemas() != null) {
                    for (var tema : conteudo.getTemas()) {
                        errosPorTema.merge(tema.getNome(), 1, Integer::sum);
                    }
                }
                if (conteudo != null && (conteudo.getTemas() == null || conteudo.getTemas().isEmpty())) {
                    errosPorTema.merge("Sem tema", 1, Integer::sum);
                }
            });
        }

        return errosPorTema;
    }
}
