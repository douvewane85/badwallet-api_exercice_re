package com.badwallet.cli;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Scanner;

public class WalletRestClientCli {

    private static final String BASE_URL = "http://localhost:8080/api/wallets";
    private static final Scanner scanner = new Scanner(System.in);

    public static void main(String[] args) {
        System.out.println("=========================================");
        System.out.println("      BIENVENUE SUR BADWALLET CLI        ");
        System.out.println("=========================================");

        while (true) {
            System.out.println("\n--- MENU PRINCIPAL ---");
            System.out.println("1 - Menu Distributeur (si...sinon imbriqué)");
            System.out.println("2 - Menu Distributeur (selon...cas / switch)");
            System.out.println("3 - Menu Client (selon...cas / switch)");
            System.out.println("0 - Quitter");
            System.out.print("Votre choix : ");

            int choix = readInteger();

            if (choix == 1) {
                menuDistributeurSiSinon();
            } else if (choix == 2) {
                menuDistributeurSelonCas();
            } else if (choix == 3) {
                menuClient();
            } else if (choix == 0) {
                System.out.println("Merci d'avoir utilisé BadWallet. Au revoir !");
                break;
            } else {
                System.out.println("Choix invalide sur le Menu Principal !");
            }
        }
    }

    /**
     * RG3: Réalisation du menu Distributeur avec si...sinon imbriqué
     */
    private static void menuDistributeurSiSinon() {
        while (true) {
            System.out.println("\n--- MENU DISTRIBUTEUR (si...sinon) ---");
            System.out.println("1-Creer Wallet");
            System.out.println("2-Faire Depot");
            System.out.println("3-Faire Retrait");
            System.out.println("4-Lister les Transactions");
            System.out.println("0-Quitter");
            System.out.print("Votre choix : ");

            int choix = readInteger();

            // RG3: Structure si...sinon imbriquée
            if (choix == 1) {
                creerWallet();
            } else if (choix == 2) {
                faireDepot();
            } else if (choix == 3) {
                faireRetrait();
            } else if (choix == 4) {
                listerTransactions();
            } else if (choix == 0) {
                System.out.println("Retour au menu principal.");
                break; // RG1: Arrête la répétition si choix 0
            } else {
                // RG2: Choix invalide pour (4, 18, -1, etc.) - Note: 4 est valide ici, mais par exemple 5, 18, -1
                System.out.println("Choix invalide !");
            }
        }
    }

    /**
     * RG5: Réalisation du menu Distributeur avec selon...cas (switch)
     */
    private static void menuDistributeurSelonCas() {
        boolean continuer = true;
        while (continuer) {
            System.out.println("\n--- MENU DISTRIBUTEUR (selon...cas) ---");
            System.out.println("1-Creer Wallet");
            System.out.println("2-Faire Depot");
            System.out.println("3-Faire Retrait");
            System.out.println("4-Lister les Transactions");
            System.out.println("0-Quitter");
            System.out.print("Votre choix : ");

            int choix = readInteger();

            // RG5: Structure selon...cas (switch)
            switch (choix) {
                case 1:
                    creerWallet();
                    break;
                case 2:
                    faireDepot();
                    break;
                case 3:
                    faireRetrait();
                    break;
                case 4:
                    listerTransactions();
                    break;
                case 0:
                    System.out.println("Retour au menu principal.");
                    continuer = false; // RG1: Arrête la répétition
                    break;
                default:
                    // RG2: Choix non disponible
                    System.out.println("Choix invalide !");
                    break;
            }
        }
    }

    /**
     * Menu Client avec selon...cas
     */
    private static void menuClient() {
        boolean continuer = true;
        while (continuer) {
            System.out.println("\n--- MENU CLIENT ---");
            System.out.println("1-Faire un Transfert");
            System.out.println("2-Faire Paiement (ISM, WOYAFAL, RAPIDO)");
            System.out.println("3-historique de transactions");
            System.out.println("0-Quitter");
            System.out.print("Votre choix : ");

            int choix = readInteger();

            switch (choix) {
                case 1:
                    faireTransfert();
                    break;
                case 2:
                    fairePaiement();
                    break;
                case 3:
                    historiqueTransactionsClient();
                    break;
                case 0:
                    System.out.println("Retour au menu principal.");
                    continuer = false;
                    break;
                default:
                    System.out.println("Choix invalide !");
                    break;
            }
        }
    }

    // --- ACTIONS MÉTIEZ ---

    private static void creerWallet() {
        System.out.println("\n--- CRÉER WALLET ---");
        System.out.print("Numéro de Téléphone (Obligatoire) : ");
        String phone = scanner.nextLine().trim();
        System.out.print("Email/Nom Client (Obligatoire) : ");
        String email = scanner.nextLine().trim();
        System.out.print("Code Wallet (Obligatoire) : ");
        String code = scanner.nextLine().trim();
        System.out.print("Solde Initial (Positif ou Nul) : ");
        double solde = readDouble();
        System.out.print("Devise (ex: XOF) : ");
        String currency = scanner.nextLine().trim();

        String jsonBody = String.format(
                "{\"phoneNumber\":\"%s\",\"email\":\"%s\",\"code\":\"%s\",\"initialBalance\":%f,\"currency\":\"%s\"}",
                phone, email, code, solde, currency.isEmpty() ? "XOF" : currency
        );

        String result = sendPost(BASE_URL, jsonBody);
        System.out.println("\n[Réponse de l'API] : " + result);
    }

