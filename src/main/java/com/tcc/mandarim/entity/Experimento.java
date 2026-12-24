package com.tcc.mandarim.entity;

import com.tcc.mandarim.entity.enums.FaseExperimento;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "experimentos", schema = "mandarim")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Experimento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private FaseExperimento fase = FaseExperimento.PREPARACAO;

    @Column(name = "palavras_por_lista", nullable = false)
    @Builder.Default
    private Integer palavrasPorLista = 20;

    @Column(name = "dias_estudo", nullable = false)
    @Builder.Default
    private Integer diasEstudo = 10;

    @Column(name = "dias_retencao", nullable = false)
    @Builder.Default
    private Integer diasRetencao = 7;

    /** Semente do sorteio (listas, ordem e contrabalanceamento) — garante reprodutibilidade. */
    @Column(nullable = false)
    private Long semente;

    @Column(name = "criado_em", nullable = false)
    @Builder.Default
    private LocalDateTime criadoEm = LocalDateTime.now();

    @Column(name = "fase_alterada_em")
    private LocalDateTime faseAlteradaEm;
}
