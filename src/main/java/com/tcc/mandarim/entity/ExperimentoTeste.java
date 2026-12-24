package com.tcc.mandarim.entity;

import com.tcc.mandarim.entity.enums.FaseExperimento;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Resposta a um item de teste (PRE, POS ou RETENCAO). Uma por item e fase. */
@Entity
@Table(name = "experimento_testes", schema = "mandarim",
        uniqueConstraints = @UniqueConstraint(columnNames = {"participante_id", "conteudo_id", "fase"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExperimentoTeste {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "participante_id", nullable = false)
    private Long participanteId;

    @Column(name = "conteudo_id", nullable = false)
    private Long conteudoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private FaseExperimento fase;

    @Column(columnDefinition = "TEXT")
    private String resposta;

    @Column(nullable = false)
    private Boolean correta;

    @Column(name = "tempo_segundos")
    private Integer tempoSegundos;

    @Column(name = "respondido_em", nullable = false)
    @Builder.Default
    private LocalDateTime respondidoEm = LocalDateTime.now();
}
