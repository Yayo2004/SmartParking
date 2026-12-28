package smartparking.service;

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
import smartparking.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Service central des regles metier de stationnement (Partie II et III).
 *
 * Points cles :
 *  - enregistrerEntree et enregistrerSortie sont TRANSACTIONNELS :
 *    toutes les ecritures partagent la MEME Connection avec setAutoCommit(false),
 *    puis commit() en cas de succes ou rollback() en cas d'echec (Q8).
 *  - La concurrence multi-processus est protegee par des verrous de lignes
 *    InnoDB (SELECT ... FOR UPDATE) pris toujours dans le meme ordre :
 *      1) ligne VEHICULE  2) ligne PARKING
 *    Cet ordre fixe evite les interblocages (deadlocks).
 */
public class StationnementService {
    /** Tarif : 5 DH par heure commencee (Q3.4). */
    public static final double TARIF_PAR_HEURE = 5.0;

    private final VehiculeDAO vehiculeDAO;
    private final ParkingDAO parkingDAO;
    private final PlaceDAO placeDAO;
    private final StationnementDAO stationnementDAO;

    public StationnementService() {
        this(new VehiculeDAO(), new ParkingDAO(), new PlaceDAO(), new StationnementDAO());
    }

    public StationnementService(VehiculeDAO vehiculeDAO, ParkingDAO parkingDAO,
                                PlaceDAO placeDAO, StationnementDAO stationnementDAO) {
        this.vehiculeDAO = vehiculeDAO;
        this.parkingDAO = parkingDAO;
        this.placeDAO = placeDAO;
        this.stationnementDAO = stationnementDAO;
    }

    // ==================================================================
    //  REGLES DE COMPATIBILITE ET PRIORITE (partagees, faciles a expliquer)
    // ==================================================================

    /**
     * Compatibilite vehicule / place (regles de l'enonce, sans tenir compte de l'etat) :
     *  - Place PMR : accessible uniquement si le vehicule a autorisationPMR = true
     *    (quel que soit son type ELECTRIQUE ou NON_ELECTRIQUE).
     *  - Place ELECTRIQUE : reservee aux vehicules de type ELECTRIQUE.
     *  - Place STANDARD : accessible aux deux types (ELECTRIQUE et NON_ELECTRIQUE).
     */
    public static boolean estCompatible(Vehicule v, Place p) {
        if (v == null || p == null || v.getType() == null || p.getType() == null) {
            return false;
        }
        if (p.getType() == TypePlace.PMR) {
            return v.isAutorisationPmr();
        }
        if (p.getType() == TypePlace.ELECTRIQUE) {
            return v.getType() == TypeVehicule.ELECTRIQUE;
        }
        return true; // STANDARD
    }

    /**
     * Rang de priorite lorsque plusieurs places compatibles sont libres :
     *  - vehicule ELECTRIQUE     : ELECTRIQUE (rang 0) > STANDARD (rang 1) > PMR si autorise (rang 2)
     *  - vehicule NON_ELECTRIQUE : STANDARD (rang 0) > PMR si autorise (rang 2)
     *  A rang egal : numero de place par ordre alphabetique croissant.
     * Justification : on preserve les places PMR pour en cas de besoin, et on reserve
     * les bornes ELECTRIQUE aux vehicules electriques avant de leur donner une STANDARD.
     */
    public static int rangPriorite(Vehicule v, Place p) {
        if (!estCompatible(v, p)) {
            return Integer.MAX_VALUE;
        }
        if (p.getType() == TypePlace.PMR) {
            return 2;
        }
        if (v.getType() == TypeVehicule.ELECTRIQUE && p.getType() == TypePlace.ELECTRIQUE) {
            return 0;
        }
        if (v.getType() == TypeVehicule.NON_ELECTRIQUE && p.getType() == TypePlace.STANDARD) {
            return 0;
        }
        return 1; // ELECTRIQUE utilisant une place STANDARD
    }

    public static Comparator<Place> comparateurPriorite(Vehicule v) {
        return Comparator.comparingInt((Place p) -> rangPriorite(v, p))
                .thenComparing(Place::getNumero);
    }

    // ==================================================================
    //  TARIFICATION (3.4)
    // ==================================================================

    /**
     * Nombre d'heures commencees : arrondi superieur de la duree, minimum 1 heure.
     * Ex : 20 min -> 1 h ; 1 h -> 1 h ; 1 h 01 -> 2 h ; 2 h 15 -> 3 h.
     */
    public static long calculerHeuresCommencees(LocalDateTime dateEntree, LocalDateTime dateSortie)
            throws OperationInvalideException {
        if (dateEntree == null || dateSortie == null || !dateSortie.isAfter(dateEntree)) {
            throw new OperationInvalideException(
                    "La date de sortie doit etre strictement posterieure a la date d'entree "
                            + "(entree=" + dateEntree + ", sortie=" + dateSortie + ").");
        }
        long secondes = Duration.between(dateEntree, dateSortie).getSeconds();
        return Math.max(1L, (secondes + 3599L) / 3600L);
    }

