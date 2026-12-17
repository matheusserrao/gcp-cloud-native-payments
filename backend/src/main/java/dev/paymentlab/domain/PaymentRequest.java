package dev.paymentlab.domain;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Business content of a payment. Amounts are integer minor units, never floating point. */
public record PaymentRequest(
        @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String merchantReference,
        @NotNull @Min(1) @Max(1_000_000) Long amountMinor,
        @NotNull @Pattern(regexp = "EUR|USD") String currency) {

    /** Hash of the validated fields, so JSON formatting and key order do not matter. */
    public String contentHash() {
        return Hashing.sha256(merchantReference + "|" + amountMinor + "|" + currency);
    }
}
