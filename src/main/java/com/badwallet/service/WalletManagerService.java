package com.badwallet.service;

import com.badwallet.model.TransactionLog;
import com.badwallet.model.User;
import com.badwallet.model.Wallet;
import com.badwallet.model.WalletEvent;
import com.badwallet.repository.TransactionLogRepository;
import com.badwallet.repository.UserRepository;
import com.badwallet.repository.WalletEventRepository;
import com.badwallet.repository.WalletRepository;
import com.stripe.Stripe;
import com.stripe.model.Charge;
import com.twilio.Twilio;
import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// MONOLITHIC GOD CLASS : Intentionnellement non-SOLID pour l'exercice étudiant.
// Gère directement Stripe, Twilio, Minio, Redis, l'Event Sourcing et les appels HTTP externes.
@Service
public class WalletManagerService {

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionLogRepository transactionLogRepository;

    @Autowired
    private WalletEventRepository walletEventRepository;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${stripe.secret.key}")
    private String stripeKey;

    @Value("${twilio.account.sid}")
    private String twilioSid;

    @Value("${twilio.auth.token}")
    private String twilioAuthToken;

    @Value("${aws.s3.access.key}")
    private String awsAccessKey;

    @Value("${aws.s3.secret.key}")
    private String awsSecretKey;

    @Value("${aws.s3.endpoint}")
    private String awsEndpoint;

    /**
     * Seed des millions d'enregistrements (Users, Wallets, WalletEvents) par lots
     * (batch) via JDBC pour la performance.
     * Génère exactement 50 transactions échouées par portefeuille.
     * S'exécute de manière asynchrone dans un thread d'arrière-plan pour éviter les
     * timeouts HTTP.
     */
    public void seedDatabaseAsync(int numWallets, int eventsPerWallet) {
        new Thread(() -> {
            System.out.println("Starting database seeding: " + numWallets + " wallets, " + eventsPerWallet
                    + " events per wallet (including 50 failures)...");
            long startTime = System.currentTimeMillis();

            try {
                // 1. Batch Insert Users
                String userSql = "INSERT INTO users (email, phone_number, profile_picture_url) VALUES (?, ?, ?)";
                List<Object[]> userBatch = new ArrayList<>();
                for (int i = 1; i <= numWallets; i++) {
                    String phone = "+22177" + String.format("%07d", i);
                    String email = "client" + i + "@badwallet.com";
                    userBatch.add(new Object[] { email, phone, null });

                    if (userBatch.size() >= 10000 || i == numWallets) {
                        jdbcTemplate.batchUpdate(userSql, userBatch);
                        userBatch.clear();
                    }
                }

                // Récupérer les identifiants insérés
                List<Long> userIds = jdbcTemplate.query("SELECT id FROM users ORDER BY id ASC",
                        (rs, rowNum) -> rs.getLong("id"));
                int startIndex = userIds.size() - numWallets;

                // 2. Batch Insert Wallets
                String walletSql = "INSERT INTO wallets (owner_id, code, currency, balance) VALUES (?, ?, ?, ?)";
                List<Object[]> walletBatch = new ArrayList<>();
                for (int i = 0; i < numWallets; i++) {
                    Long ownerId = userIds.get(startIndex + i);
                    String code = "WLT-" + String.format("%07d", i + 1);
                    BigDecimal balance = BigDecimal.valueOf(10000.0); // Solde initial
                    walletBatch.add(new Object[] { ownerId, code, "XOF", balance });

                    if (walletBatch.size() >= 10000 || i == numWallets - 1) {
                        jdbcTemplate.batchUpdate(walletSql, walletBatch);
                        walletBatch.clear();
                    }
                }

                // Récupérer les identifiants des portefeuilles insérés
                List<Long> walletIds = jdbcTemplate.query("SELECT id FROM wallets ORDER BY id ASC",
                        (rs, rowNum) -> rs.getLong("id"));
                int walletStartIndex = walletIds.size() - numWallets;

                // 3. Batch Insert WalletEvents (Event Store)
                String eventSql = "INSERT INTO wallet_events (wallet_id, event_type, amount, fees, metadata, status, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)";
                List<Object[]> eventBatch = new ArrayList<>();
                int eventCount = 0;
                LocalDateTime now = LocalDateTime.now();

                for (int i = 0; i < numWallets; i++) {
                    Long walletId = walletIds.get(walletStartIndex + i);

                    // Événement de création (toujours SUCCESS)
                    eventBatch.add(new Object[] { walletId, "WALLET_CREATED", BigDecimal.valueOf(10000.0),
                            BigDecimal.ZERO, "Création du portefeuille (Seed)", "SUCCESS", now });
                    eventCount++;

                    // Autres événements de transaction
                    for (int j = 1; j < eventsPerWallet; j++) {
                        String eventType = (j % 2 == 0) ? "MONEY_DEPOSITED" : "MONEY_WITHDRAWN";
                        BigDecimal amount = BigDecimal.valueOf(100.0 * j);
                        BigDecimal fees = eventType.equals("MONEY_WITHDRAWN") ? BigDecimal.valueOf(1.0)
                                : BigDecimal.ZERO;

                        // Exactement 50 transactions échouées par portefeuille
                        String status = (j <= 50) ? "FAILED" : "SUCCESS";

                        eventBatch.add(new Object[] { walletId, eventType, amount, fees, "Transaction de test (Seed)",
                                status, now.plusSeconds(j) });
                        eventCount++;

                        if (eventBatch.size() >= 20000) {
                            jdbcTemplate.batchUpdate(eventSql, eventBatch);
                            eventBatch.clear();
                            System.out.println("Seeded " + eventCount + " events...");
                        }
                    }
                }

                if (!eventBatch.isEmpty()) {
                    jdbcTemplate.batchUpdate(eventSql, eventBatch);
                }

                long endTime = System.currentTimeMillis();
                System.out.println("Seeding completed successfully! Total time: " + (endTime - startTime) + " ms for "
                        + numWallets + " wallets and " + eventCount + " events.");

            } catch (Exception e) {
                System.err.println("Error during database seeding: " + e.getMessage());
                e.printStackTrace();
            }
        }).start();
    }

