package smartparking.model;

import smartparking.enums.StatutStationnement;
import java.time.LocalDateTime;

/**
 * Entite Stationnement (Q1) : represente une session de stationnement.
 * Un stationnement concerne exactement 1 Vehicule (vehiculeId) et 1 Place (placeId).
 *
 * Remarque sur Double montant (objet, donc nullable) :
 * pendant une session ACTIF, aucun montant n'est encore facture -> null.
 * A la sortie, le montant est calcule et stocke (DECIMAL(10,2) en SQL).
 */
public class Stationnement {
    private int id;
    private int vehiculeId;
    private int placeId;
    private LocalDateTime dateEntree;
    private LocalDateTime dateSortie;
    private Double montant;
    private StatutStationnement statut;

    public Stationnement() {
    }

    public Stationnement(int vehiculeId, int placeId, LocalDateTime dateEntree) {
        this.vehiculeId = vehiculeId;
        this.placeId = placeId;
        this.dateEntree = dateEntree;
        this.statut = StatutStationnement.ACTIF;
    }

    public Stationnement(int id, int vehiculeId, int placeId, LocalDateTime dateEntree,
                         LocalDateTime dateSortie, Double montant, StatutStationnement statut) {
        this.id = id;
        this.vehiculeId = vehiculeId;
        this.placeId = placeId;
        this.dateEntree = dateEntree;
        this.dateSortie = dateSortie;
        this.montant = montant;
        this.statut = statut;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getVehiculeId() {
        return vehiculeId;
    }

    public void setVehiculeId(int vehiculeId) {
        this.vehiculeId = vehiculeId;
    }

    public int getPlaceId() {
        return placeId;
    }

    public void setPlaceId(int placeId) {
        this.placeId = placeId;
    }

    public LocalDateTime getDateEntree() {
        return dateEntree;
    }

    public void setDateEntree(LocalDateTime dateEntree) {
        this.dateEntree = dateEntree;
    }

    public LocalDateTime getDateSortie() {
        return dateSortie;
    }

    public void setDateSortie(LocalDateTime dateSortie) {
        this.dateSortie = dateSortie;
    }

    public Double getMontant() {
        return montant;
    }

    public void setMontant(Double montant) {
        this.montant = montant;
    }

    public StatutStationnement getStatut() {
        return statut;
    }

    public void setStatut(StatutStationnement statut) {
        this.statut = statut;
    }

    @Override
    public String toString() {
        return String.format(
                "Stationnement{id=%d, vehiculeId=%d, placeId=%d, entree=%s, sortie=%s, montant=%s, statut=%s}",
                id, vehiculeId, placeId, dateEntree, dateSortie,
                montant == null ? "-" : String.format("%.2f DH", montant), statut);
    }
}
