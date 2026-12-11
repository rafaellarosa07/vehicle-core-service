package br.com.fiap.vehiclecore.repository;

import br.com.fiap.vehiclecore.domain.PaymentNotification;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentNotificationRepository extends JpaRepository<PaymentNotification, UUID> {

    List<PaymentNotification> findByPaymentCodeOrderByReceivedAtAsc(UUID paymentCode);
}
