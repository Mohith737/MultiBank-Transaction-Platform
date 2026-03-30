package com.boot41.cardplatform.service.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.dto.auth.LoginRequest;
import com.boot41.cardplatform.dto.auth.RefreshTokenRequest;
import com.boot41.cardplatform.dto.auth.TokenResponse;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.entity.security.RefreshTokenEntity;
import com.boot41.cardplatform.exception.ForbiddenOperationException;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.security.RefreshTokenRepository;
import com.boot41.cardplatform.repository.security.UserRoleRepository;
import com.boot41.cardplatform.security.jwt.CustomUserDetailsService;
import com.boot41.cardplatform.security.jwt.JwtTokenService;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserRoleRepository userRoleRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private CustomUserDetailsService userDetailsService;

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AuthService authService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(authService, "refreshTtlSeconds", 3600L);
    }

    @Test
    void login_activeUser_issuesTokens() {
        UUID userId = UUID.randomUUID();
        UserEntity user = user(userId, UserStatus.ACTIVE);
        LoginRequest request = new LoginRequest("jane@example.com", "Pass1234");
        UserPrincipal principal = new UserPrincipal(
                userId,
                user.getEmail(),
                user.getPasswordHash(),
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Pass1234", "encoded")).thenReturn(true);
        when(userDetailsService.loadByUserIdOrThrow(userId)).thenReturn(principal);
        when(jwtTokenService.createAccessToken(principal)).thenReturn("access-token");
        when(jwtTokenService.getAccessTtlSeconds()).thenReturn(900L);

        TokenResponse response = authService.login(request);

        assertEquals("access-token", response.accessToken());
        verify(refreshTokenRepository).save(any(RefreshTokenEntity.class));
    }

    @Test
    void login_pendingKyc_throwsForbidden() {
        UUID userId = UUID.randomUUID();
        UserEntity user = user(userId, UserStatus.PENDING_KYC);
        LoginRequest request = new LoginRequest("jane@example.com", "Pass1234");

        when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Pass1234", "encoded")).thenReturn(true);

        ForbiddenOperationException ex = assertThrows(ForbiddenOperationException.class, () -> authService.login(request));

        assertEquals("Account is not ACTIVE", ex.getMessage());
        verify(userDetailsService, never()).loadByUserIdOrThrow(any());
        verify(refreshTokenRepository, never()).save(any(RefreshTokenEntity.class));
    }

    @Test
    void refresh_activeUser_rotatesToken() {
        UUID userId = UUID.randomUUID();
        UserEntity user = user(userId, UserStatus.ACTIVE);
        RefreshTokenEntity token = new RefreshTokenEntity();
        token.setUser(user);
        token.setRevoked(false);
        token.setExpiresAt(OffsetDateTime.now().plusMinutes(10));

        UserPrincipal principal = new UserPrincipal(
                userId,
                user.getEmail(),
                user.getPasswordHash(),
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.of(token));
        when(userDetailsService.loadByUserIdOrThrow(userId)).thenReturn(principal);
        when(jwtTokenService.createAccessToken(principal)).thenReturn("new-access");
        when(jwtTokenService.getAccessTtlSeconds()).thenReturn(900L);

        TokenResponse response = authService.refresh(new RefreshTokenRequest("refresh-token"));

        assertEquals("new-access", response.accessToken());
        verify(refreshTokenRepository, never()).revokeAllActiveByUserId(any());
        verify(refreshTokenRepository, times(2)).save(any(RefreshTokenEntity.class));
    }

    @Test
    void refresh_nonActive_revokesAllTokensAndThrowsForbidden() {
        UUID userId = UUID.randomUUID();
        UserEntity user = user(userId, UserStatus.RESTRICTED);
        RefreshTokenEntity token = new RefreshTokenEntity();
        token.setUser(user);
        token.setRevoked(false);
        token.setExpiresAt(OffsetDateTime.now().plusMinutes(10));

        when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.of(token));

        ForbiddenOperationException ex = assertThrows(
                ForbiddenOperationException.class,
                () -> authService.refresh(new RefreshTokenRequest("refresh-token")));

        assertEquals("Account is not ACTIVE", ex.getMessage());
        verify(refreshTokenRepository).revokeAllActiveByUserId(userId);
        verify(refreshTokenRepository, never()).save(any(RefreshTokenEntity.class));
        verify(userDetailsService, never()).loadByUserIdOrThrow(any());
    }

    @Test
    void refresh_expiredToken_throwsBadCredentials() {
        UUID userId = UUID.randomUUID();
        UserEntity user = user(userId, UserStatus.ACTIVE);
        RefreshTokenEntity token = new RefreshTokenEntity();
        token.setUser(user);
        token.setRevoked(false);
        token.setExpiresAt(OffsetDateTime.now().minusSeconds(1));

        when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.of(token));

        assertThrows(BadCredentialsException.class, () -> authService.refresh(new RefreshTokenRequest("refresh-token")));
        verify(refreshTokenRepository).save(token);
        verify(refreshTokenRepository, never()).revokeAllActiveByUserId(any());
    }

    private UserEntity user(UUID id, UserStatus status) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setEmail("jane@example.com");
        user.setPasswordHash("encoded");
        user.setStatus(status);
        return user;
    }
}
