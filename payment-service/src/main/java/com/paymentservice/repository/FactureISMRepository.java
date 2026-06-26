package com.paymentservice.repository;

import com.paymentservice.model.FactureISM;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface FactureISMRepository extends JpaRepository<FactureISM, String> {
    List<FactureISM> findByCodeWalletAndMois(String codeWallet, String mois);
    List<FactureISM> findByCodeWalletAndMoisAndPayee(String codeWallet, String mois, boolean payee);
    List<FactureISM> findByCodeWalletAndDateLimitPayementBetween(String codeWallet, LocalDate start, LocalDate end);
    List<FactureISM> findByCodeWalletAndDateLimitPayementBetweenAndPayee(String codeWallet, LocalDate start, LocalDate end, boolean payee);
    List<FactureISM> findByCodeWalletAndPayee(String codeWallet, boolean payee);
}
