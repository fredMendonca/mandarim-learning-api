package com.tcc.mandarim.dto.request;

import jakarta.validation.constraints.*;

import java.util.List;
import java.util.UUID;

/** Requisições do módulo de experimento crossover. */
public final class ExperimentoRequests {

    private ExperimentoRequests() {}

    public record CriarExperimento(
            @NotBlank(message = "Informe o nome do experimento") String nome,
            @NotNull @Min(value = 5, message = "Mínimo de 5 palavras por lista")
            @Max(value = 50, message = "Máximo de 50 palavras por lista") Integer palavrasPorLista,
            @NotNull @Min(value = 1, message = "Mínimo de 1 dia de estudo") Integer diasEstudo,
            @NotNull @Min(value = 1, message = "Mínimo de 1 dia até a retenção") Integer diasRetencao,
            @NotNull @Size(min = 2, message = "Selecione ao menos 2 participantes") List<UUID> usuarioIds,
            /** Opcional: se ausente, é gerada e registrada para reprodutibilidade. */
            Long semente) {}

    public record Responder(
            @NotNull(message = "conteudoId é obrigatório") Long conteudoId,
            @Size(max = 500, message = "Resposta muito longa") String resposta,
            @Min(value = 0, message = "Tempo inválido") @Max(value = 3600, message = "Tempo inválido") Integer tempoSegundos) {}
}
