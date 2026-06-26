package com.paymentservice.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(name = "unite_paiements")
public class UnitePaiement {

    @Id
    private String code; // ISM, WOYAFAL, RAPIDO
    private String nom;
    private BigDecimal solde;

    public UnitePaiement() {
    }

    public UnitePaiement(String code, String nom, BigDecimal solde) {
        this.code = code;
        this.nom = nom;
        this.solde = solde;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }
    public BigDecimal getSolde() { return solde; }
    public void setSolde(BigDecimal solde) { this.solde = solde; }
}
