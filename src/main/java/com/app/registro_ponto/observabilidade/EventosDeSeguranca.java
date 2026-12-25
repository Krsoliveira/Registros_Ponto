package com.app.registro_ponto.observabilidade;

import java.time.YearMonth;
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
    public static final String ESQUECI_SENHA_SOLICITADO = "ESQUECI_SENHA_SOLICITADO";
    public static final String ESQUECI_SENHA_ENCERRADO = "ESQUECI_SENHA_ENCERRADO";
    public static final String ESQUECI_SENHA_NAO_ENCERRADO = "ESQUECI_SENHA_NAO_ENCERRADO";
    public static final String SENHA_DEFINIDA_PELO_RH = "SENHA_DEFINIDA_PELO_RH";
    public static final String CONTA_DESATIVADA = "CONTA_DESATIVADA";
    public static final String CONTA_REATIVADA = "CONTA_REATIVADA";
    public static final String ESPELHO_EMITIDO = "ESPELHO_EMITIDO";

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

    /** Só o id: o login digitado na tela nunca vai para o log. */
    public static void esqueciSenhaSolicitado(Long usuarioId) {
        LOG.atInfo()
                .addKeyValue("evento", ESQUECI_SENHA_SOLICITADO)
                .addKeyValue("usuarioId", usuarioId)
                .log("{}: usuário {} pediu ajuda com a senha", ESQUECI_SENHA_SOLICITADO, usuarioId);
    }

    /** O motivo diz como o pedido terminou (redefinida, trocada, lembrou, dispensada). */
    public static void recuperacaoDeSenhaEncerrada(Long usuarioId, String motivo) {
        LOG.atInfo()
                .addKeyValue("evento", ESQUECI_SENHA_ENCERRADO)
                .addKeyValue("usuarioId", usuarioId)
                .addKeyValue("motivo", motivo)
                .log(
                        "{}: pedido do usuário {} encerrado ({})",
                        ESQUECI_SENHA_ENCERRADO,
                        usuarioId,
                        motivo);
    }

    /** O login seguiu, mas o pedido pendente não pôde ser encerrado; o RH o dispensa pela fila. */
    public static void recuperacaoDeSenhaNaoEncerrada(Long usuarioId, RuntimeException causa) {
        LOG.atWarn()
                .addKeyValue("evento", ESQUECI_SENHA_NAO_ENCERRADO)
                .addKeyValue("usuarioId", usuarioId)
                .setCause(causa)
                .log(
                        "{}: pedido do usuário {} segue pendente",
                        ESQUECI_SENHA_NAO_ENCERRADO,
                        usuarioId);
    }

    /** Quem baixou o espelho de quem, e de que mês: só ids, o documento leva CPF. */
    public static void espelhoEmitido(Long funcionarioId, Long autorId, YearMonth mes) {
        LOG.atInfo()
                .addKeyValue("evento", ESPELHO_EMITIDO)
                .addKeyValue("funcionarioId", funcionarioId)
                .addKeyValue("autorId", autorId)
                .addKeyValue("mes", mes)
                .log(
                        "{}: usuário {} baixou o espelho do funcionário {} ({})",
                        ESPELHO_EMITIDO,
                        autorId,
                        funcionarioId,
                        mes);
    }

    /** O RH definiu a senha de alguém (redefinição ou geração): quem agiu e em quem, só ids. */
    public static void senhaDefinidaPeloRh(Long usuarioId, Long autorId) {
        LOG.atInfo()
                .addKeyValue("evento", SENHA_DEFINIDA_PELO_RH)
                .addKeyValue("usuarioId", usuarioId)
                .addKeyValue("autorId", autorId)
                .log(
                        "{}: senha do usuário {} definida por {}",
                        SENHA_DEFINIDA_PELO_RH,
                        usuarioId,
                        autorId);
    }

    public static void contaDesativada(Long usuarioId, Long autorId) {
        acessoDaConta(CONTA_DESATIVADA, usuarioId, autorId);
    }

    public static void contaReativada(Long usuarioId, Long autorId) {
        acessoDaConta(CONTA_REATIVADA, usuarioId, autorId);
    }

    private static void acessoDaConta(String evento, Long usuarioId, Long autorId) {
        LOG.atInfo()
                .addKeyValue("evento", evento)
                .addKeyValue("usuarioId", usuarioId)
                .addKeyValue("autorId", autorId)
                .log("{}: usuário {} por {}", evento, usuarioId, autorId);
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
