package br.com.fiap.vehiclecore.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

/** Registro (auditoria) de cada notificação recebida da entidade de pagamento via webhook. */
@Entity
@Table(name = "payment_notifications")
public class PaymentNotification {

    public enum Outcome {
        PROCESSED,
        REJECTED
    }

    @Id
    private UUID id;

    @Column(name = "payment_code", nullable = false)
    private UUID paymentCode;

    @Column(nullable = false, length = 10)
    private String status;

    @Column(nullable = false, length = 10)
    private String outcome;

    @Column(length = 255)
    private String detail;

    @CreationTimestamp
    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    protected PaymentNotification() {
    }

    public PaymentNotification(UUID paymentCode, String status, Outcome outcome, String detail) {
        this.id = UUID.randomUUID();
        this.paymentCode = paymentCode;
        this.status = status;
        this.outcome = outcome.name();
        this.detail = detail == null || detail.length() <= 255 ? detail : detail.substring(0, 255);
    }

    public UUID getId() {
        return id;
    }

    public UUID getPaymentCode() {
        return paymentCode;
    }

    public String getStatus() {
        return status;
    }

    public String getOutcome() {
        return outcome;
    }

    public String getDetail() {
        return detail;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }
}
