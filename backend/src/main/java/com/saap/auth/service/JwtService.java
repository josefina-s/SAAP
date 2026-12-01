package com.saap.auth.service;

import com.saap.auth.model.Usuario;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

// Genera y valida los tokens JWT de la sesion (CU-01). El resto de los
// modulos solo necesitan el id de usuario que queda en el "subject" del
// token para filtrar los datos de cada estudiante.
@Service
public class JwtService {

    private final SecretKey claveFirma;
    private final long expiracionMinutos;

    public JwtService(
        @Value("${saap.jwt.secret}") String secreto,
        @Value("${saap.jwt.expiracion-minutos}") long expiracionMinutos
    ) {
        this.claveFirma = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
        this.expiracionMinutos = expiracionMinutos;
    }

    public String generarToken(Usuario usuario) {
        Instant ahora = Instant.now();
        return Jwts.builder()
            .subject(usuario.getId().toString())
            .claim("email", usuario.getEmail())
            .issuedAt(java.util.Date.from(ahora))
            .expiration(java.util.Date.from(ahora.plus(expiracionMinutos, ChronoUnit.MINUTES)))
            .signWith(claveFirma)
            .compact();
    }

    // Devuelve el id de usuario si el token es valido, o vacio si esta
    // vencido, mal firmado o mal formado.
    public Optional<Integer> validarYObtenerUsuarioId(String token) {
        try {
            String subject = Jwts.parser()
                .verifyWith(claveFirma)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .getSubject();
            return Optional.of(Integer.valueOf(subject));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
