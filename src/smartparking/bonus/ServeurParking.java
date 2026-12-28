package smartparking.bonus;

import smartparking.exception.SmartParkingException;
import smartparking.model.Parking;
import smartparking.model.Place;
import smartparking.model.Stationnement;
import smartparking.service.ParkingService;
import smartparking.service.StationnementService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bonus B - Serveur de sockets TCP (ServerSocket).
 *
 * PROTOCOLE TEXTE (UTF-8) :
 *  - Le client envoie UNE commande par ligne (terminee par '\n').
 *  - Le serveur repond en UTF-8 par :
 *      - une premiere ligne "OK" suivie de 0..N lignes de donnees, puis une ligne "END" ;
 *      - ou une ligne "ERR <message>" puis une ligne "END".
 *    Le marqueur "END" permet au client de savoir quand la reponse est complete
 *    tout en gardant la connexion ouverte pour envoyer d'autres commandes.
 *  - Commandes supportees :
 *      LIST_PLACES [parkingId]                -> liste des places
 *      ENTER <immatriculation> [parkingId]     -> entree (sans parkingId : cherche dans tous les parkings)
 *      EXIT <immatriculation> [minutes]       -> sortie (minutes optionnel pour simulation de duree)
 *      QUIT                                   -> ferme proprement la connexion du client
 *      STOP                                   -> arrete le serveur (commande d'administration locale)
 *
 *  - Fermeture des connexions :
 *      chaque client est traite par un thread (pool) et ses ressources
 *      (Socket, BufferedReader, PrintWriter) sont fermees par try-with-resources.
 *      Le ServerSocket est ferme par arreter() ou par le shutdown hook JVM (Ctrl+C).
 */
public class ServeurParking {
    public static final int PORT_PAR_DEFAUT = 5050;

    private final int port;
    private final AtomicBoolean actif = new AtomicBoolean(false);

    private ServerSocket serverSocket;
    private ExecutorService poolClients;
    private final java.util.concurrent.CountDownLatch pret = new java.util.concurrent.CountDownLatch(1);

    public ServeurParking(int port) {
        this.port = port;
    }

    public int getPort() {
        return port;
    }

    /** Attend que le ServerSocket soit effectivement ouvert (utile pour les tests embarques). */
    public void attendreDemarrage() throws InterruptedException {
        pret.await(5, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** Boucle principale bloquante d'acceptation des clients. */
    public void demarrer() {
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress("0.0.0.0", port));
            poolClients = Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "client-socket-handler");
                t.setDaemon(true);
                return t;
            });
            actif.set(true);
            pret.countDown();

            System.out.println("======================================================");
            System.out.println(" Serveur SmartParking Connect demarre sur le port " + port);
            System.out.println(" En attente de clients... (commande STOP ou Ctrl+C pour arreter)");
            System.out.println("======================================================");

            while (actif.get()) {
                try {
                    Socket client = serverSocket.accept();
                    poolClients.submit(() -> traiterClient(client));
                } catch (IOException e) {
                    if (actif.get()) {
                        System.err.println("[Serveur] Erreur lors de l'acceptation d'un client : " + e.getMessage());
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("[Serveur] Impossible de demarrer sur le port " + port + " : " + e.getMessage());
        } finally {
            pret.countDown();
            arreter();
        }
    }

    /** Arret propre : ferme le socket d'ecoute et le pool de threads clients. */
    public void arreter() {
        actif.set(false);
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignore) {
            }
        }
        if (poolClients != null) {
            poolClients.shutdownNow();
        }
    }

    private void traiterClient(Socket socket) {
        String adresseClient = socket.getInetAddress().getHostAddress();
        System.out.println("[Serveur] Nouvelle connexion de " + adresseClient + ":" + socket.getPort());

        try (Socket s = socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true)) {

            out.println("OK");
            out.println("Bienvenue sur SmartParking Server. Commandes : LIST_PLACES [parkingId], ENTER <immat> [parkingId], EXIT <immat> [min], QUIT");
            out.println("END");

            String ligne;
            while (actif.get() && (ligne = in.readLine()) != null) {
                String commande = ligne.trim();
                System.out.println("[Serveur] Recu de " + adresseClient + " : " + commande);

                if (commande.isEmpty()) {
                    repondreErreur(out, "Commande vide.");
                    continue;
                }

                String[] mots = commande.split("\\s+");
                String verbe = mots[0].toUpperCase(Locale.ROOT);

                if (verbe.equals("QUIT")) {
                    out.println("OK");
                    out.println("Connexion fermee par le client. Au revoir.");
                    out.println("END");
                    break;
                }
                if (verbe.equals("STOP")) {
                    out.println("OK");
                    out.println("Arret du serveur demande.");
                    out.println("END");
                    arreter();
                    break;
                }

                traiterCommandeMetier(verbe, mots, out);
            }
        } catch (IOException e) {
            System.out.println("[Serveur] Connexion interrompue (" + adresseClient + ") : " + e.getMessage());
        } finally {
            System.out.println("[Serveur] Socket ferme pour " + adresseClient);
        }
    }

    private void traiterCommandeMetier(String verbe, String[] mots, PrintWriter out) {
        ParkingService parkingService = new ParkingService();
        StationnementService stationnementService = new StationnementService();

        try {
            switch (verbe) {
                case "LIST_PLACES" -> {
                    List<Place> places = new ArrayList<>();
                    if (mots.length == 1) {
                        places = parkingService.listerPlaces();
                    } else if (mots.length == 2) {
                        int parkingId = Integer.parseInt(mots[1]);
                        parkingService.obtenirParking(parkingId); // verifie l'existence
                        places = parkingService.listerPlacesParParking(parkingId);
                    } else {
                        repondreErreur(out, "Format attendu : LIST_PLACES [parkingId]");
                        return;
                    }

                    // Noms de parkings charges une fois par requete
                    Map<Integer, String> noms = new ConcurrentHashMap<>();
                    for (Parking p : parkingService.listerParkings()) {
                        noms.put(p.getId(), p.getNom());
                    }

                    out.println("OK");
                    out.println("Nombre de places : " + places.size());
                    for (Place p : places) {
                        out.printf(Locale.ROOT,
                                "parkingId=%d (%s) | placeId=%d | numero=%s | type=%s | etat=%s%n",
                                p.getParkingId(), noms.getOrDefault(p.getParkingId(), "?"),
                                p.getId(), p.getNumero(), p.getType(), p.getEtat());
                    }
                    out.println("END");
                }

                case "ENTER" -> {
                    if (mots.length < 2 || mots.length > 3) {
                        repondreErreur(out, "Format attendu : ENTER <immatriculation> [parkingId]");
                        return;
                    }
                    String immat = mots[1];
                    Stationnement session = null;

                    if (mots.length == 3) {
                        int parkingId = Integer.parseInt(mots[2]);
                        session = stationnementService.enregistrerEntree(immat, parkingId);
                    } else {
                        // Sans parkingId : on cherche le premier parking ayant une place compatible libre
                        PlaceIndisponibleCollector collecteur = new PlaceIndisponibleCollector();
                        for (Parking p : parkingService.listerParkings()) {
                            try {
                                session = stationnementService.enregistrerEntree(immat, p.getId());
                                break;
                            } catch (smartparking.exception.PlaceIndisponibleException e) {
                                collecteur.dernierMessage = e.getMessage();
                            }
                        }
                        if (session == null) {
                            throw new smartparking.exception.PlaceIndisponibleException(
                                    collecteur.dernierMessage != null
                                            ? "Aucun parking avec place compatible libre : " + collecteur.dernierMessage
                                            : "Aucun parking disponible.");
                        }
                    }

                    Place place = parkingService.obtenirPlace(session.getPlaceId());
                    Parking parking = parkingService.obtenirParking(place.getParkingId());
                    out.println("OK");
                    out.printf(Locale.ROOT, "Entree acceptee pour %s : parking '%s' (id=%d), place %s (%s, id=%d), session id=%d%n",
                            immat, parking.getNom(), parking.getId(), place.getNumero(), place.getType(),
                            place.getId(), session.getId());
                    out.println("END");
                }

                case "EXIT" -> {
                    if (mots.length < 2 || mots.length > 3) {
                        repondreErreur(out, "Format attendu : EXIT <immatriculation> [minutes]");
                        return;
                    }
                    String immat = mots[1];
                    Stationnement session;
                    if (mots.length == 3) {
                        long minutes = Long.parseLong(mots[2]);
                        session = stationnementService.enregistrerSortieSimulee(immat, minutes);
                    } else {
                        session = stationnementService.enregistrerSortie(immat);
                    }
                    Place place = parkingService.obtenirPlace(session.getPlaceId());
                    out.println("OK");
                    out.printf(Locale.ROOT, "Sortie acceptee pour %s : montant=%.2f DH, statut=%s, place %s -> %s%n",
                            immat, session.getMontant(), session.getStatut(), place.getNumero(), place.getEtat());
                    out.println("END");
                }

                default -> repondreErreur(out,
                        "Commande inconnue '" + verbe + "'. Commandes : LIST_PLACES, ENTER, EXIT, QUIT.");
            }
        } catch (NumberFormatException e) {
            repondreErreur(out, "Parametre numerique invalide : " + e.getMessage());
        } catch (SmartParkingException e) {
            repondreErreur(out, "[" + e.getClass().getSimpleName() + "] " + e.getMessage());
        } catch (SQLException e) {
            repondreErreur(out, "[Erreur technique SQL] " + e.getMessage());
            e.printStackTrace(System.err);
        }
    }

    private void repondreErreur(PrintWriter out, String message) {
        out.println("ERR " + message.replace('\n', ' '));
        out.println("END");
    }

    private static class PlaceIndisponibleCollector {
        String dernierMessage;
    }

    public static void main(String[] args) {
        int port = PORT_PAR_DEFAUT;
        if (args.length >= 1) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Port invalide, utilisation du port par defaut " + PORT_PAR_DEFAUT);
            }
        }

        ServeurParking serveur = new ServeurParking(port);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[ShutdownHook] Fermeture du serveur...");
            serveur.arreter();
        }));

        serveur.demarrer();
    }
}
