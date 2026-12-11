package br.com.fiap.vehiclecore.web;

import br.com.fiap.vehiclecore.service.PaymentWebhookService;
import br.com.fiap.vehiclecore.web.dto.PaymentWebhookRequest;
import br.com.fiap.vehiclecore.web.dto.PaymentWebhookResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Webhook de pagamento", description = "Endpoint chamado pela entidade que processa o pagamento")
public class PaymentWebhookController {

    private final PaymentWebhookService paymentWebhookService;

    public PaymentWebhookController(PaymentWebhookService paymentWebhookService) {
        this.paymentWebhookService = paymentWebhookService;
    }

    @PostMapping("/webhooks/payments")
    @Operation(summary = "Informa, a partir do código do pagamento, se o pagamento foi efetuado (PAID) ou cancelado (CANCELED)")
    public PaymentWebhookResponse notifyPayment(@Valid @RequestBody PaymentWebhookRequest request) {
        return paymentWebhookService.handle(request);
    }
}
