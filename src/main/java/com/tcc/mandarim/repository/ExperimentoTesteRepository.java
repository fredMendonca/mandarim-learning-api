package com.tcc.mandarim.repository;

import com.tcc.mandarim.entity.ExperimentoTeste;
import com.tcc.mandarim.entity.enums.FaseExperimento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ExperimentoTesteRepository extends JpaRepository<ExperimentoTeste, Long> {

    List<ExperimentoTeste> findByParticipanteId(Long participanteId);

    List<ExperimentoTeste> findByParticipanteIdAndFase(Long participanteId, FaseExperimento fase);

    List<ExperimentoTeste> findByParticipanteIdIn(Collection<Long> participanteIds);

    boolean existsByParticipanteIdAndConteudoIdAndFase(Long participanteId, Long conteudoId, FaseExperimento fase);
}
