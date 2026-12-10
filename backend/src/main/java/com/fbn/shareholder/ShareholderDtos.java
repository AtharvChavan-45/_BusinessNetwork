package com.fbn.shareholder;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class ShareholderDtos {
    private ShareholderDtos() {}

    public record RegisterShareholderRequest(@NotNull UUID userId, @NotNull LocalDate joinedAt,
                                             @Pattern(regexp = "^[A-Z]{5}[0-9]{4}[A-Z]$", message = "Invalid PAN format") String pan,
                                             @Size(max = 500) String address, String shareholderType) {}

    public record ShareholderView(UUID id, UUID userId, String shareholderCode, String name, String email, String phone,
                                  String shareholderType, String panMasked, String address, LocalDate joinedAt, String status,
                                  long totalShares, BigDecimal ownershipPercent, BigDecimal votingPercent,
                                  BigDecimal totalInvested, boolean alsoWorker) {}

    public record InvestmentRequest(@NotNull UUID shareholderId,
                                    @NotBlank String investmentType,
                                    @NotNull @DecimalMin(value = "1.00") @Digits(integer = 15, fraction = 2) BigDecimal amount,
                                    @NotBlank String paymentMethod, @Size(max = 100) String paymentReference,
                                    Instant investmentDate, @Size(max = 1000) String notes) {}

    public record InvestmentView(UUID id, UUID shareholderId, String shareholderCode, String shareholderName, String investmentType,
                                 BigDecimal amount, String paymentMethod, String paymentReference, Instant investmentDate,
                                 String status, String transactionNumber, String notes) {}

    public record AllotmentRequest(@NotNull UUID shareholderId, UUID shareClassId, @Positive long numberOfShares,
                                   @NotNull @DecimalMin("0.01") BigDecimal pricePerShare, @NotNull UUID investmentId,
                                   @Size(max = 1000) String notes) {}

    public record RecordAllotmentRequest(@NotNull LocalDate effectiveDate, @NotNull UUID resolutionDocumentId,
                                         @Size(max = 50) String certificateNumber) {}

    public record TransferRequest(@NotNull UUID fromShareholderId, @NotNull UUID toShareholderId, UUID shareClassId,
                                  @Positive long numberOfShares, @NotNull @DecimalMin("0.00") BigDecimal considerationAmount,
                                  @Size(max = 1000) String notes) {}

    public record RecordTransferRequest(@NotNull LocalDate transferDate, @NotNull UUID instrumentDocumentId, boolean stampDutyPaid,
                                        UUID resolutionDocumentId) {}

    public record ShareTransactionView(UUID id, UUID shareholderId, String shareholderCode, String shareholderName,
                                       String transactionType, long numberOfShares, BigDecimal pricePerShare, BigDecimal amount,
                                       LocalDate effectiveDate, String status, String certificateNumber, Long distinctiveFrom,
                                       Long distinctiveTo, UUID approvalId, UUID resolutionDocumentId, String notes, Instant createdAt) {}

    public record TransferView(UUID id, UUID fromShareholderId, String fromName, UUID toShareholderId, String toName,
                               long numberOfShares, BigDecimal considerationAmount, LocalDate transferDate, String status,
                               UUID approvalId, UUID instrumentDocumentId, boolean stampDutyPaid, String notes, Instant createdAt) {}

    public record HoldingHistoryView(UUID shareholderId, String shareholderCode, String shareholderName, long numberOfShares,
                                     LocalDate effectiveFrom, LocalDate effectiveTo, String status, UUID sourceShareTransactionId) {}

    public record ExitRequestBody(@NotBlank @Size(max = 2000) String reason, @NotBlank String proposedExitRoute) {}
    public record ExitDecision(@NotBlank String status, @Size(max = 2000) String resolutionNotes) {}
    public record ExitView(UUID id, UUID shareholderId, String shareholderName, String reason, String proposedExitRoute,
                           String status, String resolutionNotes, Instant createdAt) {}

    public record AgreementRequest(@NotBlank @Size(max = 200) String agreementName, @NotNull UUID documentId,
                                   @NotNull LocalDate effectiveDate, LocalDate expiryDate, String approvalStatus) {}
    public record AgreementView(UUID id, String agreementName, int versionNumber, UUID documentId, LocalDate effectiveDate,
                                LocalDate expiryDate, String approvalStatus, Instant createdAt) {}

    public record CompanyView(UUID id, String companyName, String cin, String pan, String gstNumber, String registeredAddress,
                              LocalDate incorporationDate, BigDecimal authorizedCapital, String status) {}
    public record CompanyUpdate(@NotBlank @Size(max = 200) String companyName,
                                @Pattern(regexp = "^([LU][0-9]{5}[A-Z]{2}[0-9]{4}[A-Z]{3}[0-9]{6})?$", message = "Invalid CIN format") String cin,
                                @Pattern(regexp = "^([A-Z]{5}[0-9]{4}[A-Z])?$", message = "Invalid PAN format") String pan,
                                @Pattern(regexp = "^([0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z])?$", message = "Invalid GSTIN format") String gstNumber,
                                @Size(max = 1000) String registeredAddress, LocalDate incorporationDate,
                                @DecimalMin("0") BigDecimal authorizedCapital, @NotBlank String status) {}
}
