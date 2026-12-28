package smartparking.dao;

import smartparking.enums.TypeVehicule;
import smartparking.model.Vehicule;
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
 * DAO JDBC pour la table vehicule.
 */
public class VehiculeDAO implements Repository<Vehicule, Integer> {

    private static final String SQL_INSERT =
            "INSERT INTO vehicule (immatriculation, proprietaire, type, autorisation_pmr) VALUES (?, ?, ?, ?)";
    private static final String SQL_SELECT_BY_ID =
            "SELECT id, immatriculation, proprietaire, type, autorisation_pmr FROM vehicule WHERE id = ?";
    private static final String SQL_SELECT_ALL =
            "SELECT id, immatriculation, proprietaire, type, autorisation_pmr FROM vehicule ORDER BY id";
    private static final String SQL_UPDATE =
            "UPDATE vehicule SET immatriculation = ?, proprietaire = ?, type = ?, autorisation_pmr = ? WHERE id = ?";
    private static final String SQL_DELETE =
            "DELETE FROM vehicule WHERE id = ?";
    private static final String SQL_BY_IMMAT =
            "SELECT id, immatriculation, proprietaire, type, autorisation_pmr FROM vehicule WHERE immatriculation = ?";
    private static final String SQL_LOCK_BY_ID =
            "SELECT id, immatriculation, proprietaire, type, autorisation_pmr FROM vehicule WHERE id = ? FOR UPDATE";
    private static final String SQL_LOCK_BY_IMMAT =
            "SELECT id, immatriculation, proprietaire, type, autorisation_pmr FROM vehicule WHERE immatriculation = ? FOR UPDATE";

    @Override
    public void save(Vehicule entity) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            save(entity, c);
        }
    }

    public void save(Vehicule entity, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, entity.getImmatriculation());
            ps.setString(2, entity.getProprietaire());
            ps.setString(3, entity.getType().name());
            ps.setBoolean(4, entity.isAutorisationPmr());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    entity.setId(keys.getInt(1));
                }
            }
        }
    }

    @Override
    public Optional<Vehicule> findById(Integer id) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findById(id, c);
        }
    }

    public Optional<Vehicule> findById(Integer id, Connection c) throws SQLException {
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

    public Optional<Vehicule> findByImmatriculation(String immatriculation) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findByImmatriculation(immatriculation, c);
        }
    }

    public Optional<Vehicule> findByImmatriculation(String immatriculation, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_BY_IMMAT)) {
            ps.setString(1, immatriculation);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Verrouille la ligne du vehicule jusqu'au commit/rollback.
     * Empeche deux transactions (meme sur deux parkings differents ou deux
     * processus differents) de creer deux sessions ACTIF pour ce vehicule.
     */
    public Optional<Vehicule> lockById(int id, Connection c) throws SQLException {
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

    /**
     * Verrouille directement la ligne du vehicule par immatriculation (index UNIQUE).
     */
    public Optional<Vehicule> lockByImmatriculation(String immatriculation, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_LOCK_BY_IMMAT)) {
            ps.setString(1, immatriculation);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public List<Vehicule> findAll() throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findAll(c);
        }
    }

    public List<Vehicule> findAll(Connection c) throws SQLException {
        List<Vehicule> vehicules = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(SQL_SELECT_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                vehicules.add(mapRow(rs));
            }
        }
        return vehicules;
    }

    @Override
    public void update(Vehicule entity) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            update(entity, c);
        }
    }

    public void update(Vehicule entity, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_UPDATE)) {
            ps.setString(1, entity.getImmatriculation());
            ps.setString(2, entity.getProprietaire());
            ps.setString(3, entity.getType().name());
            ps.setBoolean(4, entity.isAutorisationPmr());
            ps.setInt(5, entity.getId());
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

    private Vehicule mapRow(ResultSet rs) throws SQLException {
        return new Vehicule(
                rs.getInt("id"),
                rs.getString("immatriculation"),
                rs.getString("proprietaire"),
                TypeVehicule.valueOf(rs.getString("type")),
                rs.getBoolean("autorisation_pmr"));
    }
}