    /**
     * Calcule ou récupère le solde actuel d'un portefeuille via Event Sourcing.
     * Utilise un cache Redis pour optimiser la projection du solde.
     * Ignore les événements dont le statut est FAILED.
     */
    public BigDecimal getBalance(Long walletId) {
        return getBalance(walletId, false);
    }

    public BigDecimal getBalance(Long walletId, boolean forceRecalculate) {
        String cacheKey = "wallet:balance:" + walletId;
        if (!forceRecalculate) {
            String cachedValue = redisTemplate.opsForValue().get(cacheKey);
            if (cachedValue != null) {
                return new BigDecimal(cachedValue);
            }
        }

        // Replay/Projection des événements pour reconstituer le solde
        List<WalletEvent> events = walletEventRepository.findByWalletIdOrderByCreatedAtAsc(walletId);
        BigDecimal computedBalance = BigDecimal.ZERO;
        for (WalletEvent event : events) {
            // Ignorer les transactions échouées dans le calcul du solde
            if ("FAILED".equalsIgnoreCase(event.getStatus())) {
                continue;
            }
            switch (event.getEventType()) {
                case "WALLET_CREATED":
                case "MONEY_DEPOSITED":
                case "TRANSFER_RECEIVED":
                    computedBalance = computedBalance.add(event.getAmount());
                    break;
                case "MONEY_WITHDRAWN":
                    BigDecimal debit = event.getAmount()
                            .add(event.getFees() != null ? event.getFees() : BigDecimal.ZERO);
                    computedBalance = computedBalance.subtract(debit);
                    break;
                case "TRANSFER_SENT":
                case "PAYMENT_COMPLETED":
                    computedBalance = computedBalance.subtract(event.getAmount());
                    break;
            }
        }

        redisTemplate.opsForValue().set(cacheKey, computedBalance.toString());
        return computedBalance;
    }

