package br.com.fiap.vehiclecore.service;

import br.com.fiap.vehiclecore.client.SalesPaymentResult;
import br.com.fiap.vehiclecore.client.SalesServiceClient;
import br.com.fiap.vehiclecore.domain.PaymentNotification;
import br.com.fiap.vehiclecore.domain.PaymentNotification.Outcome;
import br.com.fiap.vehiclecore.domain.VehicleStatus;
import br.com.fiap.vehiclecore.exception.BusinessException;
import br.com.fiap.vehiclecore.repository.PaymentNotificationRepository;
import br.com.fiap.vehiclecore.repository.VehicleRepository;
import br.com.fiap.vehiclecore.web.dto.PaymentWebhookRequest;
import br.com.fiap.vehiclecore.web.dto.PaymentWebhookResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Recebe a notificação da entidade de pagamento e repassa ao serviço de vendas (dono da venda).
 * Com a resposta, atualiza o status do veículo no cadastro principal e registra a notificação.
 */
@Service
public class PaymentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);

    private final SalesServiceClient salesServiceClient;
    private final VehicleRepository vehicleRepository;
    private final PaymentNotificationRepository notificationRepository;

    public PaymentWebhookService(SalesServiceClient salesServiceClient, VehicleRepository vehicleRepository,
                                 PaymentNotificationRepository notificationRepository) {
        this.salesServiceClient = salesServiceClient;
        this.vehicleRepository = vehicleRepository;
        this.notificationRepository = notificationRepository;
    }

    public PaymentWebhookResponse handle(PaymentWebhookRequest request) {
        String status = request.status().name();
        SalesPaymentResult result;
        try {
            result = salesServiceClient.notifyPayment(request.paymentCode(), status);
        } catch (BusinessException ex) {
            notificationRepository.save(new PaymentNotification(request.paymentCode(), status, Outcome.REJECTED,
                    ex.getMessage()));
            throw ex;
        }

        VehicleStatus vehicleStatus = "SOLD".equals(result.vehicleStatus())
                ? VehicleStatus.SOLD
                : VehicleStatus.AVAILABLE;
        vehicleRepository.findById(result.vehicleId()).ifPresentOrElse(vehicle -> {
            vehicle.changeStatus(vehicleStatus);
            vehicleRepository.save(vehicle);
        }, () -> log.warn("Veículo {} não encontrado no cadastro principal", result.vehicleId()));

        notificationRepository.save(new PaymentNotification(request.paymentCode(), status, Outcome.PROCESSED, null));
        return new PaymentWebhookResponse(request.paymentCode(), result.status(), result.saleId(), result.vehicleId(),
                result.vehicleStatus());
    }
}
