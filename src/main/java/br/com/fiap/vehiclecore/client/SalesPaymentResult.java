package br.com.fiap.vehiclecore.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

/** Resposta do serviço de vendas em POST /internal/payments/{paymentCode}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SalesPaymentResult(UUID saleId, UUID paymentCode, String status, UUID vehicleId,
                                 String vehicleStatus) {
}
