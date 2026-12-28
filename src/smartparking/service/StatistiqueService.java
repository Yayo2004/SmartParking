package smartparking.service;

import smartparking.dao.ParkingDAO;
import smartparking.dao.PlaceDAO;
import smartparking.dao.StationnementDAO;
import smartparking.enums.EtatPlace;
import smartparking.enums.StatutStationnement;
import smartparking.enums.TypePlace;
import smartparking.model.Parking;
import smartparking.model.Place;
import smartparking.model.Stationnement;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Statistiques realisees avec la Stream API (Q14, Q15).
 *
 * Elements obligatoires du Q15 presents explicitement :
 *  - reference de methode     : Stationnement::getMontant, Place::getId, Place::getType, Place::getParkingId
 *  - Comparator               : Comparator.comparingDouble(...).reversed() et comparingInt(...)
 *  - Collectors.groupingBy    : repartition des places par type et regroupement des recettes par parking
 */
public class StatistiqueService {
    private final ParkingDAO parkingDAO;
    private final PlaceDAO placeDAO;
    private final StationnementDAO stationnementDAO;

    public StatistiqueService() {
        this(new ParkingDAO(), new PlaceDAO(), new StationnementDAO());
    }

    public StatistiqueService(ParkingDAO parkingDAO, PlaceDAO placeDAO, StationnementDAO stationnementDAO) {
        this.parkingDAO = parkingDAO;
        this.placeDAO = placeDAO;
        this.stationnementDAO = stationnementDAO;
    }

    // ==================================================================
    //  1. TAUX D'OCCUPATION
    // ==================================================================

    /**
     * Taux d'occupation actuel selon la formule de l'enonce :
     * 100 * nombre de places OCCUPEE / nombre TOTAL de places du parking.
     * Choix explicite : les places HORS_SERVICE sont INCLUSES au denominateur
     * (elles font partie du parc de places du parking, meme indisponibles).
     */
    public double tauxOccupation(List<Place> places) {
        if (places == null || places.isEmpty()) {
            return 0.0;
        }
        long nbOccupees = places.stream()
                .filter(p -> p.getEtat() == EtatPlace.OCCUPEE)
                .count();
        return 100.0 * nbOccupees / places.size();
    }

    /**
     * Indicateur complementaire (non demande par defaut, fourni pour comparaison) :
     * denominateur = places reellement utilisables (HORS_SERVICE exclues).
     */
    public double tauxOccupationPlacesUtilisables(List<Place> places) {
        if (places == null) {
            return 0.0;
        }
        long nbUtilisables = places.stream()
                .filter(p -> p.getEtat() != EtatPlace.HORS_SERVICE)
                .count();
        if (nbUtilisables == 0) {
            return 0.0;
        }
        long nbOccupees = places.stream()
                .filter(p -> p.getEtat() == EtatPlace.OCCUPEE)
                .count();
        return 100.0 * nbOccupees / nbUtilisables;
    }

    // ==================================================================
    //  2. RECETTES (sessions TERMINE uniquement)
    // ==================================================================

    /** Somme des montants des stationnements clotures (reference de methode). */
    public double calculerRecettes(List<Stationnement> sessions) {
        if (sessions == null) {
            return 0.0;
        }
        return sessions.stream()
                .filter(s -> s.getStatut() == StatutStationnement.TERMINE && s.getMontant() != null)
                .mapToDouble(Stationnement::getMontant) // reference de methode
                .sum();
    }

    /**
     * Recettes regroupees par parking grace a Collectors.groupingBy (Q15).
     * Cle du Map retourne : parking_id -> somme des recettes du parking.
     */
    public Map<Integer, Double> recettesParParking(List<Stationnement> sessions, List<Place> places) {
        // Association placeId -> parkingId (pour relier chaque session a son parking)
        Map<Integer, Integer> parkingParPlace = places.stream()
                .collect(Collectors.toMap(Place::getId, Place::getParkingId, (a, b) -> a));

        Map<Integer, Double> brut = sessions.stream()
                .filter(s -> s.getStatut() == StatutStationnement.TERMINE && s.getMontant() != null)
                .filter(s -> parkingParPlace.containsKey(s.getPlaceId()))
                .collect(Collectors.groupingBy(
                        s -> parkingParPlace.get(s.getPlaceId()),
                        Collectors.summingDouble(Stationnement::getMontant)));

        // On garantit la presence de tous les parkings (meme avec 0 DH de recettes)
        Map<Integer, Double> complet = new HashMap<>();
        for (Integer parkingId : parkingParPlace.values()) {
            complet.putIfAbsent(parkingId, 0.0);
        }
        complet.putAll(brut);
        return complet;
    }

