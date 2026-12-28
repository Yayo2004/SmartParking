package smartparking.exception;

/**
 * Super-classe commune des exceptions metier.
 * Permet a l'interface console de distinguer facilement :
 *   - les erreurs metier (catch SmartParkingException) : message clair utilisateur ;
 *   - les erreurs techniques (catch SQLException) : affichage detaille sans masquage.
 */
public abstract class SmartParkingException extends Exception {

    public SmartParkingException(String message) {
        super(message);
    }

    public SmartParkingException(String message, Throwable cause) {
        super(message, cause);
    }
}
