package smartparking.bonus;

import smartparking.enums.EtatPlace;
import smartparking.enums.TypePlace;
import smartparking.enums.TypeVehicule;
import smartparking.model.Parking;
import smartparking.model.Place;
import smartparking.model.Vehicule;
import smartparking.service.ParkingService;
import smartparking.service.VehiculeService;
import smartparking.util.DatabaseConnection;

import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Demonstration bout-en-bout autonome de l'extension Sockets (Bonus B) :
 *  - demarre un vrai ServeurParking (ServerSocket) sur un port libre dans un thread ;
 *  - execute un vrai ClientParking (java.net.Socket) qui envoie une sequence de commandes ;
 *  - verifie les reponses OK / ERR et le montant facture ;
 *  - arrete proprement le serveur et supprime les donnees de test temporaires.
 *
 * Cette methode sert a la fois aux tests automatiques et au menu de Main.
 */
public class DemoSockets {

    public static void main(String[] args) {
        boolean ok = executer();
        System.exit(ok ? 0 : 1);
    }

    public static boolean executer() {
        System.out.println("======================================================================");
        System.out.println("   BONUS B - DEMONSTRATION CLIENT / SERVEUR PAR SOCKETS TCP");
        System.out.println("======================================================================");
        System.out.println("Protocole : 1 ligne de commande -> reponse terminee par la ligne 'END'.");
        System.out.println();

        List<Integer> parkingIds = new ArrayList<>();
        List<Integer> placeIds = new ArrayList<>();
        List<Integer> vehiculeIds = new ArrayList<>();

        ServeurParking serveur = null;
        Thread threadServeur = null;

        try {
            ParkingService parkingService = new ParkingService();
            VehiculeService vehiculeService = new VehiculeService();

            String suffixe = String.valueOf(10000 + (System.currentTimeMillis() % 89999));
            Parking parking = parkingService.ajouterParking(
                    new Parking("PARKING_SOCKET_" + suffixe, "Zone sockets", 3));
            parkingIds.add(parking.getId());

            Place s1 = parkingService.ajouterPlace(new Place("S01", TypePlace.STANDARD, EtatPlace.LIBRE, parking.getId()));
            Place s2 = parkingService.ajouterPlace(new Place("S02", TypePlace.STANDARD, EtatPlace.LIBRE, parking.getId()));
            parkingService.ajouterPlace(new Place("E01", TypePlace.ELECTRIQUE, EtatPlace.LIBRE, parking.getId()));
            placeIds.add(s1.getId());
            placeIds.add(s2.getId());

            String immat = "SOCK-" + suffixe;
            Vehicule v = vehiculeService.ajouterVehicule(
                    new Vehicule(immat, "Client Socket", TypeVehicule.NON_ELECTRIQUE, false));
            vehiculeIds.add(v.getId());

            int port = trouverPortLibre();
            serveur = new ServeurParking(port);
            final ServeurParking serveurRef = serveur;
            threadServeur = new Thread(serveurRef::demarrer, "serveur-parking-demo");
            threadServeur.setDaemon(true);
            threadServeur.start();
            serveur.attendreDemarrage();

            List<String> commandes = List.of(
                    "LIST_PLACES " + parking.getId(),
                    "ENTER " + immat + " " + parking.getId(),
                    "ENTER " + immat + " " + parking.getId(), // doit echouer : deja stationne
                    "EXIT " + immat + " 135",                 // sortie apres 2 h 15 -> 15 DH
                    "EXIT " + immat,                          // doit echouer : plus de session active
                    "COMMANDE_INVALIDE",
                    "QUIT"
            );

            List<ClientParking.Reponse> reponses = ClientParking.executerCommandes("127.0.0.1", port, commandes);

            // Arret du serveur via socket propre (commande STOP) dans une nouvelle connexion
            try {
                ClientParking.executerCommandes("127.0.0.1", port, List.of("STOP"));
            } catch (Exception ignore) {
                // Le serveur peut fermer la socket pendant l'envoi de la reponse STOP.
            }

            threadServeur.join(5000);

            // Verification separee des resultats attendus pour une lecture claire

            boolean sortie15Ok = reponses.get(3).ok
                    && (reponses.get(3).toString().contains("15,00") || reponses.get(3).toString().contains("15.00"));
            boolean suiteOk = !reponses.get(4).ok && !reponses.get(5).ok;

            boolean succes = reponses.size() == 7
                    && reponses.get(0).ok
                    && reponses.get(1).ok
                    && !reponses.get(2).ok
                    && sortie15Ok
                    && suiteOk;

            // Verifier etat final place LIBRE en BD
            boolean placeLibre = parkingService.obtenirPlace(s1.getId()).getEtat() == EtatPlace.LIBRE;

            System.out.println();
            System.out.println("Synthese des reponses : LIST_PLACES OK=" + reponses.get(0).ok
                    + ", 1er ENTER OK=" + reponses.get(1).ok
                    + ", double ENTER refuse=" + !reponses.get(2).ok
                    + ", EXIT(135 min) montant 15 DH=" + sortie15Ok
                    + ", 2e EXIT refuse=" + !reponses.get(4).ok
                    + ", commande inconnue refusee=" + !reponses.get(5).ok
                    + ", place finale LIBRE en BD=" + placeLibre);

            boolean resultat = succes && placeLibre;
            System.out.println(resultat
                    ? "[SUCCES] Le client/serveur par sockets fonctionne conformement au protocole."
                    : "[ECHEC] La sequence sockets ne correspond pas aux attentes.");
            System.out.println("======================================================================\n");
            return resultat;

        } catch (Exception e) {
            System.err.println("[ERREUR] Demonstration sockets echouee : " + e.getMessage());
            e.printStackTrace(System.err);
            return false;
        } finally {
            if (serveur != null) {
                serveur.arreter();
            }
            if (threadServeur != null && threadServeur.isAlive()) {
                threadServeur.interrupt();
            }
            nettoyer(parkingIds, vehiculeIds);
        }
    }

    private static int trouverPortLibre() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            return ss.getLocalPort();
        }
    }

    private static void nettoyer(List<Integer> parkingIds, List<Integer> vehiculeIds) {
        try (Connection c = DatabaseConnection.getConnection()) {
            c.setAutoCommit(false);
            try {
                for (Integer vid : vehiculeIds) {
                    try (PreparedStatement ps = c.prepareStatement("DELETE FROM stationnement WHERE vehicule_id = ?")) {
                        ps.setInt(1, vid);
                        ps.executeUpdate();
                    }
                }
                for (Integer pid : parkingIds) {
                    try (PreparedStatement ps = c.prepareStatement("DELETE FROM place WHERE parking_id = ?")) {
                        ps.setInt(1, pid);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = c.prepareStatement("DELETE FROM parking WHERE id = ?")) {
                        ps.setInt(1, pid);
                        ps.executeUpdate();
                    }
                }
                for (Integer vid : vehiculeIds) {
                    try (PreparedStatement ps = c.prepareStatement("DELETE FROM vehicule WHERE id = ?")) {
                        ps.setInt(1, vid);
                        ps.executeUpdate();
                    }
                }
                c.commit();
                System.out.println("(Donnees temporaires sockets supprimees.)\n");
            } catch (SQLException e) {
                c.rollback();
            }
        } catch (SQLException ignore) {
        }
    }
}
