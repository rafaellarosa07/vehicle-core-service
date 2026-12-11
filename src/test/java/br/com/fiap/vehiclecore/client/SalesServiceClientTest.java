package br.com.fiap.vehiclecore.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.fiap.vehiclecore.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class SalesServiceClientTest {

    private static final String BASE = "http://sales.test";
    private static final SalesVehiclePayload PAYLOAD =
            new SalesVehiclePayload("Fiat", "Argo", 2023, "Vermelho", new BigDecimal("80000.00"));

    private MockRestServiceServer server;
    private SalesServiceClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE).defaultHeader("X-Internal-Token", "t");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new SalesServiceClient(builder.build(), new ObjectMapper());
    }

    @Test
    void shouldSendVehicleToSalesService() {
        UUID id = UUID.randomUUID();
        server.expect(requestTo(BASE + "/internal/vehicles/" + id))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header("X-Internal-Token", "t"))
                .andExpect(content().json("{\"brand\":\"Fiat\",\"model\":\"Argo\",\"year\":2023,\"price\":80000.00}"))
                .andRespond(withStatus(HttpStatus.CREATED));

        client.upsertVehicle(id, PAYLOAD);

        server.verify();
    }

    @Test
    void shouldForwardPaymentAndReadResult() {
        UUID code = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        server.expect(requestTo(BASE + "/internal/payments/" + code))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"status\":\"PAID\"}"))
                .andRespond(withSuccess("""
                        {"saleId":"%s","paymentCode":"%s","status":"PAID","vehicleId":"%s","vehicleStatus":"SOLD","x":1}
                        """.formatted(UUID.randomUUID(), code, vehicleId), MediaType.APPLICATION_JSON));

        SalesPaymentResult result = client.notifyPayment(code, "PAID");

        assertThat(result.status()).isEqualTo("PAID");
        assertThat(result.vehicleId()).isEqualTo(vehicleId);
        assertThat(result.vehicleStatus()).isEqualTo("SOLD");
    }

    @Test
    void shouldTranslateConflictKeepingSalesMessage() {
        server.expect(requestTo(BASE + "/internal/vehicles/" + UUID.fromString("00000000-0000-0000-0000-000000000001")))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"CONFLICT\",\"message\":\"Veículo já foi vendido\"}"));

        assertThatThrownBy(() -> client.upsertVehicle(UUID.fromString("00000000-0000-0000-0000-000000000001"), PAYLOAD))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.getMessage()).isEqualTo("Serviço de vendas: Veículo já foi vendido");
                });
    }

    @Test
    void shouldTranslateNotFoundAndBadRequest() {
        UUID code = UUID.randomUUID();
        server.expect(requestTo(BASE + "/internal/payments/" + code))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"Pagamento não encontrado\"}"));
        server.expect(requestTo(BASE + "/internal/payments/" + code))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("not json"));
        server.expect(requestTo(BASE + "/internal/payments/" + code))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("{}"));

        assertThatThrownBy(() -> client.notifyPayment(code, "PAID"))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> client.notifyPayment(code, "PAID"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getMessage()).isEqualTo("Serviço de vendas respondeu HTTP 400");
                });
        assertThatThrownBy(() -> client.notifyPayment(code, "PAID"))
                .hasMessage("Serviço de vendas respondeu HTTP 400");
    }

    @Test
    void shouldMapServerErrorsToBadGateway() {
        UUID id = UUID.randomUUID();
        server.expect(requestTo(BASE + "/internal/vehicles/" + id)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.upsertVehicle(id, PAYLOAD))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(ex.getCode()).isEqualTo("SALES_SERVICE_ERROR");
                });
    }

    @Test
    void shouldMapConnectionFailureToServiceUnavailable() {
        UUID id = UUID.randomUUID();
        server.expect(requestTo(BASE + "/internal/vehicles/" + id))
                .andRespond(withException(new IOException("connection refused")));

        assertThatThrownBy(() -> client.upsertVehicle(id, PAYLOAD))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
