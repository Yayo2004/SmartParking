package smartparking.test;

import smartparking.dao.ParkingDAO;
import smartparking.dao.PlaceDAO;
import smartparking.dao.StationnementDAO;
import smartparking.dao.VehiculeDAO;
import smartparking.enums.EtatPlace;
import smartparking.enums.StatutStationnement;
import smartparking.enums.TypePlace;
import smartparking.enums.TypeVehicule;
import smartparking.exception.OperationInvalideException;
import smartparking.exception.PlaceIndisponibleException;
import smartparking.exception.StationnementActifException;
import smartparking.exception.StationnementIntrouvableException;
import smartparking.exception.VehiculeIntrouvableException;
import smartparking.model.Parking;
import smartparking.model.Place;
import smartparking.model.Stationnement;
import smartparking.model.Vehicule;
import smartparking.service.ParkingService;
import smartparking.service.StationnementService;
import smartparking.service.StatistiqueService;
import smartparking.service.VehiculeService;
import smartparking.util.DataUtils;
import smartparking.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Execute la suite des tests obligatoires T01 a T10 (Q18, Partie V).
 *
 * Les donnees de test sont creees dans des parkings/vehicules TEMPORAIRES
 * isoles (immatriculations suffixees uniques) puis entierement supprimees
 * en fin d'execution. La suite est donc 100 % rejouable a l'infini sans
 * alterer les donnees de demonstration ni les statistiques de reference.
 *
 * Lancer : java -cp "out;lib/*" smartparking.test.TestRunner
 */
public class TestRunner {
    private static final ParkingDAO parkingDAO = new ParkingDAO();
    private static final PlaceDAO placeDAO = new PlaceDAO();
    private static final VehiculeDAO vehiculeDAO = new VehiculeDAO();
    private static final StationnementDAO stationnementDAO = new StationnementDAO();

    private static final ParkingService parkingService = new ParkingService(parkingDAO, placeDAO, stationnementDAO);
    private static final VehiculeService vehiculeService = new VehiculeService(vehiculeDAO, stationnementDAO);
    private static final StationnementService stationnementService =
            new StationnementService(vehiculeDAO, parkingDAO, placeDAO, stationnementDAO);
    private static final StatistiqueService statistiqueService =
            new StatistiqueService(parkingDAO, placeDAO, stationnementDAO);

    private final List<Integer> parkingIdsCrees = new ArrayList<>();
    private final List<Integer> placeIdsCrees = new ArrayList<>();
    private final List<Integer> vehiculeIdsCrees = new ArrayList<>();

    private int nbReussis = 0;
    private int nbEchoues = 0;
    private String suffixe;

    public static void main(String[] args) {
        TestRunner runner = new TestRunner();
        int code = runner.executer();
        System.exit(code);
    }

    public int executer() {
        suffixe = String.valueOf(10000 + (System.currentTimeMillis() % 89999));
        System.out.println("======================================================================");
        System.out.println("       SMARTPARKING CONNECT - SUITE DE TESTS OBLIGATOIRES T01 - T10");
        System.out.println("======================================================================");
        System.out.println("Suffixe isole des donnees de test : " + suffixe);
        System.out.println("Heure d'execution : " + LocalDateTime.now().withNano(0));
        System.out.println();

        try {
            verifierConnexion();
            t01_entreeVehiculeConnu();
            t02_entreeVehiculeInconnu();
            t03_doubleEntree();
            t04_aucunePlaceCompatibleLibre();
            t05_sortie2h15();
            t06_sortieSansSessionActive();
            t07_placeHorsServiceRefusee();
            t08_entreeVehiculeElectrique();
            t09_statistiquesDonneesConnues();
            t10_rollbackTransactionSimulee();
        } catch (Exception e) {
            System.err.println("\n[ERREUR INATTENDUE BLOQUANTE] " + e);
            e.printStackTrace(System.err);
            nbEchoues++;
        } finally {
            nettoyerDonneesTest();
        }

        System.out.println("======================================================================");
        System.out.printf("BILAN : %d test(s) reussi(s), %d echec(s) sur 10.%n", nbReussis, nbEchoues);
        System.out.println(nbEchoues == 0
                ? "RESULTAT GLOBAL : TOUS LES TESTS OBLIGATOIRES SONT VALIDES [OK]"
                : "RESULTAT GLOBAL : DES TESTS ONT ECHOUE [KO]");
        System.out.println("======================================================================");
        return (nbEchoues == 0 && nbReussis == 10) ? 0 : 1;
    }

