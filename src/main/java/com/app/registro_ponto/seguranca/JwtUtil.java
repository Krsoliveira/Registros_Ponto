package com.app.registro_ponto.seguranca;

import com.app.registro_ponto.modelo.Usuario;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.function.Function;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

@Component
public class JwtUtil {

    private static final Logger LOG = LoggerFactory.getLogger(JwtUtil.class);
    private static final int TAMANHO_MINIMO_CHAVE_BYTES = 32;

    /** Claim com o id da sessão: uma sessão por usuário, o último login derruba o anterior. */
    static final String CLAIM_SESSAO = "sid";

    private final SecretKey chaveAssinatura;
    private final long expiracaoMs;

    public JwtUtil(
            @Value("${jwt.secret:}") String segredoBase64,
            @Value("${jwt.expiration:86400000}") long expiracaoMs,
            @Value("${app.seguranca.segredos-efemeros-permitidos:false}")
                    boolean permitirChaveEfemera) {
        this.chaveAssinatura = resolverChave(segredoBase64, permitirChaveEfemera);
        this.expiracaoMs = expiracaoMs;
    }

    private static SecretKey resolverChave(String segredoBase64, boolean permitirChaveEfemera) {
        if (segredoBase64 == null || segredoBase64.isBlank()) {
            return chaveEfemeraOuFalha(permitirChaveEfemera);
        }
        return chaveDoSegredo(segredoBase64.trim());
    }

    private static SecretKey chaveEfemeraOuFalha(boolean permitirChaveEfemera) {
        if (!permitirChaveEfemera) {
            throw new IllegalStateException(
                    "JWT_SECRET não definido. Gere um segredo com 'openssl rand -base64 48' "
                            + "e informe na variável de ambiente JWT_SECRET.");
        }
        LOG.warn(
                "JWT_SECRET não definido: usando chave efêmera (só dev/teste). "
                        + "Os tokens deixam de valer ao reiniciar a aplicação.");
        return Jwts.SIG.HS256.key().build();
    }

    private static SecretKey chaveDoSegredo(String segredoBase64) {
        byte[] bytes = decodificarBase64(segredoBase64);
        if (bytes.length < TAMANHO_MINIMO_CHAVE_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET curto demais: precisa de pelo menos "
                            + TAMANHO_MINIMO_CHAVE_BYTES
                            + " bytes (256 bits) depois de decodificar o Base64.");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    private static byte[] decodificarBase64(String segredoBase64) {
        try {
            return Decoders.BASE64.decode(segredoBase64);
        } catch (RuntimeException e) {
            throw new IllegalStateException("JWT_SECRET não é um Base64 válido.", e);
        }
    }

    public String generateToken(UserDetails userDetails) {
        long agora = System.currentTimeMillis();
        var construtor =
                Jwts.builder()
                        .subject(userDetails.getUsername())
                        .issuedAt(new Date(agora))
                        .expiration(new Date(agora + expiracaoMs));
        if (userDetails instanceof Usuario usuario && usuario.getSessaoAtual() != null) {
            construtor.claim(CLAIM_SESSAO, usuario.getSessaoAtual().toString());
        }
        return construtor.signWith(chaveAssinatura).compact();
    }

    /**
     * O token é de uma sessão que já não é a atual (o usuário entrou em outro aparelho ou saiu):
     * não vale. Token sem sessão também não (emitido antes da sessão única).
     */
    public boolean deOutraSessao(String token, UserDetails userDetails) {
        if (!(userDetails instanceof Usuario usuario)) {
            return false;
        }
        String sessaoDoToken = extractClaim(token, c -> c.get(CLAIM_SESSAO, String.class));
        return sessaoDoToken == null
                || usuario.getSessaoAtual() == null
                || !sessaoDoToken.equals(usuario.getSessaoAtual().toString());
    }

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public <T> T extractClaim(String token, Function<Claims, T> resolver) {
        Claims claims =
                Jwts.parser()
                        .verifyWith(chaveAssinatura)
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();
        return resolver.apply(claims);
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        String username = extractUsername(token);
        return username.equals(userDetails.getUsername())
                && !isTokenExpired(token)
                && !emitidoAntesDaTrocaDeSenha(token, userDetails)
                && !deOutraSessao(token, userDetails);
    }

    /**
     * O {@code iat} tem precisão de segundo: compara com a troca truncada a segundos, senão quem
     * entra logo depois de trocar a senha seria recusado. Sobra só um token emitido no mesmo
     * segundo da troca, risco aceito.
     */
    private boolean emitidoAntesDaTrocaDeSenha(String token, UserDetails userDetails) {
        if (!(userDetails instanceof Usuario usuario) || usuario.getSenhaAlteradaEm() == null) {
            return false;
        }
        Date emitidoEm = extractClaim(token, Claims::getIssuedAt);
        return emitidoEm == null
                || emitidoEm
                        .toInstant()
                        .isBefore(usuario.getSenhaAlteradaEm().truncatedTo(ChronoUnit.SECONDS));
    }

    /**
     * Há outra sessão aberta e não é a deste token: o usuário entrou em outro aparelho. Serve só
     * para a tela explicar por que voltou ao login (quem saiu pelo botão Sair cai no caso comum).
     */
    public boolean substituidaPorOutroLogin(String token, UserDetails userDetails) {
        if (!(userDetails instanceof Usuario usuario) || usuario.getSessaoAtual() == null) {
            return false;
        }
        String sessaoDoToken = extractClaim(token, c -> c.get(CLAIM_SESSAO, String.class));
        return sessaoDoToken != null && !sessaoDoToken.equals(usuario.getSessaoAtual().toString());
    }

    private boolean isTokenExpired(String token) {
        return extractClaim(token, Claims::getExpiration).before(new Date());
    }
}
