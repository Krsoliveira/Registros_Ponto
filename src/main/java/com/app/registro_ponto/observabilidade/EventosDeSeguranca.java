package com.app.registro_ponto.observabilidade;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Eventos de segurança com formato único: o nome do evento (campo {@code evento}) é o que se filtra
 * no log. Nunca recebem senha, token, CPF, login digitado nem coordenada: só o id numérico do
 * usuário e, nos bloqueios, o IP (decisão da #19: IP em log só para bloqueio).
 */
public final class EventosDeSeguranca {

    public static final String LOGIN_FALHOU = "LOGIN_FALHOU";
    public static final String LOGIN_BLOQUEADO = "LOGIN_BLOQUEADO";
    public static final String SENHA_PROVISORIA_BARROU_ACESSO = "SENHA_PROVISORIA_BARROU_ACESSO";
    public static final String ACESSO_NEGADO = "ACESSO_NEGADO";
    public static final String SESSAO_SUBSTITUIDA = "SESSAO_SUBSTITUIDA";

    private static final Logger LOG = LoggerFactory.getLogger("seguranca");

    private EventosDeSeguranca() {}

    public static void loginFalhou() {
        LOG.atWarn()
                .addKeyValue("evento", LOGIN_FALHOU)
                .log("{}: credenciais recusadas", LOGIN_FALHOU);
    }

    /**
     * O escopo diz qual limite estourou: {@code ip}, {@code conta-e-ip} ou {@code conta}. No escopo
     * {@code conta} (ataque distribuído) o IP não identifica ninguém e vem nulo.
     */
    public static void loginBloqueado(String escopo, String ip) {
        String origem = ip == null || ip.isBlank() ? "-" : ip;
        LOG.atWarn()
                .addKeyValue("evento", LOGIN_BLOQUEADO)
                .addKeyValue("escopo", escopo)
                .addKeyValue("ip", origem)
                .log("{}: excesso de falhas (escopo {}), IP {}", LOGIN_BLOQUEADO, escopo, origem);
    }

    public static void senhaProvisoriaBarrouAcesso(Long usuarioId) {
        LOG.atInfo()
                .addKeyValue("evento", SENHA_PROVISORIA_BARROU_ACESSO)
                .addKeyValue("usuarioId", usuarioId)
                .log(
                        "{}: usuário {} precisa trocar a senha provisória",
                        SENHA_PROVISORIA_BARROU_ACESSO,
                        usuarioId);
    }

    /** O id é nulo quando a chamada nem chegou autenticada. */
    public static void acessoNegado(Long usuarioId) {
        LOG.atWarn()
                .addKeyValue("evento", ACESSO_NEGADO)
                .addKeyValue("usuarioId", usuarioId)
                .log("{}: usuário {} sem permissão para a ação", ACESSO_NEGADO, usuarioId);
    }

    /** Um login novo encerrou a sessão que o usuário tinha aberta em outro aparelho. */
    public static void sessaoSubstituida(Long usuarioId) {
        LOG.atInfo()
                .addKeyValue("evento", SESSAO_SUBSTITUIDA)
                .addKeyValue("usuarioId", usuarioId)
                .log(
                        "{}: novo login do usuário {} encerrou a sessão anterior",
                        SESSAO_SUBSTITUIDA,
                        usuarioId);
    }
}