    /** Montant = 5 DH * nombre d'heures commencees. */
    public static double calculerMontant(LocalDateTime dateEntree, LocalDateTime dateSortie)
            throws OperationInvalideException {
        return calculerHeuresCommencees(dateEntree, dateSortie) * TARIF_PAR_HEURE;
    }

    // ==================================================================
    //  ENTREE (3.3) - AFFECTATION AUTOMATIQUE SELON LA PRIORITE
    // ==================================================================

    public Stationnement enregistrerEntree(String immatriculation, int parkingId)
            throws VehiculeIntrouvableException, StationnementActifException,
            PlaceIndisponibleException, OperationInvalideException, SQLException {
        return enregistrerEntree(immatriculation, parkingId, null);
    }

    /** Surcharge avec date d'entree explicite (utile pour tests deterministes). */
    public Stationnement enregistrerEntree(String immatriculation, int parkingId, LocalDateTime dateEntree)
            throws VehiculeIntrouvableException, StationnementActifException,
            PlaceIndisponibleException, OperationInvalideException, SQLException {

        String immat = normaliserImmatriculation(immatriculation);

        try (Connection c = ouvrirConnexionTransactionnelle()) {
            boolean autoCommitInitial = true;
            try {
                // 1. Vehicule : on verrouille sa ligne pour empecher toute double entree concurrente
                Vehicule vehicule = vehiculeDAO.lockByImmatriculation(immat, c)
                        .orElseThrow(() -> new VehiculeIntrouvableException(
                                "Vehicule inconnu : l'immatriculation '" + immat + "' n'est pas enregistree."));

                // 2. Absence de stationnement actif
                verifierAbsenceSessionActive(vehicule, c);

                // 3. Verrouillage du parking (serialise toutes les affectations de places de ce parking)
                Parking parking = parkingDAO.lockById(parkingId, c)
                        .orElseThrow(() -> new OperationInvalideException(
                                "Parking introuvable (id = " + parkingId + ")."));

                // 4. Recherche de la meilleure place LIBRE et compatible (Stream API + regle de priorite)
                List<Place> placesLibres = placeDAO.findLibresByParking(parking.getId(), c);
                Place place = placesLibres.stream()
                        .filter(p -> estCompatible(vehicule, p))
                        .min(comparateurPriorite(vehicule))
                        .orElseThrow(() -> new PlaceIndisponibleException(
                                "Aucune place libre compatible dans '" + parking.getNom()
                                        + "' pour le vehicule " + immat + " (" + vehicule.getType()
                                        + (vehicule.isAutorisationPmr() ? ", autorise PMR" : "") + ")."));

                return finaliserEntree(vehicule, place, dateEntree, c);
            } catch (VehiculeIntrouvableException | StationnementActifException
                     | PlaceIndisponibleException | OperationInvalideException e) {
                rollbackSansMasquer(c, e);
                throw e;
            } catch (SQLException e) {
                rollbackSansMasquer(c, e);
                throw e;
            } finally {
                restaurerAutoCommit(c, autoCommitInitial);
            }
        }
    }

    // ==================================================================
    //  ENTREE SUR UNE PLACE CHOISIE EXPLICITEMENT (controle T07 / console)
    // ==================================================================

    /**
     * Permet a l'operateur de demander une place precise. Verifie alors strictement :
     * appartenance au parking, etat LIBRE (refus si HORS_SERVICE ou OCCUPEE) et compatibilite.
     */
    public Stationnement enregistrerEntreeSurPlace(String immatriculation, int parkingId, int placeId)
            throws VehiculeIntrouvableException, StationnementActifException,
            PlaceIndisponibleException, OperationInvalideException, SQLException {
        return enregistrerEntreeSurPlace(immatriculation, parkingId, placeId, null);
    }

