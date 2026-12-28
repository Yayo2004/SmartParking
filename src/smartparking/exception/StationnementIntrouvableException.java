package smartparking.exception;

/**
 * Levee lorsqu'on demande la sortie d'un vehicule qui n'a aucune
 * session de stationnement active (Q9, T06).
 */
public class StationnementIntrouvableException extends SmartParkingException {

    public StationnementIntrouvableException(String message) {
        super(message);
    }

    public StationnementIntrouvableException(String message, Throwable cause) {
        super(message, cause);
    }
}
