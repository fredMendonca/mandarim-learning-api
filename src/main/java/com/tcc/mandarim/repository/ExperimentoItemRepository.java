package com.tcc.mandarim.repository;

import com.tcc.mandarim.entity.ExperimentoItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface ExperimentoItemRepository extends JpaRepository<ExperimentoItem, Long> {

    List<ExperimentoItem> findByExperimentoIdOrderByListaAscOrdemAsc(Long experimentoId);

    List<ExperimentoItem> findByExperimentoIdAndListaOrderByOrdemAsc(Long experimentoId, String lista);

    Optional<ExperimentoItem> findByExperimentoIdAndConteudoId(Long experimentoId, Long conteudoId);

    /**
     * Conteúdos reservados a experimentos em andamento. Ficam fora do quiz e das
     * revisões comuns para que a exposição às listas aconteça só no módulo do
     * experimento (sem contaminação entre condições).
     */
    @Query("SELECT i.conteudoId FROM ExperimentoItem i, Experimento e "
            + "WHERE e.id = i.experimentoId AND e.fase <> com.tcc.mandarim.entity.enums.FaseExperimento.ENCERRADO")
    Set<Long> findConteudoIdsReservados();
}