    public Stationnement enregistrerEntreeSurPlace(String immatriculation, int parkingId, int placeId,
                                                   LocalDateTime dateEntree)
            throws VehiculeIntrouvableException, StationnementActifException,
            PlaceIndisponibleException, OperationInvalideException, SQLException {

        String immat = normaliserImmatriculation(immatriculation);

        try (Connection c = ouvrirConnexionTransactionnelle()) {
            boolean autoCommitInitial = true;
            try {
                Vehicule vehicule = vehiculeDAO.lockByImmatriculation(immat, c)
                        .orElseThrow(() -> new VehiculeIntrouvableException(
                                "Vehicule inconnu : l'immatriculation '" + immat + "' n'est pas enregistree."));

                verifierAbsenceSessionActive(vehicule, c);

                parkingDAO.lockById(parkingId, c)
                        .orElseThrow(() -> new OperationInvalideException(
                                "Parking introuvable (id = " + parkingId + ")."));

                Place place = placeDAO.findById(placeId, c)
                        .orElseThrow(() -> new PlaceIndisponibleException(
                                "Place introuvable (id = " + placeId + ")."));

                if (place.getParkingId() != parkingId) {
                    throw new PlaceIndisponibleException(
                            "La place " + place.getNumero() + " n'appartient pas au parking id=" + parkingId + ".");
                }
                if (place.getEtat() == EtatPlace.HORS_SERVICE) {
                    throw new PlaceIndisponibleException(
                            "Operation refusee : la place " + place.getNumero() + " est HORS_SERVICE.");
                }
                if (place.getEtat() == EtatPlace.OCCUPEE
                        || stationnementDAO.findActifByPlace(place.getId(), c).isPresent()) {
                    throw new PlaceIndisponibleException(
                            "Operation refusee : la place " + place.getNumero() + " est deja OCCUPEE.");
                }
                if (!estCompatible(vehicule, place)) {
                    throw new PlaceIndisponibleException(
                            "Operation refusee : la place " + place.getNumero() + " (" + place.getType()
                                    + ") est incompatible avec le vehicule " + immat + " ("
                                    + vehicule.getType() + ", autorisation PMR="
                                    + vehicule.isAutorisationPmr() + ").");
                }

                return finaliserEntree(vehicule, place, dateEntree, c);
            } catch (VehiculeIntrouvableException | StationnementActifException
                     | PlaceIndisponibleException | OperationInvalideException e) {
                rollbackSansMasquer(c, e);
                throw e;
            } catch (SQLException e) {
                rollbackSansMasquer(c, e);
                throw e;
            } finally {
                restaurerAutoCommit(c, autoCommitInitial);
            }
        }
    }

    // ==================================================================
    //  SORTIE (3.4) - CLOTURE SESSION + LIBERATION PLACE DANS UNE TRANSACTION
    // ==================================================================

    public Stationnement enregistrerSortie(String immatriculation)
            throws VehiculeIntrouvableException, StationnementIntrouvableException,
            OperationInvalideException, SQLException {
        return enregistrerSortie(immatriculation, LocalDateTime.now().withNano(0));
    }

    public Stationnement enregistrerSortie(String immatriculation, LocalDateTime dateSortie)
            throws VehiculeIntrouvableException, StationnementIntrouvableException,
            OperationInvalideException, SQLException {

        String immat = normaliserImmatriculation(immatriculation);

        try (Connection c = ouvrirConnexionTransactionnelle()) {
            boolean autoCommitInitial = true;
            try {
                Vehicule vehicule = vehiculeDAO.lockByImmatriculation(immat, c)
                        .orElseThrow(() -> new VehiculeIntrouvableException(
                                "Vehicule inconnu : l'immatriculation '" + immat + "' n'est pas enregistree."));

                Stationnement session = stationnementDAO.findActifByVehicule(vehicule.getId(), c)
                        .orElseThrow(() -> new StationnementIntrouvableException(
                                "Aucune session de stationnement active pour le vehicule '" + immat
                                        + "' : sortie impossible."));

                // Verrouiller le parking de la place (meme ordre que l'entree : VEHICULE puis PARKING)
                Place placeInfo = placeDAO.findById(session.getPlaceId(), c)
                        .orElseThrow(() -> new StationnementIntrouvableException(
                                "Incoherence : place de la session active introuvable."));
                parkingDAO.lockById(placeInfo.getParkingId(), c);

                Place place = placeDAO.findById(session.getPlaceId(), c)
                        .orElseThrow(() -> new StationnementIntrouvableException("Place introuvable."));

                // Validation de la date et calcul du montant AVANT toute ecriture
                long heures = calculerHeuresCommencees(session.getDateEntree(), dateSortie);
                double montant = heures * TARIF_PAR_HEURE;

                // Modification 1 : cloture de la session
                session.setDateSortie(dateSortie);
                session.setMontant(montant);
                session.setStatut(StatutStationnement.TERMINE);
                stationnementDAO.update(session, c);

                // Modification 2 : liberation de la place (atomique avec la modification 1)
                place.setEtat(EtatPlace.LIBRE);
                placeDAO.update(place, c);

                c.commit();
                return session;
            } catch (VehiculeIntrouvableException | StationnementIntrouvableException
                     | OperationInvalideException e) {
                rollbackSansMasquer(c, e);
                throw e;
            } catch (SQLException e) {
                rollbackSansMasquer(c, e);
                throw e;
            } finally {
                restaurerAutoCommit(c, autoCommitInitial);
            }
        }
    }

