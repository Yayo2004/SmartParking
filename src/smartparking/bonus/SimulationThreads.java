package smartparking.bonus;

import smartparking.dao.ParkingDAO;
import smartparking.dao.PlaceDAO;
import smartparking.dao.StationnementDAO;
import smartparking.dao.VehiculeDAO;
import smartparking.enums.EtatPlace;
import smartparking.enums.TypePlace;
import smartparking.enums.TypeVehicule;
import smartparking.exception.PlaceIndisponibleException;
import smartparking.model.Parking;
import smartparking.model.Place;
import smartparking.model.Vehicule;
import smartparking.service.ParkingService;
import smartparking.service.StationnementService;
import smartparking.service.VehiculeService;
import smartparking.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Bonus A - Threads : simulation d'entrees simultanees avec peu de places libres.
 *
 * Principe :
 *  - 10 vehicules (10 threads dans un pool) partent EN MEME TEMPS grace a un
 *    CountDownLatch de depart, alors que le parking de test ne possede que
 *    2 places compatibles LIBRES (+ 1 place HORS_SERVICE piege).
 *  - Chaque thread appelle le VRAI service metier -> ouvre sa PROPRE Connection
 *    JDBC vers MySQL -> transaction independante.
 *  - Verifications finales :
 *      1) exactement 2 entrees reussissent, 8 echouent par PlaceIndisponibleException ;
 *      2) les 2 vehicules gagnants occupent 2 places DIFFERENTES ;
 *      3) en base, AUCUNE place ne possede 2 sessions ACTIF (requete SQL de controle) ;
 *      4) la place HORS_SERVICE reste HORS_SERVICE.
 *  - Les donnees temporaires sont supprimees apres la simulation.
 *
 * Pourquoi synchronized ne suffit pas entre processus (explication demandee) :
 *  un bloc synchronized verrouille un objet Java dans la memoire d'UNE SEULE JVM.
 *  Deux applications (ou deux processus) ont chacune leur propre objet Java et
 *  peuvent lire simultanement "place LIBRE" dans la base.
 *  Ici, la protection repose sur des verrous de lignes InnoDB (SELECT ... FOR UPDATE
 *  sur VEHICULE puis PARKING) geres par le SGBD : ils sont partages entre TOUS les
 *  processus connectes a MySQL, meme situes sur des machines differentes.
 */
public class SimulationThreads {
    private static final int NB_THREADS = 10;
    private static final int NB_PLACES_COMPATIBLES = 2;

    private static class ResultatThread {
        final String immatriculation;
        final String issue;
        final String detail;
        final int placeId;
        final long dureeMs;

        ResultatThread(String immatriculation, String issue, String detail, int placeId, long dureeMs) {
            this.immatriculation = immatriculation;
            this.issue = issue;
            this.detail = detail;
            this.placeId = placeId;
            this.dureeMs = dureeMs;
        }
    }

    public static void main(String[] args) {
        boolean ok = executerSimulation();
        System.exit(ok ? 0 : 1);
    }

