package com.tcc.mandarim.repository;

import com.tcc.mandarim.entity.Experimento;
import com.tcc.mandarim.entity.enums.FaseExperimento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExperimentoRepository extends JpaRepository<Experimento, Long> {

    List<Experimento> findAllByOrderByCriadoEmDesc();

    List<Experimento> findByFaseNot(FaseExperimento fase);

    /**
     * Conteúdos do tipo PALAVRA nunca vistos por nenhum usuário: sem respostas,
     * sem revisões e fora do registro de exposição do piloto. Usado no sorteio
     * das listas X e Y.
     */
    @Query(value = """
            SELECT c.id FROM mandarim.conteudos c
            WHERE c.tipo = 'PALAVRA'
              AND c.traducao IS NOT NULL AND TRIM(c.traducao) <> ''
              AND NOT EXISTS (SELECT 1 FROM mandarim.revisoes v WHERE v.conteudo_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM mandarim.respostas r
                              JOIN mandarim.exercicios e ON e.id = r.exercicio_id
                              WHERE e.conteudo_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM mandarim.conteudos_expostos_piloto p WHERE p.conteudo_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM mandarim.experimento_itens i WHERE i.conteudo_id = c.id)
            ORDER BY c.id
            """, nativeQuery = true)
    List<Long> findConteudosIneditos();
}
