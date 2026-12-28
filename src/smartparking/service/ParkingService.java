package smartparking.service;

import smartparking.dao.ParkingDAO;
import smartparking.dao.PlaceDAO;
import smartparking.dao.StationnementDAO;
import smartparking.enums.EtatPlace;
import smartparking.enums.TypePlace;
import smartparking.exception.OperationInvalideException;
import smartparking.model.Parking;
import smartparking.model.Place;
import smartparking.util.DataUtils;
import smartparking.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Comparator;
import java.util.List;

/**
 * Service metier pour la gestion des parkings et des places (Partie I, V).
 * Verifie les regles de capacite, d'unicite du numero dans le parking
 * et la coherence de l'etat des places.
 */
public class ParkingService {
    private final ParkingDAO parkingDAO;
    private final PlaceDAO placeDAO;
    private final StationnementDAO stationnementDAO;

    public ParkingService() {
        this(new ParkingDAO(), new PlaceDAO(), new StationnementDAO());
    }

    public ParkingService(ParkingDAO parkingDAO, PlaceDAO placeDAO, StationnementDAO stationnementDAO) {
        this.parkingDAO = parkingDAO;
        this.placeDAO = placeDAO;
        this.stationnementDAO = stationnementDAO;
    }

    // ---------------------- Gestion des parkings ----------------------

    public Parking ajouterParking(Parking parking) throws OperationInvalideException, SQLException {
        validerParking(parking);
        parkingDAO.save(parking);
        return parking;
    }

    public List<Parking> listerParkings() throws SQLException {
        return parkingDAO.findAll();
    }

    public Parking obtenirParking(int id) throws OperationInvalideException, SQLException {
        return parkingDAO.findById(id)
                .orElseThrow(() -> new OperationInvalideException("Parking introuvable (id = " + id + ")."));
    }

    public void modifierParking(Parking parking) throws OperationInvalideException, SQLException {
        validerParking(parking);
        obtenirParking(parking.getId());
        int nbPlaces = placeDAO.countByParking(parking.getId());
        if (parking.getCapacite() < nbPlaces) {
            throw new OperationInvalideException(
                    "Impossible de reduire la capacite a " + parking.getCapacite()
                            + " : le parking contient deja " + nbPlaces + " places.");
        }
        parkingDAO.update(parking);
    }

    public void supprimerParking(int id) throws OperationInvalideException, SQLException {
        obtenirParking(id);
        int nbSessions = stationnementDAO.countByParking(id);
        if (nbSessions > 0) {
            throw new OperationInvalideException(
                    "Suppression refusee : l'historique contient " + nbSessions
                            + " stationnement(s) rattache(s) a ce parking (preservation de l'historique).");
        }
        int nbPlaces = placeDAO.countByParking(id);
        if (nbPlaces > 0) {
            throw new OperationInvalideException(
                    "Suppression refusee : le parking contient encore " + nbPlaces
                            + " place(s). Supprimez d'abord ses places.");
        }
        parkingDAO.delete(id);
    }

    // ---------------------- Gestion des places ----------------------

    public Place ajouterPlace(Place place) throws OperationInvalideException, SQLException {
        if (place == null || place.getType() == null) {
            throw new OperationInvalideException("Le type de la place est obligatoire.");
        }
        String numero = normaliserNumero(place.getNumero());
        EtatPlace etatInitial = (place.getEtat() == null) ? EtatPlace.LIBRE : place.getEtat();
        if (etatInitial == EtatPlace.OCCUPEE) {
            throw new OperationInvalideException(
                    "Une nouvelle place ne peut pas etre OCCUPEE sans session active. "
                            + "Creez-la LIBRE ou HORS_SERVICE puis enregistrez une entree.");
        }

        // Transaction pour proteger la verification de capacite et d'unicite
        try (Connection c = DatabaseConnection.getConnection()) {
            boolean autoCommitInitial = c.getAutoCommit();
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            c.setAutoCommit(false);
            try {
                Parking parking = parkingDAO.lockById(place.getParkingId(), c)
                        .orElseThrow(() -> new OperationInvalideException(
                                "Parking introuvable (id = " + place.getParkingId() + ")."));

                int nbPlaces = placeDAO.countByParking(parking.getId(), c);
                if (nbPlaces >= parking.getCapacite()) {
                    throw new OperationInvalideException(
                            "Capacite maximale du parking atteinte (" + parking.getCapacite()
                                    + " places). Impossible d'ajouter la place " + numero + ".");
                }

                if (placeDAO.findByNumero(parking.getId(), numero, c).isPresent()) {
                    throw new OperationInvalideException(
                            "La place numero '" + numero + "' existe deja dans le parking "
                                    + parking.getNom() + ".");
                }

                Place nouvelle = new Place(numero, place.getType(), etatInitial, parking.getId());
                placeDAO.save(nouvelle, c);
                c.commit();
                return nouvelle;
            } catch (OperationInvalideException | SQLException e) {
                rollbackSansMasquer(c, e);
                throw e;
            } finally {
                restaurerAutoCommit(c, autoCommitInitial);
            }
        }
    }

    public List<Place> listerPlaces() throws SQLException {
        return placeDAO.findAll();
    }

    public List<Place> listerPlacesParParking(int parkingId) throws OperationInvalideException, SQLException {
        obtenirParking(parkingId);
        return placeDAO.findByParking(parkingId);
    }

