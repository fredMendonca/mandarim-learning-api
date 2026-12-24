package com.tcc.mandarim.controller;

import com.tcc.mandarim.service.ExportacaoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/exportacao")
@RequiredArgsConstructor
@Tag(name = "Exportação", description = "Exportação de dados para validação empírica (somente ADMIN)")
public class ExportacaoController {

    private final ExportacaoService exportacaoService;

    @GetMapping(value = "/validacao-priorizacao", produces = "text/csv")
    @Operation(summary = "Exportar dataset de validação da priorização (CSV único)",
            description = "Gera um CSV com uma linha por (usuário × conteúdo em revisão): score/faixa de prioridade (preditor) "
                    + "e desempenho observado — taxa de acerto, acertos, erros, tempo médio, lapsos (desfecho). "
                    + "Permite verificar se conteúdos de ALTA prioridade têm desempenho pior.")
    public ResponseEntity<byte[]> exportarValidacaoPriorizacao() {
        String csv = exportacaoService.gerarCsvValidacao();
        // BOM UTF-8 para o Excel abrir acentos corretamente
        byte[] bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] conteudo = csv.getBytes(StandardCharsets.UTF_8);
        byte[] corpo = new byte[bom.length + conteudo.length];
        System.arraycopy(bom, 0, corpo, 0, bom.length);
        System.arraycopy(conteudo, 0, corpo, bom.length, conteudo.length);

        String nomeArquivo = "validacao-priorizacao-" + LocalDate.now() + ".csv";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nomeArquivo + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(corpo);
    }
}
