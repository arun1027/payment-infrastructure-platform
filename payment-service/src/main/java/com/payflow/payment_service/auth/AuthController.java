package com.payflow.payment_service.auth;

import com.payflow.payment_service.common.LedgerException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@RestController
@RequestMapping("/v1/auth")
public class AuthController {
    public record Credentials(@NotBlank @Email String email, @NotBlank @Size(min = 8, max = 72) String password) {}

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwt;

    public AuthController(UserRepository users, PasswordEncoder encoder, JwtEncoder jwt) {
        this.users = users; this.encoder = encoder; this.jwt = jwt;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody Credentials c) {
        String email = c.email().trim().toLowerCase();
        try {
            var u = users.create(email, encoder.encode(c.password()));
            return ResponseEntity.status(201).body(Map.of("id", u.id(), "email", u.email()));
        } catch (DuplicateKeyException e) {
            throw new LedgerException("EMAIL_TAKEN", "Email already registered");
        }
    }

    @PostMapping("/login")
    public Map<String, String> login(@Valid @RequestBody Credentials c) {
        var user = users.findByEmail(c.email().trim().toLowerCase())
            .filter(u -> encoder.matches(c.password(), u.passwordHash()))
            .orElseThrow(() -> new LedgerException("INVALID_CREDENTIALS", "Invalid email or password"));
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
            .subject(user.id().toString()).claim("role", user.role())
            .issuedAt(now).expiresAt(now.plus(15, ChronoUnit.MINUTES)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return Map.of("accessToken", jwt.encode(JwtEncoderParameters.from(header, claims)).getTokenValue());
    }
}
