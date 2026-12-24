package com.tcc.mandarim.entity;

import com.tcc.mandarim.entity.enums.CondicaoExperimento;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "experimento_participantes", schema = "mandarim",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"experimento_id", "usuario_id"}),
                @UniqueConstraint(columnNames = {"experimento_id", "codigo"})
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExperimentoParticipante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "experimento_id", nullable = false)
    private Long experimentoId;

    @Column(name = "usuario_id", nullable = false)
    private UUID usuarioId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", insertable = false, updatable = false)
    private Usuario usuario;

    /** Código anônimo (P01, P02...) usado na exportação. */
    @Column(nullable = false, length = 10)
    private String codigo;

    /** Lista estudada na condição ADAPTATIVA ("X" ou "Y"); a outra é CONTROLE. */
    @Column(name = "lista_adaptativa", nullable = false, length = 1)
    private String listaAdaptativa;

    @Column(name = "criado_em", nullable = false)
    @Builder.Default
    private LocalDateTime criadoEm = LocalDateTime.now();

    public CondicaoExperimento condicaoDaLista(String lista) {
        return listaAdaptativa.equals(lista) ? CondicaoExperimento.ADAPTATIVA : CondicaoExperimento.CONTROLE;
    }

    public String listaDaCondicao(CondicaoExperimento condicao) {
        if (condicao == CondicaoExperimento.ADAPTATIVA) return listaAdaptativa;
        return "X".equals(listaAdaptativa) ? "Y" : "X";
    }
}
