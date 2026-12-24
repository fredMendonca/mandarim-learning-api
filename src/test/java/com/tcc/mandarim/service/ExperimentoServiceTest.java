package com.tcc.mandarim.service;

import com.tcc.mandarim.dto.request.ExperimentoRequests;
import com.tcc.mandarim.entity.*;
import com.tcc.mandarim.entity.enums.CondicaoExperimento;
import com.tcc.mandarim.entity.enums.FaseExperimento;
import com.tcc.mandarim.entity.enums.TipoConteudo;
import com.tcc.mandarim.exception.BusinessException;
import com.tcc.mandarim.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ExperimentoService (crossover)")
class ExperimentoServiceTest {

    @Mock private ExperimentoRepository experimentoRepository;
    @Mock private ExperimentoItemRepository itemRepository;
    @Mock private ExperimentoParticipanteRepository participanteRepository;
    @Mock private ExperimentoTesteRepository testeRepository;
    @Mock private ExperimentoEstudoRepository estudoRepository;
    @Mock private ConteudoRepository conteudoRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private RevisaoRepository revisaoRepository;

    @InjectMocks private ExperimentoService service;

    private final UUID usuario = UUID.randomUUID();
    private Experimento exp;
    private ExperimentoParticipante part;
    private final List<ExperimentoItem> itensX = new ArrayList<>();
    private final List<ExperimentoItem> itensY = new ArrayList<>();
    private final List<ExperimentoEstudo> estudos = new ArrayList<>();
    private final List<Revisao> revisoes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        exp = Experimento.builder().id(1L).nome("Teste").fase(FaseExperimento.ESTUDO).semente(1L)
                .palavrasPorLista(3).build();
        part = ExperimentoParticipante.builder().id(10L).experimentoId(1L).usuarioId(usuario)
                .codigo("P01").listaAdaptativa("X").build();
        for (long i = 1; i <= 6; i++) {
            String lista = i <= 3 ? "X" : "Y";
            ExperimentoItem it = ExperimentoItem.builder().id(100 + i).experimentoId(1L).conteudoId(i)
                    .lista(lista).ordem((int) (i <= 3 ? i : i - 3)).par((int) (i <= 3 ? i : i - 3)).build();
            (i <= 3 ? itensX : itensY).add(it);
            Conteudo c = Conteudo.builder().id(i).tipo(TipoConteudo.PALAVRA).hanzi("字" + i).pinyin("zi")
                    .traducao("palavra" + i).build();
            when(conteudoRepository.findById(i)).thenReturn(Optional.of(c));
            when(itemRepository.findByExperimentoIdAndConteudoId(1L, i)).thenReturn(Optional.of(it));
        }
        List<ExperimentoItem> todos = new ArrayList<>(itensX);
        todos.addAll(itensY);
        when(experimentoRepository.findByFaseNot(FaseExperimento.ENCERRADO)).thenAnswer(inv -> List.of(exp));
        when(experimentoRepository.findById(1L)).thenAnswer(inv -> Optional.of(exp));
        when(participanteRepository.findByExperimentoIdAndUsuarioId(1L, usuario)).thenReturn(Optional.of(part));
        when(participanteRepository.findByExperimentoIdOrderByCodigoAsc(1L)).thenReturn(List.of(part));
        when(itemRepository.findByExperimentoIdAndListaOrderByOrdemAsc(1L, "X")).thenReturn(itensX);
        when(itemRepository.findByExperimentoIdAndListaOrderByOrdemAsc(1L, "Y")).thenReturn(itensY);
        when(itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(1L)).thenReturn(todos);
        when(estudoRepository.findByParticipanteId(10L)).thenAnswer(inv -> estudos);
        when(revisaoRepository.findByUsuarioId(usuario)).thenAnswer(inv -> revisoes);
    }

    private ExperimentoEstudo estudo(long conteudoId, CondicaoExperimento c, LocalDateTime quando) {
        return ExperimentoEstudo.builder().participanteId(10L).conteudoId(conteudoId).condicao(c)
                .correta(true).respondidoEm(quando).build();
    }

    private Revisao revisao(long conteudoId, LocalDate proxima) {
        return Revisao.builder().usuarioId(usuario).conteudoId(conteudoId).intervaloDias(1)
                .ultimaRevisao(proxima.minusDays(1).atStartOfDay()).proximaRevisao(proxima).build();
    }

    // ─── Condição CONTROLE ──────────────────────────────────────────────────

    @Test
    @DisplayName("CONTROLE: todos os itens em ordem fixa, menos os já estudados hoje")
    void controleOrdemFixa() {
        estudos.add(estudo(5L, CondicaoExperimento.CONTROLE, LocalDateTime.now()));
        estudos.add(estudo(4L, CondicaoExperimento.CONTROLE, LocalDateTime.now().minusDays(1))); // ontem não conta

        assertThat(service.pendentesEstudo(exp, part, "Y")).containsExactly(4L, 6L);
    }

    @Test
    @DisplayName("CONTROLE: responder não cria nem altera revisão espaçada")
    void controleSemAgendamento() {
        var fb = service.responderEstudo(usuario, 2, new ExperimentoRequests.Responder(4L, "palavra4", 3));

        assertThat(fb.correta()).isTrue();
        assertThat(fb.traducao()).isEqualTo("palavra4");
        verify(revisaoRepository, never()).save(any());
        ArgumentCaptor<ExperimentoEstudo> cap = ArgumentCaptor.forClass(ExperimentoEstudo.class);
        verify(estudoRepository).save(cap.capture());
        assertThat(cap.getValue().getCondicao()).isEqualTo(CondicaoExperimento.CONTROLE);
    }

    // ─── Condição ADAPTATIVA ────────────────────────────────────────────────

    @Test
    @DisplayName("ADAPTATIVA: vencidos primeiro, depois novos; agendados no futuro ficam de fora")
    void adaptativaAgenda() {
        revisoes.add(revisao(1L, LocalDate.now().plusDays(3))); // futuro
        revisoes.add(revisao(2L, LocalDate.now()));             // vence hoje
        // item 3 sem revisão ⇒ novo

        assertThat(service.pendentesEstudo(exp, part, "X")).containsExactly(2L, 3L);
    }

    @Test
    @DisplayName("ADAPTATIVA: primeira resposta cria a revisão com a regra única de agendamento")
    void adaptativaCriaRevisao() {
        when(revisaoRepository.findByUsuarioIdAndConteudoId(usuario, 1L)).thenReturn(Optional.empty());

        var fb = service.responderEstudo(usuario, 1, new ExperimentoRequests.Responder(1L, "errado", 4));

        assertThat(fb.correta()).isFalse();
        ArgumentCaptor<Revisao> cap = ArgumentCaptor.forClass(Revisao.class);
        verify(revisaoRepository).save(cap.capture());
        assertThat(cap.getValue().getConteudoId()).isEqualTo(1L);
        assertThat(cap.getValue().getProximaRevisao()).isAfter(LocalDate.now());
    }

    @Test
    @DisplayName("estudo: item fora da sessão do dia é rejeitado; estudo só na fase ESTUDO")
    void estudoGuardas() {
        revisoes.add(revisao(1L, LocalDate.now().plusDays(2)));
        assertThatThrownBy(() -> service.responderEstudo(usuario, 1, new ExperimentoRequests.Responder(1L, "x", 1)))
                .isInstanceOf(BusinessException.class);
        // Item da lista Y enviado no bloco 1
        assertThatThrownBy(() -> service.responderEstudo(usuario, 1, new ExperimentoRequests.Responder(4L, "x", 1)))
                .isInstanceOf(BusinessException.class);

        exp.setFase(FaseExperimento.POS);
        assertThatThrownBy(() -> service.proximoItemEstudo(usuario, 1)).isInstanceOf(BusinessException.class);
    }

    // ─── Testes ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("teste: grava a correção sem devolvê-la e rejeita resposta repetida")
    void testeSemFeedback() {
        exp.setFase(FaseExperimento.PRE);
        when(testeRepository.findByParticipanteIdAndFase(10L, FaseExperimento.PRE)).thenReturn(List.of(
                ExperimentoTeste.builder().conteudoId(3L).fase(FaseExperimento.PRE).correta(true).build()));

        var r = service.responderTeste(usuario, new ExperimentoRequests.Responder(3L, "palavra3", 2));
        assertThat(r.restantes()).isEqualTo(5);
        ArgumentCaptor<ExperimentoTeste> cap = ArgumentCaptor.forClass(ExperimentoTeste.class);
        verify(testeRepository).save(cap.capture());
        assertThat(cap.getValue().getCorreta()).isTrue();
        assertThat(cap.getValue().getFase()).isEqualTo(FaseExperimento.PRE);

        when(testeRepository.existsByParticipanteIdAndConteudoIdAndFase(10L, 3L, FaseExperimento.PRE)).thenReturn(true);
        assertThatThrownBy(() -> service.responderTeste(usuario, new ExperimentoRequests.Responder(3L, "x", 1)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("teste: só aceita respostas em fase de teste")
    void testeForaDaFase() {
        assertThatThrownBy(() -> service.responderTeste(usuario, new ExperimentoRequests.Responder(1L, "x", 1)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("teste: próximo item percorre os 6 itens das duas listas")
    void proximoItemTeste() {
        exp.setFase(FaseExperimento.POS);
        when(testeRepository.findByParticipanteIdAndFase(10L, FaseExperimento.POS)).thenReturn(List.of());
        var item = service.proximoItemTeste(usuario);
        assertThat(item).isPresent();
        assertThat(item.get().total()).isEqualTo(6);
        assertThat(item.get().indice()).isEqualTo(1);
    }

    @Test
    @DisplayName("PRE: quem concluiu o próprio pré-teste já pode estudar; quem não concluiu, não")
    void preConcluidoLiberaEstudo() {
        exp.setFase(FaseExperimento.PRE);
        when(testeRepository.findByParticipanteIdAndFase(10L, FaseExperimento.PRE)).thenReturn(List.of());
        assertThatThrownBy(() -> service.proximoItemEstudo(usuario, 1)).isInstanceOf(BusinessException.class);

        List<ExperimentoTeste> completos = new ArrayList<>();
        for (long i = 1; i <= 6; i++) {
            completos.add(ExperimentoTeste.builder().conteudoId(i).fase(FaseExperimento.PRE).correta(false).build());
        }
        when(testeRepository.findByParticipanteIdAndFase(10L, FaseExperimento.PRE)).thenReturn(completos);

        assertThat(service.faseEfetiva(exp, part)).isEqualTo(FaseExperimento.ESTUDO);
        assertThat(service.proximoItemEstudo(usuario, 1)).isPresent();
        var meu = service.meuExperimento(usuario);
        assertThat(meu.fase()).isEqualTo("ESTUDO");
        assertThat(meu.bloco1RestantesHoje()).isEqualTo(3);
    }

    // ─── Fases e criação ────────────────────────────────────────────────────

    @Test
    @DisplayName("avançar fase: bloqueia saída do teste incompleto, salvo com forcar=true")
    void avancarFase() {
        exp.setFase(FaseExperimento.PRE);
        when(testeRepository.findByParticipanteIdAndFase(anyLong(), any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.avancarFase(1L, false))
                .isInstanceOf(BusinessException.class).hasMessageContaining("P01");

        var r = service.avancarFase(1L, true);
        assertThat(r.fase()).isEqualTo("ESTUDO");
    }

    @Test
    @DisplayName("criar: rejeita novo experimento quando já há um em andamento")
    void criarComAtivo() {
        var req = new ExperimentoRequests.CriarExperimento("Novo", 20, 10, 7,
                List.of(UUID.randomUUID(), UUID.randomUUID()), null);
        assertThatThrownBy(() -> service.criar(req)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("percentual: null quando o teste da lista está incompleto")
    void percentualIncompleto() {
        Map<Long, String> listaDe = Map.of(1L, "X", 2L, "X", 3L, "X");
        List<ExperimentoTeste> t = List.of(
                ExperimentoTeste.builder().conteudoId(1L).fase(FaseExperimento.POS).correta(true).build(),
                ExperimentoTeste.builder().conteudoId(2L).fase(FaseExperimento.POS).correta(false).build());
        assertThat(ExperimentoService.percentual(t, listaDe, "X", FaseExperimento.POS, 3L)).isNull();

        List<ExperimentoTeste> completo = new ArrayList<>(t);
        completo.add(ExperimentoTeste.builder().conteudoId(3L).fase(FaseExperimento.POS).correta(true).build());
        assertThat(ExperimentoService.percentual(completo, listaDe, "X", FaseExperimento.POS, 3L)).isEqualTo(66.7);
    }
}
