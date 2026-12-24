package com.tcc.mandarim.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "experimento_itens", schema = "mandarim",
        uniqueConstraints = @UniqueConstraint(columnNames = {"experimento_id", "conteudo_id"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExperimentoItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "experimento_id", nullable = false)
    private Long experimentoId;

    @Column(name = "conteudo_id", nullable = false)
    private Long conteudoId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conteudo_id", insertable = false, updatable = false)
    private Conteudo conteudo;

    /** "X" ou "Y". */
    @Column(nullable = false, length = 1)
    private String lista;

    /** Posição fixa do item dentro da lista (usada na condição CONTROLE). */
    @Column(nullable = false)
    private Integer ordem;

    /** Identificador do par emparelhado (um item do par vai para X, o outro para Y). */
    @Column(nullable = false)
    private Integer par;
}
