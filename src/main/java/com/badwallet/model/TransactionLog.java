package com.badwallet.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "transaction_logs")
public class TransactionLog {
    @Id
    private String id;
    private Long walletId;
    private String type; // DEPOSIT, WITHDRAW, TRANSFER, PAYMENT
    private String amount;
    private String status;
    private String rawApiResponse; // Dump of the external API response
    private String reference;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public Long getWalletId() { return walletId; }
    public void setWalletId(Long walletId) { this.walletId = walletId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getAmount() { return amount; }
    public void setAmount(String amount) { this.amount = amount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRawApiResponse() { return rawApiResponse; }
    public void setRawApiResponse(String rawApiResponse) { this.rawApiResponse = rawApiResponse; }
    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }
}
