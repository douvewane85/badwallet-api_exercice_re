package com.paymentservice.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "factures_woyafal")
public class FactureWOYAFAL {
    @Id
    private String reference;
    private String codeWallet;
    private BigDecimal montant;
    private String mois;
    private LocalDate dateLimitPayement;
    private boolean payee;

    public FactureWOYAFAL() {}

    public FactureWOYAFAL(String reference, String codeWallet, BigDecimal montant, String mois, LocalDate dateLimitPayement, boolean payee) {
        this.reference = reference;
        this.codeWallet = codeWallet;
        this.montant = montant;
        this.mois = mois;
        this.dateLimitPayement = dateLimitPayement;
        this.payee = payee;
    }

    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }
    public String getCodeWallet() { return codeWallet; }
    public void setCodeWallet(String codeWallet) { this.codeWallet = codeWallet; }
    public BigDecimal getMontant() { return montant; }
    public void setMontant(BigDecimal montant) { this.montant = montant; }
    public String getMois() { return mois; }
    public void setMois(String mois) { this.mois = mois; }
    public LocalDate getDateLimitPayement() { return dateLimitPayement; }
    public void setDateLimitPayement(LocalDate dateLimitPayement) { this.dateLimitPayement = dateLimitPayement; }
    public boolean isPayee() { return payee; }
    public void setPayee(boolean payee) { this.payee = payee; }
}
