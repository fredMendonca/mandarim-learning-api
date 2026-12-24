package com.tcc.mandarim.service;

import com.tcc.mandarim.analytics.FormulasAprendizagem;
import com.tcc.mandarim.analytics.RevisaoEspacada;
import com.tcc.mandarim.dto.request.RevisaoRequest;
import com.tcc.mandarim.dto.response.RevisaoResponse;
import com.tcc.mandarim.entity.Revisao;
import com.tcc.mandarim.exception.ResourceNotFoundException;
import com.tcc.mandarim.mapper.RevisaoMapper;
import com.tcc.mandarim.repository.RevisaoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RevisaoService {

    private final RevisaoRepository repository;
    private final RevisaoMapper mapper;

    /**
     * Busca revisões pendentes (com proxima_revisao <= hoje).
     */
    @Transactional(readOnly = true)
    public List<RevisaoResponse> buscarPendentes(UUID usuarioId) {
        List<Revisao> pendentes = repository.findPendentesByUsuarioId(usuarioId, LocalDate.now());
        return pendentes.stream()
                .map(mapper::toResponse)
                .collect(Collectors.toList());
    }

    /**
     * Atualiza a revisão a partir de uma autoavaliação de qualidade (0–5, escala do SM-2).
     * Para manter uma regra única na plataforma (FSRS-4.5), a qualidade é convertida em
     * acerto (q ≥ 3) ou erro (q &lt; 3), mapeados para as notas Good e Again.
     */
    @Transactional
    public RevisaoResponse atualizarRevisao(Long id, RevisaoRequest request) {
        Revisao revisao = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Revisão", id));

        int qualidade = request.getQualidade();
        boolean correta = qualidade >= 3;
        Integer tempoEquivalente = qualidade >= 4 ? 0 : null;   // null ⇒ ramo "acerto lento"

        RevisaoEspacada.aplicarResposta(revisao, correta, tempoEquivalente, LocalDateTime.now());

        revisao = repository.save(revisao);
        return mapper.toResponse(revisao);
    }
}
