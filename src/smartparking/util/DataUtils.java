package smartparking.util;

import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Methodes utilitaires generiques et programmation fonctionnelle (Q12).
 */
public final class DataUtils {

    private DataUtils() {
        // Classe utilitaire.
    }

    /**
     * Filtre une liste quelconque grace a une condition (Predicate<T>) (Q12).
     *
     * Signature generique : <T> signifie que la methode accepte une liste de
     * n'importe quel type T (Place, Vehicule, Stationnement...).
     * .toList() (Java 16+) collecte le resultat dans une liste immuable.
     */
    public static <T> List<T> filtrer(List<T> elements, Predicate<T> condition) {
        return elements.stream()
                .filter(condition)
                .toList();
    }

    /**
     * Methode generique complementaire : trie une copie d'une liste selon
     * une cle extraite par une fonction (ex. Place::getNumero).
     * La liste d'origine n'est pas modifiee.
     */
    public static <T, R extends Comparable<R>> List<T> trierPar(List<T> elements,
                                                                 Function<T, R> extracteurCle) {
        return elements.stream()
                .sorted(Comparator.comparing(extracteurCle))
                .toList();
    }
}
