package smartparking.dao;

import smartparking.model.Parking;
import smartparking.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * DAO JDBC pour la table parking.
 * Chaque methode CRUD classique gere sa propre connexion (auto-commit).
 * Les surcharges acceptant une Connection permettent au Service d'executer
 * plusieurs DAO dans une seule transaction (commit / rollback communs).
 */
public class ParkingDAO implements Repository<Parking, Integer> {

    private static final String SQL_INSERT =
            "INSERT INTO parking (nom, adresse, capacite) VALUES (?, ?, ?)";
    private static final String SQL_SELECT_BY_ID =
            "SELECT id, nom, adresse, capacite FROM parking WHERE id = ?";
    private static final String SQL_SELECT_ALL =
            "SELECT id, nom, adresse, capacite FROM parking ORDER BY id";
    private static final String SQL_UPDATE =
            "UPDATE parking SET nom = ?, adresse = ?, capacite = ? WHERE id = ?";
    private static final String SQL_DELETE =
            "DELETE FROM parking WHERE id = ?";
    private static final String SQL_LOCK_BY_ID =
            "SELECT id, nom, adresse, capacite FROM parking WHERE id = ? FOR UPDATE";

    @Override
    public void save(Parking entity) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            save(entity, c);
        }
    }

    public void save(Parking entity, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, entity.getNom());
            ps.setString(2, entity.getAdresse());
            ps.setInt(3, entity.getCapacite());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    entity.setId(keys.getInt(1));
                }
            }
        }
    }

    @Override
    public Optional<Parking> findById(Integer id) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findById(id, c);
        }
    }

    public Optional<Parking> findById(Integer id, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_SELECT_BY_ID)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Verrouille la ligne du parking (SELECT ... FOR UPDATE) jusqu'a la fin
     * de la transaction courante. Sert de verrou logique de parking pour
     * serialiser toutes les entrees/sorties de ce parking, meme entre
     * plusieurs processus (JVM) differents connectes au meme MySQL.
     */
    public Optional<Parking> lockById(int id, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_LOCK_BY_ID)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public List<Parking> findAll() throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findAll(c);
        }
    }

    public List<Parking> findAll(Connection c) throws SQLException {
        List<Parking> parkings = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(SQL_SELECT_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                parkings.add(mapRow(rs));
            }
        }
        return parkings;
    }

    @Override
    public void update(Parking entity) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            update(entity, c);
        }
    }

    public void update(Parking entity, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_UPDATE)) {
            ps.setString(1, entity.getNom());
            ps.setString(2, entity.getAdresse());
            ps.setInt(3, entity.getCapacite());
            ps.setInt(4, entity.getId());
            ps.executeUpdate();
        }
    }

    @Override
    public void delete(Integer id) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            delete(id, c);
        }
    }

    public void delete(Integer id, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_DELETE)) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    private Parking mapRow(ResultSet rs) throws SQLException {
        return new Parking(
                rs.getInt("id"),
                rs.getString("nom"),
                rs.getString("adresse"),
                rs.getInt("capacite"));
    }
}
