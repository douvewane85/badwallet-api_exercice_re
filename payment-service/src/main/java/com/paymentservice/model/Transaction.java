package com.paymentservice.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    private String reference; // EXT-REF-XXXXXX
    private String telephone;
    private BigDecimal montant;
    private String type; // ISM, WOYAFAL, RAPIDO
    private String statut; // SUCCESS, FAILED
    private LocalDateTime date;

    public Transaction() {
    }

    public Transaction(String reference, String telephone, BigDecimal montant, String type, String statut, LocalDateTime date) {
        this.reference = reference;
        this.telephone = telephone;
        this.montant = montant;
        this.type = type;
        this.statut = statut;
        this.date = date;
    }

    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }
    public String getTelephone() { return telephone; }
    public void setTelephone(String telephone) { this.telephone = telephone; }
    public BigDecimal getMontant() { return montant; }
    public void setMontant(BigDecimal montant) { this.montant = montant; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getStatut() { return statut; }
    public void setStatut(String statut) { this.statut = statut; }
    public LocalDateTime getDate() { return date; }
    public void setDate(LocalDateTime date) { this.date = date; }
}
