package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.Estabelecimento;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface EstabelecimentoRepositorio extends JpaRepository<Estabelecimento, Long> {

    Optional<Estabelecimento> findByDocumento(String documento);
}
