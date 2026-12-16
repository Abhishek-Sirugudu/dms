package com.example.dms.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.dms.user.AppUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

class JwtServiceValidationTest {

    @Test
    void rejectsDefaultJwtSecretInProduction() {
        JwtService jwtService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "prod"),
            "dms-lite-secret-key-must-be-at-least-32-characters",
            180
        );

        assertThatThrownBy(jwtService::validateSecret)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("must not use a known default secret");
    }

    @Test
    void rejectsDefaultJwtSecretWhenNoProfileActive() {
        JwtService jwtService = jwtService(
            new MockEnvironment(),
            "dms-lite-secret-key-must-be-at-least-32-characters",
            180
        );

        assertThatThrownBy(jwtService::validateSecret)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("must not use a known default secret");
    }

    @Test
    void allowsLocalDevSecretOnlyInLocalOrTestProfile() {
        JwtService localService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "local"),
            "dms-lite-local-dev-only-secret-key-at-least-32-bytes",
            180
        );
        JwtService testService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "test"),
            "dms-lite-test-only-secret-key-at-least-32-bytes",
            180
        );

        assertThatCode(localService::validateSecret).doesNotThrowAnyException();
        assertThatCode(testService::validateSecret).doesNotThrowAnyException();
    }

    @Test
    void rejectsPlaceholderJwtSecretInProduction() {
        JwtService jwtService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "prod"),
            "replace-with-strong-random-64-char-secret",
            180
        );

        assertThatThrownBy(jwtService::validateSecret)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("must not use a known default secret");
    }

    @Test
    void rejectsShortOrBlankJwtSecret() {
        JwtService shortService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "local"),
            "too-short",
            180
        );
        JwtService blankService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "local"),
            "   ",
            180
        );

        assertThatThrownBy(shortService::validateSecret)
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("APP_JWT_SECRET must be at least 32 bytes");
        assertThatThrownBy(blankService::validateSecret)
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("APP_JWT_SECRET must be at least 32 bytes");
    }

    @Test
    void acceptsStrongJwtSecretInProduction() {
        JwtService jwtService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "prod"),
            "strong-production-secret-with-more-than-32-characters",
            30
        );

        assertThatCode(jwtService::validateSecret).doesNotThrowAnyException();
    }

    @Test
    void rejectsNonPositiveJwtExpiration() {
        JwtService jwtService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "local"),
            "local-secret-with-more-than-32-characters",
            0
        );

        assertThatThrownBy(jwtService::validateSecret)
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("APP_JWT_MINUTES must be greater than zero");
    }

    @Test
    void generatedTokenIncludesKidHeaderAndSupportsPreviousSecretRotation() {
        String oldSecret = "old-production-secret-key-at-least-32-bytes-long";
        String newSecret = "new-production-secret-key-at-least-32-bytes-long";

        JwtService oldService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "prod"),
            oldSecret,
            60
        );
        JwtService rotatedService = jwtService(
            new MockEnvironment().withProperty("spring.profiles.active", "prod"),
            newSecret,
            60
        );
        ReflectionTestUtils.setField(rotatedService, "previousSecret", oldSecret);

        AppUser user = AppUser.builder().id(42L).tenantId(7L).username("owner").active(true).build();
        String oldToken = oldService.token(user);
        String headerJson = new String(Base64.getUrlDecoder().decode(oldToken.split("\\.")[0]), StandardCharsets.UTF_8);

        assertThat(headerJson).contains("\"kid\":\"" + oldService.currentKeyId() + "\"");

        Claims claims = rotatedService.parse(oldToken);
        assertThat(claims.getSubject()).isEqualTo("owner");
        assertThat(claims.get("tenantId", Long.class)).isEqualTo(7L);

        assertThat(Jwts.parser().verifyWith(oldService.key()).build().parseSignedClaims(oldToken).getHeader().getKeyId())
            .isEqualTo(oldService.currentKeyId());

        ReflectionTestUtils.setField(rotatedService, "previousSecret", "");
        assertThatThrownBy(() -> rotatedService.parse(oldToken)).isInstanceOf(JwtException.class);
    }

    private JwtService jwtService(MockEnvironment environment, String secret, long minutes) {
        JwtService jwtService = new JwtService(environment);
        ReflectionTestUtils.setField(jwtService, "secret", secret);
        ReflectionTestUtils.setField(jwtService, "previousSecret", "");
        ReflectionTestUtils.setField(jwtService, "minutes", minutes);
        return jwtService;
    }
}
