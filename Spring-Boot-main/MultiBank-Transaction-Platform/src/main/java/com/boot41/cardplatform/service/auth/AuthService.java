package com.boot41.cardplatform.service.auth;

import com.boot41.cardplatform.dto.auth.LoginRequest;
import com.boot41.cardplatform.dto.auth.MeResponse;
import com.boot41.cardplatform.dto.auth.RefreshTokenRequest;
import com.boot41.cardplatform.dto.auth.TokenResponse;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.entity.security.RefreshTokenEntity;
import com.boot41.cardplatform.exception.ForbiddenOperationException;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.security.RefreshTokenRepository;
import com.boot41.cardplatform.repository.security.UserRoleRepository;
import com.boot41.cardplatform.security.jwt.CustomUserDetailsService;
import com.boot41.cardplatform.security.jwt.JwtTokenService;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final CustomUserDetailsService userDetailsService;
    private final JwtTokenService jwtTokenService;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.jwt.refresh-token-ttl-seconds}")
    private long refreshTtlSeconds;

    @Transactional
    public TokenResponse login(LoginRequest request) {
        UserEntity user = userRepository.findByEmail(request.email().trim().toLowerCase())
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid credentials");
        }
        assertUserActiveForAuth(user);

        UserPrincipal principal = userDetailsService.loadByUserIdOrThrow(user.getId());
        String accessToken = jwtTokenService.createAccessToken(principal);
        String refreshToken = UUID.randomUUID().toString() + UUID.randomUUID();

        RefreshTokenEntity entity = new RefreshTokenEntity();
        entity.setUser(user);
        entity.setTokenHash(hash(refreshToken));
        entity.setRevoked(false);
        entity.setExpiresAt(OffsetDateTime.now().plusSeconds(refreshTtlSeconds));
        refreshTokenRepository.save(entity);

        return new TokenResponse("Bearer", accessToken, jwtTokenService.getAccessTtlSeconds(), refreshToken);
    }

    @Transactional
    public TokenResponse refresh(RefreshTokenRequest request) {
        String tokenHash = hash(request.refreshToken());
        RefreshTokenEntity token = refreshTokenRepository.findByTokenHashAndRevokedFalse(tokenHash)
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        if (token.getExpiresAt().isBefore(OffsetDateTime.now())) {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
            throw new BadCredentialsException("Refresh token expired");
        }

        if (token.getUser().getStatus() != UserStatus.ACTIVE) {
            refreshTokenRepository.revokeAllActiveByUserId(token.getUser().getId());
            throw new ForbiddenOperationException("Account is not ACTIVE");
        }

        token.setRevoked(true);
        refreshTokenRepository.save(token);

        UserPrincipal principal = userDetailsService.loadByUserIdOrThrow(token.getUser().getId());
        String accessToken = jwtTokenService.createAccessToken(principal);
        String newRefreshToken = UUID.randomUUID().toString() + UUID.randomUUID();

        RefreshTokenEntity newToken = new RefreshTokenEntity();
        newToken.setUser(token.getUser());
        newToken.setTokenHash(hash(newRefreshToken));
        newToken.setRevoked(false);
        newToken.setExpiresAt(OffsetDateTime.now().plusSeconds(refreshTtlSeconds));
        refreshTokenRepository.save(newToken);

        return new TokenResponse("Bearer", accessToken, jwtTokenService.getAccessTtlSeconds(), newRefreshToken);
    }

    @Transactional(readOnly = true)
    public MeResponse me(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new BadCredentialsException("Invalid authentication context");
        }

        UserEntity user = userRepository.findById(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        List<String> roles = userRoleRepository.findByUserId(user.getId()).stream()
                .map(r -> r.getRoleName())
                .toList();

        return new MeResponse(user.getId(), user.getEmail(), user.getStatus().name(), roles);
    }

    private void assertUserActiveForAuth(UserEntity user) {
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenOperationException("Account is not ACTIVE");
        }
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to hash refresh token", ex);
        }
    }
}