    /**
     * Crée un portefeuille pour un utilisateur.
     */
    @Transactional
    public Wallet createWallet(String phoneNumber, String email, BigDecimal initialBalance, String code,
            String currency) {
        if (phoneNumber == null || phoneNumber.trim().isEmpty()) {
            throw new IllegalArgumentException("Le numéro de téléphone est obligatoire.");
        }
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Le client (email/nom) est obligatoire.");
        }
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalArgumentException("Le code du portefeuille est obligatoire.");
        }
        if (initialBalance == null) {
            initialBalance = BigDecimal.ZERO;
        }
        if (initialBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Le solde initial doit être positif ou nul.");
        }

        // Unicité des contraintes
        if (userRepository.existsByPhoneNumber(phoneNumber)) {
            throw new IllegalArgumentException("Un utilisateur avec ce numéro de téléphone existe déjà.");
        }
        if (walletRepository.existsByCode(code)) {
            throw new IllegalArgumentException("Un portefeuille avec ce code existe déjà.");
        }

        // 1. Enregistrer le User
        User user = new User();
        user.setPhoneNumber(phoneNumber);
        user.setEmail(email);
        user = userRepository.save(user);

        // 2. Enregistrer le Wallet
        Wallet wallet = new Wallet();
        wallet.setOwner(user);
        wallet.setCode(code);
        wallet.setCurrency(currency != null ? currency : "XOF");
        wallet.setBalance(initialBalance);
        wallet = walletRepository.save(wallet);

        // 3. Événement de création (SUCCESS)
        WalletEvent event = new WalletEvent(
                wallet.getId(),
                "WALLET_CREATED",
                initialBalance,
                BigDecimal.ZERO,
                "Création du portefeuille",
                "SUCCESS",
                LocalDateTime.now());
        walletEventRepository.save(event);

        // 4. Mettre en cache dans Redis
        redisTemplate.opsForValue().set("wallet:balance:" + wallet.getId(), initialBalance.toString());

        // 5. Notification SMS
        sendSms(user, "Création du portefeuille réussie. Code: " + code + ", Solde: " + initialBalance + " "
                + wallet.getCurrency());

        return wallet;
    }

    /**
     * Effectue un dépôt. Si CREDIT_CARD, fait un vrai appel au SDK Stripe.
     */
    @Transactional
    public void processDeposit(Long walletId, BigDecimal amount, String paymentMethod) {
        processDeposit(walletId, amount, paymentMethod, null);
    }

    @Transactional
    public void processDeposit(Long walletId, BigDecimal amount, String paymentMethod, String customReference) {
        Wallet wallet = walletRepository.findById(walletId).orElseThrow(() -> new RuntimeException("Wallet not found"));
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Le montant déposé doit être strictement positif.");
        }

        String rawResponse = "{}";
        String reference = null;
        if (paymentMethod.equalsIgnoreCase("CREDIT_CARD")) {
            System.out.println("Processing credit card with Stripe key: " + stripeKey);
            try {
                Stripe.apiKey = stripeKey;
                Map<String, Object> chargeParams = new HashMap<>();
                chargeParams.put("amount", amount.multiply(new BigDecimal(100)).intValue()); // en cents
                chargeParams.put("currency", wallet.getCurrency().toLowerCase());
                chargeParams.put("source", "tok_visa"); // Token de test Stripe
                chargeParams.put("description", "Dépôt BadWallet");

                Charge charge = Charge.create(chargeParams);
                rawResponse = charge.toJson();
                reference = customReference != null ? customReference : charge.getId();
                System.out.println("Stripe charge success: " + charge.getId());
            } catch (Exception e) {
                // Créer un événement de dépôt FAILED
                WalletEvent failedEvent = new WalletEvent(
                        walletId,
                        "MONEY_DEPOSITED",
                        amount,
                        BigDecimal.ZERO,
                        "Échec Dépôt via Stripe: " + e.getMessage(),
                        "FAILED",
                        LocalDateTime.now());
                walletEventRepository.save(failedEvent);
                throw new RuntimeException("Échec de la transaction Stripe: " + e.getMessage(), e);
            }
        } else if (paymentMethod.equalsIgnoreCase("PAYPAL") || paymentMethod.equalsIgnoreCase("CRYPTO")) {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
            }
            rawResponse = "{ \"status\": \"simulated_success\", \"method\": \"" + paymentMethod + "\" }";
            reference = customReference != null ? customReference
                    : "DEP-" + paymentMethod.toUpperCase() + "-"
                            + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        } else {
            throw new IllegalArgumentException("Méthode de paiement non supportée: " + paymentMethod);
        }

        // 1. Événement (SUCCESS)
        WalletEvent event = new WalletEvent(
                walletId,
                "MONEY_DEPOSITED",
                amount,
                BigDecimal.ZERO,
                "Dépôt via " + paymentMethod,
                "SUCCESS",
                LocalDateTime.now());
        walletEventRepository.save(event);

        // 2. Mettre à jour la table projection PostgreSQL
        BigDecimal newBalance = getBalance(walletId, true);
        wallet.setBalance(newBalance);
        walletRepository.save(wallet);

        // 3. Mettre à jour Redis Cache
        redisTemplate.opsForValue().set("wallet:balance:" + walletId, newBalance.toString());

        // 4. Notification SMS
        sendSms(wallet.getOwner(),
                "Dépôt de " + amount + " " + wallet.getCurrency() + " réussi. Nouveau solde: " + newBalance);

        // 5. MongoDB Audit Log
        TransactionLog log = new TransactionLog();
        log.setWalletId(walletId);
        log.setType("DEPOSIT");
        log.setAmount(amount.toString());
        log.setStatus("SUCCESS");
        log.setRawApiResponse(rawResponse);
        log.setReference(reference);
        transactionLogRepository.save(log);
    }

    /**
     * Effectue un retrait avec calcul de frais.
     */
    @Transactional
    public void processWithdraw(String phoneNumber, BigDecimal amount) {
        processWithdraw(phoneNumber, amount, null);
    }

    @Transactional
    public void processWithdraw(String phoneNumber, BigDecimal amount, String customReference) {
        Wallet wallet = walletRepository.findByOwnerPhoneNumber(phoneNumber)
                .orElseThrow(() -> new RuntimeException("Portefeuille introuvable pour ce numéro de téléphone."));

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Le montant du retrait doit être strictement positif.");
        }

        // Frais de retrait = 1% du montant retiré, plafonnés à 5000 CFA
        BigDecimal fees = amount.multiply(new BigDecimal("0.01")).min(new BigDecimal("5000"));
        BigDecimal totalDebit = amount.add(fees);

        BigDecimal currentBalance = getBalance(wallet.getId());
        if (currentBalance.compareTo(totalDebit) < 0) {
            // Créer un événement de retrait FAILED
            WalletEvent failedEvent = new WalletEvent(
                    wallet.getId(),
                    "MONEY_WITHDRAWN",
                    amount,
                    fees,
                    "Retrait refusé : solde insuffisant",
                    "FAILED",
                    LocalDateTime.now());
            walletEventRepository.save(failedEvent);
            throw new RuntimeException("Solde insuffisant pour le retrait (Frais de retrait inclus: " + fees + ").");
        }

        // 1. Événement (SUCCESS)
        WalletEvent event = new WalletEvent(
                wallet.getId(),
                "MONEY_WITHDRAWN",
                amount,
                fees,
                "Retrait d'argent",
                "SUCCESS",
                LocalDateTime.now());
        walletEventRepository.save(event);

        // 2. Mettre à jour table projection PostgreSQL
        BigDecimal newBalance = getBalance(wallet.getId(), true);
        wallet.setBalance(newBalance);
        walletRepository.save(wallet);

        // 3. Mettre à jour Redis Cache
        redisTemplate.opsForValue().set("wallet:balance:" + wallet.getId(), newBalance.toString());

        // 4. SMS Twilio
        sendSms(wallet.getOwner(),
                "Retrait de " + amount + " effectué. Frais: " + fees + ". Nouveau solde: " + newBalance);

        // 5. MongoDB log
        TransactionLog log = new TransactionLog();
        log.setWalletId(wallet.getId());
        log.setType("WITHDRAW");
        log.setAmount(amount.toString());
        log.setStatus("SUCCESS");
        log.setRawApiResponse("{ \"fees\": " + fees + ", \"totalDebit\": " + totalDebit + " }");
        log.setReference(customReference != null ? customReference
                : "WD-" + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        transactionLogRepository.save(log);
    }

    /**
     * Effectue un transfert d'argent entre deux portefeuilles.
     */
    @Transactional
    public void processTransfer(String senderPhone, String receiverPhone, BigDecimal amount) {
        processTransfer(senderPhone, receiverPhone, amount, null);
    }

    @Transactional
    public void processTransfer(String senderPhone, String receiverPhone, BigDecimal amount, String customReference) {
        Wallet senderWallet = walletRepository.findByOwnerPhoneNumber(senderPhone)
                .orElseThrow(() -> new RuntimeException("Portefeuille expéditeur introuvable."));
        Wallet receiverWallet = walletRepository.findByOwnerPhoneNumber(receiverPhone)
                .orElseThrow(() -> new RuntimeException("Portefeuille destinataire introuvable."));

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Le montant du transfert doit être strictement positif.");
        }

        BigDecimal senderBalance = getBalance(senderWallet.getId());
        if (senderBalance.compareTo(amount) < 0) {
            // Créer un événement FAILED
            WalletEvent failedEvent = new WalletEvent(
                    senderWallet.getId(),
                    "TRANSFER_SENT",
                    amount,
                    BigDecimal.ZERO,
                    "Transfert vers " + receiverPhone + " échoué (solde insuffisant)",
                    "FAILED",
                    LocalDateTime.now());
            walletEventRepository.save(failedEvent);
            throw new RuntimeException("Solde insuffisant pour le transfert.");
        }

        LocalDateTime now = LocalDateTime.now();

        // 1. Événements (SUCCESS)
        WalletEvent senderEvent = new WalletEvent(
                senderWallet.getId(),
                "TRANSFER_SENT",
                amount,
                BigDecimal.ZERO,
                "Transfert vers " + receiverPhone,
                "SUCCESS",
                now);
        walletEventRepository.save(senderEvent);

        WalletEvent receiverEvent = new WalletEvent(
                receiverWallet.getId(),
                "TRANSFER_RECEIVED",
                amount,
                BigDecimal.ZERO,
                "Transfert reçu de " + senderPhone,
                "SUCCESS",
                now);
        walletEventRepository.save(receiverEvent);

        // 2. Mettre à jour projections
        BigDecimal newSenderBalance = getBalance(senderWallet.getId(), true);
        BigDecimal newReceiverBalance = getBalance(receiverWallet.getId(), true);

        senderWallet.setBalance(newSenderBalance);
        walletRepository.save(senderWallet);

        receiverWallet.setBalance(newReceiverBalance);
        walletRepository.save(receiverWallet);

        // 3. Mettre à jour caches Redis
        redisTemplate.opsForValue().set("wallet:balance:" + senderWallet.getId(), newSenderBalance.toString());
        redisTemplate.opsForValue().set("wallet:balance:" + receiverWallet.getId(), newReceiverBalance.toString());

        // 4. SMS Twilio
        sendSms(senderWallet.getOwner(),
                "Transfert de " + amount + " envoyé à " + receiverPhone + ". Nouveau solde: " + newSenderBalance);
        sendSms(receiverWallet.getOwner(),
                "Vous avez reçu " + amount + " de " + senderPhone + ". Nouveau solde: " + newReceiverBalance);

        // 5. MongoDB Audit Log
        TransactionLog log = new TransactionLog();
        log.setWalletId(senderWallet.getId());
        log.setType("TRANSFER");
        log.setAmount(amount.toString());
        log.setStatus("SUCCESS");
        log.setRawApiResponse("{ \"receiverPhone\": \"" + receiverPhone + "\" }");
        log.setReference(customReference != null ? customReference
                : "TX-" + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        transactionLogRepository.save(log);
    }

    /**
     * Effectue un paiement en contactant le microservice externe sur le port 8081.
     */
    @Transactional
    public void processPayment(String phoneNumber, String serviceName, BigDecimal amount) {
        processPayment(phoneNumber, serviceName, amount, null);
    }

    @Transactional
    public void processPayment(String phoneNumber, String serviceName, BigDecimal amount, String customReference) {
        Wallet wallet = walletRepository.findByOwnerPhoneNumber(phoneNumber)
                .orElseThrow(() -> new RuntimeException("Portefeuille introuvable."));

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Le montant du paiement doit être strictement positif.");
        }

        BigDecimal currentBalance = getBalance(wallet.getId());
        if (currentBalance.compareTo(amount) < 0) {
            // Événement FAILED
            WalletEvent failedEvent = new WalletEvent(
                    wallet.getId(),
                    "PAYMENT_COMPLETED",
                    amount,
                    BigDecimal.ZERO,
                    "Paiement facture " + serviceName + " échoué (solde insuffisant)",
                    "FAILED",
                    LocalDateTime.now());
            walletEventRepository.save(failedEvent);
            throw new RuntimeException("Solde insuffisant pour effectuer le paiement.");
        }

        // Appel HTTP vers le service externe de paiement
        String rawResponse = "{}";
        String extRef = customReference;
        if (extRef == null) {
            String paymentServiceUrl = "http://localhost:8081/api/external/pay";
            Map<String, Object> requestMap = new HashMap<>();
            requestMap.put("serviceName", serviceName);
            requestMap.put("phoneNumber", phoneNumber);
            requestMap.put("amount", amount);

            try {
                org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
                headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
                org.springframework.http.HttpEntity<Map<String, Object>> entity = new org.springframework.http.HttpEntity<>(
                        requestMap, headers);

                ResponseEntity<Map> response = restTemplate.postForEntity(paymentServiceUrl, entity, Map.class);
                Map<String, Object> responseBody = response.getBody();
                if (responseBody == null || !"SUCCESS".equals(responseBody.get("status"))) {
                    throw new RuntimeException("Paiement rejeté par le service de paiement externe: " +
                            (responseBody != null ? responseBody.get("message") : "Pas de réponse"));
                }
                extRef = (String) responseBody.get("paymentReference");
                rawResponse = responseBody.toString();
            } catch (Exception e) {
                // Enregistrer l'échec de l'appel dans l'Event Store
                WalletEvent failedEvent = new WalletEvent(
                        wallet.getId(),
                        "PAYMENT_COMPLETED",
                        amount,
                        BigDecimal.ZERO,
                        "Échec paiement facture " + serviceName + " (Erreur API)",
                        "FAILED",
                        LocalDateTime.now());
                walletEventRepository.save(failedEvent);
                throw new RuntimeException(
                        "Échec de la communication avec le service externe de paiement: " + e.getMessage(), e);
            }
        } else {
            rawResponse = "{ \"status\": \"SUCCESS\", \"paymentReference\": \"" + extRef + "\" }";
        }

        // 1. Événement (SUCCESS)
        WalletEvent event = new WalletEvent(
                wallet.getId(),
                "PAYMENT_COMPLETED",
                amount,
                BigDecimal.ZERO,
                "Paiement facture " + serviceName + " (Réf: " + extRef + ")",
                "SUCCESS",
                LocalDateTime.now());
        walletEventRepository.save(event);

        // 2. Mettre à jour projection
        BigDecimal newBalance = getBalance(wallet.getId(), true);
        wallet.setBalance(newBalance);
        walletRepository.save(wallet);

        // 3. Mettre à jour Redis Cache
        redisTemplate.opsForValue().set("wallet:balance:" + wallet.getId(), newBalance.toString());

        // 4. SMS Twilio
        sendSms(wallet.getOwner(), "Paiement de " + amount + " réussi pour " + serviceName + ". Réf: " + extRef
                + ". Nouveau solde: " + newBalance);

        // 5. MongoDB log
        TransactionLog log = new TransactionLog();
        log.setWalletId(wallet.getId());
        log.setType("PAYMENT");
        log.setAmount(amount.toString());
        log.setStatus("SUCCESS");
        log.setRawApiResponse(rawResponse);
        log.setReference(extRef);
        transactionLogRepository.save(log);
    }

    /**
     * Effectue le paiement d'une ou plusieurs factures en contactant le
     * microservice externe.
     */
    @Transactional
    public void processPayFactures(String phoneNumber, String serviceName, List<String> references) {
        processPayFactures(phoneNumber, serviceName, references, null);
    }

    @Transactional
    public void processPayFactures(String phoneNumber, String serviceName, List<String> references,
            String customReference) {
        Wallet wallet = walletRepository.findByOwnerPhoneNumber(phoneNumber)
                .orElseThrow(() -> new RuntimeException("Portefeuille introuvable."));

        if (references == null || references.isEmpty()) {
            throw new IllegalArgumentException("Les références de factures sont obligatoires.");
        }

        // 1. Appeler lookup dans payment-service pour récupérer le montant total des
        // factures
        String lookupUrl = "http://localhost:8081/api/external/factures/lookup";
        Map<String, Object> lookupRequest = new HashMap<>();
        lookupRequest.put("references", references);
        lookupRequest.put("serviceName", serviceName);
        if (customReference != null) {
            lookupRequest.put("allowPaid", true);
        }

        BigDecimal totalAmount;
        try {
            org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
            headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            org.springframework.http.HttpEntity<Map<String, Object>> entity = new org.springframework.http.HttpEntity<>(
                    lookupRequest, headers);

            ResponseEntity<Map> response = restTemplate.postForEntity(lookupUrl, entity, Map.class);
            Map<String, Object> responseBody = response.getBody();
            if (responseBody == null || !"SUCCESS".equals(responseBody.get("status"))) {
                String errorMsg = responseBody != null ? (String) responseBody.get("message") : "Pas de réponse";
                throw new RuntimeException("Validation des factures échouée: " + errorMsg);
            }
            totalAmount = new BigDecimal(responseBody.get("totalAmount").toString());
        } catch (Exception e) {
            // Événement FAILED
            WalletEvent failedEvent = new WalletEvent(
                    wallet.getId(),
                    "PAYMENT_COMPLETED",
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    "Échec validation factures " + serviceName + ": " + e.getMessage(),
                    "FAILED",
                    LocalDateTime.now());
            walletEventRepository.save(failedEvent);
            throw new RuntimeException(
                    "Échec de la communication avec le service externe pour la validation : " + e.getMessage(), e);
        }

        // 2. Vérifier le solde
        BigDecimal currentBalance = getBalance(wallet.getId());
        if (currentBalance.compareTo(totalAmount) < 0) {
            // Événement FAILED
            WalletEvent failedEvent = new WalletEvent(
                    wallet.getId(),
                    "PAYMENT_COMPLETED",
                    totalAmount,
                    BigDecimal.ZERO,
                    "Paiement factures " + serviceName + " échoué (solde insuffisant)",
                    "FAILED",
                    LocalDateTime.now());
            walletEventRepository.save(failedEvent);
            throw new RuntimeException(
                    "Solde insuffisant pour effectuer le paiement des factures (" + totalAmount + " XOF requis).");
        }

        // 3. Appeler pay dans payment-service
        String rawResponse = "{}";
        String extRef = customReference;

        if (extRef == null) {
            String payUrl = "http://localhost:8081/api/external/factures/pay";
            Map<String, Object> payRequest = new HashMap<>();
            payRequest.put("codeWallet", wallet.getCode());
            payRequest.put("references", references);
            payRequest.put("serviceName", serviceName);

            try {
                org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
                headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
                org.springframework.http.HttpEntity<Map<String, Object>> entity = new org.springframework.http.HttpEntity<>(
                        payRequest, headers);

                ResponseEntity<Map> response = restTemplate.postForEntity(payUrl, entity, Map.class);
                Map<String, Object> responseBody = response.getBody();
                if (responseBody == null || !"SUCCESS".equals(responseBody.get("status"))) {
                    throw new RuntimeException("Paiement rejeté par le service de paiement externe: " +
                            (responseBody != null ? responseBody.get("message") : "Pas de réponse"));
                }
                extRef = (String) responseBody.get("paymentReference");
                rawResponse = responseBody.toString();
            } catch (Exception e) {
                // Événement FAILED
                WalletEvent failedEvent = new WalletEvent(
                        wallet.getId(),
                        "PAYMENT_COMPLETED",
                        totalAmount,
                        BigDecimal.ZERO,
                        "Échec paiement factures " + serviceName + " (Erreur API)",
                        "FAILED",
                        LocalDateTime.now());
                walletEventRepository.save(failedEvent);
                throw new RuntimeException(
                        "Échec de la communication avec le service de paiement externe: " + e.getMessage(), e);
            }
        } else {
            rawResponse = "{ \"status\": \"SUCCESS\", \"paymentReference\": \"" + extRef + "\" }";
        }

        // 4. Événement (SUCCESS)
        WalletEvent event = new WalletEvent(
                wallet.getId(),
                "PAYMENT_COMPLETED",
                totalAmount,
                BigDecimal.ZERO,
                "Paiement factures " + serviceName + " (Réf: " + extRef + ")",
                "SUCCESS",
                LocalDateTime.now());
        walletEventRepository.save(event);

        // 5. Mettre à jour projection
        BigDecimal newBalance = getBalance(wallet.getId(), true);
        wallet.setBalance(newBalance);
        walletRepository.save(wallet);

        // 6. Mettre à jour Redis Cache
        redisTemplate.opsForValue().set("wallet:balance:" + wallet.getId(), newBalance.toString());

        // 7. SMS Twilio
        sendSms(wallet.getOwner(), "Paiement de " + totalAmount + " XOF pour factures " + serviceName + " réussi. Réf: "
                + extRef + ". Nouveau solde: " + newBalance);

        // 8. Log MongoDB
        TransactionLog log = new TransactionLog();
        log.setWalletId(wallet.getId());
        log.setType("PAYMENT");
        log.setAmount(totalAmount.toString());
        log.setStatus("SUCCESS");
        log.setRawApiResponse(rawResponse);
        log.setReference(extRef);
        transactionLogRepository.save(log);
    }

    /**
     * Envoie un SMS via Twilio.
     */
    private void sendSms(User user, String message) {
        System.out.println("Connecting to Twilio with SID: " + twilioSid);
        System.out.println("Sending SMS to " + user.getPhoneNumber() + ": " + message);
        try {
            Twilio.init(twilioSid, twilioAuthToken);
            Message.creator(
                    new PhoneNumber(user.getPhoneNumber()),
                    new PhoneNumber("+15017122661"), // Numéro de test Twilio standard
                    message).create();
            System.out.println("SMS envoyé avec succès via Twilio.");
        } catch (Exception e) {
            System.err.println("Échec de l'envoi du SMS via Twilio (non bloquant): " + e.getMessage());
        }
    }

    /**
     * Upload de la photo de profil vers Minio (S3 local).
     */
    public void uploadProfilePicture(Long userId, byte[] imageBytes) {
        System.out.println("Uploading image to S3/Minio synchronously...");
        try {
            MinioClient minioClient = MinioClient.builder()
                    .endpoint(awsEndpoint)
                    .credentials(awsAccessKey, awsSecretKey)
                    .build();

            String bucketName = "badwallet-profiles";

            // Vérifier/Créer le bucket
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
            }

            String objectName = "user-" + userId + ".jpg";
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectName)
                            .stream(new ByteArrayInputStream(imageBytes), imageBytes.length, -1)
                            .contentType("image/jpeg")
                            .build());

            String profileUrl = awsEndpoint + "/" + bucketName + "/" + objectName;

            User user = userRepository.findById(userId).orElseThrow();
            user.setProfilePictureUrl(profileUrl);
            userRepository.save(user);
            System.out.println("Profile picture uploaded. URL: " + profileUrl);
        } catch (Exception e) {
            throw new RuntimeException("Failed to upload profile picture to Minio: " + e.getMessage(), e);
        }
    }

    /**
     * Liste les événements (Event Stream) pour l'historique de transactions.
     */
    public List<WalletEvent> getEventsByPhone(String phoneNumber) {
        Wallet wallet = walletRepository.findByOwnerPhoneNumber(phoneNumber)
                .orElseThrow(() -> new RuntimeException("Portefeuille introuvable pour ce numéro de téléphone."));
        return walletEventRepository.findByWalletIdOrderByCreatedAtAsc(wallet.getId());
    }

    /**
     * Upload de la photo de profil du portefeuille vers Minio (S3 local).
     */
    public void uploadWalletPhoto(Long walletId, byte[] imageBytes) {
        System.out.println("Uploading wallet photo to S3/Minio...");
        try {
            MinioClient minioClient = MinioClient.builder()
                    .endpoint(awsEndpoint)
                    .credentials(awsAccessKey, awsSecretKey)
                    .build();

            String bucketName = "badwallet-profiles";

            // Vérifier/Créer le bucket
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
            }

            String objectName = "wallet-" + walletId + ".jpg";
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectName)
                            .stream(new ByteArrayInputStream(imageBytes), imageBytes.length, -1)
                            .contentType("image/jpeg")
                            .build());

            String profileUrl = awsEndpoint + "/" + bucketName + "/" + objectName;

            Wallet wallet = walletRepository.findById(walletId)
                    .orElseThrow(() -> new RuntimeException("Wallet not found"));
            wallet.setProfilePictureUrl(profileUrl);
            walletRepository.save(wallet);

            // Mettre à jour l'owner aussi pour la cohérence
            if (wallet.getOwner() != null) {
                User owner = wallet.getOwner();
                owner.setProfilePictureUrl(profileUrl);
                userRepository.save(owner);
            }

            System.out.println("Wallet photo uploaded. URL: " + profileUrl);
        } catch (Exception e) {
            throw new RuntimeException("Failed to upload wallet photo to Minio: " + e.getMessage(), e);
        }
    }

    /**
     * Notifie le propriétaire du portefeuille pour les factures impayées.
     */
    @Transactional
    public void notifyWalletOwner(String codeWallet, String message) {
        Wallet wallet = walletRepository.findByCode(codeWallet)
                .orElseThrow(() -> new RuntimeException("Portefeuille introuvable pour le code: " + codeWallet));
        if (wallet.getOwner() == null) {
            throw new RuntimeException("Propriétaire introuvable pour le portefeuille: " + codeWallet);
        }
        sendSms(wallet.getOwner(), message);
    }
}
