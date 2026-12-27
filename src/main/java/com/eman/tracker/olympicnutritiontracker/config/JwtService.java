package com.eman.tracker.olympicnutritiontracker.config;

import com.eman.tracker.olympicnutritiontracker.model.RevokedSession;
import com.eman.tracker.olympicnutritiontracker.repository.RevokedSessionRepository;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final JwtParser parser;
    private final long jwtExpiration;

    private final RevokedSessionRepository revoked;

    public JwtService(RevokedSessionRepository revoked, @Value("${jwt.secret}") String secret, @Value("${jwt.expiration}") long jwtExpiration) {
        this.revoked = revoked;
        byte[] key;
        try {
            key = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("JWT_SECRET must be Base64-encoded");
        }
        if (key.length < 32) {
            throw new IllegalArgumentException("JWT_SECRET must decode to at least 32 bytes");
        }
        if (jwtExpiration <= 0) {
            throw new IllegalArgumentException("JWT expiration must be positive");
        }
        this.signingKey = Keys.hmacShaKeyFor(key);
        this.parser = Jwts.parser().verifyWith(signingKey).build();
        this.jwtExpiration = jwtExpiration;
    }

    public String extractUsername(String token) {
        try {
            Claims claims = parser.parseSignedClaims(token).getPayload();
            if (claims.getId() == null || revoked.existsById(claims.getId())) return null;
            String subject = claims.getSubject();
            return claims.getExpiration() == null || subject == null || subject.isBlank() ? null : subject;
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }

    @Transactional
    public void revoke(String token) {
        try {
            Claims claims = parser.parseSignedClaims(token).getPayload();
            revoked.purgeExpired(System.currentTimeMillis());
            revoked.save(new RevokedSession(claims.getId(), claims.getExpiration().getTime()));
        } catch (io.jsonwebtoken.ExpiredJwtException ignored) {
            // Expiration between the authentication filter and logout already invalidated it.
        }
    }

    public String generateToken(UserDetails userDetails) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userDetails.getUsername())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(jwtExpiration)))
                .signWith(signingKey)
                .compact();
    }
}