    public static boolean executerSimulation() {
        System.out.println("======================================================================");
        System.out.println("   BONUS A - SIMULATION THREADS : ACCES SIMULTANES AUX PLACES LIBRES");
        System.out.println("======================================================================");
        System.out.println(NB_THREADS + " threads demandent une place en meme temps, "
                + NB_PLACES_COMPATIBLES + " places compatibles LIBRES disponibles.");
        System.out.println("Protection utilisee : transactions JDBC + SELECT ... FOR UPDATE (InnoDB),");
        System.out.println("et NON un simple synchronized Java local (valable qu'en 1 seule JVM).");
        System.out.println();

        List<Integer> parkingIds = new ArrayList<>();
        List<Integer> placeIds = new ArrayList<>();
        List<Integer> vehiculeIds = new ArrayList<>();

        ExecutorService pool = null;
        try {
            ParkingService parkingService = new ParkingService();
            VehiculeService vehiculeService = new VehiculeService();
            StationnementService stationnementService = new StationnementService();

            String suffixe = String.valueOf(10000 + (System.currentTimeMillis() % 89999));
            Parking parking = parkingService.ajouterParking(
                    new Parking("PARKING_THREADS_" + suffixe, "Zone concurrence", NB_PLACES_COMPATIBLES + 1));
            parkingIds.add(parking.getId());

            Place s1 = parkingService.ajouterPlace(new Place("S1", TypePlace.STANDARD, EtatPlace.LIBRE, parking.getId()));
            Place s2 = parkingService.ajouterPlace(new Place("S2", TypePlace.STANDARD, EtatPlace.LIBRE, parking.getId()));
            Place hs = parkingService.ajouterPlace(new Place("HS", TypePlace.STANDARD, EtatPlace.HORS_SERVICE, parking.getId()));
            placeIds.add(s1.getId());
            placeIds.add(s2.getId());
            placeIds.add(hs.getId());

            List<String> immatriculations = new ArrayList<>();
            for (int i = 1; i <= NB_THREADS; i++) {
                String immat = String.format("TH%02d-%s", i, suffixe);
                Vehicule v = vehiculeService.ajouterVehicule(
                        new Vehicule(immat, "Conducteur " + i, TypeVehicule.NON_ELECTRIQUE, false));
                vehiculeIds.add(v.getId());
                immatriculations.add(immat);
            }

            CountDownLatch ligneDepart = new CountDownLatch(1);
            CountDownLatch tousPrets = new CountDownLatch(NB_THREADS);
            ConcurrentLinkedQueue<ResultatThread> resultats = new ConcurrentLinkedQueue<>();

            pool = Executors.newFixedThreadPool(NB_THREADS);
            List<Future<?>> futures = new ArrayList<>();

            System.out.println("Lancement des " + NB_THREADS + " threads (en attente du signal de depart)...");
            for (String immat : immatriculations) {
                futures.add(pool.submit(() -> {
                    tousPrets.countDown();
                    try {
                        ligneDepart.await(); // synchronisation : tout le monde part ensemble
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }

                    long debutNs = System.nanoTime();
                    try {
                        var session = stationnementService.enregistrerEntree(immat, parking.getId());
                        long dureeMs = (System.nanoTime() - debutNs) / 1_000_000;
                        resultats.add(new ResultatThread(immat, "SUCCES",
                                "place=" + session.getPlaceId() + " sessionId=" + session.getId(),
                                session.getPlaceId(), dureeMs));
                    } catch (PlaceIndisponibleException e) {
                        long dureeMs = (System.nanoTime() - debutNs) / 1_000_000;
                        resultats.add(new ResultatThread(immat, "REFUS_PLACE",
                                e.getMessage(), -1, dureeMs));
                    } catch (Exception e) {
                        long dureeMs = (System.nanoTime() - debutNs) / 1_000_000;
                        resultats.add(new ResultatThread(immat, "ERREUR_INATTENDUE",
                                e.getClass().getSimpleName() + ": " + e.getMessage(), -1, dureeMs));
                    }
                }));
            }

            tousPrets.await(5, TimeUnit.SECONDS);
            System.out.println(">>> SIGNAL DE DEPART ! Tous les threads executent enregistrerEntree... <<<\n");
            long debutTotalMs = System.currentTimeMillis();
            ligneDepart.countDown();

            for (Future<?> f : futures) {
                f.get(60, TimeUnit.SECONDS);
            }
            long dureeTotaleMs = System.currentTimeMillis() - debutTotalMs;
            pool.shutdown();
            pool.awaitTermination(10, TimeUnit.SECONDS);

            // Tri par immatriculation pour un affichage lisible et deterministe
            List<ResultatThread> liste = new ArrayList<>(resultats);
            liste.sort((a, b) -> a.immatriculation.compareTo(b.immatriculation));

            long nbSucces = 0;
            long nbRefusPlace = 0;
            long nbErreursInattendues = 0;
            Set<Integer> placesAttribuees = new HashSet<>();

            for (ResultatThread r : liste) {
                System.out.printf("  %-12s : %-18s (%4d ms) | %s%n",
                        r.immatriculation, r.issue, r.dureeMs, r.detail);
                switch (r.issue) {
                    case "SUCCES" -> {
                        nbSucces++;
                        placesAttribuees.add(r.placeId);
                    }
                    case "REFUS_PLACE" -> nbRefusPlace++;
                    default -> nbErreursInattendues++;
                }
            }

            System.out.println();
            System.out.printf("Temps total de la rafale concurrente : %d ms%n", dureeTotaleMs);
            System.out.println("Nombre de SUCCES            : " + nbSucces + " (attendu " + NB_PLACES_COMPATIBLES + ")");
            System.out.println("Refus PlaceIndisponible     : " + nbRefusPlace + " (attendu " + (NB_THREADS - NB_PLACES_COMPATIBLES) + ")");
            System.out.println("Erreurs inattendues         : " + nbErreursInattendues + " (attendu 0)");
            System.out.println("Places distinctes attribuees: " + placesAttribuees.size() + " (doit etre egal au nombre de succes)");

            // Controle SQL direct en base : aucune place avec 2 sessions ACTIF
            int nbPlacesEnDoubleActif = compterPlacesAvecSessionsActivesEnDouble(placeIds);
            Place hsApres = parkingService.obtenirPlace(hs.getId());
            System.out.println("Verification SQL (GROUP BY place_id HAVING COUNT(*)>1 sur ACTIF) : "
                    + nbPlacesEnDoubleActif + " place(s) en double (attendu 0)");
            System.out.println("Etat place piege HORS_SERVICE apres concurrence : " + hsApres.getEtat()
                    + " (attendu HORS_SERVICE)");

            boolean ok = nbSucces == NB_PLACES_COMPATIBLES
                    && nbRefusPlace == (NB_THREADS - NB_PLACES_COMPATIBLES)
                    && nbErreursInattendues == 0
                    && placesAttribuees.size() == nbSucces
                    && nbPlacesEnDoubleActif == 0
                    && hsApres.getEtat() == EtatPlace.HORS_SERVICE;

            System.out.println();
            System.out.println(ok
                    ? "[SUCCES] Aucune place n'a ete attribuee a deux vehicules. La coherence BD est garantie."
                    : "[ECHEC] Anomalie detectee dans la simulation concurrente.");
            System.out.println("======================================================================\n");
            return ok;

        } catch (Exception e) {
            System.err.println("[ERREUR] Simulation interrompue : " + e.getMessage());
            e.printStackTrace(System.err);
            return false;
        } finally {
            if (pool != null && !pool.isTerminated()) {
                pool.shutdownNow();
            }
            nettoyer(parkingIds, placeIds, vehiculeIds);
        }
    }

