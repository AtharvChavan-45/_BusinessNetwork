package com.fbn.unit;

import com.fbn.audit.AuditService;
import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.booking.BookingRepositories.BookingRepository;
import com.fbn.booking.BookingRepositories.PaymentRepository;
import com.fbn.booking.BookingService;
import com.fbn.booking.PaymentGateway;
import com.fbn.common.ApiException;
import com.fbn.common.NumberGenerator;
import com.fbn.config.FbnProperties;
import com.fbn.customer.CustomerRepository;
import com.fbn.finance.LedgerService;
import com.fbn.notification.NotificationService;
import com.fbn.security.AuthUser;
import com.fbn.support.RefundService;
import com.fbn.support.SupportEntities.Refund;
import com.fbn.support.SupportEntities.RefundRepository;
import com.fbn.user.RoleName;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Maker-checker rules on refunds, with all collaborators mocked. */
@ExtendWith(MockitoExtension.class)
class RefundServiceTest {
    @Mock RefundRepository refunds;
    @Mock PaymentRepository payments;
    @Mock BookingRepository bookings;
    @Mock BookingService bookingService;
    @Mock CustomerRepository customers;
    @Mock PaymentGateway gateway;
    @Mock LedgerService ledger;
    @Mock NumberGenerator numbers;
    @Mock AuditService audit;
    @Mock NotificationService notifications;
    @Mock BlockchainOutboxService outbox;
    @Mock FbnProperties props;
    @InjectMocks RefundService service;

    private final UUID accountant = UUID.randomUUID();

    private void loginAs(UUID id) {
        var u = new AuthUser(id, "a@x.test", "Accountant", Set.of(RoleName.ACCOUNTANT));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, java.util.List.of()));
    }

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    private Refund requested(UUID requestedBy) {
        Refund r = new Refund();
        r.setRefundStatus("REQUESTED");
        r.setRequestedBy(requestedBy);
        r.setCustomerId(UUID.randomUUID());
        r.setRefundAmount(new BigDecimal("500.00"));
        return r;
    }

    @Test
    void requesterCannotApproveOwnRefund() {
        loginAs(accountant);
        when(refunds.findForUpdate(any())).thenReturn(Optional.of(requested(accountant)));
        assertThatThrownBy(() -> service.decide(UUID.randomUUID(), new RefundService.Decision(true, null)))
                .isInstanceOf(ApiException.class).hasMessageContaining("you requested");
        verifyNoInteractions(ledger);
    }

    @Test
    void cannotProcessBeforeApproval() {
        loginAs(accountant);
        when(refunds.findForUpdate(any())).thenReturn(Optional.of(requested(UUID.randomUUID())));
        assertThatThrownBy(() -> service.process(UUID.randomUUID(), new RefundService.ProcessRequest("UTR1")))
                .isInstanceOf(ApiException.class).hasMessageContaining("approved");
        verifyNoInteractions(ledger, gateway);
    }

    @Test
    void rejectionNeedsReason() {
        loginAs(accountant);
        when(refunds.findForUpdate(any())).thenReturn(Optional.of(requested(UUID.randomUUID())));
        when(customers.findById(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.decide(UUID.randomUUID(), new RefundService.Decision(false, " ")))
                .isInstanceOf(ApiException.class).hasMessageContaining("reason");
    }
}