    public Place obtenirPlace(int id) throws OperationInvalideException, SQLException {
        return placeDAO.findById(id)
                .orElseThrow(() -> new OperationInvalideException("Place introuvable (id = " + id + ")."));
    }

    /**
     * Modifie le numero ou le type d'une place NON occupee.
     * Les changements d'etat passent par mettreHorsService / remettreEnService.
     */
    public void modifierPlace(int placeId, String nouveauNumero, TypePlace nouveauType)
            throws OperationInvalideException, SQLException {
        Place place = obtenirPlace(placeId);
        if (place.getEtat() == EtatPlace.OCCUPEE) {
            throw new OperationInvalideException(
                    "Impossible de modifier une place actuellement OCCUPEE.");
        }
        String numero = normaliserNumero(nouveauNumero);
        if (nouveauType == null) {
            throw new OperationInvalideException("Le type de la place est obligatoire.");
        }
        boolean numeroPris = placeDAO.findByNumero(place.getParkingId(), numero)
                .map(autre -> autre.getId() != placeId)
                .orElse(false);
        if (numeroPris) {
            throw new OperationInvalideException("Le numero '" + numero + "' est deja utilise dans ce parking.");
        }
        try {
            place.setNumero(numero);
            place.setType(nouveauType);
            placeDAO.update(place);
        } catch (SQLIntegrityConstraintViolationException e) {
            throw new OperationInvalideException("Conflit d'unicite sur (parking_id, numero) : " + e.getMessage());
        }
    }

    public void mettreHorsService(int placeId) throws OperationInvalideException, SQLException {
        changerEtatManuel(placeId, EtatPlace.HORS_SERVICE);
    }

    public void remettreEnService(int placeId) throws OperationInvalideException, SQLException {
        changerEtatManuel(placeId, EtatPlace.LIBRE);
    }

    private void changerEtatManuel(int placeId, EtatPlace nouvelEtat)
            throws OperationInvalideException, SQLException {
        Place info = obtenirPlace(placeId);
        try (Connection c = DatabaseConnection.getConnection()) {
            boolean autoCommitInitial = c.getAutoCommit();
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            c.setAutoCommit(false);
            try {
                parkingDAO.lockById(info.getParkingId(), c);
                Place place = placeDAO.findById(placeId, c)
                        .orElseThrow(() -> new OperationInvalideException("Place introuvable."));

                if (place.getEtat() == EtatPlace.OCCUPEE
                        || stationnementDAO.findActifByPlace(placeId, c).isPresent()) {
                    throw new OperationInvalideException(
                            "La place " + place.getNumero() + " est OCCUPEE : cloturez d'abord le stationnement.");
                }

                place.setEtat(nouvelEtat);
                placeDAO.update(place, c);
                c.commit();
            } catch (OperationInvalideException | SQLException e) {
                rollbackSansMasquer(c, e);
                throw e;
            } finally {
                restaurerAutoCommit(c, autoCommitInitial);
            }
        }
    }

    public void supprimerPlace(int placeId) throws OperationInvalideException, SQLException {
        Place place = obtenirPlace(placeId);
        if (place.getEtat() == EtatPlace.OCCUPEE) {
            throw new OperationInvalideException("Impossible de supprimer une place OCCUPEE.");
        }
        if (stationnementDAO.countByPlace(placeId) > 0) {
            throw new OperationInvalideException(
                    "Suppression refusee : cette place figure dans l'historique des stationnements.");
        }
        placeDAO.delete(placeId);
    }

    /**
     * Q13 : utilisation de DataUtils.filtrer pour recuperer les places LIBRE.
     */
    public List<Place> listerPlacesLibres(int parkingId) throws OperationInvalideException, SQLException {
        List<Place> places = (parkingId > 0)
                ? listerPlacesParParking(parkingId)
                : listerPlaces();
        return DataUtils.filtrer(places, p -> p.getEtat() == EtatPlace.LIBRE);
    }

    private void validerParking(Parking parking) throws OperationInvalideException {
        if (parking == null) {
            throw new OperationInvalideException("Le parking ne peut pas etre null.");
        }
        if (parking.getNom() == null || parking.getNom().isBlank()) {
            throw new OperationInvalideException("Le nom du parking est obligatoire.");
        }
        if (parking.getAdresse() == null || parking.getAdresse().isBlank()) {
            throw new OperationInvalideException("L'adresse du parking est obligatoire.");
        }
        if (parking.getCapacite() <= 0) {
            throw new OperationInvalideException("La capacite doit etre strictement positive (> 0).");
        }
    }

    private String normaliserNumero(String numero) throws OperationInvalideException {
        if (numero == null || numero.isBlank()) {
            throw new OperationInvalideException("Le numero de la place est obligatoire.");
        }
        return numero.trim().toUpperCase();
    }

    private void rollbackSansMasquer(Connection c, Exception origine) {
        try {
            c.rollback();
        } catch (SQLException rb) {
            origine.addSuppressed(rb);
        }
    }

    private void restaurerAutoCommit(Connection c, boolean autoCommitInitial) {
        try {
            c.setAutoCommit(autoCommitInitial);
        } catch (SQLException ignore) {
            // La connexion va etre fermee par try-with-resources.
        }
    }

    /** Comparateur simple de numeros (reutilisable). */
    public static Comparator<Place> parNumero() {
        return Comparator.comparing(Place::getNumero);
    }
}
