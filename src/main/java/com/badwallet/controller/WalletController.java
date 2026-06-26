package com.badwallet.controller;

import com.badwallet.model.Wallet;
import com.badwallet.model.WalletEvent;
import com.badwallet.repository.WalletRepository;
import com.badwallet.service.WalletManagerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.MediaType;
import java.math.BigDecimal;
import java.util.List;

/**
 * --- ÉTUDE COMPARATIVE : SI...SINON IMBRIQUÉ vs SELON...CAS (RG4) ---
 * 
 * 1. Clarté & Lisibilité :
 * - "selon...cas" (switch-case) est plus lisible pour des choix discrets (comme
 * des choix de menu).
 * Chaque "cas" est indenté et structuré de manière uniforme.
 * - "si...sinon" (if-else) imbriqué crée une cascade indentée ("pyramide de la
 * mort") et est plus difficile à lire.
 * 
 * 2. Performances :
 * - Le compilateur Java compile le "switch" en tables de sauts directes
 * (instructions bytecode 'tableswitch' et 'lookupswitch').
 * Cela donne une recherche rapide de type O(1) ou O(log N).
 * - Le "if-else" imbriqué est évalué de manière séquentielle du haut vers le
 * bas, donc complexité en O(N) dans le pire des cas.
 * 
 * 3. Souplesse :
 * - "si...sinon" est beaucoup plus souple : il permet des comparaisons
 * d'inégalités, des conditions complexes (ET/OU) et des types variés.
 * - "selon...cas" est limité à des valeurs exactes de types précis (int, char,
 * enums, String).
 * 
 * 4. Maintenance :
 * - Ajouter une branche dans un "switch" est simple et moins sujet à des
 * erreurs de parenthèses fermantes.
 * Cependant, oublier un "break" peut causer une cascade accidentelle
 * ("fall-through").
 */
@RestController
@RequestMapping("/api/wallets")
@Tag(name = "Wallet API", description = "Endpoints pour la gestion des portefeuilles et transactions (V2 basés sur BD et Event Sourcing)")
public class WalletController {

    @Autowired
    private WalletManagerService walletManagerService;

    @Autowired
    private WalletRepository walletRepository;

    // DTOs pour structurer les requêtes JSON
    public static class CreateWalletRequest {
        public String phoneNumber;
        public String email;
        public BigDecimal initialBalance;
        public String code;
        public String currency;
    }

    public static class DepositRequest {
        public BigDecimal amount;
        public String paymentMethod;
    }

    public static class WithdrawRequest {
        public String phoneNumber;
        public BigDecimal amount;
    }

    public static class TransferRequest {
        public String senderPhone;
        public String receiverPhone;
        public BigDecimal amount;
    }

    public static class PaymentRequest {
        public String phoneNumber;
        public String serviceName;
        public BigDecimal amount;
    }

    public static class PayFacturesRequest {
        public String phoneNumber;
        public String serviceName;
        public List<String> factureReferences;
    }

