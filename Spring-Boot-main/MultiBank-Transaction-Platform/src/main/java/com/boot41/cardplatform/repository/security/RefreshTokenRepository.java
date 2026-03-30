package com.boot41.cardplatform.repository.security;

import com.boot41.cardplatform.entity.security.RefreshTokenEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, Long> {
    Optional<RefreshTokenEntity> findByTokenHashAndRevokedFalse(String tokenHash);

    @Modifying
    @Query("update RefreshTokenEntity r set r.revoked = true where r.user.id = :userId and r.revoked = false")
    int revokeAllActiveByUserId(@Param("userId") UUID userId);
}
