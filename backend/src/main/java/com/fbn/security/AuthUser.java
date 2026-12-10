package com.fbn.security;

import com.fbn.user.RoleName;

import java.util.Set;
import java.util.UUID;

/** Authenticated principal. Roles are loaded from the database on every request, never trusted from the token. */
public record AuthUser(UUID id, String email, String fullName, Set<RoleName> roles) {
    public boolean has(RoleName role) { return roles.contains(role); }
    public boolean hasAny(RoleName... rs) {
        for (RoleName r : rs) if (roles.contains(r)) return true;
        return false;
    }
    public boolean isAdmin() { return hasAny(RoleName.ADMIN, RoleName.SUPER_ADMIN); }
    public boolean isFinance() { return hasAny(RoleName.ACCOUNTANT, RoleName.ADMIN, RoleName.SUPER_ADMIN); }
}
