package com.fbn.security;

import com.fbn.finance.LedgerService;
import com.fbn.user.RoleName;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/** Runs scheduled work as the non-login "System Scheduler" account so audit trails show who acted. */
public final class SystemActor {
    private SystemActor() {}

    public static final AuthUser SYSTEM = new AuthUser(LedgerService.SYSTEM_USER_ID, "system@fbn.internal", "System Scheduler", Set.of(RoleName.ACCOUNTANT));

    public static <T> T run(Supplier<T> work) {
        var previous = SecurityContextHolder.getContext().getAuthentication();
        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(SYSTEM, null,
                    List.of(new SimpleGrantedAuthority("ROLE_ACCOUNTANT"))));
            return work.get();
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }
}
