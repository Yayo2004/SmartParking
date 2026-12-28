package smartparking.enums;

/**
 * Etats possibles d'une place (Q2).
 * OCCUPEE implique l'existence d'une session de stationnement ACTIF.
 */
public enum EtatPlace {
    LIBRE,
    OCCUPEE,
    HORS_SERVICE
}