    @PostMapping
    @Operation(summary = "Créer un portefeuille (Feat 1)", description = "Crée un utilisateur et son portefeuille associé. Valide l'unicité du téléphone et du code.")
    public ResponseEntity<?> createWallet(@RequestBody CreateWalletRequest request) {
        try {
            Wallet wallet = walletManagerService.createWallet(
                    request.phoneNumber,
                    request.email,
                    request.initialBalance,
                    request.code,
                    request.currency);
            return ResponseEntity.ok(wallet);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @PostMapping("/{id}/deposit")
    @Operation(summary = "Faire un dépôt (Feat 2)", description = "Effectue un dépôt. Si CREDIT_CARD, fait un appel au SDK Stripe.")
    public ResponseEntity<String> deposit(
            @PathVariable Long id,
            @RequestBody DepositRequest request) {
        try {
            walletManagerService.processDeposit(id, request.amount, request.paymentMethod);
            return ResponseEntity.ok("Dépôt traité avec succès.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @PostMapping("/withdraw")
    @Operation(summary = "Faire un retrait (Feat 3)", description = "Effectue un retrait avec calcul de frais 1% (plafonné à 5000 CFA).")
    public ResponseEntity<String> withdraw(@RequestBody WithdrawRequest request) {
        try {
            walletManagerService.processWithdraw(request.phoneNumber, request.amount);
            return ResponseEntity.ok("Retrait effectué avec succès.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @PostMapping("/transfer")
    @Operation(summary = "Faire un transfert (Client Feat 1)", description = "Transfère de l'argent de portefeuille à portefeuille via les numéros de téléphone.")
    public ResponseEntity<String> transfer(@RequestBody TransferRequest request) {
        try {
            walletManagerService.processTransfer(request.senderPhone, request.receiverPhone, request.amount);
            return ResponseEntity.ok("Transfert effectué avec succès.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @PostMapping("/pay")
    @Operation(summary = "Faire un paiement de facture (Client Feat 2)", description = "Paiement de facture (ISM, WOYAFAL, RAPIDO) en contactant le microservice externe sur le port 8081.")
    public ResponseEntity<String> pay(@RequestBody PaymentRequest request) {
        try {
            walletManagerService.processPayment(request.phoneNumber, request.serviceName, request.amount);
            return ResponseEntity.ok("Paiement de facture effectué avec succès.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @PostMapping("/pay-factures")
    @Operation(summary = "Payer des factures spécifiques (Feat 2)", description = "Paiement de factures (ISM, WOYAFAL) spécifiques en contactant le microservice externe.")
    public ResponseEntity<String> payFactures(@RequestBody PayFacturesRequest request) {
        try {
            walletManagerService.processPayFactures(request.phoneNumber, request.serviceName,
                    request.factureReferences);
            return ResponseEntity.ok("Paiement des factures effectué avec succès.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @GetMapping("/{phone}/transactions")
    @Operation(summary = "Lister les transactions / Historique (Feat 4 / Client Feat 3)", description = "Récupère le stream d'événements de solde pour un numéro de téléphone.")
    public ResponseEntity<?> getTransactions(@PathVariable String phone) {
        try {
            List<WalletEvent> events = walletManagerService.getEventsByPhone(phone);
            return ResponseEntity.ok(events);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @PostMapping("/users/{userId}/profile-picture")
    @Operation(summary = "Uploader la photo de profil (Minio/S3)", description = "Téléverse le fichier dans Minio S3.")
    public ResponseEntity<String> uploadPicture(
            @PathVariable Long userId,
            @RequestBody byte[] imageBytes) {
        try {
            walletManagerService.uploadProfilePicture(userId, imageBytes);
            return ResponseEntity.ok("Photo de profil uploadée avec succès sur Minio S3.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @PostMapping(value = "/{walletId}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Uploader une photo pour le portefeuille (Minio/S3)", description = "Téléverse la photo de profil du portefeuille dans Minio S3.")
    public ResponseEntity<String> uploadWalletPhoto(
            @PathVariable Long walletId,
            @RequestPart("file") MultipartFile file) {
        try {
            walletManagerService.uploadWalletPhoto(walletId, file.getBytes());
            return ResponseEntity.ok("Photo du portefeuille uploadée avec succès sur Minio S3.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @PostMapping("/seed")
    @Operation(summary = "Seeder des millions d'événements de transactions", description = "Alimente la base de données avec des millions d'enregistrements en arrière-plan.")
    public ResponseEntity<String> seedData(
            @RequestParam(defaultValue = "10000") int numWallets,
            @RequestParam(defaultValue = "100") int eventsPerWallet) {
        try {
            walletManagerService.seedDatabaseAsync(numWallets, eventsPerWallet);
            return ResponseEntity
                    .ok("Seeding démarré en arrière-plan. Cible: " + (numWallets * eventsPerWallet) + " événements.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @GetMapping
    @Operation(summary = "Lister tous les portefeuilles (GET)", description = "Retourne la liste paginée de tous les portefeuilles.")
    public ResponseEntity<Page<Wallet>> getWallets(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(walletRepository.findAll(PageRequest.of(page, size)));
    }

    @GetMapping("/{phone}")
    @Operation(summary = "Consulter un portefeuille par numéro (GET)", description = "Récupère les détails et le solde calculé à jour (via Event Sourcing/Redis) pour un numéro de téléphone.")
    public ResponseEntity<?> getWallet(@PathVariable String phone) {
        try {
            Wallet wallet = walletRepository.findByOwnerPhoneNumber(phone)
                    .orElseThrow(() -> new RuntimeException("Portefeuille introuvable pour ce numéro."));
            // Mettre à jour avec le solde calculé via Event Sourcing / Redis
            wallet.setBalance(walletManagerService.getBalance(wallet.getId()));
            return ResponseEntity.ok(wallet);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }

    @GetMapping("/{phone}/balance")
    @Operation(summary = "Consulter uniquement le solde par numéro (GET)", description = "Récupère uniquement le solde à jour recalculé via Event Sourcing / Redis.")
    public ResponseEntity<?> getWalletBalance(@PathVariable String phone) {
        try {
            Wallet wallet = walletRepository.findByOwnerPhoneNumber(phone)
                    .orElseThrow(() -> new RuntimeException("Portefeuille introuvable."));
            BigDecimal balance = walletManagerService.getBalance(wallet.getId());
            return ResponseEntity.ok(balance);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur: " + e.getMessage());
        }
    }
}
