package br.com.fiap.vehiclecore.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Payload enviado pela entidade que processa o pagamento. */
public record PaymentWebhookRequest(
        @Schema(description = "Código do pagamento devolvido na criação da venda") @NotNull UUID paymentCode,
        @Schema(description = "PAID (pagamento efetuado) ou CANCELED (pagamento cancelado)", example = "PAID")
        @NotNull PaymentStatus status) {

    public enum PaymentStatus {
        PAID,
        CANCELED
    }
}
