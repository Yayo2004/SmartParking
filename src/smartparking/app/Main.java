package smartparking.app;

import smartparking.bonus.DemoSockets;
import smartparking.bonus.ServeurParking;
import smartparking.bonus.SimulationThreads;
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
import smartparking.test.TestRunner;
import smartparking.util.DataUtils;
import smartparking.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Scanner;
import java.util.stream.Collectors;

/**
 * Application console SmartParking Connect (Q11, Q16).
 *
 * Menu principal conforme a l'enonce (options 1 a 8 et 0. Quitter),
 * avec une option 9 supplementaire regroupant la suite T01-T10 et les bonus.
 *
 * Q11 : les exceptions METIER et les erreurs SQL techniques sont interceptees
 * separement dans executerAction(...). Les erreurs SQL ne sont jamais masquees
 * (message + SQLState + stack trace detaillee sur System.err).
 */
public class Main {
    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final ParkingService parkingService = new ParkingService();
    private final VehiculeService vehiculeService = new VehiculeService();
    private final StationnementService stationnementService = new StationnementService();
    private final StatistiqueService statistiqueService = new StatistiqueService();
    private final Scanner scanner = new Scanner(System.in, java.nio.charset.StandardCharsets.UTF_8);

    @FunctionalInterface
    private interface ActionMenu {
        void executer() throws Exception;
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.FRANCE);

        if (!verifierBaseAuDemarrage()) {
            return;
        }

        Main app = new Main();
        if (args.length > 0 && args[0].equalsIgnoreCase("--demo")) {
            app.lancerDemonstrationNonInteractive();
            return;
        }

