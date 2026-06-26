package com.paymentservice.controller;

import com.paymentservice.model.Transaction;
import com.paymentservice.model.UnitePaiement;
import com.paymentservice.model.FactureISM;
import com.paymentservice.model.FactureWOYAFAL;
import com.paymentservice.repository.TransactionRepository;
import com.paymentservice.repository.UnitePaiementRepository;
import com.paymentservice.repository.FactureISMRepository;
import com.paymentservice.repository.FactureWOYAFALRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api/external")
@Tag(name = "External Payment API", description = "Endpoints de simulation pour les paiements de factures externes")
public class PaymentController implements CommandLineRunner {

    @Autowired
    private UnitePaiementRepository unitePaiementRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private FactureISMRepository factureISMRepository;

    @Autowired
    private FactureWOYAFALRepository factureWOYAFALRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) throws Exception {
        System.out.println("Initializing UnitePaiements and seeding transaction logs...");
        long start = System.currentTimeMillis();

        // 1. Initialiser les Unités de Paiement par défaut
        if (!unitePaiementRepository.existsById("ISM")) {
            unitePaiementRepository.save(new UnitePaiement("ISM", "Institut Supérieur de Management", BigDecimal.ZERO));
        }
        if (!unitePaiementRepository.existsById("WOYAFAL")) {
            unitePaiementRepository.save(new UnitePaiement("WOYAFAL", "Senelec Woyofal", BigDecimal.ZERO));
        }
        if (!unitePaiementRepository.existsById("RAPIDO")) {
            unitePaiementRepository.save(new UnitePaiement("RAPIDO", "Rapido Autoroute", BigDecimal.ZERO));
        }

        // 2. Vider la table des transactions de test pour un seeder propre
        jdbcTemplate.execute("TRUNCATE TABLE transactions CASCADE");
        // Vider aussi les tables de factures
        jdbcTemplate.execute("TRUNCATE TABLE factures_ism CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE factures_woyafal CASCADE");

        // 3. Seeding de 1 000 000 de transactions de test via JDBC pour la performance
        String sql = "INSERT INTO transactions (reference, telephone, montant, type, statut, date) VALUES (?, ?, ?, ?, ?, ?)";
        List<Object[]> batchArgs = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (int i = 1; i <= 500000; i++) {
            batchArgs.add(new Object[]{
                "TX-ISM-" + String.format("%06d", i),
                "+22177" + String.format("%07d", i),
                BigDecimal.valueOf(2500.0),
                "ISM",
                "SUCCESS",
                now.minusSeconds(i)
            });
            batchArgs.add(new Object[]{
                "TX-WOYAFAL-" + String.format("%06d", i),
                "+22177" + String.format("%07d", i),
                BigDecimal.valueOf(5000.0),
                "WOYAFAL",
                "SUCCESS",
                now.minusSeconds(i)
            });

            if (batchArgs.size() >= 50000) {
                jdbcTemplate.batchUpdate(sql, batchArgs);
                batchArgs.clear();
            }
        }

        if (!batchArgs.isEmpty()) {
            jdbcTemplate.batchUpdate(sql, batchArgs);
        }

        // 4. Seeding des factures pour les portefeuilles
        System.out.println("Seeding factures for wallets...");
        seedFactures();

        long end = System.currentTimeMillis();
        System.out.println("PostgreSQL database seeding complete! loaded in " + (end - start) + " ms.");
    }

    private void seedFactures() {
        LocalDate today = LocalDate.now();
        String currentMonth = today.format(DateTimeFormatter.ofPattern("yyyy-MM"));
        String lastMonth = today.minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"));
        String twoMonthsAgo = today.minusMonths(2).format(DateTimeFormatter.ofPattern("yyyy-MM"));

        // Seeder les factures pour les 100 premiers wallets
        for (int i = 1; i <= 100; i++) {
            String codeWallet = "WLT-" + String.format("%07d", i);

            // Factures ISM
            factureISMRepository.save(new FactureISM("FAC-ISM-" + i + "-1", codeWallet, BigDecimal.valueOf(5000), currentMonth, today.plusDays(10), false));
            factureISMRepository.save(new FactureISM("FAC-ISM-" + i + "-2", codeWallet, BigDecimal.valueOf(7500), lastMonth, today.minusDays(15), true));
            factureISMRepository.save(new FactureISM("FAC-ISM-" + i + "-3", codeWallet, BigDecimal.valueOf(6000), twoMonthsAgo, today.minusDays(45), false));

            // Factures WOYAFAL
            factureWOYAFALRepository.save(new FactureWOYAFAL("FAC-WOY-" + i + "-1", codeWallet, BigDecimal.valueOf(10000), currentMonth, today.plusDays(5), false));
            factureWOYAFALRepository.save(new FactureWOYAFAL("FAC-WOY-" + i + "-2", codeWallet, BigDecimal.valueOf(12000), lastMonth, today.minusDays(20), true));
            factureWOYAFALRepository.save(new FactureWOYAFAL("FAC-WOY-" + i + "-3", codeWallet, BigDecimal.valueOf(8000), twoMonthsAgo, today.minusDays(50), false));
        }
        System.out.println("Factures seeded successfully.");
    }

    public static class PaymentRequest {
        private String serviceName; // ISM, WOYAFAL, RAPIDO
        private String phoneNumber;
        private BigDecimal amount;

        public String getServiceName() { return serviceName; }
        public void setServiceName(String serviceName) { this.serviceName = serviceName; }
        public String getPhoneNumber() { return phoneNumber; }
        public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
        public BigDecimal getAmount() { return amount; }
        public void setAmount(BigDecimal amount) { this.amount = amount; }
    }

    public static class PaymentResponse {
        private String status; // SUCCESS, FAILED
        private String message;
        private String paymentReference;

        public PaymentResponse(String status, String message, String paymentReference) {
            this.status = status;
            this.message = message;
            this.paymentReference = paymentReference;
        }

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
        public String getPaymentReference() { return paymentReference; }
        public void setPaymentReference(String paymentReference) { this.paymentReference = paymentReference; }
    }

    public static class ImportInvoicesRequest {
        private List<FactureISM> ismFactures;
        private List<FactureWOYAFAL> woyafalFactures;

        public List<FactureISM> getIsmFactures() { return ismFactures; }
        public void setIsmFactures(List<FactureISM> ismFactures) { this.ismFactures = ismFactures; }
        public List<FactureWOYAFAL> getWoyafalFactures() { return woyafalFactures; }
        public void setWoyafalFactures(List<FactureWOYAFAL> woyafalFactures) { this.woyafalFactures = woyafalFactures; }
    }

    public static class LookupRequest {
        private List<String> references;
        private String serviceName; // ISM or WOYAFAL
        private Boolean allowPaid;

        public List<String> getReferences() { return references; }
        public void setReferences(List<String> references) { this.references = references; }
        public String getServiceName() { return serviceName; }
        public void setServiceName(String serviceName) { this.serviceName = serviceName; }
        public Boolean getAllowPaid() { return allowPaid; }
        public void setAllowPaid(Boolean allowPaid) { this.allowPaid = allowPaid; }
    }

    public static class PayFacturesRequest {
        private String codeWallet;
        private List<String> references;
        private String serviceName; // ISM or WOYAFAL

        public String getCodeWallet() { return codeWallet; }
        public void setCodeWallet(String codeWallet) { this.codeWallet = codeWallet; }
        public List<String> getReferences() { return references; }
        public void setReferences(List<String> references) { this.references = references; }
        public String getServiceName() { return serviceName; }
        public void setServiceName(String serviceName) { this.serviceName = serviceName; }
    }

    @PostMapping("/pay")
    @Transactional
    @Operation(summary = "Traiter un paiement externe", description = "Simule un paiement pour ISM, WOYAFAL ou RAPIDO. Crédite le solde de l'unité et retourne la référence.")
    public ResponseEntity<PaymentResponse> processPayment(@RequestBody PaymentRequest request) {
        if (request.getServiceName() == null || request.getPhoneNumber() == null || request.getAmount() == null) {
            return ResponseEntity.badRequest().body(new PaymentResponse(
                    "FAILED", "Champs obligatoires manquants.", null
            ));
        }

        String serviceCode = request.getServiceName().toUpperCase();
        Optional<UnitePaiement> optUnite = unitePaiementRepository.findById(serviceCode);
        if (optUnite.isEmpty()) {
            return ResponseEntity.badRequest().body(new PaymentResponse(
                    "FAILED", "Unité de paiement non supportée : " + request.getServiceName(), null
            ));
        }

        if (request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return ResponseEntity.badRequest().body(new PaymentResponse(
                    "FAILED", "Le montant doit être strictement positif.", null
            ));
        }

        UnitePaiement unite = optUnite.get();
        unite.setSolde(unite.getSolde().add(request.getAmount()));
        unitePaiementRepository.save(unite);

        String reference = "EXT-REF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Transaction transaction = new Transaction(
                reference,
                request.getPhoneNumber(),
                request.getAmount(),
                serviceCode,
                "SUCCESS",
                LocalDateTime.now()
        );
        transactionRepository.save(transaction);

        return ResponseEntity.ok(new PaymentResponse(
                "SUCCESS",
                "Paiement de " + request.getAmount() + " XOF vers " + serviceCode + " réussi.",
                reference
        ));
    }

    @PostMapping("/factures/import")
    @Operation(summary = "Importer des factures", description = "Importe des listes de factures ISM et WOYAFAL.")
    public ResponseEntity<String> importFactures(@RequestBody ImportInvoicesRequest request) {
        int ismCount = 0;
        int woyafalCount = 0;
        if (request.getIsmFactures() != null) {
            factureISMRepository.saveAll(request.getIsmFactures());
            ismCount = request.getIsmFactures().size();
        }
        if (request.getWoyafalFactures() != null) {
            factureWOYAFALRepository.saveAll(request.getWoyafalFactures());
            woyafalCount = request.getWoyafalFactures().size();
        }
        return ResponseEntity.ok("Importation réussie : " + ismCount + " factures ISM, " + woyafalCount + " factures WOYAFAL.");
    }

    @GetMapping("/factures/{codeWallet}/current")
    @Operation(summary = "Récupérer les factures du mois en cours", description = "Récupère les factures non payées du mois en cours pour un portefeuille.")
    public ResponseEntity<Map<String, Object>> getCurrentFactures(
            @PathVariable String codeWallet,
            @RequestParam(required = false) String unite) {
        String currentMonthYyyyMm = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        String currentMonthName = LocalDate.now().getMonth().toString();

        List<FactureISM> ismList1 = factureISMRepository.findByCodeWalletAndMoisAndPayee(codeWallet, currentMonthYyyyMm, false);
        List<FactureISM> ismList2 = factureISMRepository.findByCodeWalletAndMoisAndPayee(codeWallet, currentMonthName, false);
        Set<FactureISM> ismSet = new HashSet<>();
        ismSet.addAll(ismList1);
        ismSet.addAll(ismList2);

        List<FactureWOYAFAL> woyList1 = factureWOYAFALRepository.findByCodeWalletAndMoisAndPayee(codeWallet, currentMonthYyyyMm, false);
        List<FactureWOYAFAL> woyList2 = factureWOYAFALRepository.findByCodeWalletAndMoisAndPayee(codeWallet, currentMonthName, false);
        Set<FactureWOYAFAL> woySet = new HashSet<>();
        woySet.addAll(woyList1);
        woySet.addAll(woyList2);

        Map<String, Object> response = new HashMap<>();
        if (unite == null || unite.trim().isEmpty() || "ISM".equalsIgnoreCase(unite)) {
            response.put("ism", new ArrayList<>(ismSet));
        }
        if (unite == null || unite.trim().isEmpty() || "WOYAFAL".equalsIgnoreCase(unite)) {
            response.put("woyafal", new ArrayList<>(woySet));
        }
        return ResponseEntity.ok(response);
    }

    @GetMapping("/factures/{codeWallet}/periode")
    @Operation(summary = "Récupérer les factures par période", description = "Récupère les factures non payées d'un portefeuille sur une période donnée.")
    public ResponseEntity<Map<String, Object>> getFacturesByPeriode(
            @PathVariable String codeWallet,
            @RequestParam String debut, // format YYYY-MM-DD
            @RequestParam String fin) {
        LocalDate startDate = LocalDate.parse(debut);
        LocalDate endDate = LocalDate.parse(fin);

        List<FactureISM> ismList = factureISMRepository.findByCodeWalletAndDateLimitPayementBetweenAndPayee(codeWallet, startDate, endDate, false);
        List<FactureWOYAFAL> woyList = factureWOYAFALRepository.findByCodeWalletAndDateLimitPayementBetweenAndPayee(codeWallet, startDate, endDate, false);

        Map<String, Object> response = new HashMap<>();
        response.put("ism", ismList);
        response.put("woyafal", woyList);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/factures/lookup")
    @Operation(summary = "Vérifier le montant des factures", description = "Récupère le montant total des factures pour validation.")
    public ResponseEntity<Map<String, Object>> lookupFactures(@RequestBody LookupRequest request) {
        BigDecimal totalAmount = BigDecimal.ZERO;
        String service = request.getServiceName().toUpperCase();

        if (service.equals("ISM")) {
            for (String ref : request.getReferences()) {
                Optional<FactureISM> opt = factureISMRepository.findById(ref);
                if (opt.isEmpty()) {
                    return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "message", "Facture introuvable : " + ref));
                }
                FactureISM fact = opt.get();
                if (fact.isPayee() && (request.getAllowPaid() == null || !request.getAllowPaid())) {
                    return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "message", "Facture déjà payée : " + ref));
                }
                totalAmount = totalAmount.add(fact.getMontant());
            }
        } else if (service.equals("WOYAFAL")) {
            for (String ref : request.getReferences()) {
                Optional<FactureWOYAFAL> opt = factureWOYAFALRepository.findById(ref);
                if (opt.isEmpty()) {
                    return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "message", "Facture introuvable : " + ref));
                }
                FactureWOYAFAL fact = opt.get();
                if (fact.isPayee() && (request.getAllowPaid() == null || !request.getAllowPaid())) {
                    return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "message", "Facture déjà payée : " + ref));
                }
                totalAmount = totalAmount.add(fact.getMontant());
            }
        } else {
            return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "message", "Service de paiement non supporté."));
        }

        Map<String, Object> response = new HashMap<>();
        response.put("status", "SUCCESS");
        response.put("totalAmount", totalAmount);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/factures/pay")
    @Transactional
    @Operation(summary = "Payer une ou plusieurs factures", description = "Marque les factures comme payées, met à jour le solde de l'unité et enregistre la transaction.")
    public ResponseEntity<PaymentResponse> payFactures(@RequestBody PayFacturesRequest request) {
        if (request.getCodeWallet() == null || request.getReferences() == null || request.getReferences().isEmpty() || request.getServiceName() == null) {
            return ResponseEntity.badRequest().body(new PaymentResponse("FAILED", "Champs obligatoires manquants.", null));
        }

        String serviceCode = request.getServiceName().toUpperCase();
        Optional<UnitePaiement> optUnite = unitePaiementRepository.findById(serviceCode);
        if (optUnite.isEmpty()) {
            return ResponseEntity.badRequest().body(new PaymentResponse("FAILED", "Unité de paiement non supportée : " + request.getServiceName(), null));
        }

        BigDecimal totalAmount = BigDecimal.ZERO;
        if (serviceCode.equals("ISM")) {
            List<FactureISM> facturesToUpdate = new ArrayList<>();
            for (String ref : request.getReferences()) {
                Optional<FactureISM> opt = factureISMRepository.findById(ref);
                if (opt.isEmpty() || !opt.get().getCodeWallet().equals(request.getCodeWallet())) {
                    return ResponseEntity.badRequest().body(new PaymentResponse("FAILED", "Facture introuvable ou n'appartient pas au portefeuille : " + ref, null));
                }
                FactureISM fact = opt.get();
                if (fact.isPayee()) {
                    return ResponseEntity.badRequest().body(new PaymentResponse("FAILED", "Facture déjà payée : " + ref, null));
                }
                fact.setPayee(true);
                facturesToUpdate.add(fact);
                totalAmount = totalAmount.add(fact.getMontant());
            }
            factureISMRepository.saveAll(facturesToUpdate);
        } else if (serviceCode.equals("WOYAFAL")) {
            List<FactureWOYAFAL> facturesToUpdate = new ArrayList<>();
            for (String ref : request.getReferences()) {
                Optional<FactureWOYAFAL> opt = factureWOYAFALRepository.findById(ref);
                if (opt.isEmpty() || !opt.get().getCodeWallet().equals(request.getCodeWallet())) {
                    return ResponseEntity.badRequest().body(new PaymentResponse("FAILED", "Facture introuvable ou n'appartient pas au portefeuille : " + ref, null));
                }
                FactureWOYAFAL fact = opt.get();
                if (fact.isPayee()) {
                    return ResponseEntity.badRequest().body(new PaymentResponse("FAILED", "Facture déjà payée : " + ref, null));
                }
                fact.setPayee(true);
                facturesToUpdate.add(fact);
                totalAmount = totalAmount.add(fact.getMontant());
            }
            factureWOYAFALRepository.saveAll(facturesToUpdate);
        } else {
            return ResponseEntity.badRequest().body(new PaymentResponse("FAILED", "Service non supporté pour les factures.", null));
        }

        // Mettre à jour le solde de l'unité de paiement
        UnitePaiement unite = optUnite.get();
        unite.setSolde(unite.getSolde().add(totalAmount));
        unitePaiementRepository.save(unite);

        // Enregistrer la transaction dans la base de données PostgreSQL
        String reference = "EXT-REF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Transaction transaction = new Transaction(
                reference,
                request.getCodeWallet(),
                totalAmount,
                serviceCode,
                "SUCCESS",
                LocalDateTime.now()
        );
        transactionRepository.save(transaction);

        return ResponseEntity.ok(new PaymentResponse(
                "SUCCESS",
                "Paiement de factures (" + totalAmount + " XOF) pour " + serviceCode + " réussi.",
                reference
        ));
    }

    @PostMapping("/seed")
    @Operation(summary = "Régénérer et seeder les factures et transactions", description = "Vide la base de données et régénère les données de test.")
    public ResponseEntity<String> reseed() {
        try {
            run();
            return ResponseEntity.ok("Données de test régénérées avec succès.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur de seeding : " + e.getMessage());
        }
    }

    @GetMapping("/unites")
    @Operation(summary = "Lister les unités de paiement (GET)", description = "Permet de voir le solde actuel de chaque unité (ISM, WOYAFAL, RAPIDO).")
    public ResponseEntity<List<UnitePaiement>> getUnitePaiements() {
        return ResponseEntity.ok(unitePaiementRepository.findAll());
    }

    @GetMapping("/transactions")
    @Operation(summary = "Lister les transactions de paiement (GET)", description = "Retourne la liste paginée de toutes les transactions, éventuellement filtrée par type d'unité (ex: ISM, WOYAFAL).")
    public ResponseEntity<Page<Transaction>> getTransactions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String type) {
        if (type != null && !type.trim().isEmpty()) {
            return ResponseEntity.ok(transactionRepository.findByType(type.toUpperCase(), PageRequest.of(page, size)));
        }
        return ResponseEntity.ok(transactionRepository.findAll(PageRequest.of(page, size)));
    }

    @GetMapping("/transactions/{reference}")
    @Operation(summary = "Consulter une transaction par sa référence (GET)", description = "Récupère les détails d'une transaction.")
    public ResponseEntity<?> getTransaction(@PathVariable String reference) {
        return transactionRepository.findById(reference)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/factures/{codeWallet}/notify")
    @Operation(summary = "Notifier un portefeuille de ses factures impayées", description = "Calcule le montant total des factures impayées et envoie une notification au portefeuille concerné via badwallet-api.")
    public ResponseEntity<?> notifyUnpaidFactures(@PathVariable String codeWallet) {
        List<FactureISM> ismUnpaid = factureISMRepository.findByCodeWalletAndPayee(codeWallet, false);
        List<FactureWOYAFAL> woyUnpaid = factureWOYAFALRepository.findByCodeWalletAndPayee(codeWallet, false);

        int totalCount = ismUnpaid.size() + woyUnpaid.size();
        if (totalCount == 0) {
            return ResponseEntity.ok(Map.of("status", "SUCCESS", "message", "Aucune facture impayée pour ce portefeuille."));
        }

        BigDecimal totalAmount = BigDecimal.ZERO;
        for (FactureISM f : ismUnpaid) {
            totalAmount = totalAmount.add(f.getMontant());
        }
        for (FactureWOYAFAL f : woyUnpaid) {
            totalAmount = totalAmount.add(f.getMontant());
        }

        String msg = "Cher client, vous avez " + totalCount + " facture(s) impayée(s) pour un montant total de " + totalAmount + " XOF. Veuillez les régler au plus vite.";

        Map<String, String> notifyRequest = new HashMap<>();
        notifyRequest.put("codeWallet", codeWallet);
        notifyRequest.put("message", msg);

        org.springframework.web.client.RestTemplate restTemplate = new org.springframework.web.client.RestTemplate();
        String notifyUrl = "http://localhost:8080/api/external/webhook";
        try {
            org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
            headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            org.springframework.http.HttpEntity<Map<String, String>> entity = new org.springframework.http.HttpEntity<>(notifyRequest, headers);

            restTemplate.postForEntity(notifyUrl, entity, String.class);
            return ResponseEntity.ok(Map.of("status", "SUCCESS", "message", "Notification envoyée : " + msg));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "message", "Échec de l'envoi de la notification: " + e.getMessage()));
        }
    }
}
