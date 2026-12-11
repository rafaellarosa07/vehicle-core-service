package br.com.fiap.vehiclecore.client;

import br.com.fiap.vehiclecore.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Integração HTTP com o serviço de venda de veículos. O serviço principal é dono do cadastro do veículo
 * e apenas notifica o serviço de vendas; listagens e compras ficam exclusivamente no serviço de vendas.
 */
@Component
public class SalesServiceClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public SalesServiceClient(@Qualifier("salesRestClient") RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    /** Cria/atualiza o veículo no serviço de vendas (disponibilizando-o para venda). */
    public void upsertVehicle(UUID vehicleId, SalesVehiclePayload payload) {
        execute(() -> restClient.put()
                .uri("/internal/vehicles/{id}", vehicleId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity());
    }

    /** Repassa o resultado do pagamento para o serviço de vendas efetivar ou cancelar a venda. */
    public SalesPaymentResult notifyPayment(UUID paymentCode, String status) {
        return execute(() -> restClient.post()
                .uri("/internal/payments/{paymentCode}", paymentCode)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", status))
                .retrieve()
                .body(SalesPaymentResult.class));
    }

    private <T> T execute(Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientResponseException ex) {
            throw translate(ex);
        } catch (ResourceAccessException ex) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "SALES_SERVICE_UNAVAILABLE",
                    "Serviço de vendas indisponível no momento");
        }
    }

    private BusinessException translate(RestClientResponseException ex) {
        int code = ex.getStatusCode().value();
        String message = extractMessage(ex.getResponseBodyAsString(), code);
        return switch (code) {
            case 400 -> new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
            case 404 -> BusinessException.notFound(message);
            case 409 -> BusinessException.conflict(message);
            default -> new BusinessException(HttpStatus.BAD_GATEWAY, "SALES_SERVICE_ERROR",
                    "Falha na comunicação com o serviço de vendas (HTTP " + code + ")");
        };
    }

    private String extractMessage(String body, int code) {
        try {
            String message = objectMapper.readTree(body).path("message").asText("");
            if (!message.isBlank()) {
                return "Serviço de vendas: " + message;
            }
        } catch (Exception ignored) {
            // corpo não é JSON: usa mensagem genérica
        }
        return "Serviço de vendas respondeu HTTP " + code;
    }
}
