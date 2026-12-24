package com.tcc.mandarim.repository;

import com.tcc.mandarim.entity.ExperimentoParticipante;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ExperimentoParticipanteRepository extends JpaRepository<ExperimentoParticipante, Long> {

    List<ExperimentoParticipante> findByExperimentoIdOrderByCodigoAsc(Long experimentoId);

    Optional<ExperimentoParticipante> findByExperimentoIdAndUsuarioId(Long experimentoId, UUID usuarioId);
}