    /**
     * Sortie simulee apres une duree en minutes a partir de l'entree reelle du vehicule.
     * Pratique pour montrer T05 (2 h 15 = 135 min -> 15 DH) sans attendre 2 heures.
     */
    public Stationnement enregistrerSortieSimulee(String immatriculation, long dureeMinutes)
            throws VehiculeIntrouvableException, StationnementIntrouvableException,
            OperationInvalideException, SQLException {
        String immat = normaliserImmatriculation(immatriculation);
        Vehicule v = vehiculeDAO.findByImmatriculation(immat)
                .orElseThrow(() -> new VehiculeIntrouvableException("Vehicule inconnu : " + immat));
        Stationnement actif = stationnementDAO.findActifByVehicule(v.getId())
                .orElseThrow(() -> new StationnementIntrouvableException(
                        "Aucune session active pour le vehicule '" + immat + "'."));
        LocalDateTime sortie = actif.getDateEntree().plusMinutes(dureeMinutes);
        return enregistrerSortie(immat, sortie);
    }

    // ==================================================================
    //  CONSULTATION DES SESSIONS
    // ==================================================================

    public Optional<Stationnement> trouverSessionActive(String immatriculation)
            throws OperationInvalideException, SQLException {
        String immat = normaliserImmatriculation(immatriculation);
        Optional<Vehicule> v = vehiculeDAO.findByImmatriculation(immat);
        return v.isEmpty() ? Optional.empty() : stationnementDAO.findActifByVehicule(v.get().getId());
    }

    public List<Stationnement> historiqueComplet() throws SQLException {
        return stationnementDAO.findAll();
    }

    public List<Stationnement> historiqueParParking(int parkingId) throws SQLException {
        return stationnementDAO.findByParking(parkingId);
    }

    public List<Stationnement> historiqueParVehicule(String immatriculation)
            throws VehiculeIntrouvableException, OperationInvalideException, SQLException {
        String immat = normaliserImmatriculation(immatriculation);
        Vehicule v = vehiculeDAO.findByImmatriculation(immat)
                .orElseThrow(() -> new VehiculeIntrouvableException("Vehicule inconnu : " + immat));
        return stationnementDAO.findByVehicule(v.getId());
    }

    // ==================================================================
    //  METHODES INTERNES COMMUNES
    // ==================================================================

    private Stationnement finaliserEntree(Vehicule vehicule, Place place, LocalDateTime dateEntree,
                                          Connection c) throws SQLException {
        LocalDateTime debut = (dateEntree == null)
                ? LocalDateTime.now().withNano(0)
                : dateEntree.withNano(0);

        // 1. Creer la session ACTIF
        Stationnement session = new Stationnement(vehicule.getId(), place.getId(), debut);
        session.setStatut(StatutStationnement.ACTIF);
        stationnementDAO.save(session, c);

        // 2. Passer la place a OCCUPEE
        place.setEtat(EtatPlace.OCCUPEE);
        placeDAO.update(place, c);

        // 3. Commit explicite des DEUX ecritures ensemble (Q8) :
        // on ne s'en remet jamais au commit implicite de setAutoCommit(true).
        c.commit();
        return session;
    }

    private void verifierAbsenceSessionActive(Vehicule v, Connection c)
            throws StationnementActifException, SQLException {
        Optional<Stationnement> actif = stationnementDAO.findActifByVehicule(v.getId(), c);
        if (actif.isPresent()) {
            throw new StationnementActifException(
                    "Le vehicule '" + v.getImmatriculation() + "' possede deja une session active "
                            + "(stationnement id=" + actif.get().getId()
                            + ", place id=" + actif.get().getPlaceId() + "). Double entree interdite.");
        }
    }

    private Connection ouvrirConnexionTransactionnelle() throws SQLException {
        Connection c = DatabaseConnection.getConnection();
        // READ COMMITTED : chaque lecture verrouillante voit le dernier commit des autres transactions.
        // Doit etre positionne avant setAutoCommit(false).
        c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        c.setAutoCommit(false);
        return c;
    }

    private String normaliserImmatriculation(String immatriculation) throws OperationInvalideException {
        if (immatriculation == null || immatriculation.isBlank()) {
            throw new OperationInvalideException("L'immatriculation saisie ne peut pas etre vide.");
        }
        return immatriculation.trim().toUpperCase();
    }

    private void rollbackSansMasquer(Connection c, Exception origine) {
        try {
            if (!c.isClosed()) {
                c.rollback();
            }
        } catch (SQLException rb) {
            origine.addSuppressed(rb);
        }
    }

    private void restaurerAutoCommit(Connection c, boolean autoCommitInitial) {
        try {
            if (!c.isClosed()) {
                c.setAutoCommit(autoCommitInitial);
            }
        } catch (SQLException ignore) {
            // La connexion sera fermee juste apres par try-with-resources.
        }
    }
}
