package com.tcc.mandarim.controller;

import com.tcc.mandarim.dto.request.GerarConteudoIaRequest;
import com.tcc.mandarim.dto.request.GerarExemplosRequest;
import com.tcc.mandarim.dto.request.GerarPlanoEstudoRequest;
import com.tcc.mandarim.dto.response.ConteudoIaResponse;
import com.tcc.mandarim.dto.response.PlanoEstudoResponse;
import com.tcc.mandarim.service.ConteudoIaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/ia")
@RequiredArgsConstructor
@Tag(name = "IA", description = "Geração de conteúdo de mandarim via inteligência artificial")
public class ConteudoIaController {

    private final ConteudoIaService service;

    @PostMapping("/conteudos")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Gerar conteúdo estruturado via IA",
            description = "Recebe parâmetros de geração, chama o LLM e retorna conteúdos pendentes de aprovação")
    public ResponseEntity<ConteudoIaResponse> gerarConteudo(
            @Valid @RequestBody GerarConteudoIaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.gerarConteudo(request));
    }

    @GetMapping("/conteudos/pendentes")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Listar conteúdos IA pendentes de aprovação")
    public ResponseEntity<List<ConteudoIaResponse>> buscarPendentes() {
        return ResponseEntity.ok(service.buscarPendentes());
    }

    @PutMapping("/conteudos/{id}/aprovar")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Aprovar conteúdo gerado",
            description = "Revalida os critérios automáticos, salva apenas os itens conformes e gera exercícios")
    public ResponseEntity<ConteudoIaResponse> aprovar(@PathVariable Long id) {
        return ResponseEntity.ok(service.aprovar(id));
    }

    @DeleteMapping("/conteudos/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Rejeitar conteúdo gerado (registra o motivo, não exclui o registro)")
    public ResponseEntity<Void> rejeitar(@PathVariable Long id,
                                         @RequestParam(value = "motivo", required = false) String motivo) {
        service.rejeitar(id, motivo);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/conteudos/exemplos")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Gerar exemplos adicionais para um conteúdo existente")
    public ResponseEntity<ConteudoIaResponse> gerarExemplos(
            @Valid @RequestBody GerarExemplosRequest request) {
        return ResponseEntity.ok(service.gerarExemplos(request));
    }

    @PostMapping("/plano-estudo")
    @Operation(summary = "Gerar plano de estudo personalizado",
            description = "Analisa o histórico do usuário e gera um plano de estudo semanal via IA")
    public ResponseEntity<PlanoEstudoResponse> gerarPlanoEstudo(
            @Valid @RequestBody GerarPlanoEstudoRequest request) {
        return ResponseEntity.ok(service.gerarPlanoEstudo(request));
    }
}
