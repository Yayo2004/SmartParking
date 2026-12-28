package smartparking.enums;

/**
 * Statut d'une session de stationnement (Q2).
 * ACTIF   : le vehicule est actuellement gare (dateSortie == null).
 * TERMINE : le vehicule est sorti (dateSortie et montant renseignes).
 */
public enum StatutStationnement {
    ACTIF,
    TERMINE
}
