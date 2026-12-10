package com.fbn.security;

import com.fbn.common.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

public final class CurrentUser {
    private CurrentUser() {}

    public static AuthUser get() {
        return find().orElseThrow(() -> ApiException.unauthorized("Authentication required"));
    }

    public static Optional<AuthUser> find() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof AuthUser u) return Optional.of(u);
        return Optional.empty();
    }
}
