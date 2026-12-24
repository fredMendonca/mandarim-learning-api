package com.tcc.mandarim.controller;

import com.tcc.mandarim.dto.request.ExperimentoRequests;
import com.tcc.mandarim.dto.response.ExperimentoDtos;
import com.tcc.mandarim.service.ExperimentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Administração do experimento crossover (protegido por /api/admin/** ⇒ ADMIN). */
@RestController
@RequestMapping("/api/admin/experimentos")
@RequiredArgsConstructor
@Tag(name = "Experimento (admin)", description = "Criação, fases, análise e exportação do experimento crossover")
public class ExperimentoAdminController {

    private final ExperimentoService service;

    @GetMapping
    @Operation(summary = "Listar experimentos")
    public ResponseEntity<List<ExperimentoDtos.Resumo>> listar() {
        return ResponseEntity.ok(service.listar());
    }

    @PostMapping
    @Operation(summary = "Criar experimento",
            description = "Sorteia listas X/Y emparelhadas com palavras inéditas e contrabalanceia os participantes")
    public ResponseEntity<ExperimentoDtos.Detalhe> criar(@Valid @RequestBody ExperimentoRequests.CriarExperimento req) {
        return ResponseEntity.ok(service.criar(req));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalhe: listas, participantes e progresso")
    public ResponseEntity<ExperimentoDtos.Detalhe> detalhe(@PathVariable Long id) {
        return ResponseEntity.ok(service.detalhe(id));
    }

    @PostMapping("/{id}/avancar-fase")
    @Operation(summary = "Abrir a próxima fase (PRE → ESTUDO → POS → INTERVALO → RETENCAO → ENCERRADO)")
    public ResponseEntity<ExperimentoDtos.Resumo> avancar(@PathVariable Long id,
                                                         @RequestParam(defaultValue = "false") boolean forcar) {
        return ResponseEntity.ok(service.avancarFase(id, forcar));
    }

    @GetMapping("/{id}/analise")
    @Operation(summary = "Resultados por participante e comparação pareada adaptativa × controle")
    public ResponseEntity<ExperimentoDtos.Analise> analise(@PathVariable Long id) {
        return ResponseEntity.ok(service.analisar(id));
    }

    @GetMapping(value = "/{id}/exportar/testes", produces = "text/csv")
    @Operation(summary = "CSV com todas as respostas de teste (PRE/POS/RETENCAO)")
    public ResponseEntity<byte[]> exportarTestes(@PathVariable Long id) {
        return csv(service.exportarCsvTestes(id), "experimento-" + id + "-testes.csv");
    }

    @GetMapping(value = "/{id}/exportar/estudos", produces = "text/csv")
    @Operation(summary = "CSV com todas as exposições de estudo (por condição)")
    public ResponseEntity<byte[]> exportarEstudos(@PathVariable Long id) {
        return csv(service.exportarCsvEstudos(id), "experimento-" + id + "-estudos.csv");
    }

    private static ResponseEntity<byte[]> csv(String conteudo, String nome) {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] dados = conteudo.getBytes(StandardCharsets.UTF_8);
        byte[] corpo = new byte[bom.length + dados.length];
        System.arraycopy(bom, 0, corpo, 0, bom.length);
        System.arraycopy(dados, 0, corpo, bom.length, dados.length);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nome + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(corpo);
    }
}
