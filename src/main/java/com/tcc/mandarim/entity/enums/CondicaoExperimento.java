package com.tcc.mandarim.entity.enums;

/** Condição de estudo de uma lista no experimento crossover. */
public enum CondicaoExperimento {
    /** Revisão espaçada + priorização por score (algoritmo da plataforma). */
    ADAPTATIVA,
    /** Todos os itens da lista, em ordem fixa, uma vez por dia, sem agendamento. */
    CONTROLE
}
