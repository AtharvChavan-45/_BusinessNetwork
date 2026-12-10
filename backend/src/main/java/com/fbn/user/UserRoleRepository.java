package com.fbn.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface UserRoleRepository extends JpaRepository<UserRole, UUID> {
    List<UserRole> findByUserId(UUID userId);

    @Query("select ur.role.roleName from UserRole ur where ur.userId = :userId")
    List<RoleName> findRoleNames(@Param("userId") UUID userId);

    boolean existsByUserIdAndRole_RoleName(UUID userId, RoleName roleName);

    void deleteByUserIdAndRole_RoleName(UUID userId, RoleName roleName);

    long countByRole_RoleName(RoleName roleName);
}
