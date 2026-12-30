package dev.codetrack.auth;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

@Configuration
public class JwtConfig {
    @Bean SecretKey jwtKey(AuthProperties p) {
        byte[] k;
        if (p.jwtSecret() == null || p.jwtSecret().isBlank()) {
            LoggerFactory.getLogger(JwtConfig.class).warn("JWT_SECRET not set: using a random per-process key. Set it in production.");
            k = new byte[48]; new SecureRandom().nextBytes(k);
        } else {
            k = p.jwtSecret().getBytes(StandardCharsets.UTF_8);
            if (k.length < 32) throw new IllegalStateException("JWT_SECRET must be at least 32 bytes");
        }
        return new SecretKeySpec(k, "HmacSHA256");
    }
    @Bean JwtEncoder jwtEncoder(SecretKey key) { return new NimbusJwtEncoder(new ImmutableSecret<>(key)); }
    @Bean JwtDecoder jwtDecoder(SecretKey key) { return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build(); }
    @Bean PasswordEncoder passwordEncoder(AuthProperties p) { return new BCryptPasswordEncoder(p.bcryptStrength()); }
}
