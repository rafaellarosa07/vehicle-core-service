package br.com.fiap.vehiclecore.web.dto;

import java.util.UUID;

public record PaymentWebhookResponse(UUID paymentCode, String status, UUID saleId, UUID vehicleId,
                                     String vehicleStatus) {
}
