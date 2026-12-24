package com.tcc.mandarim.entity;

import com.tcc.mandarim.entity.enums.CondicaoExperimento;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Uma exposição de estudo (prática com feedback) durante a fase ESTUDO. */
@Entity
@Table(name = "experimento_estudos", schema = "mandarim")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExperimentoEstudo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "participante_id", nullable = false)
    private Long participanteId;

    @Column(name = "conteudo_id", nullable = false)
    private Long conteudoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private CondicaoExperimento condicao;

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
