package com.payflow.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record TransferRequest(
        @NotBlank(message = "Recipient wallet code is required")
        @Size(max = 40, message = "Recipient wallet code must be at most 40 characters")
        String recipientWalletCode,

        @NotNull(message = "Amount is required")
        @DecimalMin(value = "1.00", message = "Transfer amount must be at least 1.00")
        @DecimalMax(value = "100000.00", message = "Transfer amount cannot exceed 100000.00")
        @Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places")
        BigDecimal amount,

        @Size(max = 255, message = "Description must be at most 255 characters")
        String description
) {
}
