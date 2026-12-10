package com.fbn.security;

import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import com.fbn.user.UserRoleRepository;
import com.fbn.user.UserStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.EnumSet;
import java.util.Set;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final UserRepository users;
    private final UserRoleRepository userRoles;

    public JwtAuthFilter(JwtService jwt, UserRepository users, UserRoleRepository userRoles) {
        this.jwt = jwt;
        this.users = users;
        this.userRoles = userRoles;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String token = null;
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            token = header.substring(7);
        } else if (req.getRequestURI().equals("/api/notifications/stream")) {
            // EventSource cannot set headers; a short-lived access token is accepted as a query parameter for SSE only.
            token = req.getParameter("access_token");
        }
        if (token != null) {
            jwt.parseUserId(token).flatMap(users::findById)
                    .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                    .ifPresent(u -> {
                        Set<RoleName> roles = EnumSet.noneOf(RoleName.class);
                        roles.addAll(userRoles.findRoleNames(u.getId()));
                        var principal = new AuthUser(u.getId(), u.getEmail(), u.getFullName(), roles);
                        var authorities = roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r.name())).toList();
                        var auth = new UsernamePasswordAuthenticationToken(principal, null, authorities);
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    });
        }
        chain.doFilter(req, res);
    }
}
