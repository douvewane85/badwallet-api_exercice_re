package com.badwallet.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "wallet_events")
public class WalletEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long walletId;

    private String eventType; // WALLET_CREATED, DEPOSIT, WITHDRAWAL, TRANSFER_SENT, TRANSFER_RECEIVED, PAYMENT_COMPLETED

    private BigDecimal amount;

    private BigDecimal fees;

    @Column(length = 1000)
    private String metadata; // Infos complémentaires (référence Stripe/Twilio, nom du service de paiement, etc.)

    private String status; // SUCCESS, FAILED

    private LocalDateTime createdAt;

    public WalletEvent() {
    }

    public WalletEvent(Long walletId, String eventType, BigDecimal amount, BigDecimal fees, String metadata, String status, LocalDateTime createdAt) {
        this.walletId = walletId;
        this.eventType = eventType;
        this.amount = amount;
        this.fees = fees;
        this.metadata = metadata;
        this.status = status;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getWalletId() { return walletId; }
    public void setWalletId(Long walletId) { this.walletId = walletId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BigDecimal getFees() { return fees; }
    public void setFees(BigDecimal fees) { this.fees = fees; }
    public String getMetadata() { return metadata; }
    public void setMetadata(String metadata) { this.metadata = metadata; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
