package com.fbn.customer;

import com.fbn.common.ApiException;
import com.fbn.common.PageResponse;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {
    private final CustomerService service;

    public CustomerController(CustomerService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','ACCOUNTANT')")
    public PageResponse<CustomerService.CustomerDto> list(@RequestParam(required = false) String q,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size,
                                                          @RequestParam(required = false) String sort) {
        return service.search(q, page, size, sort);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public CustomerService.CustomerDto create(@Valid @RequestBody CustomerService.CustomerRequest r) {
        return service.create(r);
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    public CustomerService.CustomerDto me() {
        return CustomerService.toDto(service.forCurrentUser());
    }

    @GetMapping("/{id}")
    public CustomerService.CustomerDto get(@PathVariable UUID id) {
        Customer c = service.get(id);
        AuthUser me = CurrentUser.get();
        if (!me.isFinance() && !me.id().equals(c.getUserId())) throw ApiException.forbidden("Not permitted");
        return CustomerService.toDto(c);
    }

    @PutMapping("/{id}")
    public CustomerService.CustomerDto update(@PathVariable UUID id, @Valid @RequestBody CustomerService.CustomerRequest r) {
        return service.update(id, r);
    }
}
