package br.com.fiap.vehiclecore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.fiap.vehiclecore.client.SalesPaymentResult;
import br.com.fiap.vehiclecore.client.SalesServiceClient;
import br.com.fiap.vehiclecore.client.SalesVehiclePayload;
import br.com.fiap.vehiclecore.domain.PaymentNotification;
import br.com.fiap.vehiclecore.domain.VehicleStatus;
import br.com.fiap.vehiclecore.exception.BusinessException;
import br.com.fiap.vehiclecore.repository.PaymentNotificationRepository;
import br.com.fiap.vehiclecore.repository.VehicleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CoreApiIntegrationTest {

    private static final String WEBHOOK_SECRET = "webhook-test";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private PaymentNotificationRepository notificationRepository;

    @MockitoBean
    private SalesServiceClient salesServiceClient;

    @BeforeEach
    void cleanDatabase() {
        notificationRepository.deleteAll();
        vehicleRepository.deleteAll();
    }

    private static String vehicleJson(String model, int year, String price) {
        return """
                {"brand":"Toyota","model":"%s","year":%d,"color":"Prata","price":%s}
                """.formatted(model, year, price);
    }

    private ResultActions createVehicle(String json) throws Exception {
        return mvc.perform(post("/vehicles").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private UUID createVehicleOk(String model, String price) throws Exception {
        String body = createVehicle(vehicleJson(model, 2022, price)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(mapper.readTree(body).get("id").asText());
    }

    private ResultActions webhook(UUID paymentCode, String status, String secret) throws Exception {
        var request = post("/webhooks/payments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentCode\":\"" + paymentCode + "\",\"status\":\"" + status + "\"}");
        if (secret != null) {
            request.header("X-Webhook-Secret", secret);
        }
        return mvc.perform(request);
    }

    // ---------- cadastro ----------

    @Test
    void shouldCreateVehicleAndSyncWithSalesService() throws Exception {
        String body = createVehicle(vehicleJson("Corolla", 2022, "150000.00"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/vehicles/")))
                .andExpect(jsonPath("$.status").value("AVAILABLE"))
                .andExpect(jsonPath("$.price").value(150000.00))
                .andReturn().getResponse().getContentAsString();

        UUID id = UUID.fromString(mapper.readTree(body).get("id").asText());
        verify(salesServiceClient).upsertVehicle(eq(id),
                eq(new SalesVehiclePayload("Toyota", "Corolla", 2022, "Prata", new BigDecimal("150000.00"))));
        assertThat(vehicleRepository.findById(id)).isPresent();
    }

    @Test
    void shouldValidateVehicle() throws Exception {
        createVehicle("{\"brand\":\"\",\"year\":1800,\"price\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details", hasSize(5)));

        createVehicle(vehicleJson("Corolla", 2999, "1000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Ano")));

        createVehicle("not json").andExpect(status().isBadRequest());
        verify(salesServiceClient, never()).upsertVehicle(any(), any());
    }

    @Test
    void shouldRollbackCreationWhenSalesServiceIsUnavailable() throws Exception {
        doThrow(new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "SALES_SERVICE_UNAVAILABLE", "indisponível"))
                .when(salesServiceClient).upsertVehicle(any(), any());

        createVehicle(vehicleJson("Corolla", 2022, "150000"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("SALES_SERVICE_UNAVAILABLE"));

        assertThat(vehicleRepository.count()).isZero();
    }

    // ---------- edição ----------

    @Test
    void shouldUpdateVehicle() throws Exception {
        UUID id = createVehicleOk("Corolla", "150000");

        mvc.perform(put("/vehicles/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson("Corolla XEi", 2023, "145000")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("Corolla XEi"))
                .andExpect(jsonPath("$.year").value(2023));

        verify(salesServiceClient).upsertVehicle(eq(id),
                eq(new SalesVehiclePayload("Toyota", "Corolla XEi", 2023, "Prata", new BigDecimal("145000"))));
        mvc.perform(get("/vehicles/{id}", id)).andExpect(jsonPath("$.price").value(145000));
    }

    @Test
    void shouldKeepLocalDataWhenSalesServiceRejectsUpdate() throws Exception {
        UUID id = createVehicleOk("Corolla", "150000");
        doThrow(BusinessException.conflict("Serviço de vendas: Veículo possui venda em andamento"))
                .when(salesServiceClient).upsertVehicle(eq(id), any());

        mvc.perform(put("/vehicles/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson("Outro", 2022, "1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("venda em andamento")));

        mvc.perform(get("/vehicles/{id}", id)).andExpect(jsonPath("$.model").value("Corolla"));
    }

    @Test
    void shouldNotUpdateSoldOrUnknownVehicle() throws Exception {
        UUID id = createVehicleOk("Corolla", "150000");
        var vehicle = vehicleRepository.findById(id).orElseThrow();
        vehicle.changeStatus(VehicleStatus.SOLD);
        vehicleRepository.save(vehicle);

        mvc.perform(put("/vehicles/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson("Outro", 2022, "1")))
                .andExpect(status().isConflict());

        mvc.perform(put("/vehicles/{id}", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson("Outro", 2022, "1")))
                .andExpect(status().isNotFound());

        mvc.perform(put("/vehicles/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson("Outro", 3000, "1")))
                .andExpect(status().isBadRequest());
    }

    // ---------- consultas ----------

    @Test
    void shouldFindAndListVehicles() throws Exception {
        createVehicleOk("Hilux", "300000");
        UUID cheap = createVehicleOk("Etios", "60000");
        var sold = vehicleRepository.findById(cheap).orElseThrow();
        sold.changeStatus(VehicleStatus.SOLD);
        vehicleRepository.save(sold);

        mvc.perform(get("/vehicles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].model").value("Etios"));

        mvc.perform(get("/vehicles").param("status", "AVAILABLE"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].model").value("Hilux"));

        mvc.perform(get("/vehicles/{id}", cheap)).andExpect(status().isOk());
        mvc.perform(get("/vehicles/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/vehicles/abc")).andExpect(status().isBadRequest());
    }

    // ---------- webhook de pagamento ----------

    @Test
    void shouldMarkVehicleAsSoldWhenPaymentIsConfirmed() throws Exception {
        UUID vehicleId = createVehicleOk("Corolla", "150000");
        UUID paymentCode = UUID.randomUUID();
        UUID saleId = UUID.randomUUID();
        when(salesServiceClient.notifyPayment(paymentCode, "PAID"))
                .thenReturn(new SalesPaymentResult(saleId, paymentCode, "PAID", vehicleId, "SOLD"));

        webhook(paymentCode, "PAID", WEBHOOK_SECRET)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.saleId").value(saleId.toString()))
                .andExpect(jsonPath("$.vehicleStatus").value("SOLD"));

        mvc.perform(get("/vehicles/{id}", vehicleId)).andExpect(jsonPath("$.status").value("SOLD"));
        List<PaymentNotification> log = notificationRepository.findByPaymentCodeOrderByReceivedAtAsc(paymentCode);
        assertThat(log).singleElement().satisfies(n -> assertThat(n.getOutcome()).isEqualTo("PROCESSED"));
    }

    @Test
    void shouldKeepVehicleAvailableWhenPaymentIsCanceled() throws Exception {
        UUID vehicleId = createVehicleOk("Corolla", "150000");
        UUID paymentCode = UUID.randomUUID();
        when(salesServiceClient.notifyPayment(paymentCode, "CANCELED"))
                .thenReturn(new SalesPaymentResult(UUID.randomUUID(), paymentCode, "CANCELED", vehicleId, "AVAILABLE"));

        webhook(paymentCode, "CANCELED", WEBHOOK_SECRET)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleStatus").value("AVAILABLE"));

        mvc.perform(get("/vehicles/{id}", vehicleId)).andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    @Test
    void shouldAcceptPaymentEvenIfVehicleIsUnknownLocally() throws Exception {
        UUID paymentCode = UUID.randomUUID();
        when(salesServiceClient.notifyPayment(paymentCode, "PAID"))
                .thenReturn(new SalesPaymentResult(UUID.randomUUID(), paymentCode, "PAID", UUID.randomUUID(), "SOLD"));

        webhook(paymentCode, "PAID", WEBHOOK_SECRET).andExpect(status().isOk());
    }

    @Test
    void shouldRecordRejectedPaymentNotification() throws Exception {
        UUID paymentCode = UUID.randomUUID();
        when(salesServiceClient.notifyPayment(paymentCode, "PAID"))
                .thenThrow(BusinessException.notFound("Serviço de vendas: Pagamento não encontrado"));

        webhook(paymentCode, "PAID", WEBHOOK_SECRET)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message", containsString("Pagamento não encontrado")));

        assertThat(notificationRepository.findByPaymentCodeOrderByReceivedAtAsc(paymentCode))
                .singleElement()
                .satisfies(n -> {
                    assertThat(n.getOutcome()).isEqualTo("REJECTED");
                    assertThat(n.getDetail()).contains("não encontrado");
                    assertThat(n.getStatus()).isEqualTo("PAID");
                    assertThat(n.getId()).isNotNull();
                    assertThat(n.getReceivedAt()).isNotNull();
                });
    }

    @Test
    void shouldProtectAndValidateWebhook() throws Exception {
        webhook(UUID.randomUUID(), "PAID", null).andExpect(status().isUnauthorized());
        webhook(UUID.randomUUID(), "PAID", "wrong").andExpect(status().isUnauthorized());
        webhook(UUID.randomUUID(), "UNKNOWN", WEBHOOK_SECRET).andExpect(status().isBadRequest());
        verify(salesServiceClient, never()).notifyPayment(any(), any());
    }

    // ---------- infraestrutura ----------

    @Test
    void shouldExposeHealthAndDocs() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mvc.perform(get("/nope")).andExpect(status().isNotFound());
    }
}
