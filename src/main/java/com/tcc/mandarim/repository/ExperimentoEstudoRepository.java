package com.tcc.mandarim.repository;

import com.tcc.mandarim.entity.ExperimentoEstudo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface ExperimentoEstudoRepository extends JpaRepository<ExperimentoEstudo, Long> {

    List<ExperimentoEstudo> findByParticipanteId(Long participanteId);

    List<ExperimentoEstudo> findByParticipanteIdAndRespondidoEmGreaterThanEqual(Long participanteId, LocalDateTime desde);

    List<ExperimentoEstudo> findByParticipanteIdIn(Collection<Long> participanteIds);
}
