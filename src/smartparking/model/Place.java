package smartparking.model;

import smartparking.enums.EtatPlace;
import smartparking.enums.TypePlace;

/**
 * Entite Place (Q1).
 * Une place appartient a exactement un Parking (parkingId).
 * Le couple (parkingId, numero) est unique.
 */
public class Place {
    private int id;
    private String numero;
    private TypePlace type;
    private EtatPlace etat;
    private int parkingId;

    public Place() {
    }

    public Place(String numero, TypePlace type, EtatPlace etat, int parkingId) {
        this.numero = numero;
        this.type = type;
        this.etat = etat;
        this.parkingId = parkingId;
    }

    public Place(int id, String numero, TypePlace type, EtatPlace etat, int parkingId) {
        this.id = id;
        this.numero = numero;
        this.type = type;
        this.etat = etat;
        this.parkingId = parkingId;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getNumero() {
        return numero;
    }

    public void setNumero(String numero) {
        this.numero = numero;
    }

    public TypePlace getType() {
        return type;
    }

    public void setType(TypePlace type) {
        this.type = type;
    }

    public EtatPlace getEtat() {
        return etat;
    }

    public void setEtat(EtatPlace etat) {
        this.etat = etat;
    }

    public int getParkingId() {
        return parkingId;
    }

    public void setParkingId(int parkingId) {
        this.parkingId = parkingId;
    }

    @Override
    public String toString() {
        return String.format("Place{id=%d, numero='%s', type=%s, etat=%s, parkingId=%d}",
                id, numero, type, etat, parkingId);
    }
}