    private void verifierConnexion() throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            System.out.println("[Connexion OK] Base MySQL : " + c.getCatalog() + "\n");
        }
    }

    // ------------------------------------------------------------------
    // T01 : Entree d'un vehicule connu, place disponible
    // ------------------------------------------------------------------
    private void t01_entreeVehiculeConnu() throws Exception {
        System.out.println("--- T01 : Entree d'un vehicule connu, place disponible ---");
        try {
            Parking pA = creerParkingTest("PARKING_TEST_A", 20);
            Place a1 = creerPlaceTest(pA, "T01A", TypePlace.STANDARD, EtatPlace.LIBRE);
            creerPlaceTest(pA, "T01B", TypePlace.STANDARD, EtatPlace.LIBRE);

            Vehicule v1 = creerVehiculeTest("T01V-" + suffixe, TypeVehicule.NON_ELECTRIQUE, false);

            Stationnement s = stationnementService.enregistrerEntree(v1.getImmatriculation(), pA.getId());
            Place placeOccupee = placeDAO.findById(s.getPlaceId()).orElseThrow();

            boolean ok = s.getStatut() == StatutStationnement.ACTIF
                    && s.getMontant() == null
                    && s.getDateSortie() == null
                    && placeOccupee.getEtat() == EtatPlace.OCCUPEE
                    && placeOccupee.getId() == a1.getId();

            System.out.println("  Session creee : id=" + s.getId() + ", statut=" + s.getStatut()
                    + ", place=" + placeOccupee.getNumero() + " (etat=" + placeOccupee.getEtat() + ")");
            verdict("T01", ok, "Place OCCUPEE et session ACTIF creee");
        } catch (Exception e) {
            verdictException("T01", e);
        }
    }

    // ------------------------------------------------------------------
    // T02 : Entree d'un vehicule inconnu -> VehiculeIntrouvableException
    // ------------------------------------------------------------------
    private void t02_entreeVehiculeInconnu() throws Exception {
        System.out.println("\n--- T02 : Entree d'un vehicule inconnu ---");
        try {
            List<Parking> parkings = parkingDAO.findAll();
            int parkingId = parkings.get(0).getId();
            long nbActivesAvant = stationnementDAO.findAll().stream()
                    .filter(s -> s.getStatut() == StatutStationnement.ACTIF).count();

            String immatInconnue = "ZZZ-" + suffixe;
            boolean leveeAttendue = false;
            try {
                stationnementService.enregistrerEntree(immatInconnue, parkingId);
            } catch (VehiculeIntrouvableException e) {
                leveeAttendue = true;
                System.out.println("  Exception capturee : VehiculeIntrouvableException -> " + e.getMessage());
            }

            long nbActivesApres = stationnementDAO.findAll().stream()
                    .filter(s -> s.getStatut() == StatutStationnement.ACTIF).count();
            verdict("T02", leveeAttendue && nbActivesAvant == nbActivesApres,
                    "VehiculeIntrouvableException levee et aucune modification en base");
        } catch (Exception e) {
            verdictException("T02", e);
        }
    }

    // ------------------------------------------------------------------
    // T03 : Deuxieme entree d'un vehicule deja stationne -> StationnementActifException
    // ------------------------------------------------------------------
    private void t03_doubleEntree() throws Exception {
        System.out.println("\n--- T03 : Deuxieme entree d'un vehicule deja stationne ---");
        try {
            Parking pT3 = creerParkingTest("PARKING_TEST_T03", 10);
            creerPlaceTest(pT3, "S01", TypePlace.STANDARD, EtatPlace.LIBRE);
            creerPlaceTest(pT3, "S02", TypePlace.STANDARD, EtatPlace.LIBRE);
            Vehicule v = creerVehiculeTest("T03V-" + suffixe, TypeVehicule.NON_ELECTRIQUE, false);

            // Premiere entree legitime
            stationnementService.enregistrerEntree(v.getImmatriculation(), pT3.getId());

            // Seconde entree interdite
            boolean leveeAttendue = false;
            try {
                stationnementService.enregistrerEntree(v.getImmatriculation(), pT3.getId());
            } catch (StationnementActifException e) {
                leveeAttendue = true;
                System.out.println("  Exception capturee : StationnementActifException -> " + e.getMessage());
            }

            long nbActives = stationnementDAO.findByVehicule(v.getId()).stream()
                    .filter(s -> s.getStatut() == StatutStationnement.ACTIF).count();
            verdict("T03", leveeAttendue && nbActives == 1,
                    "StationnementActifException levee ; une seule session active conservee");
        } catch (Exception e) {
            verdictException("T03", e);
        }
    }

    // ------------------------------------------------------------------
    // T04 : Aucune place compatible libre -> PlaceIndisponibleException
    // ------------------------------------------------------------------
    private void t04_aucunePlaceCompatibleLibre() throws Exception {
        System.out.println("\n--- T04 : Aucune place compatible libre ---");
        try {
            Parking pFull = creerParkingTest("PARKING_TEST_T04_PLEIN", 2);
            Place s1 = creerPlaceTest(pFull, "S01", TypePlace.STANDARD, EtatPlace.LIBRE);
            Place p01 = creerPlaceTest(pFull, "P01", TypePlace.PMR, EtatPlace.LIBRE);

            // On occupe la seule place STANDARD. Reste P01 LIBRE mais PMR non autorise.
            Vehicule occupant = creerVehiculeTest("T4OCC-" + suffixe, TypeVehicule.NON_ELECTRIQUE, false);
            stationnementService.enregistrerEntree(occupant.getImmatriculation(), pFull.getId());

            Vehicule demandeur = creerVehiculeTest("T04V-" + suffixe, TypeVehicule.NON_ELECTRIQUE, false);

            boolean leveeAttendue = false;
            try {
                stationnementService.enregistrerEntree(demandeur.getImmatriculation(), pFull.getId());
            } catch (PlaceIndisponibleException e) {
                leveeAttendue = true;
                System.out.println("  Exception capturee : PlaceIndisponibleException -> " + e.getMessage());
            }

            boolean p01ToujoursLibre = placeDAO.findById(p01.getId()).orElseThrow().getEtat() == EtatPlace.LIBRE;
            boolean s1ToujoursOccupee = placeDAO.findById(s1.getId()).orElseThrow().getEtat() == EtatPlace.OCCUPEE;
            System.out.println("  Etat apres refus : S01=" + (s1ToujoursOccupee ? "OCCUPEE" : "?")
                    + ", P01 (PMR libre mais non autorisee)=" + (p01ToujoursLibre ? "LIBRE" : "?"));

            verdict("T04", leveeAttendue && p01ToujoursLibre && s1ToujoursOccupee,
                    "PlaceIndisponibleException (place PMR libre refusee car non compatible)");
        } catch (Exception e) {
            verdictException("T04", e);
        }
    }

    // ------------------------------------------------------------------
    // T05 : Sortie apres 2 h 15 -> 15 DH ; session cloturee ; place LIBRE
    // ------------------------------------------------------------------
    private void t05_sortie2h15() throws Exception {
        System.out.println("\n--- T05 : Sortie apres 2 h 15 (tarification heures commencees) ---");
        try {
            Parking pT5 = creerParkingTest("PARKING_TEST_T05", 5);
            Place place = creerPlaceTest(pT5, "S01", TypePlace.STANDARD, EtatPlace.LIBRE);
            Vehicule v = creerVehiculeTest("T05V-" + suffixe, TypeVehicule.NON_ELECTRIQUE, false);

            LocalDateTime entree = LocalDateTime.of(2026, 12, 28, 10, 0, 0);
            Stationnement sEntree = stationnementService.enregistrerEntree(v.getImmatriculation(), pT5.getId(), entree);

            LocalDateTime sortie = entree.plusHours(2).plusMinutes(15); // 12:15
            Stationnement sSortie = stationnementService.enregistrerSortie(v.getImmatriculation(), sortie);
            Place placeApres = placeDAO.findById(place.getId()).orElseThrow();

            // Verifications annexes des exemples de l'enonce : 20 min -> 5 DH, 1 h -> 5 DH
            double m20 = StationnementService.calculerMontant(entree, entree.plusMinutes(20));
            double m1h = StationnementService.calculerMontant(entree, entree.plusHours(1));

            boolean ok = Math.abs(sSortie.getMontant() - 15.0) < 0.0001
                    && sSortie.getStatut() == StatutStationnement.TERMINE
                    && sortie.equals(sSortie.getDateSortie())
                    && placeApres.getEtat() == EtatPlace.LIBRE
                    && stationnementDAO.findActifByVehicule(v.getId()).isEmpty()
                    && m20 == 5.0 && m1h == 5.0
                    && sEntree.getDateEntree().equals(entree);

            System.out.println("  Entree=" + entree + " | Sortie=" + sSortie.getDateSortie()
                    + " | Heures commencees=3 | Montant=" + sSortie.getMontant() + " DH"
                    + " | Statut=" + sSortie.getStatut() + " | Place=" + placeApres.getEtat());
            System.out.println("  Controle exemples : 20 min -> " + m20 + " DH ; 1 h -> " + m1h + " DH");
            verdict("T05", ok, "15 DH ; session TERMINE ; place LIBRE");
        } catch (Exception e) {
            verdictException("T05", e);
        }
    }

    // ------------------------------------------------------------------
    // T06 : Sortie sans session active -> StationnementIntrouvableException
    // ------------------------------------------------------------------
    private void t06_sortieSansSessionActive() throws Exception {
        System.out.println("\n--- T06 : Sortie sans session active ---");
        try {
            // Vehicule de demonstration 4 (4444-D-4) ou vehicule de test sans entree
            Vehicule v = creerVehiculeTest("T06V-" + suffixe, TypeVehicule.ELECTRIQUE, false);
            boolean leveeAttendue = false;
            try {
                stationnementService.enregistrerSortie(v.getImmatriculation());
            } catch (StationnementIntrouvableException e) {
                leveeAttendue = true;
                System.out.println("  Exception capturee : StationnementIntrouvableException -> " + e.getMessage());
            }
            verdict("T06", leveeAttendue, "StationnementIntrouvableException levee, base inchangee");
        } catch (Exception e) {
            verdictException("T06", e);
        }
    }

    // ------------------------------------------------------------------
    // T07 : Attribution d'une place HORS_SERVICE -> Operation refusee
    // ------------------------------------------------------------------
    private void t07_placeHorsServiceRefusee() throws Exception {
        System.out.println("\n--- T07 : Attribution d'une place HORS_SERVICE ---");
        try {
            Parking pT7 = creerParkingTest("PARKING_TEST_T07", 5);
            Place hs = creerPlaceTest(pT7, "HS1", TypePlace.STANDARD, EtatPlace.HORS_SERVICE);
            creerPlaceTest(pT7, "OK1", TypePlace.STANDARD, EtatPlace.LIBRE);
            Vehicule v = creerVehiculeTest("T07V-" + suffixe, TypeVehicule.NON_ELECTRIQUE, false);

            // Cas A : tentative explicite sur la place HORS_SERVICE
            boolean refuseeExplicite = false;
            try {
                stationnementService.enregistrerEntreeSurPlace(v.getImmatriculation(), pT7.getId(), hs.getId());
            } catch (PlaceIndisponibleException e) {
                refuseeExplicite = true;
                System.out.println("  [Demande explicite sur HS1] Refusee : " + e.getMessage());
            }

            // Cas B : l'affectation automatique ne doit jamais choisir HS1
            Stationnement auto = stationnementService.enregistrerEntree(v.getImmatriculation(), pT7.getId());
            Place placeAuto = placeDAO.findById(auto.getPlaceId()).orElseThrow();
            boolean jamaisAuto = placeAuto.getId() != hs.getId();
            System.out.println("  [Affectation automatique] Place choisie = " + placeAuto.getNumero()
                    + " (different de HS1 : " + jamaisAuto + ")");

            // Cas C : une place OCCUPEE ne peut pas non plus passer a HORS_SERVICE
            boolean occupeeProtegee = false;
            try {
                parkingService.mettreHorsService(placeAuto.getId());
            } catch (OperationInvalideException e) {
                occupeeProtegee = true;
                System.out.println("  [Mise hors service d'une place occupee] Refusee : " + e.getMessage());
            }

            // Nettoyage de la session active du test via une sortie normale
            stationnementService.enregistrerSortie(v.getImmatriculation(), auto.getDateEntree().plusHours(1));

            verdict("T07", refuseeExplicite && jamaisAuto && occupeeProtegee,
                    "Place HORS_SERVICE jamais attribuee (refus explicite + exclusion automatique)");
        } catch (Exception e) {
            verdictException("T07", e);
        }
    }

    // ------------------------------------------------------------------
    // T08 : Entree d'un vehicule electrique -> priorite conforme
    // ------------------------------------------------------------------
    private void t08_entreeVehiculeElectrique() throws Exception {
        System.out.println("\n--- T08 : Entree d'un vehicule electrique (regle de priorite) ---");
        try {
            Parking pEV = creerParkingTest("PARKING_TEST_T08_EV", 4);
            // Numeros choisis volontairement anti-alphabetiques pour prouver que c'est la PRIORITE qui decide
            creerPlaceTest(pEV, "A-STD", TypePlace.STANDARD, EtatPlace.LIBRE);
            Place elec1 = creerPlaceTest(pEV, "Z-EL1", TypePlace.ELECTRIQUE, EtatPlace.LIBRE);
            Place elec2 = creerPlaceTest(pEV, "Z-EL2", TypePlace.ELECTRIQUE, EtatPlace.LIBRE);
            creerPlaceTest(pEV, "P01", TypePlace.PMR, EtatPlace.LIBRE);

            // Priorite 1 : place ELECTRIQUE choisie en premier meme si STANDARD ("A-STD") est plus petit alphabetiquement
            Vehicule ev1 = creerVehiculeTest("EV1-" + suffixe, TypeVehicule.ELECTRIQUE, false);
            Stationnement s1 = stationnementService.enregistrerEntree(ev1.getImmatriculation(), pEV.getId());
            Place p1 = placeDAO.findById(s1.getPlaceId()).orElseThrow();

            // Priorite 2 : deuxieme EV -> deuxieme place ELECTRIQUE (ordre numero Z-EL1 puis Z-EL2)
            Vehicule ev2 = creerVehiculeTest("EV2-" + suffixe, TypeVehicule.ELECTRIQUE, false);
            Stationnement s2 = stationnementService.enregistrerEntree(ev2.getImmatriculation(), pEV.getId());
            Place p2 = placeDAO.findById(s2.getPlaceId()).orElseThrow();

            // Priorite 3 : places ELECTRIQUE epuisees -> repli sur STANDARD (et NON sur PMR non autorisee)
            Vehicule ev3 = creerVehiculeTest("EV3-" + suffixe, TypeVehicule.ELECTRIQUE, false);
            Stationnement s3 = stationnementService.enregistrerEntree(ev3.getImmatriculation(), pEV.getId());
            Place p3 = placeDAO.findById(s3.getPlaceId()).orElseThrow();

            System.out.println("  Priorite definie : ELECTRIQUE > STANDARD > PMR (si autorisation PMR)");
            System.out.println("  EV n1 -> " + p1.getNumero() + " (" + p1.getType() + ")");
            System.out.println("  EV n2 -> " + p2.getNumero() + " (" + p2.getType() + ")");
            System.out.println("  EV n3 (bornes E pleines) -> " + p3.getNumero() + " (" + p3.getType() + ")");

            boolean ok = p1.getType() == TypePlace.ELECTRIQUE && p1.getId() == elec1.getId()
                    && p2.getType() == TypePlace.ELECTRIQUE && p2.getId() == elec2.getId()
                    && p3.getType() == TypePlace.STANDARD
                    && p1.getEtat() == EtatPlace.OCCUPEE && p2.getEtat() == EtatPlace.OCCUPEE && p3.getEtat() == EtatPlace.OCCUPEE;

            verdict("T08", ok, "Affectation ELECTRIQUE prioritaire puis repli STANDARD (jamais PMR non autorise)");
        } catch (Exception e) {
            verdictException("T08", e);
        }
    }

    // ------------------------------------------------------------------
    // T09 : Statistiques sur donnees connues -> resultats verifiables a la main
    // ------------------------------------------------------------------
    private void t09_statistiquesDonneesConnues() throws Exception {
        System.out.println("\n--- T09 : Statistiques sur donnees connues (verifiables manuellement) ---");
        try {
            // Jeu controle en memoire (methode pure de StatistiqueService) :
            // 2 parkings (id=101 et id=102), 10 places par parking pour le taux.
            Parking park1 = new Parking(101, "Parking Test Nord", "Adresse N", 10);
            Parking park2 = new Parking(102, "Parking Test Sud", "Adresse S", 10);
            List<Parking> parkings = List.of(park1, park2);

            List<Place> placesP1 = new ArrayList<>();
            // 3 OCCUPEE, 5 LIBRE, 2 HORS_SERVICE -> taux = 3/10 = 30.0 %
            for (int i = 1; i <= 3; i++) {
                placesP1.add(new Place(1000 + i, "S0" + i, TypePlace.STANDARD, EtatPlace.OCCUPEE, 101));
            }
            for (int i = 4; i <= 8; i++) {
                placesP1.add(new Place(1000 + i, "S0" + i, TypePlace.STANDARD, EtatPlace.LIBRE, 101));
            }
            placesP1.add(new Place(1009, "E09", TypePlace.ELECTRIQUE, EtatPlace.HORS_SERVICE, 101));
            placesP1.add(new Place(1010, "P10", TypePlace.PMR, EtatPlace.HORS_SERVICE, 101));

            List<Place> placesP2 = new ArrayList<>();
            for (int i = 1; i <= 10; i++) {
                placesP2.add(new Place(2000 + i, "B" + i, TypePlace.STANDARD, EtatPlace.LIBRE, 102));
            }
            List<Place> toutesPlaces = new ArrayList<>();
            toutesPlaces.addAll(placesP1);
            toutesPlaces.addAll(placesP2);

            LocalDateTime base = LocalDateTime.of(2026, 12, 20, 8, 0, 0);
            List<Stationnement> sessions = List.of(
                    // P1 : 2h15 -> 15 DH et 11h -> 55 DH (total P1 = 70 DH)
                    new Stationnement(1, 1, 1001, base, base.plusHours(2).plusMinutes(15), 15.0, StatutStationnement.TERMINE),
                    new Stationnement(2, 2, 1002, base, base.plusHours(11), 55.0, StatutStationnement.TERMINE),
                    // P2 : 1h -> 5 DH et 3h30 -> 20 DH (total P2 = 25 DH)
                    new Stationnement(3, 3, 2001, base, base.plusHours(1), 5.0, StatutStationnement.TERMINE),
                    new Stationnement(4, 4, 2002, base, base.plusHours(3).plusMinutes(30), 20.0, StatutStationnement.TERMINE),
                    // Une session ACTIVE qui ne doit PAS compter dans les recettes ni la duree moyenne
                    new Stationnement(5, 5, 1004, base, null, null, StatutStationnement.ACTIF)
            );

            double tauxP1 = statistiqueService.tauxOccupation(placesP1);                 // 30.0
            double tauxP1SansHS = statistiqueService.tauxOccupationPlacesUtilisables(placesP1); // 3/8 = 37.5
            double recettesTotales = statistiqueService.calculerRecettes(sessions);      // 95.0
            double dureeMoy = statistiqueService.dureeMoyenneMinutes(sessions);          // 1065/4 = 266.25
            Map<Integer, Double> recettesParP = statistiqueService.recettesParParking(sessions, toutesPlaces);
            List<Parking> classement = statistiqueService.classementParkingsParRecettes(parkings, sessions, toutesPlaces);
            Map<TypePlace, Long> repartition = statistiqueService.repartitionPlacesParType(toutesPlaces);

            // Q12 / Q13 : les 3 filtres generiques demandes
            List<Place> libresFiltrees = DataUtils.filtrer(toutesPlaces, p -> p.getEtat() == EtatPlace.LIBRE);
            List<Vehicule> vehiculesDemo = List.of(
                    new Vehicule(1, "E1", "A", TypeVehicule.ELECTRIQUE, false),
                    new Vehicule(2, "N1", "B", TypeVehicule.NON_ELECTRIQUE, false),
                    new Vehicule(3, "E2", "C", TypeVehicule.ELECTRIQUE, true));
            List<Vehicule> electriquesFiltres = DataUtils.filtrer(vehiculesDemo,
                    v -> v.getType() == TypeVehicule.ELECTRIQUE);
            List<Stationnement> sup50 = DataUtils.filtrer(sessions,
                    s -> s.getMontant() != null && s.getMontant() > 50.0);

            System.out.println("  [Calculs verifies a la main]");
            System.out.printf("  - Taux occupation Parking 1 (3 OCCUPEE / 10 places) = %.2f %% (attendu 30,00 %%).%n", tauxP1);
            System.out.printf("  - Variante hors HORS_SERVICE (3 / 8) = %.2f %%.%n", tauxP1SansHS);
            System.out.printf("  - Recettes totales (15+55+5+20, session ACTIF exclue) = %.2f DH (attendu 95,00 DH).%n", recettesTotales);
            System.out.printf("    Dont Parking 1 = %.2f DH (attendu 70), Parking 2 = %.2f DH (attendu 25).%n",
                    recettesParP.get(101), recettesParP.get(102));
            System.out.printf("  - Duree moyenne cloturees = (135+660+60+210)/4 = %.2f min (attendu 266,25 min).%n", dureeMoy);
            System.out.println("  - Classement par recettes : 1er = " + classement.get(0).getNom()
                    + " (" + recettesParP.get(classement.get(0).getId()) + " DH), 2e = "
                    + classement.get(1).getNom() + " (" + recettesParP.get(classement.get(1).getId()) + " DH)");
            System.out.println("  - Repartition par type (groupingBy) : " + repartition);
            System.out.println("  [Q13 - DataUtils.filtrer]");
            System.out.println("    - Places libres : " + libresFiltrees.size() + " (attendu 15 sur 20)");
            System.out.println("    - Vehicules electriques : " + electriquesFiltres.size() + " (attendu 2 sur 3)");
            System.out.println("    - Sessions > 50 DH : " + sup50.size() + " session(s), montant="
                    + (sup50.isEmpty() ? 0 : sup50.get(0).getMontant()) + " DH (attendu 1 session de 55 DH)");

            boolean ok = Math.abs(tauxP1 - 30.0) < 1e-9
                    && Math.abs(tauxP1SansHS - 37.5) < 1e-9
                    && Math.abs(recettesTotales - 95.0) < 1e-9
                    && Math.abs(recettesParP.get(101) - 70.0) < 1e-9
                    && Math.abs(recettesParP.get(102) - 25.0) < 1e-9
                    && Math.abs(dureeMoy - 266.25) < 1e-9
                    && classement.get(0).getId() == 101 && classement.get(1).getId() == 102
                    && repartition.get(TypePlace.STANDARD) == 18L
                    && repartition.get(TypePlace.ELECTRIQUE) == 1L
                    && repartition.get(TypePlace.PMR) == 1L
                    && libresFiltrees.size() == 15
                    && electriquesFiltres.size() == 2
                    && sup50.size() == 1 && sup50.get(0).getMontant() == 55.0;

            // Affichage complementaire des statistiques reelles actuelles de la base
            System.out.println("  [A titre d'illustration - stats actuelles de la base MySQL]");
            for (Parking p : statistiqueService.classementParkingsParRecettes()) {
                System.out.printf("    - %s (id=%d) : taux=%.2f %% , recettes=%.2f DH%n",
                        p.getNom(), p.getId(), statistiqueService.tauxOccupationParking(p.getId()),
                        statistiqueService.recettesParking(p.getId()));
            }

            verdict("T09", ok, "Tous les indicateurs correspondent exactement aux calculs manuels");
        } catch (Exception e) {
            verdictException("T09", e);
        }
    }

    // ------------------------------------------------------------------
    // T10 : Erreur simulee en cours de transaction -> Rollback complet
    // ------------------------------------------------------------------
    private void t10_rollbackTransactionSimulee() throws Exception {
        System.out.println("\n--- T10 : Erreur simulee en cours de transaction (Rollback JDBC) ---");
        try {
            Parking pT10 = creerParkingTest("PARKING_TEST_T10", 5);
            Place place = creerPlaceTest(pT10, "RB1", TypePlace.STANDARD, EtatPlace.LIBRE);
            Vehicule v = creerVehiculeTest("T10V-" + suffixe, TypeVehicule.NON_ELECTRIQUE, false);

            System.out.println("  Etat initial : place " + place.getNumero() + " = "
                    + placeDAO.findById(place.getId()).orElseThrow().getEtat()
                    + " ; sessions du vehicule = " + stationnementDAO.findByVehicule(v.getId()).size());

            SQLException erreurSqlSimulee = null;
            try (Connection c = DatabaseConnection.getConnection()) {
                c.setAutoCommit(false);
                try {
                    // Etape 1 : modification partielle (la place passe a OCCUPEE en memoire transactionnelle)
                    place.setEtat(EtatPlace.OCCUPEE);
                    placeDAO.update(place, c);

                    // Etape 2 : on simule une erreur technique SQL au milieu de la transaction.
                    // On force une violation REELLE de la contrainte CHECK MySQL (date_sortie < date_entree)
                    // via l'insertion SQL d'une session incoherente.
                    String sqlInvalide = "INSERT INTO stationnement "
                            + "(vehicule_id, place_id, date_entree, date_sortie, montant, statut) "
                            + "VALUES (?, ?, ?, ?, ?, 'TERMINE')";
                    try (PreparedStatement ps = c.prepareStatement(sqlInvalide)) {
                        LocalDateTime debut = LocalDateTime.now().withNano(0);
                        ps.setInt(1, v.getId());
                        ps.setInt(2, place.getId());
                        ps.setTimestamp(3, java.sql.Timestamp.valueOf(debut));
                        ps.setTimestamp(4, java.sql.Timestamp.valueOf(debut.minusHours(1))); // fin < debut !
                        ps.setDouble(5, 10.0);
                        ps.executeUpdate();
                    }
                    c.commit(); // ne doit jamais etre atteint
                } catch (SQLException ex) {
                    erreurSqlSimulee = ex;
                    System.out.println("  [Erreur SQL declenchee] " + ex.getMessage());
                    c.rollback();
                    System.out.println("  -> rollback() execute sur la transaction courante.");
                }
            }

            Place placeApres = placeDAO.findById(place.getId()).orElseThrow();
            int nbSessionsApres = stationnementDAO.findByVehicule(v.getId()).size();
            System.out.println("  Etat verifie APRES rollback : place " + placeApres.getNumero() + " = "
                    + placeApres.getEtat() + " ; sessions du vehicule = " + nbSessionsApres);

            boolean ok = erreurSqlSimulee != null
                    && placeApres.getEtat() == EtatPlace.LIBRE
                    && nbSessionsApres == 0;
            verdict("T10", ok, "Rollback : aucune modification partielle (place toujours LIBRE, aucune session orpheline)");
        } catch (Exception e) {
            verdictException("T10", e);
        }
    }

    // ==================================================================
    //  UTILITAIRES D'AFFICHAGE ET GESTION DES DONNEES TEMPORAIRES
    // ==================================================================

    private void verdict(String code, boolean ok, String attendu) {
        if (ok) {
            nbReussis++;
            System.out.println("  [" + code + "] RESULTAT OBTENU CONFORME A L'ATTENDU (" + attendu + ") -> PASSED");
        } else {
            nbEchoues++;
            System.out.println("  [" + code + "] ECHEC : resultat non conforme a l'attendu (" + attendu + ") -> FAILED");
        }
        System.out.println();
    }

    private void verdictException(String code, Exception e) {
        nbEchoues++;
        System.out.println("  [" + code + "] EXCEPTION NON PREVUE : " + e.getClass().getSimpleName() + " - " + e.getMessage());
        System.out.println("  [" + code + "] -> FAILED\n");
    }

    private Parking creerParkingTest(String nom, int capacite) throws Exception {
        Parking p = parkingService.ajouterParking(new Parking(nom + "-" + suffixe, "Adresse test", capacite));
        parkingIdsCrees.add(p.getId());
        return p;
    }

    private Place creerPlaceTest(Parking p, String numero, TypePlace type, EtatPlace etat) throws Exception {
        Place place = parkingService.ajouterPlace(new Place(numero, type, etat, p.getId()));
        placeIdsCrees.add(place.getId());
        return place;
    }

    private Vehicule creerVehiculeTest(String immat, TypeVehicule type, boolean pmr) throws Exception {
        Vehicule v = vehiculeService.ajouterVehicule(new Vehicule(immat, "Proprietaire Test", type, pmr));
        vehiculeIdsCrees.add(v.getId());
        return v;
    }

    private void nettoyerDonneesTest() {
        System.out.println("--- Nettoyage des donnees temporaires de test ---");
        if (parkingIdsCrees.isEmpty() && vehiculeIdsCrees.isEmpty()) {
            return;
        }
        String sqlSupprSessions = construireDeleteIn("DELETE FROM stationnement WHERE vehicule_id IN (", vehiculeIdsCrees);
        String sqlSupprPlaces = construireDeleteIn("DELETE FROM place WHERE id IN (", placeIdsCrees);
        String sqlSupprVehicules = construireDeleteIn("DELETE FROM vehicule WHERE id IN (", vehiculeIdsCrees);
        String sqlSupprParkings = construireDeleteIn("DELETE FROM parking WHERE id IN (", parkingIdsCrees);

        try (Connection c = DatabaseConnection.getConnection()) {
            c.setAutoCommit(false);
            try {
                if (sqlSupprSessions != null) {
                    try (PreparedStatement ps = c.prepareStatement(sqlSupprSessions)) {
                        bindIds(ps, vehiculeIdsCrees);
                        ps.executeUpdate();
                    }
                }
                if (sqlSupprPlaces != null) {
                    try (PreparedStatement ps = c.prepareStatement(sqlSupprPlaces)) {
                        bindIds(ps, placeIdsCrees);
                        ps.executeUpdate();
                    }
                }
                if (sqlSupprVehicules != null) {
                    try (PreparedStatement ps = c.prepareStatement(sqlSupprVehicules)) {
                        bindIds(ps, vehiculeIdsCrees);
                        ps.executeUpdate();
                    }
                }
                if (sqlSupprParkings != null) {
                    try (PreparedStatement ps = c.prepareStatement(sqlSupprParkings)) {
                        bindIds(ps, parkingIdsCrees);
                        ps.executeUpdate();
                    }
                }
                c.commit();
                System.out.println("Donnees temporaires supprimees. La base de demonstration est restauree.\n");
            } catch (SQLException e) {
                c.rollback();
                System.err.println("Erreur lors du nettoyage : " + e.getMessage());
            }
        } catch (SQLException e) {
            System.err.println("Connexion impossible pour le nettoyage : " + e.getMessage());
        }
    }

    private String construireDeleteIn(String prefixe, List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(prefixe);
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('?');
        }
        return sb.append(')').toString();
    }

    private void bindIds(PreparedStatement ps, List<Integer> ids) throws SQLException {
        for (int i = 0; i < ids.size(); i++) {
            ps.setInt(i + 1, ids.get(i));
        }
    }
}
