package com.tcc.mandarim.service;

import com.tcc.mandarim.dto.request.RegistrarRespostaRevisaoRequest;
import com.tcc.mandarim.dto.response.IndicadoresRevisaoResponse;
import com.tcc.mandarim.dto.response.RevisaoInteligenteResponse;
import com.tcc.mandarim.entity.Conteudo;
import com.tcc.mandarim.entity.Exercicio;
import com.tcc.mandarim.entity.Resposta;
import com.tcc.mandarim.entity.Revisao;
import com.tcc.mandarim.entity.enums.TipoConteudo;
import com.tcc.mandarim.repository.ConteudoRepository;
import com.tcc.mandarim.repository.ExercicioRepository;
import com.tcc.mandarim.repository.RespostaRepository;
import com.tcc.mandarim.repository.RevisaoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Testes de integração das fórmulas com o serviço de revisões inteligentes
 * (repositórios simulados com Mockito; datas relativas a hoje).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("RevisaoInteligenteService")
class RevisaoInteligenteServiceTest {

    @Mock private RevisaoRepository revisaoRepository;
    @Mock private RespostaRepository respostaRepository;
    @Mock private ConteudoRepository conteudoRepository;
    @Mock private ExercicioRepository exercicioRepository;
    @Mock private com.tcc.mandarim.repository.ExperimentoItemRepository experimentoItemRepository;

    @InjectMocks private RevisaoInteligenteService service;

    private final LocalDate hoje = LocalDate.now();
    private Conteudo c1;
    private Conteudo c2;

    @BeforeEach
    void setUp() {
        c1 = Conteudo.builder().id(1L).tipo(TipoConteudo.PALAVRA).hanzi("你好").pinyin("nǐ hǎo").traducao("olá").build();
        c2 = Conteudo.builder().id(2L).tipo(TipoConteudo.PALAVRA).hanzi("谢谢").pinyin("xièxie").traducao("obrigado").build();
        when(exercicioRepository.findByConteudoId(1L)).thenReturn(List.of(Exercicio.builder().id(11L).conteudo(c1).build()));
        when(exercicioRepository.findByConteudoId(2L)).thenReturn(List.of(Exercicio.builder().id(22L).conteudo(c2).build()));
        when(conteudoRepository.findById(1L)).thenReturn(Optional.of(c1));
        when(conteudoRepository.findById(2L)).thenReturn(Optional.of(c2));
    }

    private Revisao revisao(long id, UUID u, Conteudo c, int diasAteProxima, int intervalo, int rep, int lapsos) {
        return Revisao.builder().id(id).usuarioId(u).conteudoId(c.getId()).conteudo(c)
                .ultimaRevisao(LocalDateTime.now().minusDays(Math.max(0, intervalo - diasAteProxima)))
                .proximaRevisao(hoje.plusDays(diasAteProxima))
                .intervaloDias(intervalo).facilidade(new BigDecimal("2.50"))
                .repeticoes(rep).lapsos(lapsos).build();
    }

    private static List<Resposta> respostas(UUID u, long exercicioId, int acertos, int erros, int tempo) {
        List<Resposta> l = new ArrayList<>();
        for (int i = 0; i < acertos; i++) l.add(Resposta.builder().usuarioId(u).exercicioId(exercicioId).correta(true).tempoRespostaSegundos(tempo).respondidoEm(LocalDateTime.now()).build());
        for (int i = 0; i < erros; i++) l.add(Resposta.builder().usuarioId(u).exercicioId(exercicioId).correta(false).tempoRespostaSegundos(tempo).respondidoEm(LocalDateTime.now()).build());
        return l;
    }

