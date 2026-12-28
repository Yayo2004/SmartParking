package smartparking.model;

/**
 * Entite Parking (Q1).
 * Represente un parking urbain possedant au maximum "capacite" places.
 * La composition avec Place (1 ---- 0..* dans l'UML, obligatoirement 1 cote Parking)
 * signifie qu'une place appartient a un seul parking.
 */
public class Parking {
    private int id;
    private String nom;
    private String adresse;
    private int capacite;

    public Parking() {
    }

    public Parking(String nom, String adresse, int capacite) {
        this.nom = nom;
        this.adresse = adresse;
        this.capacite = capacite;
    }

    public Parking(int id, String nom, String adresse, int capacite) {
        this.id = id;
        this.nom = nom;
        this.adresse = adresse;
        this.capacite = capacite;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getAdresse() {
        return adresse;
    }

    public void setAdresse(String adresse) {
        this.adresse = adresse;
    }

    public int getCapacite() {
        return capacite;
    }

    public void setCapacite(int capacite) {
        this.capacite = capacite;
    }

    @Override
    public String toString() {
        return String.format("Parking{id=%d, nom='%s', adresse='%s', capacite=%d}",
                id, nom, adresse, capacite);
    }
}
