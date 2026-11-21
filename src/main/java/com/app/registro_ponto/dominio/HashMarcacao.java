package com.app.registro_ponto.dominio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;

/**
 * Hash encadeado da marcação, versão 1 (ver o adendo do ADR-0002). Regra pura: sem Spring e sem
 * banco, para ser testada com vetores fixos.
 *
 * <p>A serialização canônica tem nove campos separados por {@code |}: versão, NSR, CPF (vazio se
 * não houver), instante da marcação, fuso em minutos, instante da gravação, tipo, documento do
 * estabelecimento e hash anterior. Os instantes vão em UTC com 6 casas de fração.
 */
public final class HashMarcacao {

    public static final int VERSAO = 1;
    public static final String HASH_INICIAL = "0".repeat(64);

    private static final String SEPARADOR = "|";
    private static final DateTimeFormatter FORMATO_DO_INSTANTE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'").withZone(ZoneOffset.UTC);

    private HashMarcacao() {}

    /** Campos que entram no hash. Os instantes são truncados para microssegundos ao calcular. */
    public record Dados(
            long nsr,
            String cpf,
            Instant instanteMarcacao,
            int fusoMinutos,
            Instant instanteGravacao,
            String tipo,
            String documentoEstabelecimento,
            String hashAnterior) {

        public Dados comNsr(long novo) {
            return new Dados(
                    novo,
                    cpf,
                    instanteMarcacao,
                    fusoMinutos,
                    instanteGravacao,
                    tipo,
                    documentoEstabelecimento,
                    hashAnterior);
        }

        public Dados comCpf(String novo) {
            return new Dados(
                    nsr,
                    novo,
                    instanteMarcacao,
                    fusoMinutos,
                    instanteGravacao,
                    tipo,
                    documentoEstabelecimento,
                    hashAnterior);
        }

        public Dados comInstanteMarcacao(Instant novo) {
            return new Dados(
                    nsr,
                    cpf,
                    novo,
                    fusoMinutos,
                    instanteGravacao,
                    tipo,
                    documentoEstabelecimento,
                    hashAnterior);
        }

        public Dados comFusoMinutos(int novo) {
            return new Dados(
                    nsr,
                    cpf,
                    instanteMarcacao,
                    novo,
                    instanteGravacao,
                    tipo,
                    documentoEstabelecimento,
                    hashAnterior);
        }

        public Dados comInstanteGravacao(Instant novo) {
            return new Dados(
                    nsr,
                    cpf,
                    instanteMarcacao,
                    fusoMinutos,
                    novo,
                    tipo,
                    documentoEstabelecimento,
                    hashAnterior);
        }

        public Dados comTipo(String novo) {
            return new Dados(
                    nsr,
                    cpf,
                    instanteMarcacao,
                    fusoMinutos,
                    instanteGravacao,
                    novo,
                    documentoEstabelecimento,
                    hashAnterior);
        }

        public Dados comDocumento(String novo) {
            return new Dados(
                    nsr,
                    cpf,
                    instanteMarcacao,
                    fusoMinutos,
                    instanteGravacao,
                    tipo,
                    novo,
                    hashAnterior);
        }

        public Dados comHashAnterior(String novo) {
            return new Dados(
                    nsr,
                    cpf,
                    instanteMarcacao,
                    fusoMinutos,
                    instanteGravacao,
                    tipo,
                    documentoEstabelecimento,
                    novo);
        }
    }

    /** SHA-256 da serialização canônica, em 64 hexadecimais minúsculos. */
    public static String calcular(Dados dados) {
        byte[] resumo = sha256(serializar(dados).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(resumo);
    }

    /**
     * Truncamento que o banco aplicaria: o que é gravado e o que é hasheado precisam ser iguais.
     */
    public static Instant emMicrossegundos(Instant instante) {
        return instante.truncatedTo(ChronoUnit.MICROS);
    }

    static String serializar(Dados d) {
        exigirHashAnteriorValido(d.hashAnterior());
        String cpf = d.cpf() == null ? "" : d.cpf();
        String[] campos = {
            "v" + VERSAO,
            Long.toString(d.nsr()),
            cpf,
            FORMATO_DO_INSTANTE.format(emMicrossegundos(d.instanteMarcacao())),
            Integer.toString(d.fusoMinutos()),
            FORMATO_DO_INSTANTE.format(emMicrossegundos(d.instanteGravacao())),
            d.tipo(),
            d.documentoEstabelecimento(),
            d.hashAnterior()
        };
        for (String campo : campos) {
            if (campo.contains(SEPARADOR)) {
                throw new IllegalArgumentException("Campo do hash contém o separador.");
            }
        }
        return String.join(SEPARADOR, campos);
    }

    private static void exigirHashAnteriorValido(String hashAnterior) {
        if (hashAnterior == null || !hashAnterior.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Hash anterior inválido.");
        }
    }

    private static byte[] sha256(byte[] entrada) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(entrada);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível na JVM.", e);
        }
    }
}
