package smartparking.exception;

/**
 * Levee lorsque l'immatriculation saisie n'existe pas dans la base (Q9, T02).
 */
public class VehiculeIntrouvableException extends SmartParkingException {

    public VehiculeIntrouvableException(String message) {
        super(message);
    }

    public VehiculeIntrouvableException(String message, Throwable cause) {
        super(message, cause);
    }
}
