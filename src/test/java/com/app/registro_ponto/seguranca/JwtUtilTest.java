package com.app.registro_ponto.seguranca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

class JwtUtilTest {

    private static final long UM_DIA_MS = 86_400_000L;
    private static final UserDetails USUARIO =
            User.withUsername("maria").password("x").authorities(List.of()).build();

    private static String segredoAleatorio(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    @Test
    void tokenEmitidoComSegredoValidoEReconhecido() {
        JwtUtil jwt = new JwtUtil(segredoAleatorio(48), UM_DIA_MS, false);

        String token = jwt.generateToken(USUARIO);

        assertEquals("maria", jwt.extractUsername(token));
        assertTrue(jwt.isTokenValid(token, USUARIO));
    }

    @Test
    void semSegredoENaoPermitidoEfemeroASubidaFalha() {
        IllegalStateException e =
                assertThrows(IllegalStateException.class, () -> new JwtUtil("", UM_DIA_MS, false));

        assertTrue(e.getMessage().contains("JWT_SECRET"));
    }

    @Test
    void segredoNuloTambemFalha() {
        assertThrows(IllegalStateException.class, () -> new JwtUtil(null, UM_DIA_MS, false));
    }

    @Test
    void segredoCurtoDemaisFalha() {
        assertThrows(
                IllegalStateException.class,
                () -> new JwtUtil(segredoAleatorio(16), UM_DIA_MS, false));
    }

    @Test
    void segredoQueNaoEBase64Falha() {
        assertThrows(
                IllegalStateException.class,
                () -> new JwtUtil("isto não é base64!!", UM_DIA_MS, false));
    }

    @Test
    void semSegredoComEfemeroPermitidoGeraChaveFuncional() {
        JwtUtil jwt = new JwtUtil("", UM_DIA_MS, true);

        assertTrue(jwt.isTokenValid(jwt.generateToken(USUARIO), USUARIO));
    }

    @Test
    void tokenAssinadoPorOutraChaveERecusado() {
        JwtUtil emissor = new JwtUtil(segredoAleatorio(48), UM_DIA_MS, false);
        JwtUtil outraInstancia = new JwtUtil(segredoAleatorio(48), UM_DIA_MS, false);

        String token = emissor.generateToken(USUARIO);

        assertThrows(
                io.jsonwebtoken.JwtException.class, () -> outraInstancia.extractUsername(token));
    }

    @Test
    void tokenExpiradoEInvalido() {
        JwtUtil jwt = new JwtUtil(segredoAleatorio(48), -1_000L, false);

        String token = jwt.generateToken(USUARIO);

        assertThrows(
                io.jsonwebtoken.ExpiredJwtException.class, () -> jwt.isTokenValid(token, USUARIO));
    }
}
