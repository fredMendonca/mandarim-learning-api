package com.tcc.mandarim.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcc.mandarim.dto.request.GerarConteudoIaRequest;
import com.tcc.mandarim.dto.response.ConteudoIaResponse;
import com.tcc.mandarim.dto.response.ConteudoIaResponse.ConteudoGeradoIA;
import com.tcc.mandarim.entity.Conteudo;
import com.tcc.mandarim.entity.ConteudoIa;
import com.tcc.mandarim.entity.enums.OrigemConteudo;
import com.tcc.mandarim.entity.enums.StatusIA;
import com.tcc.mandarim.exception.BusinessException;
import com.tcc.mandarim.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ConteudoIaService — fluxo de revisão de conteúdos gerados por IA")
class ConteudoIaServiceTest {

    @Mock private ConteudoIaRepository conteudoIaRepository;
    @Mock private ConteudoRepository conteudoRepository;
    @Mock private ExercicioRepository exercicioRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private RespostaRepository respostaRepository;
    @Mock private RevisaoRepository revisaoRepository;
    @Mock private LlmService llmService;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks private ConteudoIaService service;

    private final AtomicLong ids = new AtomicLong(100);
    private final List<Conteudo> base = new ArrayList<>();

    private static ConteudoGeradoIA item(String hanzi, String pinyin, String traducao) {
        return ConteudoGeradoIA.builder().hanzi(hanzi).pinyin(pinyin).traducao(traducao)
                .dificuldade(1).exemploHanzi(hanzi).build();
    }

    @BeforeEach
    void setUp() {
        base.add(Conteudo.builder().id(1L).hanzi("米饭").pinyin("mǐfàn").traducao("arroz").build());
        when(conteudoRepository.findAll()).thenAnswer(inv -> new ArrayList<>(base));
        when(conteudoRepository.save(any(Conteudo.class))).thenAnswer(inv -> {
            Conteudo c = inv.getArgument(0);
            c.setId(ids.incrementAndGet());
            base.add(c);
            return c;
        });
        when(conteudoIaRepository.save(any(ConteudoIa.class))).thenAnswer(inv -> {
            ConteudoIa e = inv.getArgument(0);
            if (e.getId() == null) e.setId(1L);
            return e;
        });
    }

    private GerarConteudoIaRequest request(int qtd) {
        return GerarConteudoIaRequest.builder().tipo("PALAVRA").nivelHsk(1).quantidade(qtd).objetivo("VOCABULARIO").build();
    }

    @Test
    @DisplayName("Cenário 8: conteúdo gerado fica PENDENTE e nada entra na base antes da aprovação")
    void cenario8_pendenteAteAprovacao() {
        when(llmService.gerarConteudo(any(), anyList())).thenReturn(new LlmService.LlmResult("prompt",
                List.of(item("朋友", "péngyǒu", "amigo"), item("", "māma", "mãe")), "{}"));

        ConteudoIaResponse resp = service.gerarConteudo(request(2));

        assertThat(resp.getStatus()).isEqualTo("PENDENTE");
        assertThat(resp.getValidacao()).isNotNull();
        assertThat(objectMapper.valueToTree(resp.getValidacao()).path("itensValidos").asInt()).isEqualTo(1);
        verify(conteudoRepository, never()).save(any());
        verify(exercicioRepository, never()).save(any());
    }

    @Test
    @DisplayName("Aprovação salva apenas os itens conformes e gera 3 exercícios por item")
    void aprovacaoFiltraItensInvalidos() throws Exception {
        ConteudoIa lote = ConteudoIa.builder().id(1L).status(StatusIA.PENDENTE).prompt("p")
                .parametrosJson(objectMapper.writeValueAsString(request(3)))
                .conteudosGeradosJson(objectMapper.writeValueAsString(List.of(
                        item("朋友", "péngyǒu", "amigo"),     // válido
                        item("", "māma", "mãe"),              // C1: hanzi vazio
                        item("米饭", "mǐfàn", "arroz"))))     // C5: já existe
                .build();
        when(conteudoIaRepository.findById(1L)).thenReturn(Optional.of(lote));

        ConteudoIaResponse resp = service.aprovar(1L);

        ArgumentCaptor<Conteudo> cap = ArgumentCaptor.forClass(Conteudo.class);
        verify(conteudoRepository, times(1)).save(cap.capture());
        assertThat(cap.getValue().getHanzi()).isEqualTo("朋友");
        assertThat(cap.getValue().getOrigem()).isEqualTo(OrigemConteudo.IA);
        verify(exercicioRepository, times(3)).save(any());
        assertThat(resp.getStatus()).isEqualTo("APROVADO");
    }

    @Test
    @DisplayName("Lote já aprovado não pode ser aprovado de novo (evita duplicação)")
    void duplaAprovacaoBloqueada() {
        when(conteudoIaRepository.findById(1L)).thenReturn(Optional.of(
                ConteudoIa.builder().id(1L).status(StatusIA.APROVADO).prompt("p").build()));
        assertThatThrownBy(() -> service.aprovar(1L)).isInstanceOf(BusinessException.class);
        verify(conteudoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Lote sem nenhum item conforme não pode ser aprovado")
    void loteSemItensValidos() throws Exception {
        ConteudoIa lote = ConteudoIa.builder().id(1L).status(StatusIA.PENDENTE).prompt("p")
                .parametrosJson(objectMapper.writeValueAsString(request(1)))
                .conteudosGeradosJson(objectMapper.writeValueAsString(List.of(item("", "māma", "mãe"))))
                .build();
        when(conteudoIaRepository.findById(1L)).thenReturn(Optional.of(lote));
        assertThatThrownBy(() -> service.aprovar(1L)).isInstanceOf(BusinessException.class);
        assertThat(lote.getStatus()).isEqualTo(StatusIA.PENDENTE);
    }

    @Test
    @DisplayName("Rejeição registra o motivo informado pelo revisor e preserva o relatório")
    void rejeicaoRegistraMotivo() {
        ConteudoIa lote = ConteudoIa.builder().id(1L).status(StatusIA.PENDENTE).prompt("p").build();
        when(conteudoIaRepository.findById(1L)).thenReturn(Optional.of(lote));

        service.rejeitar(1L, "H1: tradução incorreta (高粱 ≠ canela)");

        assertThat(lote.getStatus()).isEqualTo(StatusIA.REJEITADO);
        assertThat(lote.getObservacao()).contains("motivoRejeicao").contains("H1");
    }
}