    // ==================================================================
    //  3. DUREE MOYENNE DES SESSIONS CLOTUREES
    // ==================================================================

    /** Duree moyenne en minutes des sessions TERMINE (0.0 si aucune session cloturee). */
    public double dureeMoyenneMinutes(List<Stationnement> sessions) {
        if (sessions == null) {
            return 0.0;
        }
        return sessions.stream()
                .filter(s -> s.getStatut() == StatutStationnement.TERMINE
                        && s.getDateEntree() != null && s.getDateSortie() != null)
                .mapToLong(s -> Duration.between(s.getDateEntree(), s.getDateSortie()).toMinutes())
                .average()
                .orElse(0.0);
    }

    public double dureeMoyenneHeures(List<Stationnement> sessions) {
        return dureeMoyenneMinutes(sessions) / 60.0;
    }

    // ==================================================================
    //  4. REPARTITION PAR TYPE ET CLASSEMENTS DES PARKINGS
    // ==================================================================

    /** Nombre de places par type : groupingBy(Place::getType, Collectors.counting()). */
    public Map<TypePlace, Long> repartitionPlacesParType(List<Place> places) {
        return places.stream()
                .collect(Collectors.groupingBy(Place::getType, Collectors.counting()));
    }

    /**
     * Classement des parkings par recettes decroissantes (Comparator + reversed),
     * departage par identifiant croissant.
     */
    public List<Parking> classementParkingsParRecettes(List<Parking> parkings,
                                                        List<Stationnement> sessions,
                                                        List<Place> places) {
        Map<Integer, Double> recettes = recettesParParking(sessions, places);
        Comparator<Parking> parRecettes = Comparator
                .comparingDouble((Parking p) -> recettes.getOrDefault(p.getId(), 0.0))
                .reversed()
                .thenComparingInt(Parking::getId);

        return parkings.stream()
                .sorted(parRecettes)
                .toList();
    }

    /** Classement des parkings par taux d'occupation actuel decroissant. */
    public List<Parking> classementParkingsParOccupation(List<Parking> parkings, List<Place> places) {
        Map<Integer, List<Place>> placesParParking = places.stream()
                .collect(Collectors.groupingBy(Place::getParkingId));

        Comparator<Parking> parOccupation = Comparator
                .comparingDouble((Parking p) -> tauxOccupation(
                        placesParParking.getOrDefault(p.getId(), List.of())))
                .reversed()
                .thenComparingInt(Parking::getId);

        return parkings.stream()
                .sorted(parOccupation)
                .toList();
    }

    // ==================================================================
    //  METHODES DE FACADE POUR LA CONSOLE (lecture via les DAO)
    // ==================================================================

    public double tauxOccupationParking(int parkingId) throws SQLException {
        return tauxOccupation(placeDAO.findByParking(parkingId));
    }

    public double tauxOccupationParkingUtilisables(int parkingId) throws SQLException {
        return tauxOccupationPlacesUtilisables(placeDAO.findByParking(parkingId));
    }

    public double tauxOccupationGlobal() throws SQLException {
        return tauxOccupation(placeDAO.findAll());
    }

    public double recettesTotales() throws SQLException {
        return calculerRecettes(stationnementDAO.findAll());
    }

    public double recettesParking(int parkingId) throws SQLException {
        return calculerRecettes(stationnementDAO.findByParking(parkingId));
    }

    public double dureeMoyenneMinutesTotale() throws SQLException {
        return dureeMoyenneMinutes(stationnementDAO.findAll());
    }

    public Map<Integer, Double> recettesParParking() throws SQLException {
        return recettesParParking(stationnementDAO.findAll(), placeDAO.findAll());
    }

    public List<Parking> classementParkingsParRecettes() throws SQLException {
        return classementParkingsParRecettes(parkingDAO.findAll(), stationnementDAO.findAll(), placeDAO.findAll());
    }

    public List<Parking> classementParkingsParOccupation() throws SQLException {
        return classementParkingsParOccupation(parkingDAO.findAll(), placeDAO.findAll());
    }

    public Map<TypePlace, Long> repartitionGlobaleParType() throws SQLException {
        return repartitionPlacesParType(placeDAO.findAll());
    }
}
