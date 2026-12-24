package com.tcc.mandarim.entity.enums;

/**
 * Fases do experimento crossover, na ordem em que o administrador as abre.
 * PRE, POS e RETENCAO são fases de teste (sem feedback); ESTUDO é a única fase
 * em que os participantes praticam as listas; INTERVALO separa o pós-teste do
 * teste de retenção (sem estudo nem teste).
 */
public enum FaseExperimento {
    PREPARACAO,
    PRE,
    ESTUDO,
    POS,
    INTERVALO,
    RETENCAO,
    ENCERRADO;

    public boolean isTeste() {
        return this == PRE || this == POS || this == RETENCAO;
    }

    public FaseExperimento proxima() {
        if (this == ENCERRADO) {
            throw new IllegalStateException("O experimento já está encerrado.");
        }
        return values()[ordinal() + 1];
    }
}
