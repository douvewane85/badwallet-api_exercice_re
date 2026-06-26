package com.paymentservice.repository;

import com.paymentservice.model.FactureWOYAFAL;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface FactureWOYAFALRepository extends JpaRepository<FactureWOYAFAL, String> {
    List<FactureWOYAFAL> findByCodeWalletAndMois(String codeWallet, String mois);
    List<FactureWOYAFAL> findByCodeWalletAndMoisAndPayee(String codeWallet, String mois, boolean payee);
    List<FactureWOYAFAL> findByCodeWalletAndDateLimitPayementBetween(String codeWallet, LocalDate start, LocalDate end);
    List<FactureWOYAFAL> findByCodeWalletAndDateLimitPayementBetweenAndPayee(String codeWallet, LocalDate start, LocalDate end, boolean payee);
    List<FactureWOYAFAL> findByCodeWalletAndPayee(String codeWallet, boolean payee);
}
