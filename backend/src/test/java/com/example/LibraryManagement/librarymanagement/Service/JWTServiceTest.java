package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.Entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JWTServiceTest {

    private static final String SECRET = "test-secret-that-is-definitely-longer-than-32-chars";

    @Mock private RedisTemplate<String, Object> redisTemplate;
    @Mock private ValueOperations<String, Object> valueOps;

    @InjectMocks private JWTService jwtService;

    private final User user = new User();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(jwtService, "secretKey", SECRET);
        ReflectionTestUtils.setField(jwtService, "jwtExpirationSeconds", 3600L);
        jwtService.init();
        user.setEmail("student@test.local");
    }

    @Test
    void generatedTokenIsValidForItsUser() {
        String token = jwtService.generateToken(user.getEmail());

        assertThat(jwtService.extractEmail(token)).isEqualTo(user.getEmail());
        assertThat(jwtService.isTokenValid(token, user)).isTrue();
    }

    @Test
    void tokenIsNotValidForAnotherUser() {
        String token = jwtService.generateToken("someone-else@test.local");
        assertThat(jwtService.isTokenValid(token, user)).isFalse();
    }

    @Test
    void loggedOutTokenIsRejected() {
        String token = jwtService.generateToken(user.getEmail());
        when(redisTemplate.hasKey("BL:" + token)).thenReturn(true);

        assertThat(jwtService.isTokenValid(token, user)).isFalse();
    }

    @Test
    void blacklistStoresTokenOnlyUntilItWouldExpire() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        String token = jwtService.generateToken(user.getEmail());

        assertThat(jwtService.blacklistToken(token)).isTrue();

        verify(valueOps).set(eq("BL:" + token), eq(true),
                longThat(ttl -> ttl > 0 && ttl <= 3_600_000L), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void blacklistingGarbageDoesNotThrow() {
        assertThat(jwtService.blacklistToken("not-a-jwt")).isFalse();
    }

    @Test
    void tamperedTokenIsRejectedWithoutThrowing() {
        String token = jwtService.generateToken(user.getEmail());
        String tampered = token.substring(0, token.length() - 2) + "xx";

        assertThat(jwtService.isTokenValid(tampered, user)).isFalse();
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        JWTService other = new JWTService();
        ReflectionTestUtils.setField(other, "secretKey", "a-completely-different-secret-of-32+-chars");
        ReflectionTestUtils.setField(other, "jwtExpirationSeconds", 3600L);
        other.init();

        String foreignToken = other.generateToken(user.getEmail());

        assertThat(jwtService.isTokenValid(foreignToken, user)).isFalse();
    }

    @Test
    void shortSecretStopsTheAppFromStarting() {
        JWTService weak = new JWTService();
        ReflectionTestUtils.setField(weak, "secretKey", "123qweasdzxc");

        assertThatThrownBy(weak::init)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 characters");
    }
}
