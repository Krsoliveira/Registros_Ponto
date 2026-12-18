package com.app.registro_ponto.config;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

/**
 * Leitura rígida do corpo de um pedido de escrita sensível: campo desconhecido, número como texto
 * ("12"), texto como número e decimal onde se espera inteiro (12.9) são erro de quem chama. A
 * leitura padrão da aplicação ignora campo desconhecido e converte esses valores em silêncio, o que
 * faria um nome digitado errado virar outro pedido (#205).
 */
public final class CorpoEstrito {

    static final String MENSAGEM = "Corpo da requisição inválido.";

    private static final JsonMapper LEITOR =
            JsonMapper.builder()
                    .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .withCoercionConfig(
                            LogicalType.Integer,
                            c -> {
                                c.setCoercion(CoercionInputShape.String, CoercionAction.Fail);
                                c.setCoercion(CoercionInputShape.Float, CoercionAction.Fail);
                            })
                    .withCoercionConfig(
                            LogicalType.Textual,
                            c -> {
                                c.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail);
                                c.setCoercion(CoercionInputShape.Float, CoercionAction.Fail);
                                c.setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
                            })
                    .build();

    private CorpoEstrito() {}

    /** Converte o corpo já lido; qualquer divergência é 400, sem eco do valor enviado. */
    public static <T> T ler(JsonNode corpo, Class<T> tipo) {
        if (corpo == null || corpo.isNull() || corpo.isMissingNode()) {
            throw new IllegalArgumentException(MENSAGEM);
        }
        try {
            return LEITOR.treeToValue(corpo, tipo);
        } catch (JacksonException e) {
            throw new IllegalArgumentException(MENSAGEM);
        }
    }
}
