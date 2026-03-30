package com.boot41.cardplatform.repository.security;

import com.boot41.cardplatform.entity.security.UserRoleEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRoleRepository extends JpaRepository<UserRoleEntity, Long> {
    List<UserRoleEntity> findByUserId(UUID userId);
    boolean existsByUserIdAndRoleName(UUID userId, String roleName);
}
