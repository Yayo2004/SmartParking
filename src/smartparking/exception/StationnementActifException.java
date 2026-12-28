package smartparking.exception;

/**
 * Levee lorsqu'on tente une entree pour un vehicule qui possede deja
 * une session de stationnement active (Q9, T03 - double entree).
 */
public class StationnementActifException extends SmartParkingException {

    public StationnementActifException(String message) {
        super(message);
    }

    public StationnementActifException(String message, Throwable cause) {
        super(message, cause);
    }
}
