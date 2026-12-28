package smartparking.exception;

/**
 * Levee lorsqu'aucune place compatible et libre n'est disponible,
 * ou lorsqu'une place demandee explicitement est occupee, hors service
 * ou incompatible avec le vehicule (Q9, Q10, T04, T07).
 */
public class PlaceIndisponibleException extends SmartParkingException {

    public PlaceIndisponibleException(String message) {
        super(message);
    }

    public PlaceIndisponibleException(String message, Throwable cause) {
        super(message, cause);
    }
}