    private static int compterPlacesAvecSessionsActivesEnDouble(List<Integer> placeIds) throws SQLException {
        if (placeIds.isEmpty()) {
            return 0;
        }
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < placeIds.size(); i++) {
            if (i > 0) in.append(',');
            in.append('?');
        }
        String sql = "SELECT COUNT(*) FROM (SELECT place_id FROM stationnement "
                + "WHERE place_id IN (" + in + ") AND statut = 'ACTIF' "
                + "GROUP BY place_id HAVING COUNT(*) > 1) AS doubles";
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < placeIds.size(); i++) {
                ps.setInt(i + 1, placeIds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        }
    }

    private static void nettoyer(List<Integer> parkingIds, List<Integer> placeIds, List<Integer> vehiculeIds) {
        try (Connection c = DatabaseConnection.getConnection()) {
            c.setAutoCommit(false);
            try {
                if (!vehiculeIds.isEmpty()) {
                    try (PreparedStatement ps = c.prepareStatement(
                            construireIn("DELETE FROM stationnement WHERE vehicule_id IN (", vehiculeIds))) {
                        bind(ps, vehiculeIds);
                        ps.executeUpdate();
                    }
                }
                if (!placeIds.isEmpty()) {
                    try (PreparedStatement ps = c.prepareStatement(
                            construireIn("DELETE FROM place WHERE id IN (", placeIds))) {
                        bind(ps, placeIds);
                        ps.executeUpdate();
                    }
                }
                if (!vehiculeIds.isEmpty()) {
                    try (PreparedStatement ps = c.prepareStatement(
                            construireIn("DELETE FROM vehicule WHERE id IN (", vehiculeIds))) {
                        bind(ps, vehiculeIds);
                        ps.executeUpdate();
                    }
                }
                if (!parkingIds.isEmpty()) {
                    try (PreparedStatement ps = c.prepareStatement(
                            construireIn("DELETE FROM parking WHERE id IN (", parkingIds))) {
                        bind(ps, parkingIds);
                        ps.executeUpdate();
                    }
                }
                c.commit();
                System.out.println("(Donnees temporaires de la simulation supprimees.)\n");
            } catch (SQLException e) {
                c.rollback();
                System.err.println("Nettoyage echoue : " + e.getMessage());
            }
        } catch (SQLException e) {
            System.err.println("Connexion nettoyage impossible : " + e.getMessage());
        }
    }

    private static String construireIn(String prefixe, List<Integer> ids) {
        StringBuilder sb = new StringBuilder(prefixe);
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('?');
        }
        return sb.append(')').toString();
    }

    private static void bind(PreparedStatement ps, List<Integer> ids) throws SQLException {
        for (int i = 0; i < ids.size(); i++) {
            ps.setInt(i + 1, ids.get(i));
        }
    }
}
