package com.fbn.user;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmailIgnoreCase(@Param("email") String email);

    java.util.List<User> findByEmailEndingWithIgnoreCase(String suffix);

    boolean existsByPhone(String phone);

    @Query("""
            select u from User u where (:q is null or lower(u.fullName) like lower(concat('%', cast(:q as string), '%'))
              or lower(u.email) like lower(concat('%', cast(:q as string), '%')))
              and (:status is null or u.status = :status)
              and (:role is null or exists (select 1 from UserRole ur where ur.userId = u.id and ur.role.roleName = :role))
            """)
    Page<User> search(@Param("q") String q, @Param("status") UserStatus status, @Param("role") RoleName role, Pageable pageable);

    @Query("select u.id from User u where exists (select 1 from UserRole ur where ur.userId = u.id and ur.role.roleName in :roles) and u.status = com.fbn.user.UserStatus.ACTIVE")
    List<UUID> findActiveUserIdsWithRoles(@Param("roles") List<RoleName> roles);
}
