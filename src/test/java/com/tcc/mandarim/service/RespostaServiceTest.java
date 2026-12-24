package com.tcc.mandarim.service;

import com.tcc.mandarim.dto.request.RespostaRequest;
import com.tcc.mandarim.dto.response.DesempenhoResponse;
import com.tcc.mandarim.dto.response.RespostaResponse;
import com.tcc.mandarim.entity.Conteudo;
import com.tcc.mandarim.entity.Exercicio;
import com.tcc.mandarim.entity.Resposta;
import com.tcc.mandarim.entity.Revisao;
import com.tcc.mandarim.entity.enums.TipoConteudo;
import com.tcc.mandarim.mapper.RespostaMapper;
import com.tcc.mandarim.repository.ExercicioRepository;
import com.tcc.mandarim.repository.RespostaRepository;
import com.tcc.mandarim.repository.RevisaoRepository;
import com.tcc.mandarim.repository.UsuarioRepository;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RespostaServiceTest {

    @Mock
    private RespostaRepository repository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private ExercicioRepository exercicioRepository;

    @Mock
    private RevisaoRepository revisaoRepository;

    @Mock
    private com.tcc.mandarim.repository.ExperimentoItemRepository experimentoItemRepository;

    @Mock
    private RespostaMapper mapper;

    @InjectMocks
    private RespostaService service;

    private UUID usuarioId;
    private RespostaRequest request;
    private Resposta entity;
    private RespostaResponse response;

    @BeforeEach
    void setUp() {
        usuarioId = UUID.randomUUID();

        request = RespostaRequest.builder()
                .usuarioId(usuarioId)
                .exercicioId(1L)
                .respostaUsuario("Olá")
                .correta(true)
                .nota(BigDecimal.TEN)
                .tempoRespostaSegundos(15)
                .build();

        entity = Resposta.builder()
                .id(1L)
                .usuarioId(usuarioId)
                .exercicioId(1L)
                .respostaUsuario("Olá")
                .correta(true)
                .nota(BigDecimal.TEN)
                .tempoRespostaSegundos(15)
                .respondidoEm(LocalDateTime.now())
                .build();

        response = RespostaResponse.builder()
                .id(1L)
                .usuarioId(usuarioId)
                .exercicioId(1L)
                .respostaUsuario("Olá")
                .correta(true)
                .nota(BigDecimal.TEN)
                .tempoRespostaSegundos(15)
                .respondidoEm(LocalDateTime.now())
                .build();
    }

    private Exercicio exercicio() {
        Conteudo c = Conteudo.builder().id(5L).tipo(TipoConteudo.PALAVRA).hanzi("你好").pinyin("nǐ hǎo").traducao("Olá").build();
        return Exercicio.builder().id(1L).conteudo(c).respostaEsperada("Olá").build();
    }

    @Test
    @DisplayName("Deve registrar resposta, validar no servidor e criar a revisão com snapshot T0")
    void deveRegistrarResposta() {
        when(usuarioRepository.existsById(usuarioId)).thenReturn(true);
        when(exercicioRepository.findById(1L)).thenReturn(Optional.of(exercicio()));
        when(revisaoRepository.findByUsuarioIdAndConteudoId(usuarioId, 5L)).thenReturn(Optional.empty());
        when(mapper.toEntity(request)).thenReturn(entity);
        when(repository.save(any(Resposta.class))).thenReturn(entity);
        when(mapper.toResponse(entity)).thenReturn(response);

        RespostaResponse resultado = service.registrar(request);

        assertThat(resultado).isNotNull();
        assertThat(resultado.getCorreta()).isTrue();
        verify(repository, times(1)).save(any(Resposta.class));

        ArgumentCaptor<Revisao> cap = ArgumentCaptor.forClass(Revisao.class);
        verify(revisaoRepository).save(cap.capture());
        Revisao r = cap.getValue();
        // FSRS-4.5: primeiro acerto ⇒ S₀(Good) = 3,7145 ⇒ intervalo de 2 dias (retenção-alvo 95%)
        assertThat(r.getEstabilidade()).isEqualTo(3.7145);
        assertThat(r.getIntervaloDias()).isEqualTo(2);
        assertThat(r.getRepeticoes()).isEqualTo(1);
        assertThat(r.getLapsos()).isZero();
        assertThat(r.getProximaRevisao()).isEqualTo(LocalDate.now().plusDays(2));
        assertThat(r.getScoreInicial()).isZero();
        assertThat(r.getFaixaInicial()).isEqualTo("BAIXA");
        assertThat(r.getDataSnapshot()).isNotNull();
    }

    @Test
    @DisplayName("Resposta errada em revisão existente: estabilidade pós-lapso do FSRS, lapso +1, repetições zeradas")
    void deveAtualizarRevisaoExistenteComErro() {
        Revisao existente = Revisao.builder().id(9L).usuarioId(usuarioId).conteudoId(5L)
                .intervaloDias(6).facilidade(new BigDecimal("2.50")).repeticoes(3).lapsos(0).build();
        request.setRespostaUsuario("Tchau");
        when(usuarioRepository.existsById(usuarioId)).thenReturn(true);
        when(exercicioRepository.findById(1L)).thenReturn(Optional.of(exercicio()));
        when(revisaoRepository.findByUsuarioIdAndConteudoId(usuarioId, 5L)).thenReturn(Optional.of(existente));
        when(mapper.toEntity(request)).thenReturn(entity);
        when(repository.save(any(Resposta.class))).thenReturn(entity);
        when(mapper.toResponse(entity)).thenReturn(response);

        service.registrar(request);

        assertThat(request.getCorreta()).isFalse();   // validação no servidor sobrescreve o cliente
        // Intervalo 6 ⇒ S ≈ 13,03, D = 5,1618, R = 1 ⇒ S'f = 2,1072·D^−0,0793·((S+1)^0,3246 − 1) ≈ 2,51 ⇒ 1 dia
        assertThat(existente.getEstabilidade()).isCloseTo(2.510, within(0.01));
        assertThat(existente.getIntervaloDias()).isEqualTo(1);
        assertThat(existente.getLapsos()).isEqualTo(1);
        assertThat(existente.getRepeticoes()).isZero();
    }

    @Test
    @DisplayName("Deve calcular desempenho do usuário")
    void deveCalcularDesempenho() {
        when(usuarioRepository.existsById(usuarioId)).thenReturn(true);
        when(repository.countByUsuarioId(usuarioId)).thenReturn(10L);
        when(repository.countAcertosByUsuarioId(usuarioId)).thenReturn(7L);
        when(repository.countErrosByUsuarioId(usuarioId)).thenReturn(3L);

        DesempenhoResponse resultado = service.calcularDesempenho(usuarioId);

        assertThat(resultado).isNotNull();
        assertThat(resultado.getTotalRespostas()).isEqualTo(10L);
        assertThat(resultado.getTotalAcertos()).isEqualTo(7L);
        assertThat(resultado.getTotalErros()).isEqualTo(3L);
        assertThat(resultado.getTaxaAcerto()).isEqualByComparingTo(new BigDecimal("70.00"));
    }
}