        app.bouclePrincipale();
    }

    private static boolean verifierBaseAuDemarrage() {
        try (Connection c = DatabaseConnection.getConnection()) {
            System.out.println("[Connexion BD OK] Base '" + c.getCatalog() + "' prete.");
            return true;
        } catch (SQLException e) {
            System.err.println("[ERREUR TECHNIQUE SQL] Impossible de se connecter a MySQL : " + e.getMessage());
            System.err.println("Solutions rapides :");
            System.err.println("  1) Verifier que le service MySQL80 est demarre (net start MySQL80).");
            System.err.println("  2) Verifier db.properties (db.url, db.user, db.password) a la racine du projet.");
            System.err.println("  3) Executer sql/01_schema.sql puis sql/02_data.sql (ou setup-db.bat).");
            e.printStackTrace(System.err);
            return false;
        }
    }

    // ==================================================================
    //  MENU PRINCIPAL
    // ==================================================================

    private void bouclePrincipale() {
        boolean continuer = true;
        while (continuer) {
            System.out.println("\n=========== SMARTPARKING CONNECT ===========");
            System.out.println("1. Gestion des parkings");
            System.out.println("2. Gestion des places");
            System.out.println("3. Gestion des vehicules");
            System.out.println("4. Enregistrer une entree");
            System.out.println("5. Enregistrer une sortie");
            System.out.println("6. Places disponibles");
            System.out.println("7. Historique des stationnements");
            System.out.println("8. Statistiques");
            System.out.println("9. Demonstration (Tests T01-T10 et Bonus)");
            System.out.println("0. Quitter");

            String choix = lireLigne("Votre choix : ").trim();
            System.out.println();

            switch (choix) {
                case "1" -> menuParkings();
                case "2" -> menuPlaces();
                case "3" -> menuVehicules();
                case "4" -> executerAction(this::actionEntree);
                case "5" -> executerAction(this::actionSortie);
                case "6" -> executerAction(this::actionPlacesDisponibles);
                case "7" -> menuHistorique();
                case "8" -> executerAction(this::actionStatistiques);
                case "9" -> menuDemonstration();
                case "0" -> {
                    continuer = false;
                    System.out.println("Au revoir ! Merci d'avoir utilise SmartParking Connect.");
                }
                default -> System.out.println("Choix invalide : saisissez un numero entre 0 et 9.");
            }
        }
    }

    // ==================================================================
    //  ENVELOPPE Q11 : SEPARATION EXCEPTIONS METIER / ERREURS SQL
    // ==================================================================

    private void executerAction(ActionMenu action) {
        try {
            action.executer();
        } catch (VehiculeIntrouvableException | StationnementActifException
                 | StationnementIntrouvableException | PlaceIndisponibleException
                 | OperationInvalideException e) {
            // Exceptions metier : message clair et comprehensible pour l'utilisateur
            System.out.println("\n[ERREUR METIER - " + e.getClass().getSimpleName() + "] " + e.getMessage());
        } catch (SQLException e) {
            // Erreurs techniques SQL : on ne les masque pas (Q11)
            System.err.println("\n[ERREUR TECHNIQUE SQL] " + e.getClass().getSimpleName()
                    + " | SQLState=" + e.getSQLState() + " | Code=" + e.getErrorCode());
            System.err.println("Message : " + e.getMessage());
            e.printStackTrace(System.err);
        } catch (Exception e) {
            System.err.println("\n[ERREUR INATTENDUE] " + e.getClass().getName() + " : " + e.getMessage());
            e.printStackTrace(System.err);
        }
    }

    // ==================================================================
    //  1. GESTION DES PARKINGS
    // ==================================================================

    private void menuParkings() {
        while (true) {
            System.out.println("--- Gestion des parkings ---");
            System.out.println("1. Lister les parkings");
            System.out.println("2. Ajouter un parking");
            System.out.println("3. Modifier un parking");
            System.out.println("4. Supprimer un parking");
            System.out.println("0. Retour au menu principal");
            String c = lireLigne("Choix : ").trim();
            switch (c) {
                case "1" -> executerAction(this::afficherParkings);
                case "2" -> executerAction(this::ajouterParkingConsole);
                case "3" -> executerAction(this::modifierParkingConsole);
                case "4" -> executerAction(this::supprimerParkingConsole);
                case "0" -> {
                    return;
                }
                default -> System.out.println("Choix invalide.");
            }
        }
    }

    private void afficherParkings() throws OperationInvalideException, SQLException {
        List<Parking> parkings = parkingService.listerParkings();
        System.out.println("Nombre de parkings : " + parkings.size());
        for (Parking p : parkings) {
            double taux = statistiqueService.tauxOccupationParking(p.getId());
            System.out.printf("  id=%-3d | %-32s | capacite=%-3d | adresse=%s | occupation=%.1f %% (%s)%n",
                    p.getId(), p.getNom(), p.getCapacite(), p.getAdresse(),
                    taux, p.getNom() != null ? resumeEtats(p.getId()) : "");
        }
    }

    private String resumeEtats(int parkingId) throws OperationInvalideException, SQLException {
        List<Place> places = parkingService.listerPlacesParParking(parkingId);
        long l = places.stream().filter(p -> p.getEtat() == EtatPlace.LIBRE).count();
        long o = places.stream().filter(p -> p.getEtat() == EtatPlace.OCCUPEE).count();
        long h = places.stream().filter(p -> p.getEtat() == EtatPlace.HORS_SERVICE).count();
        return "L=" + l + ", O=" + o + ", HS=" + h + ", total places=" + places.size();
    }

    private void ajouterParkingConsole() throws OperationInvalideException, SQLException {
        System.out.println("Ajout d'un parking :");
        String nom = lireLigne("Nom : ");
        String adresse = lireLigne("Adresse : ");
        int capacite = lireEntier("Capacite maximale (entier > 0) : ");
        Parking p = parkingService.ajouterParking(new Parking(nom, adresse, capacite));
        System.out.println("Parking ajoute avec succes : " + p);
    }

    private void modifierParkingConsole() throws OperationInvalideException, SQLException {
        afficherParkings();
        int id = lireEntier("Id du parking a modifier : ");
        Parking p = parkingService.obtenirParking(id);
        String nom = lireLigneDefaut("Nouveau nom [" + p.getNom() + "] : ", p.getNom());
        String adresse = lireLigneDefaut("Nouvelle adresse [" + p.getAdresse() + "] : ", p.getAdresse());
        int capacite = lireEntierDefaut("Nouvelle capacite [" + p.getCapacite() + "] : ", p.getCapacite());
        parkingService.modifierParking(new Parking(id, nom, adresse, capacite));
        System.out.println("Parking modifie.");
    }

    private void supprimerParkingConsole() throws OperationInvalideException, SQLException {
        afficherParkings();
        int id = lireEntier("Id du parking a supprimer : ");
        parkingService.supprimerParking(id);
        System.out.println("Parking supprime.");
    }

    // ==================================================================
    //  2. GESTION DES PLACES
    // ==================================================================

    private void menuPlaces() {
        while (true) {
            System.out.println("--- Gestion des places ---");
            System.out.println("1. Lister les places (toutes ou par parking)");
            System.out.println("2. Ajouter une place");
            System.out.println("3. Modifier une place (numero / type)");
            System.out.println("4. Mettre une place HORS_SERVICE");
            System.out.println("5. Remettre une place en service (LIBRE)");
            System.out.println("6. Supprimer une place");
            System.out.println("0. Retour au menu principal");
            String c = lireLigne("Choix : ").trim();
            switch (c) {
                case "1" -> executerAction(this::listerPlacesConsole);
                case "2" -> executerAction(this::ajouterPlaceConsole);
                case "3" -> executerAction(this::modifierPlaceConsole);
                case "4" -> executerAction(this::horsServiceConsole);
                case "5" -> executerAction(this::remettreEnServiceConsole);
                case "6" -> executerAction(this::supprimerPlaceConsole);
                case "0" -> {
                    return;
                }
                default -> System.out.println("Choix invalide.");
            }
        }
    }

    private void listerPlacesConsole() throws OperationInvalideException, SQLException {
        int parkingId = lireEntier("Id du parking (0 = tous les parkings) : ");
        List<Place> places = (parkingId == 0)
                ? parkingService.listerPlaces()
                : parkingService.listerPlacesParParking(parkingId);
        afficherListePlaces(places, parkingService.listerParkings());
    }

    private void ajouterPlaceConsole() throws OperationInvalideException, SQLException {
        afficherParkings();
        int parkingId = lireEntier("Id du parking : ");
        String numero = lireLigne("Numero de la place (unique dans ce parking, ex : C05) : ");
        TypePlace type = lireTypePlace();
        System.out.println("Etat initial : 1 = LIBRE (par defaut), 2 = HORS_SERVICE");
        String e = lireLigne("Etat [1] : ").trim();
        EtatPlace etat = e.equals("2") ? EtatPlace.HORS_SERVICE : EtatPlace.LIBRE;

        Place p = parkingService.ajouterPlace(new Place(numero, type, etat, parkingId));
        System.out.println("Place ajoutee : " + p);
    }

    private void modifierPlaceConsole() throws OperationInvalideException, SQLException {
        listerPlacesToutesAvecDetails();
        int placeId = lireEntier("Id de la place a modifier : ");
        Place actuelle = parkingService.obtenirPlace(placeId);
        String numero = lireLigneDefaut("Nouveau numero [" + actuelle.getNumero() + "] : ", actuelle.getNumero());
        System.out.println("Nouveau type :");
        TypePlace type = lireTypePlace();
        parkingService.modifierPlace(placeId, numero, type);
        System.out.println("Place modifiee.");
    }

    private void horsServiceConsole() throws OperationInvalideException, SQLException {
        listerPlacesToutesAvecDetails();
        int placeId = lireEntier("Id de la place a mettre HORS_SERVICE : ");
        parkingService.mettreHorsService(placeId);
        System.out.println("Place mise HORS_SERVICE (elle ne sera plus proposee en entree).");
    }

    private void remettreEnServiceConsole() throws OperationInvalideException, SQLException {
        listerPlacesToutesAvecDetails();
        int placeId = lireEntier("Id de la place a remettre en service : ");
        parkingService.remettreEnService(placeId);
        System.out.println("Place remise en service (etat LIBRE).");
    }

    private void supprimerPlaceConsole() throws OperationInvalideException, SQLException {
        listerPlacesToutesAvecDetails();
        int placeId = lireEntier("Id de la place a supprimer : ");
        parkingService.supprimerPlace(placeId);
        System.out.println("Place supprimee.");
    }

    private void listerPlacesToutesAvecDetails() throws SQLException {
        afficherListePlaces(parkingService.listerPlaces(), parkingService.listerParkings());
    }

    private void afficherListePlaces(List<Place> places, List<Parking> parkings) {
        Map<Integer, String> nomParParking = parkings.stream()
                .collect(Collectors.toMap(Parking::getId, Parking::getNom, (a, b) -> a));
        System.out.println("Nombre de places affichees : " + places.size());
        for (Place p : places) {
            System.out.printf("  placeId=%-3d | parking=%-3d (%-26s) | numero=%-6s | type=%-11s | etat=%s%n",
                    p.getId(), p.getParkingId(), nomParParking.getOrDefault(p.getParkingId(), "?"),
                    p.getNumero(), p.getType(), p.getEtat());
        }
    }

    // ==================================================================
    //  3. GESTION DES VEHICULES
    // ==================================================================

    private void menuVehicules() {
        while (true) {
            System.out.println("--- Gestion des vehicules ---");
            System.out.println("1. Lister les vehicules");
            System.out.println("2. Ajouter un vehicule");
            System.out.println("3. Modifier un vehicule");
            System.out.println("4. Supprimer un vehicule");
            System.out.println("5. Filtrer les vehicules electriques (Q13 - DataUtils.filtrer)");
            System.out.println("0. Retour au menu principal");
            String c = lireLigne("Choix : ").trim();
            switch (c) {
                case "1" -> executerAction(this::afficherVehicules);
                case "2" -> executerAction(this::ajouterVehiculeConsole);
                case "3" -> executerAction(this::modifierVehiculeConsole);
                case "4" -> executerAction(this::supprimerVehiculeConsole);
                case "5" -> executerAction(this::filtrerVehiculesElectriquesConsole);
                case "0" -> {
                    return;
                }
                default -> System.out.println("Choix invalide.");
            }
        }
    }

    private void afficherVehicules() throws OperationInvalideException, SQLException {
        List<Vehicule> vehicules = vehiculeService.listerVehicules();
        System.out.println("Nombre de vehicules : " + vehicules.size());
        for (Vehicule v : vehicules) {
            Optional<Stationnement> actif = stationnementService.trouverSessionActive(v.getImmatriculation());
            String statut = actif.isPresent()
                    ? "STATIONNE (place id=" + actif.get().getPlaceId() + ")"
                    : "aucune session active";
            System.out.printf("  id=%-3d | immat=%-12s | proprietaire=%-20s | type=%-14s | autorisationPMR=%-5s | %s%n",
                    v.getId(), v.getImmatriculation(), v.getProprietaire(), v.getType(),
                    v.isAutorisationPmr(), statut);
        }
    }

    private void ajouterVehiculeConsole() throws OperationInvalideException, SQLException {
        String immat = lireLigne("Immatriculation (ex : 9999-Z-9) : ");
        String proprietaire = lireLigne("Proprietaire : ");
        TypeVehicule type = lireTypeVehicule();
        boolean pmr = lireOuiNon("Autorisation PMR (o/n) [n] : ", false);
        Vehicule v = vehiculeService.ajouterVehicule(new Vehicule(immat, proprietaire, type, pmr));
        System.out.println("Vehicule ajoute : " + v);
    }

    private void modifierVehiculeConsole() throws OperationInvalideException, SQLException {
        afficherVehicules();
        int id = lireEntier("Id du vehicule a modifier : ");
        Vehicule v = vehiculeService.listerVehicules().stream()
                .filter(x -> x.getId() == id).findFirst()
                .orElseThrow(() -> new OperationInvalideException("Vehicule introuvable id=" + id));
        String immat = lireLigneDefaut("Immatriculation [" + v.getImmatriculation() + "] : ", v.getImmatriculation());
        String prop = lireLigneDefaut("Proprietaire [" + v.getProprietaire() + "] : ", v.getProprietaire());
        TypeVehicule type = lireTypeVehicule();
        boolean pmr = lireOuiNon("Autorisation PMR (o/n) [" + (v.isAutorisationPmr() ? "o" : "n") + "] : ", v.isAutorisationPmr());
        vehiculeService.modifierVehicule(id, immat, prop, type, pmr);
        System.out.println("Vehicule modifie.");
    }

    private void supprimerVehiculeConsole() throws OperationInvalideException, SQLException {
        afficherVehicules();
        int id = lireEntier("Id du vehicule a supprimer : ");
        vehiculeService.supprimerVehicule(id);
        System.out.println("Vehicule supprime.");
    }

    private void filtrerVehiculesElectriquesConsole() throws SQLException {
        List<Vehicule> tous = vehiculeService.listerVehicules();
        List<Vehicule> electriques = DataUtils.filtrer(tous, v -> v.getType() == TypeVehicule.ELECTRIQUE);
        System.out.println("Filtrage via DataUtils.filtrer(liste, v -> v.getType() == TypeVehicule.ELECTRIQUE) :");
        System.out.println("  " + electriques.size() + " vehicule(s) electrique(s) sur " + tous.size() + " :");
        for (Vehicule v : electriques) {
            System.out.println("   - " + v.getImmatriculation() + " (" + v.getProprietaire() + ")");
        }
    }

    // ==================================================================
    //  4 & 5. ENTREE / SORTIE
    // ==================================================================

    private void actionEntree() throws Exception {
        System.out.println("--- Enregistrer une entree ---");

        List<Parking> parkings = parkingService.listerParkings();
        System.out.println("Parkings disponibles :");
        for (Parking p : parkings) {
            System.out.printf("  id=%-3d | %-32s | places LIBRES=%d%n",
                    p.getId(), p.getNom(), parkingService.listerPlacesLibres(p.getId()).size());
        }

        String immat = lireLigne("Immatriculation du vehicule (ex : 4444-D-4) : ").trim();
        int parkingId = lireEntier("Id du parking choisi : ");

        // Apercu des places de ce parking pour pouvoir tester aussi le choix explicite (ex. HORS_SERVICE)
        Optional<Vehicule> vehiculeOpt = vehiculeService.listerVehicules().stream()
                .filter(v -> v.getImmatriculation().equalsIgnoreCase(immat))
                .findFirst();
        List<Place> placesParking = parkingService.listerPlacesParParking(parkingId);

        if (vehiculeOpt.isPresent()) {
            Vehicule v = vehiculeOpt.get();
            System.out.println("Vehicule trouve : " + v.getImmatriculation() + " | type=" + v.getType()
                    + " | autorisationPMR=" + v.isAutorisationPmr());
            List<Place> compatiblesLibres = placesParking.stream()
                    .filter(p -> p.getEtat() == EtatPlace.LIBRE)
                    .filter(p -> StationnementService.estCompatible(v, p))
                    .sorted(StationnementService.comparateurPriorite(v))
                    .toList();
            System.out.println("Places LIBRES et compatibles par ordre de priorite : "
                    + compatiblesLibres.stream()
                    .map(p -> p.getNumero() + "(id=" + p.getId() + "," + p.getType() + ")")
                    .collect(Collectors.joining(", ", "[", "]")));
        }
        System.out.println("Toutes les places du parking (pour choisir un id precis ou tester T07 HORS_SERVICE) :");
        for (Place p : placesParking) {
            System.out.printf("  id=%-3d | numero=%-5s | %-11s | %s%n",
                    p.getId(), p.getNumero(), p.getType(), p.getEtat());
        }

        int placeChoisie = lireEntierDefaut(
                "0 = affectation AUTOMATIQUE selon priorite, ou id d'une place precise [0] : ", 0);

        Stationnement s = (placeChoisie == 0)
                ? stationnementService.enregistrerEntree(immat, parkingId)
                : stationnementService.enregistrerEntreeSurPlace(immat, parkingId, placeChoisie);

        Place place = parkingService.obtenirPlace(s.getPlaceId());
        Parking parking = parkingService.obtenirParking(place.getParkingId());
        System.out.println("\n========== CONFIRMATION D'ENTREE ==========");
        System.out.println("  Session id    : " + s.getId() + " (statut=" + s.getStatut() + ")");
        System.out.println("  Vehicule      : " + s.getVehiculeId() + " / immatriculation " + immat.toUpperCase());
        System.out.println("  Parking       : " + parking.getNom() + " (id=" + parking.getId() + ")");
        System.out.println("  Place affectee: numero " + place.getNumero() + " (" + place.getType() + ") -> etat OCCUPEE");
        System.out.println("  Date entree   : " + s.getDateEntree().format(FORMAT_DATE));
        System.out.println("===========================================");
    }

    private void actionSortie() throws Exception {
        System.out.println("--- Enregistrer une sortie ---");

        // Afficher les vehicules actuellement stationnes
        List<Stationnement> actives = stationnementService.historiqueComplet().stream()
                .filter(s -> s.getStatut() == StatutStationnement.ACTIF)
                .toList();
        Map<Integer, String> immatParId = vehiculeService.listerVehicules().stream()
                .collect(Collectors.toMap(Vehicule::getId, Vehicule::getImmatriculation));
        Map<Integer, Place> placeParId = parkingService.listerPlaces().stream()
                .collect(Collectors.toMap(Place::getId, p -> p));

        System.out.println("Vehicules actuellement en stationnement (sessions ACTIF) : " + actives.size());
        for (Stationnement s : actives) {
            Place pl = placeParId.get(s.getPlaceId());
            System.out.printf("  - immat=%-12s | entree=%s | place=%s (id=%d)%n",
                    immatParId.getOrDefault(s.getVehiculeId(), "?"),
                    s.getDateEntree().format(FORMAT_DATE),
                    pl != null ? pl.getNumero() : "?", s.getPlaceId());
        }

        String immat = lireLigne("Immatriculation du vehicule qui sort (ex : 1111-A-1) : ").trim();
        System.out.println("Mode de sortie :");
        System.out.println("  1 = Sortie maintenant (heure reelle systeme)");
        System.out.println("  2 = Simulation d'une duree (pour verifier tarif sans attendre, ex : 135 min = 2 h 15)");
        String mode = lireLigneDefaut("Choix [1] : ", "1").trim();

        Stationnement s;
        if (mode.equals("2")) {
            long minutes = lireEntier("Duree simulee en minutes depuis l'entree (ex : 135) : ");
            s = stationnementService.enregistrerSortieSimulee(immat, minutes);
        } else {
            s = stationnementService.enregistrerSortie(immat);
        }

        long heures = StationnementService.calculerHeuresCommencees(s.getDateEntree(), s.getDateSortie());
        long minutesReelles = Duration.between(s.getDateEntree(), s.getDateSortie()).toMinutes();
        Place place = parkingService.obtenirPlace(s.getPlaceId());

        System.out.println("\n============== TICKET DE SORTIE ==============");
        System.out.printf("  Vehicule              : %s%n", immat.toUpperCase(Locale.ROOT));
        System.out.printf("  Place liberee         : %s (id=%d) -> etat LIBRE%n", place.getNumero(), place.getId());
        System.out.printf("  Date d'entree         : %s%n", s.getDateEntree().format(FORMAT_DATE));
        System.out.printf("  Date de sortie        : %s%n", s.getDateSortie().format(FORMAT_DATE));
        System.out.printf("  Duree reelle          : %d min%n", minutesReelles);
        System.out.printf("  Heures commencees     : %d h (minimum 1 h)%n", heures);
        System.out.printf("  Tarif                 : %.0f DH / heure commencee%n", StationnementService.TARIF_PAR_HEURE);
        System.out.printf("  MONTANT A PAYER       : %.2f DH%n", s.getMontant());
        System.out.printf("  Statut session        : %s (cloturee et enregistree)%n", s.getStatut());
        System.out.println("==============================================");
    }

    // ==================================================================
    //  6. PLACES DISPONIBLES
    // ==================================================================

    private void actionPlacesDisponibles() throws OperationInvalideException, SQLException {
        int parkingId = lireEntier("Id du parking pour filtrer (0 = tous les parkings) : ");
        List<Parking> parkings = parkingService.listerParkings();

        // Q13 : filtrage generique des places libres via DataUtils.filtrer (dans ParkingService.listerPlacesLibres)
        List<Place> libres = parkingService.listerPlacesLibres(parkingId);
        Map<Integer, String> nomParParking = parkings.stream()
                .collect(Collectors.toMap(Parking::getId, Parking::getNom, (a, b) -> a));

        System.out.println("Places actuellement disponibles (etat LIBRE) : " + libres.size());
        for (Parking p : parkings) {
            if (parkingId != 0 && p.getId() != parkingId) continue;
            List<Place> libresParking = libres.stream()
                    .filter(pl -> pl.getParkingId() == p.getId())
                    .toList();
            System.out.printf("  Parking %s (id=%d) : %d place(s) libre(s)%n", p.getNom(), p.getId(), libresParking.size());
            for (Place pl : libresParking) {
                System.out.printf("     -> id=%-3d numero=%-5s type=%s%n", pl.getId(), pl.getNumero(), pl.getType());
            }
        }

        // Regroupement par type des places libres
        Map<TypePlace, List<Place>> parType = libres.stream()
                .collect(Collectors.groupingBy(Place::getType));
        System.out.println("Repartition des places LIBRES par type :");
        for (TypePlace t : TypePlace.values()) {
            System.out.printf("  - %s : %d%n", t, parType.getOrDefault(t, List.of()).size());
        }
    }

    // ==================================================================
    //  7. HISTORIQUE DES STATIONNEMENTS
    // ==================================================================

    private void menuHistorique() {
        while (true) {
            System.out.println("--- Historique des stationnements ---");
            System.out.println("1. Tout l'historique");
            System.out.println("2. Historique par parking");
            System.out.println("3. Historique par vehicule (immatriculation)");
            System.out.println("4. Stationnements de montant > 50 DH (Q13 - DataUtils.filtrer)");
            System.out.println("0. Retour au menu principal");
            String c = lireLigne("Choix : ").trim();
            switch (c) {
                case "1" -> executerAction(() -> afficherHistorique(stationnementService.historiqueComplet()));
                case "2" -> executerAction(() -> {
                    int pid = lireEntier("Id du parking : ");
                    afficherHistorique(stationnementService.historiqueParParking(pid));
                });
                case "3" -> executerAction(() -> {
                    String immat = lireLigne("Immatriculation : ");
                    afficherHistorique(stationnementService.historiqueParVehicule(immat));
                });
                case "4" -> executerAction(() -> {
                    List<Stationnement> tous = stationnementService.historiqueComplet();
                    List<Stationnement> filtres = DataUtils.filtrer(tous,
                            s -> s.getMontant() != null && s.getMontant() > 50.0);
                    System.out.println("Filtre DataUtils.filtrer(s -> s.getMontant() != null && s.getMontant() > 50.0) :");
                    afficherHistorique(filtres);
                });
                case "0" -> {
                    return;
                }
                default -> System.out.println("Choix invalide.");
            }
        }
    }

    private void afficherHistorique(List<Stationnement> sessions) throws SQLException {
        Map<Integer, String> immatParId = vehiculeService.listerVehicules().stream()
                .collect(Collectors.toMap(Vehicule::getId, Vehicule::getImmatriculation));
        Map<Integer, String> descPlace = parkingService.listerPlaces().stream()
                .collect(Collectors.toMap(Place::getId,
                        p -> p.getNumero() + " (parking " + p.getParkingId() + ")"));

        System.out.println("Nombre de sessions : " + sessions.size());
        for (Stationnement s : sessions) {
            String entree = s.getDateEntree() != null ? s.getDateEntree().format(FORMAT_DATE) : "?";
            String sortie = s.getDateSortie() != null ? s.getDateSortie().format(FORMAT_DATE) : "-";
            String montant = s.getMontant() != null ? String.format("%.2f DH", s.getMontant()) : "-";
            System.out.printf("  id=%-4d | vehicule=%-12s | place=%-16s | debut=%s | fin=%-16s | montant=%-9s | %s%n",
                    s.getId(), immatParId.getOrDefault(s.getVehiculeId(), "#" + s.getVehiculeId()),
                    descPlace.getOrDefault(s.getPlaceId(), "#" + s.getPlaceId()),
                    entree, sortie, montant, s.getStatut());
        }
    }

    // ==================================================================
    //  8. STATISTIQUES (Q14, Q15)
    // ==================================================================

    private void actionStatistiques() throws SQLException {
        List<Parking> parkings = parkingService.listerParkings();
        List<Place> places = parkingService.listerPlaces();
        List<Stationnement> sessions = stationnementService.historiqueComplet();

        System.out.println("================ STATISTIQUES ================");
        System.out.println("[Vue globale]");
        System.out.println("  Nombre de parkings : " + parkings.size());
        System.out.println("  Nombre total de places : " + places.size());
        System.out.println("  Repartition par type (Collectors.groupingBy) : " + statistiqueService.repartitionPlacesParType(places));
        System.out.printf("  Taux d'occupation global (formule enonce, HORS_SERVICE inclus au denominateur) : %.2f %%%n",
                statistiqueService.tauxOccupation(places));
        System.out.printf("  Recettes totales (sessions TERMINE uniquement) : %.2f DH%n",
                statistiqueService.calculerRecettes(sessions));

        double dureeMoyMin = statistiqueService.dureeMoyenneMinutes(sessions);
        long h = (long) dureeMoyMin / 60;
        long m = Math.round(dureeMoyMin - h * 60);
        System.out.printf("  Duree moyenne des sessions cloturees : %.2f min (environ %d h %02d min)%n",
                dureeMoyMin, h, m);

        System.out.println("\n[Detail par parking]");
        for (Parking p : parkings) {
            List<Place> plParking = places.stream()
                    .filter(pl -> pl.getParkingId() == p.getId())
                    .toList();
            List<Stationnement> sParking = sessions.stream()
                    .filter(s -> plParking.stream().anyMatch(pl -> pl.getId() == s.getPlaceId()))
                    .toList();
            System.out.printf("  * %s (id=%d, capacite max=%d, places creees=%d)%n",
                    p.getNom(), p.getId(), p.getCapacite(), plParking.size());
            System.out.printf("      Taux d'occupation (HORS_SERVICE inclus) : %.2f %% | variante hors HS : %.2f %%%n",
                    statistiqueService.tauxOccupation(plParking),
                    statistiqueService.tauxOccupationPlacesUtilisables(plParking));
            System.out.printf("      Recettes : %.2f DH | Duree moyenne cloturees : %.2f min%n",
                    statistiqueService.calculerRecettes(sParking),
                    statistiqueService.dureeMoyenneMinutes(sParking));
        }

        System.out.println("\n[Classement des parkings par recettes (Comparator.comparingDouble...reversed)]");
        int rang = 1;
        for (Parking p : statistiqueService.classementParkingsParRecettes(parkings, sessions, places)) {
            System.out.printf("  %d. %-32s : %.2f DH%n", rang++, p.getNom(),
                    statistiqueService.recettesParParking(sessions, places).getOrDefault(p.getId(), 0.0));
        }

        System.out.println("\n[Classement des parkings par taux d'occupation]");
        rang = 1;
        for (Parking p : statistiqueService.classementParkingsParOccupation(parkings, places)) {
            System.out.printf("  %d. %-32s : %.2f %%%n", rang++, p.getNom(),
                    statistiqueService.tauxOccupationParking(p.getId()));
        }
        System.out.println("==============================================");
    }

    // ==================================================================
    //  9. DEMONSTRATION (TESTS T01-T10 + BONUS)
    // ==================================================================

    private void menuDemonstration() {
        while (true) {
            System.out.println("--- Demonstration et Bonus ---");
            System.out.println("1. Lancer les tests obligatoires T01 - T10");
            System.out.println("2. Bonus A : Simulation Threads (10 vehicules simultanes pour 2 places)");
            System.out.println("3. Bonus B : Demonstration Sockets client/serveur complete");
            System.out.println("4. Infos pour lancer le serveur de sockets en processus independant");
            System.out.println("0. Retour au menu principal");
            String c = lireLigne("Choix : ").trim();
            switch (c) {
                case "1" -> new TestRunner().executer();
                case "2" -> SimulationThreads.executerSimulation();
                case "3" -> DemoSockets.executer();
                case "4" -> {
                    System.out.println("Dans un premier terminal (a la racine du projet) :");
                    System.out.println("  server.bat");
                    System.out.println("Dans un second terminal :");
                    System.out.println("  client.bat            (mode interactif)");
                    System.out.println("  client.bat --demo     (sequence predefinie sans modifier l'historique)");
                    System.out.println("Commandes texte acceptees par le serveur (port " + ServeurParking.PORT_PAR_DEFAUT + ") :");
                    System.out.println("  LIST_PLACES [parkingId] | ENTER <immat> [parkingId] | EXIT <immat> [min] | QUIT | STOP");
                }
                case "0" -> {
                    return;
                }
                default -> System.out.println("Choix invalide.");
            }
        }
    }

    /**
     * Mode non interactif (--demo) : parcourt les principales vues en lecture seule
     * sur les donnees de demonstration, montre les 3 filtres Q13 puis lance T01-T10.
     * Ideal pour preparer les captures du rapport ou faire une demo rapide.
     */
    private void lancerDemonstrationNonInteractive() {
        System.out.println("\n########## DEMONSTRATION NON INTERACTIVE (--demo) ##########");
        try {
            System.out.println("\n>>> [Option 1 - Liste des parkings]");
            afficherParkings();

            System.out.println("\n>>> [Option 2 - Liste des places]");
            listerPlacesToutesAvecDetails();

            System.out.println("\n>>> [Option 3 - Liste des vehicules]");
            afficherVehicules();
            filtrerVehiculesElectriquesConsole();

            System.out.println("\n>>> [Q13 - Les 3 filtres generiques DataUtils.filtrer]");
            List<Place> placesLibres = DataUtils.filtrer(parkingService.listerPlaces(),
                    p -> p.getEtat() == EtatPlace.LIBRE);
            List<Vehicule> electriques = DataUtils.filtrer(vehiculeService.listerVehicules(),
                    v -> v.getType() == TypeVehicule.ELECTRIQUE);
            List<Stationnement> sup50 = DataUtils.filtrer(stationnementService.historiqueComplet(),
                    s -> s.getMontant() != null && s.getMontant() > 50.0);
            System.out.println("  - Places libres (etat LIBRE)          : " + placesLibres.size());
            System.out.println("  - Vehicules electriques (ELECTRIQUE)  : " + electriques.size());
            System.out.println("  - Stationnements > 50 DH              : " + sup50.size()
                    + " -> " + sup50.stream().map(Stationnement::getMontant).toList());

            System.out.println("\n>>> [Option 6 - Places disponibles (parking 1)]");
            actionPlacesDisponiblesAvecId(1);

            System.out.println("\n>>> [Option 7 - Extrait de l'historique]");
            afficherHistorique(stationnementService.historiqueComplet());

            System.out.println("\n>>> [Option 8 - Statistiques]");
            actionStatistiques();

            System.out.println("\n>>> [Lancement de la suite T01 - T10]");
            int code = new TestRunner().executer();
            System.out.println("Code retour TestRunner = " + code);
        } catch (Exception e) {
            System.err.println("[Erreur pendant --demo] " + e.getMessage());
            e.printStackTrace(System.err);
        }
    }

    private void actionPlacesDisponiblesAvecId(int parkingId) throws OperationInvalideException, SQLException {
        List<Place> libres = parkingService.listerPlacesLibres(parkingId);
        System.out.println("Places LIBRES du parking id=" + parkingId + " : " + libres.size());
        for (Place p : libres) {
            System.out.printf("  id=%-3d | numero=%-5s | type=%s%n", p.getId(), p.getNumero(), p.getType());
        }
    }

    // ==================================================================
    //  OUTILS DE SAISIE CONSOLE (robustes, sans InputMismatchException)
    // ==================================================================

    private String lireLigne(String invite) {
        System.out.print(invite);
        try {
            return scanner.nextLine();
        } catch (NoSuchElementException e) {
            // Si l'entree standard se ferme (ex : Ctrl+Z), on quitte proprement
            System.out.println("\nFin de l'entree standard. Fermeture.");
            System.exit(0);
            return "";
        }
    }

    private String lireLigneDefaut(String invite, String valeurDefaut) {
        String s = lireLigne(invite).trim();
        return s.isEmpty() ? valeurDefaut : s;
    }

    private int lireEntier(String invite) {
        while (true) {
            String s = lireLigne(invite).trim();
            try {
                return Integer.parseInt(s);
            } catch (NumberFormatException e) {
                System.out.println("Valeur invalide ('" + s + "') : veuillez saisir un nombre entier.");
            }
        }
    }

    private int lireEntierDefaut(String invite, int defaut) {
        String s = lireLigne(invite).trim();
        if (s.isEmpty()) return defaut;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            System.out.println("Valeur non numerique, utilisation de la valeur par defaut : " + defaut);
            return defaut;
        }
    }

    private boolean lireOuiNon(String invite, boolean defaut) {
        while (true) {
            String s = lireLigne(invite).trim().toLowerCase(Locale.ROOT);
            if (s.isEmpty()) return defaut;
            if (s.equals("o") || s.equals("oui") || s.equals("true")) return true;
            if (s.equals("n") || s.equals("non") || s.equals("false")) return false;
            System.out.println("Repondez par o (oui) ou n (non).");
        }
    }

    private TypePlace lireTypePlace() {
        while (true) {
            System.out.println("Type de place : 1 = STANDARD, 2 = ELECTRIQUE, 3 = PMR");
            String s = lireLigne("Choix [1] : ").trim();
            switch (s) {
                case "", "1", "STANDARD" -> {
                    return TypePlace.STANDARD;
                }
                case "2", "ELECTRIQUE" -> {
                    return TypePlace.ELECTRIQUE;
                }
                case "3", "PMR" -> {
                    return TypePlace.PMR;
                }
                default -> System.out.println("Choix invalide : entrez 1, 2 ou 3.");
            }
        }
    }

    private TypeVehicule lireTypeVehicule() {
        while (true) {
            System.out.println("Type de vehicule : 1 = NON_ELECTRIQUE (par defaut), 2 = ELECTRIQUE");
            String s = lireLigne("Choix [1] : ").trim().toUpperCase(Locale.ROOT);
            switch (s) {
                case "", "1", "NON_ELECTRIQUE" -> {
                    return TypeVehicule.NON_ELECTRIQUE;
                }
                case "2", "ELECTRIQUE" -> {
                    return TypeVehicule.ELECTRIQUE;
                }
                default -> System.out.println("Choix invalide : entrez 1 ou 2.");
            }
        }
    }
}