    private static void faireDepot() {
        System.out.println("\n--- FAIRE DÉPÔT ---");
        System.out.print("ID du Portefeuille (ex: 1) : ");
        long walletId = readLong();
        System.out.print("Montant (Strictement Positif) : ");
        double montant = readDouble();
        System.out.print("Méthode de Paiement (CREDIT_CARD, PAYPAL, CRYPTO) : ");
        String method = scanner.nextLine().trim();

        String jsonBody = String.format(
                "{\"amount\":%f,\"paymentMethod\":\"%s\"}",
                montant, method
        );

        String url = BASE_URL + "/" + walletId + "/deposit";
        String result = sendPost(url, jsonBody);
        System.out.println("\n[Réponse de l'API] : " + result);
    }

    private static void faireRetrait() {
        System.out.println("\n--- FAIRE RETRAIT ---");
        System.out.print("Numéro de Téléphone associé : ");
        String phone = scanner.nextLine().trim();
        System.out.print("Montant à retirer (Strictement Positif) : ");
        double montant = readDouble();

        String jsonBody = String.format(
                "{\"phoneNumber\":\"%s\",\"amount\":%f}",
                phone, montant
        );

        String url = BASE_URL + "/withdraw";
        String result = sendPost(url, jsonBody);
        System.out.println("\n[Réponse de l'API] : " + result);
    }

    private static void listerTransactions() {
        System.out.println("\n--- LISTER TRANSACTIONS DISTRIBUTEUR ---");
        System.out.print("Entrez le numéro de téléphone associé au portefeuille : ");
        String phone = scanner.nextLine().trim();

        String url = BASE_URL + "/" + phone + "/transactions";
        String result = sendGet(url);
        System.out.println("\n[Réponse de l'API] :\n" + result);
    }

    private static void faireTransfert() {
        System.out.println("\n--- FAIRE UN TRANSFERT ---");
        System.out.print("Numéro de Téléphone Expéditeur : ");
        String sender = scanner.nextLine().trim();
        System.out.print("Numéro de Téléphone Destinataire : ");
        String receiver = scanner.nextLine().trim();
        System.out.print("Montant à transférer : ");
        double montant = readDouble();

        String jsonBody = String.format(
                "{\"senderPhone\":\"%s\",\"receiverPhone\":\"%s\",\"amount\":%f}",
                sender, receiver, montant
        );

        String url = BASE_URL + "/transfer";
        String result = sendPost(url, jsonBody);
        System.out.println("\n[Réponse de l'API] : " + result);
    }

    private static void fairePaiement() {
        System.out.println("\n--- FAIRE PAIEMENT ---");
        System.out.print("Numéro de Téléphone Client : ");
        String phone = scanner.nextLine().trim();
        System.out.print("Nom du Service (ISM, WOYAFAL, RAPIDO) : ");
        String service = scanner.nextLine().trim();
        System.out.print("Montant du paiement : ");
        double montant = readDouble();

        String jsonBody = String.format(
                "{\"phoneNumber\":\"%s\",\"serviceName\":\"%s\",\"amount\":%f}",
                phone, service, montant
        );

        String url = BASE_URL + "/pay";
        String result = sendPost(url, jsonBody);
        System.out.println("\n[Réponse de l'API] : " + result);
    }

    private static void historiqueTransactionsClient() {
        listerTransactions();
    }

    // --- ENVOIS HTTP ---

    private static String sendPost(String urlString, String jsonBody) {
        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(urlString))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return "Status " + response.statusCode() + " -> " + response.body();
        } catch (Exception e) {
            return "Erreur de connexion HTTP POST : " + e.getMessage();
        }
    }

    private static String sendGet(String urlString) {
        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(urlString))
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return "Status " + response.statusCode() + " -> " + response.body();
        } catch (Exception e) {
            return "Erreur de connexion HTTP GET : " + e.getMessage();
        }
    }

    // --- LECTEURS ENTRÉES ---

    private static int readInteger() {
        try {
            String val = scanner.nextLine().trim();
            return Integer.parseInt(val);
        } catch (Exception e) {
            return -999; // Retourne une valeur invalide
        }
    }

    private static long readLong() {
        try {
            String val = scanner.nextLine().trim();
            return Long.parseLong(val);
        } catch (Exception e) {
            return -999L;
        }
    }

    private static double readDouble() {
        try {
            String val = scanner.nextLine().trim();
            return Double.parseDouble(val);
        } catch (Exception e) {
            return -999.0;
        }
    }
}
