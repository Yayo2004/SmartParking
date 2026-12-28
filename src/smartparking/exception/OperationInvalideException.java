package smartparking.exception;

/**
 * Levee pour toute operation ou parametre invalide : capacite <= 0,
 * capacite maximale du parking depassee, numero de place en double,
 * date de sortie non strictement posterieure a la date d'entree, etc.
 * (Q9, regles metier).
 */
public class OperationInvalideException extends SmartParkingException {

    public OperationInvalideException(String message) {
        super(message);
    }

    public OperationInvalideException(String message, Throwable cause) {
        super(message, cause);
    }
}
