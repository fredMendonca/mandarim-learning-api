package com.tcc.mandarim.service;

import com.tcc.mandarim.analytics.FormulasAprendizagem;
import com.tcc.mandarim.analytics.RevisaoEspacada;
import com.tcc.mandarim.analytics.SorteioExperimento;
import com.tcc.mandarim.analytics.TestePermutacaoPareado;
import com.tcc.mandarim.dto.request.ExperimentoRequests;
import com.tcc.mandarim.dto.response.ExperimentoDtos;
import com.tcc.mandarim.entity.*;
import com.tcc.mandarim.entity.enums.CondicaoExperimento;
import com.tcc.mandarim.entity.enums.FaseExperimento;
import com.tcc.mandarim.entity.enums.Role;
import com.tcc.mandarim.exception.BusinessException;
import com.tcc.mandarim.exception.ResourceNotFoundException;
import com.tcc.mandarim.repository.*;
import com.tcc.mandarim.util.RespostaValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Experimento intrassujeito contrabalanceado (crossover).
 *
 * <p>Cada participante estuda a lista X e a lista Y; uma na condição ADAPTATIVA
 * (revisão espaçada com priorização por score — o algoritmo da plataforma) e a
 * outra na condição CONTROLE (todos os itens, em ordem fixa, uma vez por dia).
 * As duas condições recebem o mesmo feedback no estudo e são medidas pelo mesmo
 * instrumento: testes PRE, POS e RETENCAO com os 2n itens embaralhados e sem
 * feedback. Assim, a diferença entre condições não depende de grupos nem de
 * formas de medição distintas.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExperimentoService {

    private final ExperimentoRepository experimentoRepository;
    private final ExperimentoItemRepository itemRepository;
    private final ExperimentoParticipanteRepository participanteRepository;
    private final ExperimentoTesteRepository testeRepository;
    private final ExperimentoEstudoRepository estudoRepository;
    private final ConteudoRepository conteudoRepository;
    private final UsuarioRepository usuarioRepository;
    private final RevisaoRepository revisaoRepository;

    // ═════════════════════════════ Administração ═════════════════════════════

    @Transactional
    public ExperimentoDtos.Detalhe criar(ExperimentoRequests.CriarExperimento req) {
        if (!experimentoRepository.findByFaseNot(FaseExperimento.ENCERRADO).isEmpty()) {
            throw new BusinessException("Já existe um experimento em andamento. Encerre-o antes de criar outro.");
        }
        for (UUID id : req.usuarioIds()) {
            Usuario u = usuarioRepository.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário", id));
            if (u.getRole() != Role.ALUNO) {
                throw new BusinessException("Somente usuários ALUNO podem participar: " + u.getNome());
            }
        }

        long semente = req.semente() != null ? req.semente() : (new SecureRandom().nextLong() & Long.MAX_VALUE);
        List<Conteudo> candidatos = conteudoRepository.findAllById(experimentoRepository.findConteudosIneditos());

        List<SorteioExperimento.ItemSorteado> sorteados;
        List<SorteioExperimento.Atribuicao> atribuicoes;
        try {
            sorteados = SorteioExperimento.sortearListas(candidatos, req.palavrasPorLista(), semente);
            atribuicoes = SorteioExperimento.contrabalancear(req.usuarioIds(), semente);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }

        LocalDateTime agora = LocalDateTime.now();
        Experimento exp = experimentoRepository.save(Experimento.builder()
                .nome(req.nome().trim())
                .palavrasPorLista(req.palavrasPorLista())
                .diasEstudo(req.diasEstudo())
                .diasRetencao(req.diasRetencao())
                .semente(semente)
                .fase(FaseExperimento.PREPARACAO)
                .criadoEm(agora)
                .faseAlteradaEm(agora)
                .build());

        itemRepository.saveAll(sorteados.stream().map(s -> ExperimentoItem.builder()
                .experimentoId(exp.getId())
                .conteudoId(s.conteudoId())
                .lista(s.lista())
                .ordem(s.ordem())
                .par(s.par())
                .build()).toList());

        participanteRepository.saveAll(atribuicoes.stream().map(a -> ExperimentoParticipante.builder()
                .experimentoId(exp.getId())
                .usuarioId(a.usuarioId())
                .codigo(a.codigo())
                .listaAdaptativa(a.listaAdaptativa())
                .criadoEm(agora)
                .build()).toList());

        log.info("[Experimento] Criado id={} com {} participantes, {} itens (semente={})",
                exp.getId(), atribuicoes.size(), sorteados.size(), semente);
        return detalhe(exp.getId());
    }

    @Transactional(readOnly = true)
    public List<ExperimentoDtos.Resumo> listar() {
        return experimentoRepository.findAllByOrderByCriadoEmDesc().stream().map(this::resumo).toList();
    }

    @Transactional(readOnly = true)
    public ExperimentoDtos.Detalhe detalhe(Long experimentoId) {
        Experimento exp = buscar(experimentoId);
        List<ExperimentoItem> itens = itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(exp.getId());
        Map<Long, Conteudo> conteudos = conteudosDe(itens);

        List<ExperimentoDtos.Item> itensDto = itens.stream().map(i -> {
            Conteudo c = conteudos.get(i.getConteudoId());
            return new ExperimentoDtos.Item(i.getConteudoId(), c != null ? c.getHanzi() : null,
                    c != null ? c.getPinyin() : null, c != null ? c.getTraducao() : null,
                    i.getLista(), i.getOrdem(), i.getPar());
        }).toList();

        List<ExperimentoParticipante> parts = participanteRepository.findByExperimentoIdOrderByCodigoAsc(exp.getId());
        Set<Long> ids = parts.stream().map(ExperimentoParticipante::getId).collect(Collectors.toSet());
        Map<Long, List<ExperimentoTeste>> testes = testeRepository.findByParticipanteIdIn(ids).stream()
                .collect(Collectors.groupingBy(ExperimentoTeste::getParticipanteId));
        Map<Long, List<ExperimentoEstudo>> estudos = estudoRepository.findByParticipanteIdIn(ids).stream()
                .collect(Collectors.groupingBy(ExperimentoEstudo::getParticipanteId));

        List<ExperimentoDtos.Participante> partsDto = parts.stream().map(p -> {
            Usuario u = usuarioRepository.findById(p.getUsuarioId()).orElse(null);
            List<ExperimentoTeste> t = testes.getOrDefault(p.getId(), List.of());
            List<ExperimentoEstudo> e = estudos.getOrDefault(p.getId(), List.of());
            return new ExperimentoDtos.Participante(p.getId(), p.getCodigo(), p.getUsuarioId(),
                    u != null ? u.getNome() : null, u != null ? u.getEmail() : null,
                    p.getListaAdaptativa(), sequencia(p), itens.size(),
                    contarFase(t, FaseExperimento.PRE), contarFase(t, FaseExperimento.POS),
                    contarFase(t, FaseExperimento.RETENCAO),
                    (int) e.stream().filter(x -> x.getCondicao() == CondicaoExperimento.ADAPTATIVA).count(),
                    (int) e.stream().filter(x -> x.getCondicao() == CondicaoExperimento.CONTROLE).count(),
                    (int) e.stream().map(x -> x.getRespondidoEm().toLocalDate()).distinct().count(),
                    e.stream().map(ExperimentoEstudo::getRespondidoEm).max(Comparator.naturalOrder()).orElse(null));
        }).toList();

        return new ExperimentoDtos.Detalhe(resumo(exp), itensDto, partsDto);
    }

    /**
     * Abre a próxima fase. Ao sair de uma fase de teste, exige que todos tenham
     * concluído o teste, salvo quando {@code forcar} = true (ex.: desistência).
     */
    @Transactional
    public ExperimentoDtos.Resumo avancarFase(Long experimentoId, boolean forcar) {
        Experimento exp = buscar(experimentoId);
        if (exp.getFase() == FaseExperimento.ENCERRADO) {
            throw new BusinessException("O experimento já está encerrado.");
        }
        if (exp.getFase().isTeste() && !forcar) {
            int total = itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(exp.getId()).size();
            List<String> pendentes = participanteRepository.findByExperimentoIdOrderByCodigoAsc(exp.getId()).stream()
                    .filter(p -> testeRepository.findByParticipanteIdAndFase(p.getId(), exp.getFase()).size() < total)
                    .map(ExperimentoParticipante::getCodigo)
                    .toList();
            if (!pendentes.isEmpty()) {
                throw new BusinessException("Participantes sem o teste " + exp.getFase() + " completo: "
                        + String.join(", ", pendentes) + ". Confirme para avançar mesmo assim.");
            }
        }
        FaseExperimento anterior = exp.getFase();
        exp.setFase(anterior.proxima());
        exp.setFaseAlteradaEm(LocalDateTime.now());
        experimentoRepository.save(exp);
        log.info("[Experimento] id={} fase {} -> {}", exp.getId(), anterior, exp.getFase());
        return resumo(exp);
    }

    @Transactional(readOnly = true)
    public ExperimentoDtos.Analise analisar(Long experimentoId) {
        Experimento exp = buscar(experimentoId);
        List<ExperimentoItem> itens = itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(exp.getId());
        Map<Long, String> listaDe = itens.stream()
                .collect(Collectors.toMap(ExperimentoItem::getConteudoId, ExperimentoItem::getLista));
        Map<String, Long> tamanho = itens.stream()
                .collect(Collectors.groupingBy(ExperimentoItem::getLista, Collectors.counting()));

        List<ExperimentoDtos.LinhaResultado> linhas = new ArrayList<>();
        for (ExperimentoParticipante p : participanteRepository.findByExperimentoIdOrderByCodigoAsc(exp.getId())) {
            List<ExperimentoTeste> t = testeRepository.findByParticipanteId(p.getId());
            String la = p.listaDaCondicao(CondicaoExperimento.ADAPTATIVA);
            String lc = p.listaDaCondicao(CondicaoExperimento.CONTROLE);
            linhas.add(new ExperimentoDtos.LinhaResultado(p.getCodigo(), p.getListaAdaptativa(),
                    percentual(t, listaDe, la, FaseExperimento.PRE, tamanho.get(la)),
                    percentual(t, listaDe, la, FaseExperimento.POS, tamanho.get(la)),
                    percentual(t, listaDe, la, FaseExperimento.RETENCAO, tamanho.get(la)),
                    percentual(t, listaDe, lc, FaseExperimento.PRE, tamanho.get(lc)),
                    percentual(t, listaDe, lc, FaseExperimento.POS, tamanho.get(lc)),
                    percentual(t, listaDe, lc, FaseExperimento.RETENCAO, tamanho.get(lc))));
        }

        List<ExperimentoDtos.Comparacao> comparacoes = new ArrayList<>();
        comparar(comparacoes, linhas, "GANHO_POS", "Pós-teste − pré-teste (p.p.)",
                l -> dif(l.posAdaptativa(), l.preAdaptativa()), l -> dif(l.posControle(), l.preControle()));
        comparar(comparacoes, linhas, "GANHO_RETENCAO", "Retenção − pré-teste (p.p.)",
                l -> dif(l.retencaoAdaptativa(), l.preAdaptativa()), l -> dif(l.retencaoControle(), l.preControle()));
        comparar(comparacoes, linhas, "POS", "Acerto no pós-teste (%)",
                ExperimentoDtos.LinhaResultado::posAdaptativa, ExperimentoDtos.LinhaResultado::posControle);
        comparar(comparacoes, linhas, "RETENCAO", "Acerto no teste de retenção (%)",
                ExperimentoDtos.LinhaResultado::retencaoAdaptativa, ExperimentoDtos.LinhaResultado::retencaoControle);

        String obs = "Diferença = adaptativa − controle, por participante. Teste de permutação exato pareado "
                + "(inversão de sinais), bilateral; d_z = média/desvio das diferenças. Com n = 6 o menor "
                + "valor-p possível é 2/64 ≈ 0,031: resultados exploratórios. Só entram participantes "
                + "com os dois testes completos na medida.";
        return new ExperimentoDtos.Analise(resumo(exp), linhas, comparacoes, obs);
    }

    @Transactional(readOnly = true)
    public String exportarCsvTestes(Long experimentoId) {
        Experimento exp = buscar(experimentoId);
        Map<Long, ExperimentoItem> itens = itensPorConteudo(exp.getId());
        Map<Long, Conteudo> conteudos = conteudosDe(itens.values());
        StringBuilder sb = new StringBuilder(
                "experimento;participante;lista_adaptativa;fase;conteudo_id;hanzi;traducao_esperada;lista;par;"
                        + "condicao;resposta;correta;tempo_segundos;respondido_em\n");
        for (ExperimentoParticipante p : participanteRepository.findByExperimentoIdOrderByCodigoAsc(exp.getId())) {
            List<ExperimentoTeste> testes = new ArrayList<>(testeRepository.findByParticipanteId(p.getId()));
            testes.sort(Comparator.comparing(ExperimentoTeste::getFase).thenComparing(ExperimentoTeste::getRespondidoEm));
            for (ExperimentoTeste t : testes) {
                ExperimentoItem i = itens.get(t.getConteudoId());
                Conteudo c = conteudos.get(t.getConteudoId());
                linha(sb, exp.getId(), p.getCodigo(), p.getListaAdaptativa(), t.getFase(), t.getConteudoId(),
                        c != null ? c.getHanzi() : "", c != null ? c.getTraducao() : "",
                        i != null ? i.getLista() : "", i != null ? i.getPar() : "",
                        i != null ? p.condicaoDaLista(i.getLista()) : "", t.getResposta(),
                        Boolean.TRUE.equals(t.getCorreta()) ? 1 : 0, t.getTempoSegundos(), t.getRespondidoEm());
            }
        }
        return sb.toString();
    }

    @Transactional(readOnly = true)
    public String exportarCsvEstudos(Long experimentoId) {
        Experimento exp = buscar(experimentoId);
        Map<Long, ExperimentoItem> itens = itensPorConteudo(exp.getId());
        Map<Long, Conteudo> conteudos = conteudosDe(itens.values());
        StringBuilder sb = new StringBuilder(
                "experimento;participante;lista_adaptativa;condicao;conteudo_id;hanzi;lista;resposta;correta;"
                        + "tempo_segundos;dia;respondido_em\n");
        for (ExperimentoParticipante p : participanteRepository.findByExperimentoIdOrderByCodigoAsc(exp.getId())) {
            List<ExperimentoEstudo> estudos = new ArrayList<>(estudoRepository.findByParticipanteId(p.getId()));
            estudos.sort(Comparator.comparing(ExperimentoEstudo::getRespondidoEm));
            for (ExperimentoEstudo e : estudos) {
                ExperimentoItem i = itens.get(e.getConteudoId());
                Conteudo c = conteudos.get(e.getConteudoId());
                linha(sb, exp.getId(), p.getCodigo(), p.getListaAdaptativa(), e.getCondicao(), e.getConteudoId(),
                        c != null ? c.getHanzi() : "", i != null ? i.getLista() : "", e.getResposta(),
                        Boolean.TRUE.equals(e.getCorreta()) ? 1 : 0, e.getTempoSegundos(),
                        e.getRespondidoEm().toLocalDate(), e.getRespondidoEm());
            }
        }
        return sb.toString();
    }

    // ═════════════════════════════ Participante ══════════════════════════════

    @Transactional(readOnly = true)
    public ExperimentoDtos.MeuExperimento meuExperimento(UUID usuarioId) {
        Optional<Contexto> ctx = contexto(usuarioId);
        if (ctx.isEmpty()) {
            return new ExperimentoDtos.MeuExperimento(false, null, null, null, null, 0, 0, 0, 0, null);
        }
        Experimento exp = ctx.get().exp();
        ExperimentoParticipante p = ctx.get().participante();
        FaseExperimento fase = faseEfetiva(exp, p);

        int total = itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(exp.getId()).size();
        int restantesTeste = fase.isTeste()
                ? total - testeRepository.findByParticipanteIdAndFase(p.getId(), fase).size() : 0;
        int b1 = fase == FaseExperimento.ESTUDO ? pendentesEstudo(exp, p, "X").size() : 0;
        int b2 = fase == FaseExperimento.ESTUDO ? pendentesEstudo(exp, p, "Y").size() : 0;

        String msg = switch (fase) {
            case PREPARACAO -> "O experimento ainda não começou. Aguarde a liberação do pré-teste.";
            case PRE, POS, RETENCAO -> restantesTeste > 0
                    ? "Responda a todas as palavras do teste. Não há correção nem dicas durante o teste."
                    : "Teste concluído. Obrigado! Aguarde a próxima etapa.";
            case ESTUDO -> (b1 + b2) > 0
                    ? "Estude os dois blocos hoje. Volte amanhã para a próxima sessão."
                    : "Sessão de hoje concluída nos dois blocos. Obrigado! Saia da conta (logout) para o próximo participante e volte amanhã.";
            case INTERVALO -> "Período sem estudo. Por favor, não estude estas palavras em outros materiais. "
                    + "O teste final será liberado em cerca de " + exp.getDiasRetencao() + " dia(s).";
            case ENCERRADO -> "Experimento encerrado.";
        };
        return new ExperimentoDtos.MeuExperimento(true, exp.getId(), exp.getNome(), fase.name(), p.getCodigo(),
                total, restantesTeste, b1, b2, msg);
    }

    @Transactional(readOnly = true)
    public Optional<ExperimentoDtos.ItemTeste> proximoItemTeste(UUID usuarioId) {
        Contexto ctx = exigirContexto(usuarioId);
        FaseExperimento fase = ctx.exp().getFase();
        if (!fase.isTeste()) {
            throw new BusinessException("Nenhum teste aberto no momento.");
        }
        List<Long> ordem = ordemTeste(ctx.exp(), ctx.participante(), fase);
        Set<Long> respondidos = testeRepository.findByParticipanteIdAndFase(ctx.participante().getId(), fase)
                .stream().map(ExperimentoTeste::getConteudoId).collect(Collectors.toSet());
        for (int i = 0; i < ordem.size(); i++) {
            Long id = ordem.get(i);
            if (!respondidos.contains(id)) {
                Conteudo c = conteudoRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Conteúdo", id));
                return Optional.of(new ExperimentoDtos.ItemTeste(id, c.getHanzi(), c.getPinyin(),
                        respondidos.size() + 1, ordem.size()));
            }
        }
        return Optional.empty();
    }

    /** Registra uma resposta de teste. Não devolve a correção (teste sem feedback). */
    @Transactional
    public ExperimentoDtos.TesteRegistrado responderTeste(UUID usuarioId, ExperimentoRequests.Responder req) {
        Contexto ctx = exigirContexto(usuarioId);
        FaseExperimento fase = ctx.exp().getFase();
        if (!fase.isTeste()) {
            throw new BusinessException("Nenhum teste aberto no momento.");
        }
        ExperimentoItem item = itemRepository.findByExperimentoIdAndConteudoId(ctx.exp().getId(), req.conteudoId())
                .orElseThrow(() -> new BusinessException("Item não pertence ao experimento."));
        Long pid = ctx.participante().getId();
        if (testeRepository.existsByParticipanteIdAndConteudoIdAndFase(pid, item.getConteudoId(), fase)) {
            throw new BusinessException("Este item já foi respondido neste teste.");
        }
        Conteudo c = conteudoRepository.findById(item.getConteudoId())
                .orElseThrow(() -> new ResourceNotFoundException("Conteúdo", item.getConteudoId()));

        boolean correta = RespostaValidator.isRespostaCorreta(req.resposta(), c.getTraducao());
        testeRepository.save(ExperimentoTeste.builder()
                .participanteId(pid)
                .conteudoId(item.getConteudoId())
                .fase(fase)
                .resposta(req.resposta() != null ? req.resposta().trim() : null)
                .correta(correta)
                .tempoSegundos(req.tempoSegundos())
                .respondidoEm(LocalDateTime.now())
                .build());

        int total = itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(ctx.exp().getId()).size();
        int feitos = testeRepository.findByParticipanteIdAndFase(pid, fase).size();
        return new ExperimentoDtos.TesteRegistrado(Math.max(0, total - feitos));
    }

    @Transactional(readOnly = true)
    public Optional<ExperimentoDtos.ItemEstudo> proximoItemEstudo(UUID usuarioId, int bloco) {
        Contexto ctx = exigirContexto(usuarioId);
        exigirFaseEstudo(ctx.exp(), ctx.participante());
        String lista = listaDoBloco(bloco);
        List<Long> pendentes = pendentesEstudo(ctx.exp(), ctx.participante(), lista);
        if (pendentes.isEmpty()) return Optional.empty();
        Long id = pendentes.get(0);
        Conteudo c = conteudoRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Conteúdo", id));
        return Optional.of(new ExperimentoDtos.ItemEstudo(id, c.getHanzi(), c.getPinyin(), bloco, pendentes.size()));
    }

    @Transactional
    public ExperimentoDtos.FeedbackEstudo responderEstudo(UUID usuarioId, int bloco, ExperimentoRequests.Responder req) {
        Contexto ctx = exigirContexto(usuarioId);
        exigirFaseEstudo(ctx.exp(), ctx.participante());
        String lista = listaDoBloco(bloco);
        ExperimentoParticipante p = ctx.participante();

        List<Long> pendentes = pendentesEstudo(ctx.exp(), p, lista);
        if (!pendentes.contains(req.conteudoId())) {
            throw new BusinessException("Este item não está disponível para estudo hoje neste bloco.");
        }
        Conteudo c = conteudoRepository.findById(req.conteudoId())
                .orElseThrow(() -> new ResourceNotFoundException("Conteúdo", req.conteudoId()));
        CondicaoExperimento condicao = p.condicaoDaLista(lista);
        boolean correta = RespostaValidator.isRespostaCorreta(req.resposta(), c.getTraducao());
        LocalDateTime agora = LocalDateTime.now();

        estudoRepository.save(ExperimentoEstudo.builder()
                .participanteId(p.getId())
                .conteudoId(c.getId())
                .condicao(condicao)
                .resposta(req.resposta() != null ? req.resposta().trim() : null)
                .correta(correta)
                .tempoSegundos(req.tempoSegundos())
                .respondidoEm(agora)
                .build());

        if (condicao == CondicaoExperimento.ADAPTATIVA) {
            // Mesma regra única de revisão espaçada usada no restante da plataforma
            Revisao revisao = revisaoRepository.findByUsuarioIdAndConteudoId(p.getUsuarioId(), c.getId())
                    .orElse(null);
            if (revisao == null) {
                revisao = Revisao.builder().usuarioId(p.getUsuarioId()).conteudoId(c.getId()).build();
                RevisaoEspacada.iniciar(revisao, correta, agora);
            } else {
                RevisaoEspacada.aplicarResposta(revisao, correta, req.tempoSegundos(), agora);
            }
            revisaoRepository.save(revisao);
        }
        // Mesmo feedback nas duas condições: só o agendamento difere.
        return new ExperimentoDtos.FeedbackEstudo(correta, c.getTraducao(), c.getPinyin(), pendentes.size() - 1);
    }

    // ═════════════════════════════ Regras de estudo ══════════════════════════

    /**
     * Itens a estudar hoje numa lista, já na ordem de apresentação.
     * <ul>
     *   <li>CONTROLE: todos os itens da lista, em ordem fixa, que ainda não foram
     *       estudados hoje.</li>
     *   <li>ADAPTATIVA: itens com revisão vencida (por score decrescente, as
     *       mesmas fórmulas da plataforma) seguidos dos itens ainda não
     *       estudados (na ordem da lista). Itens agendados para o futuro não
     *       aparecem.</li>
     * </ul>
     */
    List<Long> pendentesEstudo(Experimento exp, ExperimentoParticipante p, String lista) {
        List<ExperimentoItem> itens = itemRepository.findByExperimentoIdAndListaOrderByOrdemAsc(exp.getId(), lista);
        LocalDate hoje = LocalDate.now();
        List<ExperimentoEstudo> estudos = estudoRepository.findByParticipanteId(p.getId());

        if (p.condicaoDaLista(lista) == CondicaoExperimento.CONTROLE) {
            Set<Long> hojeFeitos = estudos.stream()
                    .filter(e -> e.getRespondidoEm().toLocalDate().equals(hoje))
                    .map(ExperimentoEstudo::getConteudoId)
                    .collect(Collectors.toSet());
            return itens.stream().map(ExperimentoItem::getConteudoId).filter(id -> !hojeFeitos.contains(id)).toList();
        }

        Map<Long, Revisao> revisoes = revisaoRepository.findByUsuarioId(p.getUsuarioId()).stream()
                .collect(Collectors.toMap(Revisao::getConteudoId, Function.identity(), (a, b) -> a));
        List<ExperimentoEstudo> adaptativos = estudos.stream()
                .filter(e -> e.getCondicao() == CondicaoExperimento.ADAPTATIVA).toList();
        Double tempoUsuario = mediaTempo(adaptativos);

        record Vencido(Long id, int score) {}
        List<Vencido> vencidos = new ArrayList<>();
        List<Long> novos = new ArrayList<>();
        for (ExperimentoItem item : itens) {
            Revisao r = revisoes.get(item.getConteudoId());
            if (r == null) {
                novos.add(item.getConteudoId());
            } else if (RevisaoEspacada.isPendente(r, hoje)) {
                List<ExperimentoEstudo> doItem = adaptativos.stream()
                        .filter(e -> e.getConteudoId().equals(item.getConteudoId())).toList();
                long acertos = doItem.stream().filter(e -> Boolean.TRUE.equals(e.getCorreta())).count();
                Double taxa = doItem.isEmpty() ? null : FormulasAprendizagem.taxaAcerto(acertos, doItem.size());
                vencidos.add(new Vencido(item.getConteudoId(),
                        RevisaoEspacada.score(r, hoje, taxa, mediaTempo(doItem), tempoUsuario)));
            }
        }
        vencidos.sort(Comparator.comparingInt(Vencido::score).reversed());
        List<Long> res = new ArrayList<>(vencidos.stream().map(Vencido::id).toList());
        res.addAll(novos);
        return res;
    }

    // ═════════════════════════════ Auxiliares ════════════════════════════════

    private record Contexto(Experimento exp, ExperimentoParticipante participante) {}

    private Optional<Contexto> contexto(UUID usuarioId) {
        return experimentoRepository.findByFaseNot(FaseExperimento.ENCERRADO).stream()
                .max(Comparator.comparing(Experimento::getId))
                .flatMap(exp -> participanteRepository.findByExperimentoIdAndUsuarioId(exp.getId(), usuarioId)
                        .map(p -> new Contexto(exp, p)));
    }

    private Contexto exigirContexto(UUID usuarioId) {
        return contexto(usuarioId)
                .orElseThrow(() -> new BusinessException("Você não participa de um experimento em andamento."));
    }

    private void exigirFaseEstudo(Experimento exp, ExperimentoParticipante p) {
        if (faseEfetiva(exp, p) != FaseExperimento.ESTUDO) {
            throw new BusinessException("O estudo não está aberto nesta fase do experimento.");
        }
    }

    /**
     * Fase vista pelo participante. Durante o PRE, quem já concluiu o próprio
     * pré-teste passa direto ao ESTUDO (sessões em sequência no mesmo
     * computador), sem esperar os demais. As outras fases são globais.
     */
    FaseExperimento faseEfetiva(Experimento exp, ExperimentoParticipante p) {
        if (exp.getFase() == FaseExperimento.PRE) {
            int total = itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(exp.getId()).size();
            int feitos = testeRepository.findByParticipanteIdAndFase(p.getId(), FaseExperimento.PRE).size();
            if (total > 0 && feitos >= total) return FaseExperimento.ESTUDO;
        }
        return exp.getFase();
    }

    private static String listaDoBloco(int bloco) {
        return switch (bloco) {
            case 1 -> "X";
            case 2 -> "Y";
            default -> throw new BusinessException("Bloco inválido: use 1 ou 2.");
        };
    }

    private List<Long> ordemTeste(Experimento exp, ExperimentoParticipante p, FaseExperimento fase) {
        List<Long> ids = itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(exp.getId()).stream()
                .map(ExperimentoItem::getConteudoId).toList();
        return SorteioExperimento.ordemTeste(ids, exp.getSemente(), p.getId(), fase);
    }

    private Experimento buscar(Long id) {
        return experimentoRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Experimento", id));
    }

    private ExperimentoDtos.Resumo resumo(Experimento e) {
        String proxima = e.getFase() == FaseExperimento.ENCERRADO ? null : e.getFase().proxima().name();
        return new ExperimentoDtos.Resumo(e.getId(), e.getNome(), e.getFase().name(), proxima,
                e.getPalavrasPorLista(), e.getDiasEstudo(), e.getDiasRetencao(), e.getSemente(),
                e.getCriadoEm(), e.getFaseAlteradaEm());
    }

    private Map<Long, ExperimentoItem> itensPorConteudo(Long experimentoId) {
        return itemRepository.findByExperimentoIdOrderByListaAscOrdemAsc(experimentoId).stream()
                .collect(Collectors.toMap(ExperimentoItem::getConteudoId, Function.identity()));
    }

    private Map<Long, Conteudo> conteudosDe(Collection<ExperimentoItem> itens) {
        return conteudoRepository.findAllById(itens.stream().map(ExperimentoItem::getConteudoId).toList()).stream()
                .collect(Collectors.toMap(Conteudo::getId, Function.identity()));
    }

    private static String sequencia(ExperimentoParticipante p) {
        return "X".equals(p.getListaAdaptativa()) ? "X adaptativa / Y controle" : "Y adaptativa / X controle";
    }

    private static int contarFase(List<ExperimentoTeste> testes, FaseExperimento fase) {
        return (int) testes.stream().filter(t -> t.getFase() == fase).count();
    }

    /** % de acerto na lista e fase; null se o teste da lista não estiver completo. */
    static Double percentual(List<ExperimentoTeste> testes, Map<Long, String> listaDe, String lista,
                             FaseExperimento fase, Long tamanhoLista) {
        if (tamanhoLista == null || tamanhoLista == 0) return null;
        List<ExperimentoTeste> daLista = testes.stream()
                .filter(t -> t.getFase() == fase && lista.equals(listaDe.get(t.getConteudoId())))
                .toList();
        if (daLista.size() < tamanhoLista) return null;
        long acertos = daLista.stream().filter(t -> Boolean.TRUE.equals(t.getCorreta())).count();
        return FormulasAprendizagem.arred1(acertos * 100.0 / tamanhoLista);
    }

    private static Double dif(Double a, Double b) {
        return a != null && b != null ? a - b : null;
    }

    private static void comparar(List<ExperimentoDtos.Comparacao> destino, List<ExperimentoDtos.LinhaResultado> linhas,
                                 String medida, String descricao,
                                 Function<ExperimentoDtos.LinhaResultado, Double> adaptativa,
                                 Function<ExperimentoDtos.LinhaResultado, Double> controle) {
        List<double[]> pares = linhas.stream()
                .map(l -> new Double[]{adaptativa.apply(l), controle.apply(l)})
                .filter(v -> v[0] != null && v[1] != null)
                .map(v -> new double[]{v[0], v[1]})
                .toList();
        if (pares.isEmpty()) return;
        double[] d = pares.stream().mapToDouble(v -> v[0] - v[1]).toArray();
        double ma = pares.stream().mapToDouble(v -> v[0]).average().orElse(0);
        double mc = pares.stream().mapToDouble(v -> v[1]).average().orElse(0);
        destino.add(new ExperimentoDtos.Comparacao(medida, descricao, pares.size(),
                FormulasAprendizagem.arred1(ma), FormulasAprendizagem.arred1(mc), TestePermutacaoPareado.calcular(d)));
    }

    private static Double mediaTempo(List<ExperimentoEstudo> estudos) {
        OptionalDouble m = estudos.stream().filter(e -> e.getTempoSegundos() != null)
                .mapToInt(ExperimentoEstudo::getTempoSegundos).average();
        return m.isPresent() ? m.getAsDouble() : null;
    }

    private static void linha(StringBuilder sb, Object... campos) {
        for (int i = 0; i < campos.length; i++) {
            if (i > 0) sb.append(';');
            sb.append(csv(campos[i]));
        }
        sb.append('\n');
    }

    private static String csv(Object v) {
        if (v == null) return "";
        String s = v.toString();
        // Evita injeção de fórmulas ao abrir o CSV no Excel (texto digitado pelo participante)
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !(v instanceof Number)) {
            s = "'" + s;
        }
        if (s.contains(";") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
