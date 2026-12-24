package com.tcc.mandarim.controller;

import com.tcc.mandarim.dto.request.ExperimentoRequests;
import com.tcc.mandarim.dto.response.ExperimentoDtos;
import com.tcc.mandarim.entity.Usuario;
import com.tcc.mandarim.service.ExperimentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * Endpoints do participante. O usuário vem sempre do token JWT (nunca de
 * parâmetro), para que ninguém responda testes em nome de outro participante.
 */
@RestController
@RequestMapping("/api/experimento")
@RequiredArgsConstructor
@Tag(name = "Experimento (participante)", description = "Testes sem feedback e sessões de estudo do experimento")
public class ExperimentoController {

    private final ExperimentoService service;

    @GetMapping("/meu")
    @Operation(summary = "Situação do usuário logado no experimento em andamento")
    public ResponseEntity<ExperimentoDtos.MeuExperimento> meu(@AuthenticationPrincipal Usuario usuario) {
        return ResponseEntity.ok(service.meuExperimento(usuario.getId()));
    }

    @GetMapping("/teste/proximo")
    @Operation(summary = "Próximo item do teste aberto (204 quando concluído)")
    public ResponseEntity<ExperimentoDtos.ItemTeste> proximoTeste(@AuthenticationPrincipal Usuario usuario) {
        return service.proximoItemTeste(usuario.getId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/teste/responder")
    @Operation(summary = "Registrar resposta de teste (sem correção na resposta)")
    public ResponseEntity<ExperimentoDtos.TesteRegistrado> responderTeste(
            @AuthenticationPrincipal Usuario usuario, @Valid @RequestBody ExperimentoRequests.Responder req) {
        return ResponseEntity.ok(service.responderTeste(usuario.getId(), req));
    }

    @GetMapping("/estudo/{bloco}/proximo")
    @Operation(summary = "Próximo item de estudo do bloco 1 ou 2 (204 quando a sessão do dia acabou)")
    public ResponseEntity<ExperimentoDtos.ItemEstudo> proximoEstudo(@AuthenticationPrincipal Usuario usuario,
                                                                    @PathVariable int bloco) {
        return service.proximoItemEstudo(usuario.getId(), bloco)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/estudo/{bloco}/responder")
    @Operation(summary = "Registrar resposta de estudo (com feedback)")
    public ResponseEntity<ExperimentoDtos.FeedbackEstudo> responderEstudo(
            @AuthenticationPrincipal Usuario usuario, @PathVariable int bloco,
            @Valid @RequestBody ExperimentoRequests.Responder req) {
        return ResponseEntity.ok(service.responderEstudo(usuario.getId(), bloco, req));
    }
}
