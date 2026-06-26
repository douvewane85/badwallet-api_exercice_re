package com.badwallet.repository;

import com.badwallet.model.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {
    Optional<Wallet> findByOwnerPhoneNumber(String phoneNumber);
    Optional<Wallet> findByCode(String code);
    boolean existsByCode(String code);
    boolean existsByOwnerPhoneNumber(String phoneNumber);
}
