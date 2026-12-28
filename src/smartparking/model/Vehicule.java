package smartparking.model;

import smartparking.enums.TypeVehicule;

/**
 * Entite Vehicule (Q1).
 * L'immatriculation est unique. Un vehicule peut etre associe a plusieurs
 * Stationnements dans l'historique (0..*), mais un seul actif a la fois.
 */
public class Vehicule {
    private int id;
    private String immatriculation;
    private String proprietaire;
    private TypeVehicule type;
    private boolean autorisationPmr;

    public Vehicule() {
    }

    public Vehicule(String immatriculation, String proprietaire, TypeVehicule type, boolean autorisationPmr) {
        this.immatriculation = immatriculation;
        this.proprietaire = proprietaire;
        this.type = type;
        this.autorisationPmr = autorisationPmr;
    }

    public Vehicule(int id, String immatriculation, String proprietaire, TypeVehicule type, boolean autorisationPmr) {
        this.id = id;
        this.immatriculation = immatriculation;
        this.proprietaire = proprietaire;
        this.type = type;
        this.autorisationPmr = autorisationPmr;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getImmatriculation() {
        return immatriculation;
    }

    public void setImmatriculation(String immatriculation) {
        this.immatriculation = immatriculation;
    }

    public String getProprietaire() {
        return proprietaire;
    }

    public void setProprietaire(String proprietaire) {
        this.proprietaire = proprietaire;
    }

    public TypeVehicule getType() {
        return type;
    }

    public void setType(TypeVehicule type) {
        this.type = type;
    }

    public boolean isAutorisationPmr() {
        return autorisationPmr;
    }

    public void setAutorisationPmr(boolean autorisationPmr) {
        this.autorisationPmr = autorisationPmr;
    }

    @Override
    public String toString() {
        return String.format("Vehicule{id=%d, immatriculation='%s', proprietaire='%s', type=%s, autorisationPmr=%s}",
                id, immatriculation, proprietaire, type, autorisationPmr);
    }
}
