package com.fbn.user;

import com.fbn.auth.AuthDtos;
import com.fbn.auth.LoginHistoryRepository;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
public class UserAdminController {
    private final UserAdminService service;
    private final LoginHistoryRepository history;

    public UserAdminController(UserAdminService service, LoginHistoryRepository history) {
        this.service = service;
        this.history = history;
    }

    @GetMapping
    public PageResponse<AuthDtos.UserView> list(@RequestParam(required = false) String q,
                                                @RequestParam(required = false) UserStatus status,
                                                @RequestParam(required = false) RoleName role,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return service.search(q, status, role, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AuthDtos.UserView create(@Valid @RequestBody UserAdminService.CreateUserRequest r) { return service.create(r); }

    @PostMapping("/{id}/roles/{role}")
    public AuthDtos.UserView grant(@PathVariable UUID id, @PathVariable RoleName role) { return service.grantRole(id, role); }

    @DeleteMapping("/{id}/roles/{role}")
    public AuthDtos.UserView revoke(@PathVariable UUID id, @PathVariable RoleName role) { return service.revokeRole(id, role); }

    @PutMapping("/{id}/status")
    public AuthDtos.UserView status(@PathVariable UUID id, @Valid @RequestBody UserAdminService.StatusRequest r) {
        return service.setStatus(id, r);
    }

    @GetMapping("/{id}/login-history")
    public PageResponse<AuthDtos.LoginHistoryView> loginHistory(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page,
                                                                @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(history.findByUserId(id, Pages.of(page, size, null, Set.of("createdAt"), "createdAt")),
                h -> new AuthDtos.LoginHistoryView(h.getCreatedAt(), h.isSuccess(), h.getFailureReason(), h.getIpAddress(), h.getUserAgent()));
    }
}