    @Test
    @DisplayName("Cenário 7: históricos individuais diferentes ⇒ priorizações diferentes")
    void cenario7_historicosDistintos() {
        UUID ana = UUID.randomUUID();
        UUID bruno = UUID.randomUUID();

        // Ana: dificuldade em 你好 (vencida, 2 lapsos, 2/6 acertos); 谢谢 bem consolidado
        when(revisaoRepository.findByUsuarioId(ana)).thenReturn(List.of(
                revisao(1, ana, c1, -1, 2, 0, 2), revisao(2, ana, c2, 6, 8, 4, 0)));
        List<Resposta> ra = new ArrayList<>(respostas(ana, 11L, 2, 4, 12));
        ra.addAll(respostas(ana, 22L, 5, 0, 4));
        when(respostaRepository.findByUsuarioId(ana)).thenReturn(ra);

        // Bruno: o inverso
        when(revisaoRepository.findByUsuarioId(bruno)).thenReturn(List.of(
                revisao(3, bruno, c1, 6, 8, 4, 0), revisao(4, bruno, c2, -1, 2, 0, 2)));
        List<Resposta> rb = new ArrayList<>(respostas(bruno, 11L, 5, 0, 4));
        rb.addAll(respostas(bruno, 22L, 2, 4, 12));
        when(respostaRepository.findByUsuarioId(bruno)).thenReturn(rb);

        List<RevisaoInteligenteResponse> la = service.buscarRevisoesInteligentes(ana);
        List<RevisaoInteligenteResponse> lb = service.buscarRevisoesInteligentes(bruno);

        assertThat(la.get(0).getHanzi()).isEqualTo("你好");
        assertThat(lb.get(0).getHanzi()).isEqualTo("谢谢");
        // 你好: intervalo 2 ⇒ S ≈ 4,34 (estado convertido), 3 dias desde a revisão ⇒ R ≈ 0,928 ⇒ risco 7 ⇒ MÉDIA
        assertThat(la.get(0).getScorePrioridade()).isEqualTo(7);
        assertThat(la.get(0).getPrioridade()).isEqualTo("MEDIA");
        // 谢谢: intervalo 8 ⇒ S ≈ 17,37, 2 dias ⇒ R ≈ 0,987 ⇒ risco 1 ⇒ BAIXA
        assertThat(la.get(1).getScorePrioridade()).isEqualTo(1);
        assertThat(la.get(1).getPrioridade()).isEqualTo("BAIXA");
        assertThat(la.get(0).getMotivo()).contains("vencido").contains("70%").contains("2 vezes");
    }

    @Test
    @DisplayName("Indicadores: retenção, críticos, pendentes e índice coerentes com as fórmulas")
    void indicadores() {
        UUID u = UUID.randomUUID();
        when(revisaoRepository.findByUsuarioId(u)).thenReturn(List.of(
                revisao(1, u, c1, -1, 2, 0, 2),     // pendente e crítico
                revisao(2, u, c2, 6, 8, 4, 0)));    // dominado
        List<Resposta> r = new ArrayList<>(respostas(u, 11L, 1, 1, 10));
        r.addAll(respostas(u, 22L, 2, 0, 5));
        when(respostaRepository.findByUsuarioId(u)).thenReturn(r);
        when(exercicioRepository.findById(any())).thenReturn(Optional.empty());

        IndicadoresRevisaoResponse ind = service.calcularIndicadores(u);

        assertThat(ind.getRevisoesPendentes()).isEqualTo(1);
        assertThat(ind.getConteudosCriticos()).isEqualTo(1);
        assertThat(ind.getConteudosDominados()).isEqualTo(1);
        assertThat(ind.getTaxaRetencao()).isEqualTo(50.0);
        assertThat(ind.getTaxaAcertoRevisoes()).isEqualTo(75.0);
        // Retenção estimada = 100·(0,9277 + 0,9868)/2 ≈ 95,7
        assertThat(ind.getIndiceAprendizagem()).isCloseTo(95.7, within(0.05));
        assertThat(ind.getIndiceRotulo()).isEqualTo("Excelente");
    }

    @Test
    @DisplayName("Registrar resposta aplica a regra única e devolve o score recalculado (não fixo)")
    void registrarRespostaUsaRegraUnica() {
        UUID u = UUID.randomUUID();
        Revisao rev = revisao(1, u, c1, 0, 4, 2, 0);
        when(revisaoRepository.findById(1L)).thenReturn(Optional.of(rev));
        when(respostaRepository.findByUsuarioId(u)).thenReturn(respostas(u, 11L, 3, 0, 4));

        RevisaoInteligenteResponse resp = service.registrarResposta(RegistrarRespostaRevisaoRequest.builder()
                .usuarioId(u).revisaoId(1L).respostaUsuario("olá").tempoRespostaSegundos(3).build());

        // Intervalo 4 ⇒ S ≈ 8,685; acerto no dia agendado (R = 0,95) ⇒ S' ≈ 19,21 ⇒ intervalo de 9 dias (FSRS-4.5)
        assertThat(rev.getEstabilidade()).isCloseTo(19.207, within(0.02));
        assertThat(rev.getIntervaloDias()).isEqualTo(9);
        assertThat(rev.getProximaRevisao()).isEqualTo(hoje.plusDays(9));
        assertThat(resp.getScorePrioridade()).isZero();             // recém-revisado: R = 1
        assertThat(resp.getPrioridade()).isEqualTo("BAIXA");
    }
}
