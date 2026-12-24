package com.tcc.mandarim.service;

import com.tcc.mandarim.analytics.FormulasAprendizagem;
import com.tcc.mandarim.analytics.RevisaoEspacada;
import com.tcc.mandarim.dto.request.RespostaRequest;
import com.tcc.mandarim.dto.response.DesempenhoResponse;
import com.tcc.mandarim.dto.response.RespostaResponse;
import com.tcc.mandarim.entity.Exercicio;
import com.tcc.mandarim.entity.Resposta;
import com.tcc.mandarim.entity.Revisao;
import com.tcc.mandarim.exception.BusinessException;
import com.tcc.mandarim.exception.ResourceNotFoundException;
import com.tcc.mandarim.mapper.RespostaMapper;
import com.tcc.mandarim.repository.ExercicioRepository;
import com.tcc.mandarim.repository.ExperimentoItemRepository;
import com.tcc.mandarim.repository.RespostaRepository;
import com.tcc.mandarim.repository.RevisaoRepository;
import com.tcc.mandarim.repository.UsuarioRepository;
import com.tcc.mandarim.util.RespostaValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RespostaService {

    private final RespostaRepository repository;
    private final UsuarioRepository usuarioRepository;
    private final ExercicioRepository exercicioRepository;
    private final RevisaoRepository revisaoRepository;
    private final ExperimentoItemRepository experimentoItemRepository;
    private final RespostaMapper mapper;

    @Transactional
    public RespostaResponse registrar(RespostaRequest request) {
        // Valida existência do usuário
        if (!usuarioRepository.existsById(request.getUsuarioId())) {
            throw new ResourceNotFoundException("Usuário", request.getUsuarioId());
        }

        // Valida existência do exercício
        Exercicio exercicio = exercicioRepository.findById(request.getExercicioId())
                .orElseThrow(() -> new ResourceNotFoundException("Exercício", request.getExercicioId()));

        // Palavras de experimento em andamento só podem ser praticadas no módulo do experimento
        if (exercicio.getConteudo() != null
                && experimentoItemRepository.findConteudoIdsReservados().contains(exercicio.getConteudo().getId())) {
            throw new BusinessException("Este conteúdo está reservado ao experimento em andamento.");
        }

        // Validação server-side da resposta usando RespostaValidator
        boolean corretaValidada = RespostaValidator.isRespostaCorreta(
                request.getRespostaUsuario(),
                exercicio.getRespostaEsperada()
        );

        // Sobrescreve o valor enviado pelo frontend com a validação do servidor
        request.setCorreta(corretaValidada);
        if (corretaValidada) {
            request.setNota(new BigDecimal("100.00"));
        } else {
            request.setNota(BigDecimal.ZERO);
        }

        Resposta entity = mapper.toEntity(request);
        entity = repository.save(entity);

        // Cria ou atualiza a revisão espaçada do par usuário/conteúdo
        criarOuAtualizarRevisao(request.getUsuarioId(), exercicio, corretaValidada,
                request.getTempoRespostaSegundos());

        return mapper.toResponse(entity);
    }

    /**
     * Cria a revisão do par usuário/conteúdo na primeira resposta ou aplica a
     * regra única de revisão espaçada (FSRS-4.5, via {@link RevisaoEspacada}) nas seguintes.
     * Na criação também grava o snapshot T0 (score, faixa e risco iniciais).
     */
    private void criarOuAtualizarRevisao(UUID usuarioId, Exercicio exercicio, boolean correta, Integer tempoSeg) {
        if (exercicio == null || exercicio.getConteudo() == null) return;
        Long conteudoId = exercicio.getConteudo().getId();
        LocalDateTime agora = LocalDateTime.now();

        var existente = revisaoRepository.findByUsuarioIdAndConteudoId(usuarioId, conteudoId);
        if (existente.isPresent()) {
            Revisao revisao = existente.get();
            RevisaoEspacada.aplicarResposta(revisao, correta, tempoSeg, agora);
            revisaoRepository.save(revisao);
            return;
        }

        Revisao revisao = Revisao.builder()
                .usuarioId(usuarioId)
                .conteudoId(conteudoId)
                .build();
        RevisaoEspacada.iniciar(revisao, correta, agora);

        // ─── Snapshot T0: mesmas fórmulas, aplicadas ao estado após a 1ª resposta ───
        LocalDate hoje = agora.toLocalDate();
        double taxaInicial = correta ? 100.0 : 0.0;
        int scoreInicial = RevisaoEspacada.score(revisao, hoje, taxaInicial, null, null);
        revisao.setScoreInicial(scoreInicial);
        revisao.setFaixaInicial(FormulasAprendizagem.classificar(scoreInicial).name());
        revisao.setProbEsquecimentoInicial(BigDecimal.valueOf(RevisaoEspacada.risco(revisao, hoje))
                .setScale(2, RoundingMode.HALF_UP));
        revisao.setDataSnapshot(agora);

        revisaoRepository.save(revisao);
        log.debug("[Revisão] Criada revisão usuário={}, conteudo={} (scoreInicial={})",
                usuarioId, conteudoId, scoreInicial);
    }

    @Transactional(readOnly = true)
    public List<RespostaResponse> buscarPorUsuario(UUID usuarioId) {
        return repository.findByUsuarioId(usuarioId).stream()
                .map(mapper::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public DesempenhoResponse calcularDesempenho(UUID usuarioId) {
        if (!usuarioRepository.existsById(usuarioId)) {
            throw new ResourceNotFoundException("Usuário", usuarioId);
        }

        Long total = repository.countByUsuarioId(usuarioId);
        Long acertos = repository.countAcertosByUsuarioId(usuarioId);
        Long erros = repository.countErrosByUsuarioId(usuarioId);

        BigDecimal taxaAcerto = BigDecimal.ZERO;
        if (total > 0) {
            taxaAcerto = BigDecimal.valueOf(acertos)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
        }

        return DesempenhoResponse.builder()
                .usuarioId(usuarioId)
                .totalRespostas(total)
                .totalAcertos(acertos)
                .totalErros(erros)
                .taxaAcerto(taxaAcerto)
                .build();
    }
}
