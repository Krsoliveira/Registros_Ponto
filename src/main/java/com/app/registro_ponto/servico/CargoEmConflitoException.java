package com.app.registro_ponto.servico;

/**
 * O pedido bate com o estado atual dos cargos: tipo que já existe ou cargo que ainda tem
 * funcionário vinculado (erro de negócio previsto, vira 409 com a explicação).
 */
public class CargoEmConflitoException extends RuntimeException {

    public CargoEmConflitoException(String mensagem) {
        super(mensagem);
    }
}
