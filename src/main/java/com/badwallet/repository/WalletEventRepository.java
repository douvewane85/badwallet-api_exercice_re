package com.badwallet.repository;

import com.badwallet.model.WalletEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface WalletEventRepository extends JpaRepository<WalletEvent, Long> {
    List<WalletEvent> findByWalletIdOrderByCreatedAtAsc(Long walletId);
}
