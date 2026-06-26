package com.badwallet.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.HashMap;
import java.math.BigDecimal;

@RestController
@RequestMapping("/api/external")
@Tag(name = "External Proxy API", description = "Endpoints de proxy vers le service externe de paiement")
public class ExternalProxyController {

    private final RestTemplate restTemplate = new RestTemplate();


    @Autowired
    private com.badwallet.service.WalletManagerService walletManagerService;

    @Autowired
    private com.badwallet.repository.WalletRepository walletRepository;

    @GetMapping("/transactions/{reference}")
    @Operation(summary = "Consulter une transaction par référence (Proxy)", description = "Récupère les détails d'une transaction via le service de paiement externe.")
    public ResponseEntity<?> getTransactionByReference(@PathVariable String reference) {
        String url = "http://localhost:8081/api/external/transactions/" + reference;
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);
            return ResponseEntity.status(response.getStatusCode()).body(response.getBody());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur lors de la récupération de la transaction : " + e.getMessage());
        }
    }

    @GetMapping("/factures/{codeWallet}/periode")
    @Operation(summary = "Consulter les factures par période (Proxy)", description = "Récupère les factures impayées sur une période via le service de paiement externe.")
    public ResponseEntity<?> getFacturesByPeriode(
            @PathVariable String codeWallet,
            @RequestParam String debut,
            @RequestParam String fin) {
        String url = "http://localhost:8081/api/external/factures/" + codeWallet + "/periode?debut=" + debut + "&fin=" + fin;
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);
            return ResponseEntity.status(response.getStatusCode()).body(response.getBody());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur lors de la récupération des factures : " + e.getMessage());
        }
    }

    @GetMapping("/factures/{codeWallet}/current")
    @Operation(summary = "Consulter les factures du mois en cours (Proxy)", description = "Récupère les factures non payées du mois en cours pour un portefeuille, avec filtre optionnel par unité de paiement.")
    public ResponseEntity<?> getFacturesCurrent(
            @PathVariable String codeWallet,
            @RequestParam(required = false) String unite) {
        String url = "http://localhost:8081/api/external/factures/" + codeWallet + "/current";
        if (unite != null && !unite.trim().isEmpty()) {
            url += "?unite=" + unite;
        }
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);
            return ResponseEntity.status(response.getStatusCode()).body(response.getBody());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur lors de la récupération des factures du mois en cours : " + e.getMessage());
        }
    }

    @PostMapping("/factures/{codeWallet}/notify")
    @Operation(summary = "Déclencher la notification de factures impayées (Proxy)", description = "Appelle le service de paiement externe pour notifier le portefeuille des factures impayées.")
    public ResponseEntity<?> notifyUnpaidFactures(@PathVariable String codeWallet) {
        String url = "http://localhost:8081/api/external/factures/" + codeWallet + "/notify";
        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(url, null, Map.class);
            return ResponseEntity.status(response.getStatusCode()).body(response.getBody());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur lors de l'envoi de la notification : " + e.getMessage());
        }
    }

    @PostMapping("/pay")
    @Operation(summary = "Payer (Proxy)", description = "Transmet la demande de paiement externe directement au service externe de paiement pour obtenir la référence, puis exécute la transaction correspondante dans BadWallet.")
    public ResponseEntity<?> pay(@RequestBody Map<String, Object> request) {
        try {
            String type = request.get("type") != null ? request.get("type").toString() : "PAYMENT";
            type = type.toUpperCase();

            String serviceName = request.get("serviceName") != null ? request.get("serviceName").toString() : "ISM";
            String phoneNumber = request.get("phoneNumber") != null ? request.get("phoneNumber").toString() : null;
            String senderPhone = request.get("senderPhone") != null ? request.get("senderPhone").toString() : null;
            String receiverPhone = request.get("receiverPhone") != null ? request.get("receiverPhone").toString() : null;
            String paymentMethod = request.get("paymentMethod") != null ? request.get("paymentMethod").toString() : "CREDIT_CARD";

            Long walletId = null;
            if (request.get("walletId") != null) {
                try {
                    walletId = Long.valueOf(request.get("walletId").toString());
                } catch (Exception ignored) {}
            }

            BigDecimal amount = BigDecimal.ZERO;
            if (request.get("amount") != null) {
                try {
                    amount = new BigDecimal(request.get("amount").toString());
                } catch (Exception ignored) {}
            }

            java.util.List<String> refs = null;
            if (request.get("factureReferences") != null) {
                if (request.get("factureReferences") instanceof java.util.List) {
                    refs = (java.util.List<String>) request.get("factureReferences");
                }
            }

            String extRef = null;
            Map<String, Object> responseBody = null;

            if ("PAY_FACTURES".equals(type)) {
                if (phoneNumber == null) {
                    return ResponseEntity.badRequest().body("Le paramètre phoneNumber est obligatoire pour payer les factures.");
                }
                if (refs == null || refs.isEmpty()) {
                    return ResponseEntity.badRequest().body("Le paramètre factureReferences (liste) est obligatoire pour payer les factures.");
                }

                com.badwallet.model.Wallet wallet = walletRepository.findByOwnerPhoneNumber(phoneNumber)
                        .orElseThrow(() -> new RuntimeException("Portefeuille introuvable pour le numéro : " + phoneNumber));

                String url = "http://localhost:8081/api/external/factures/pay";
                Map<String, Object> extRequest = new HashMap<>();
                extRequest.put("codeWallet", wallet.getCode());
                extRequest.put("references", refs);
                extRequest.put("serviceName", serviceName);

                org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
                headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
                org.springframework.http.HttpEntity<Map<String, Object>> entity = new org.springframework.http.HttpEntity<>(extRequest, headers);

                ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
                responseBody = response.getBody();
                if (responseBody == null || !"SUCCESS".equals(responseBody.get("status"))) {
                    return ResponseEntity.badRequest().body("Le paiement de factures externe a échoué : " + (responseBody != null ? responseBody.get("message") : "Pas de réponse"));
                }
                extRef = (String) responseBody.get("paymentReference");

            } else {
                String payPhone = phoneNumber;
                if (payPhone == null) {
                    if (senderPhone != null) {
                        payPhone = senderPhone;
                    } else if (walletId != null) {
                        com.badwallet.model.Wallet wallet = walletRepository.findById(walletId).orElse(null);
                        if (wallet != null && wallet.getOwner() != null) {
                            payPhone = wallet.getOwner().getPhoneNumber();
                        } else {
                            payPhone = "WLT-0000001";
                        }
                    } else {
                        payPhone = "WLT-0000001";
                    }
                }

                String url = "http://localhost:8081/api/external/pay";
                Map<String, Object> extRequest = new HashMap<>();
                extRequest.put("serviceName", serviceName);
                extRequest.put("phoneNumber", payPhone);
                extRequest.put("amount", amount);

                org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
                headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
                org.springframework.http.HttpEntity<Map<String, Object>> entity = new org.springframework.http.HttpEntity<>(extRequest, headers);

                ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
                responseBody = response.getBody();
                if (responseBody == null || !"SUCCESS".equals(responseBody.get("status"))) {
                    return ResponseEntity.badRequest().body("Le paiement externe a échoué : " + (responseBody != null ? responseBody.get("message") : "Pas de réponse"));
                }
                extRef = (String) responseBody.get("paymentReference");
            }

            switch (type) {
                case "DEPOSIT":
                    if (walletId == null) {
                        return ResponseEntity.badRequest().body("Le paramètre walletId est obligatoire pour un dépôt.");
                    }
                    walletManagerService.processDeposit(walletId, amount, paymentMethod, extRef);
                    break;
                case "WITHDRAW":
                    if (phoneNumber == null) {
                        return ResponseEntity.badRequest().body("Le paramètre phoneNumber est obligatoire pour un retrait.");
                    }
                    walletManagerService.processWithdraw(phoneNumber, amount, extRef);
                    break;
                case "TRANSFER":
                    if (senderPhone == null || receiverPhone == null) {
                        return ResponseEntity.badRequest().body("Les paramètres senderPhone et receiverPhone sont obligatoires pour un transfert.");
                    }
                    walletManagerService.processTransfer(senderPhone, receiverPhone, amount, extRef);
                    break;
                case "PAYMENT":
                    if (phoneNumber == null) {
                        return ResponseEntity.badRequest().body("Le paramètre phoneNumber est obligatoire pour un paiement.");
                    }
                    walletManagerService.processPayment(phoneNumber, serviceName, amount, extRef);
                    break;
                case "PAY_FACTURES":
                    walletManagerService.processPayFactures(phoneNumber, serviceName, refs, extRef);
                    break;
                default:
                    return ResponseEntity.badRequest().body("Type de transaction non supporté : " + type);
            }

            return ResponseEntity.ok(responseBody);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur lors de l'exécution du paiement externe et de la mise à jour BadWallet : " + e.getMessage());
        }
    }

    public static class WebhookRequest {
        public String codeWallet;
        public String message;
    }

    @PostMapping("/webhook")
    @Operation(summary = "Webhook de notification (Feat 10)", description = "Reçoit un webhook du service de paiement et envoie un SMS de notification au client via Twilio.")
    public ResponseEntity<String> receiveWebhook(@RequestBody WebhookRequest request) {
        try {
            walletManagerService.notifyWalletOwner(request.codeWallet, request.message);
            return ResponseEntity.ok("Webhook traité et notification SMS envoyée avec succès.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Erreur webhook: " + e.getMessage());
        }
    }
}

