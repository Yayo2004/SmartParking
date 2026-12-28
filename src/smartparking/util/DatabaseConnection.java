package smartparking.util;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Fabrique de connexions JDBC vers MySQL (Q6).
 *
 * La configuration n'est PAS codee en dur dans les classes metier :
 * elle est lue dans le fichier externe "db.properties" (dossier courant,
 * ou classpath en secours). Les variables d'environnement DB_URL, DB_USER
 * et DB_PASSWORD peuvent surcharger ces valeurs.
 *
 * Chaque appel a getConnection() retourne une NOUVELLE connexion physique :
 * c'est l'appelant (DAO ou Service) qui la ferme avec try-with-resources,
 * et le Service qui gere setAutoCommit(false) / commit() / rollback().
 */
public final class DatabaseConnection {
    private static final String FICHIER_CONFIG = "db.properties";

    private static final String URL_DEFAUT =
            "jdbc:mysql://localhost:3306/smartparking?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true";

    private static Properties config;

    private DatabaseConnection() {
        // Classe utilitaire : pas d'instanciation.
    }

    private static synchronized Properties chargerConfiguration() {
        if (config != null) {
            return config;
        }
        Properties p = new Properties();
        p.setProperty("db.url", URL_DEFAUT);
        p.setProperty("db.user", "root");
        p.setProperty("db.password", "");

        boolean charge = false;
        try (FileInputStream in = new FileInputStream(FICHIER_CONFIG)) {
            p.load(in);
            charge = true;
        } catch (IOException ignore) {
            // On tente alors le chargement depuis le classpath.
        }

        if (!charge) {
            try (InputStream in = DatabaseConnection.class.getResourceAsStream("/" + FICHIER_CONFIG)) {
                if (in != null) {
                    p.load(in);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Impossible de lire db.properties", e);
            }
        }

        // Surcharge par variables d'environnement si definies
        p.setProperty("db.url", valeurEnv("DB_URL", p.getProperty("db.url")));
        p.setProperty("db.user", valeurEnv("DB_USER", p.getProperty("db.user")));
        p.setProperty("db.password", valeurEnv("DB_PASSWORD", p.getProperty("db.password")));

        config = p;
        return config;
    }

    private static String valeurEnv(String cle, String valeurParDefaut) {
        String v = System.getenv(cle);
        return (v != null && !v.isBlank()) ? v : valeurParDefaut;
    }

    public static Connection getConnection() throws SQLException {
        Properties p = chargerConfiguration();
        return DriverManager.getConnection(
                p.getProperty("db.url"),
                p.getProperty("db.user"),
                p.getProperty("db.password"));
    }

    /** Petit utilitaire pour verifier la configuration de la base. */
    public static void main(String[] args) {
        try (Connection c = getConnection()) {
            System.out.println("[OK] Connexion JDBC reussie.");
            System.out.println("Base courante : " + c.getCatalog());
            System.out.println("SGBD          : " + c.getMetaData().getDatabaseProductName()
                    + " " + c.getMetaData().getDatabaseProductVersion());
        } catch (SQLException e) {
            System.err.println("[ERREUR SQL] Impossible de se connecter : " + e.getMessage());
            System.err.println("Verifiez que MySQL80 est demarre, que la base 'smartparking' existe");
            System.err.println("et que le fichier db.properties contient le bon mot de passe.");
            System.exit(1);
        }
    }
}
