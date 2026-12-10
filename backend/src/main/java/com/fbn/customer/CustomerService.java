package com.fbn.customer;

import com.fbn.audit.AuditService;
import com.fbn.common.ApiException;
import com.fbn.common.NumberGenerator;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Service
public class CustomerService {
    private final CustomerRepository repo;
    private final NumberGenerator numbers;
    private final AuditService audit;

    public CustomerService(CustomerRepository repo, NumberGenerator numbers, AuditService audit) {
        this.repo = repo;
        this.numbers = numbers;
        this.audit = audit;
    }

    public record CustomerRequest(@NotBlank @Size(max = 150) String fullName,
                                  @Pattern(regexp = "^[6-9]\\d{9}$", message = "Enter a valid 10-digit Indian mobile number") String phone,
                                  @Email String email, @Size(max = 500) String address, @Size(max = 100) String village) {}

    public record CustomerDto(UUID id, String customerCode, String fullName, String phone, String email, String address,
                              String village, boolean hasLogin, Instant createdAt) {}

    public static CustomerDto toDto(Customer c) {
        return new CustomerDto(c.getId(), c.getCustomerCode(), c.getFullName(), c.getPhone(), c.getEmail(), c.getAddress(),
                c.getVillage(), c.getUserId() != null, c.getCreatedAt());
    }

    @Transactional
    public Customer createForUser(UUID userId, String fullName, String phone, String email, String address) {
        Customer c = new Customer();
        c.setUserId(userId);
        c.setCustomerCode(numbers.next("CUS"));
        c.setFullName(fullName);
        c.setPhone(phone);
        c.setEmail(email);
        c.setAddress(address);
        c.setCreatedBy(userId);
        return repo.save(c);
    }

    /** Walk-in / phone customers added by an administrator (no login account). */
    @Transactional
    public CustomerDto create(CustomerRequest r) {
        Customer c = new Customer();
        c.setCustomerCode(numbers.next("CUS"));
        apply(c, r);
        c.setCreatedBy(CurrentUser.get().id());
        repo.save(c);
        audit.log("CUSTOMER_CREATED", "Customer", c.getId(), toDto(c));
        return toDto(c);
    }

    @Transactional
    public CustomerDto update(UUID id, CustomerRequest r) {
        Customer c = get(id);
        AuthUser me = CurrentUser.get();
        if (!me.isAdmin() && !me.id().equals(c.getUserId())) throw ApiException.forbidden("You can only edit your own profile");
        CustomerDto before = toDto(c);
        apply(c, r);
        audit.log("CUSTOMER_UPDATED", "Customer", c.getId(), before, toDto(c));
        return toDto(c);
    }

    private void apply(Customer c, CustomerRequest r) {
        c.setFullName(r.fullName().trim());
        c.setPhone(r.phone());
        c.setEmail(r.email());
        c.setAddress(r.address());
        c.setVillage(r.village());
    }

    public Customer get(UUID id) {
        return repo.findById(id).orElseThrow(() -> ApiException.notFound("Customer"));
    }

    public Customer forCurrentUser() {
        return repo.findByUserId(CurrentUser.get().id())
                .orElseThrow(() -> ApiException.forbidden("No customer profile is linked to this account"));
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerDto> search(String q, int page, int size, String sort) {
        var p = Pages.of(page, size, sort, Set.of("createdAt", "fullName", "customerCode"), "createdAt");
        return PageResponse.of(repo.search(q == null || q.isBlank() ? null : q.trim(), p), CustomerService::toDto);
    }
}
