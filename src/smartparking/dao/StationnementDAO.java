package smartparking.dao;

import smartparking.enums.StatutStationnement;
import smartparking.model.Stationnement;
import smartparking.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * DAO JDBC pour la table stationnement.
 */
public class StationnementDAO implements Repository<Stationnement, Integer> {

    private static final String COLONNES =
            "id, vehicule_id, place_id, date_entree, date_sortie, montant, statut";

    private static final String SQL_INSERT =
            "INSERT INTO stationnement (vehicule_id, place_id, date_entree, date_sortie, montant, statut) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";
    private static final String SQL_SELECT_BY_ID =
            "SELECT " + COLONNES + " FROM stationnement WHERE id = ?";
    private static final String SQL_SELECT_ALL =
            "SELECT " + COLONNES + " FROM stationnement ORDER BY date_entree DESC, id DESC";
    private static final String SQL_UPDATE =
            "UPDATE stationnement SET vehicule_id = ?, place_id = ?, date_entree = ?, "
                    + "date_sortie = ?, montant = ?, statut = ? WHERE id = ?";
    private static final String SQL_DELETE =
            "DELETE FROM stationnement WHERE id = ?";
    private static final String SQL_ACTIF_BY_VEHICULE =
            "SELECT " + COLONNES + " FROM stationnement WHERE vehicule_id = ? AND statut = 'ACTIF' LIMIT 1";
    private static final String SQL_ACTIF_BY_PLACE =
            "SELECT " + COLONNES + " FROM stationnement WHERE place_id = ? AND statut = 'ACTIF' LIMIT 1";
    private static final String SQL_BY_VEHICULE =
            "SELECT " + COLONNES + " FROM stationnement WHERE vehicule_id = ? ORDER BY date_entree DESC, id DESC";
    private static final String SQL_BY_PARKING =
            "SELECT s.id, s.vehicule_id, s.place_id, s.date_entree, s.date_sortie, s.montant, s.statut "
                    + "FROM stationnement s JOIN place p ON p.id = s.place_id "
                    + "WHERE p.parking_id = ? ORDER BY s.date_entree DESC, s.id DESC";
    private static final String SQL_COUNT_BY_PLACE =
            "SELECT COUNT(*) FROM stationnement WHERE place_id = ?";
    private static final String SQL_COUNT_BY_VEHICULE =
            "SELECT COUNT(*) FROM stationnement WHERE vehicule_id = ?";
    private static final String SQL_COUNT_BY_PARKING =
            "SELECT COUNT(*) FROM stationnement s JOIN place p ON p.id = s.place_id WHERE p.parking_id = ?";

    @Override
    public void save(Stationnement entity) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            save(entity, c);
        }
    }

    public void save(Stationnement entity, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            fillInsertOrUpdate(ps, entity);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    entity.setId(keys.getInt(1));
                }
            }
        }
    }

    @Override
    public Optional<Stationnement> findById(Integer id) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findById(id, c);
        }
    }

    public Optional<Stationnement> findById(Integer id, Connection c) throws SQLException {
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

    @Override
    public List<Stationnement> findAll() throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findAll(c);
        }
    }

    public List<Stationnement> findAll(Connection c) throws SQLException {
        return queryList(SQL_SELECT_ALL, c);
    }

    public List<Stationnement> findByVehicule(int vehiculeId) throws SQLException {
        List<Stationnement> liste = new ArrayList<>();
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SQL_BY_VEHICULE)) {
            ps.setInt(1, vehiculeId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    liste.add(mapRow(rs));
                }
            }
        }
        return liste;
    }

    public List<Stationnement> findByParking(int parkingId) throws SQLException {
        List<Stationnement> liste = new ArrayList<>();
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SQL_BY_PARKING)) {
            ps.setInt(1, parkingId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    liste.add(mapRow(rs));
                }
            }
        }
        return liste;
    }

    public Optional<Stationnement> findActifByVehicule(int vehiculeId) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findActifByVehicule(vehiculeId, c);
        }
    }

    public Optional<Stationnement> findActifByVehicule(int vehiculeId, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_ACTIF_BY_VEHICULE)) {
            ps.setInt(1, vehiculeId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    public Optional<Stationnement> findActifByPlace(int placeId, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_ACTIF_BY_PLACE)) {
            ps.setInt(1, placeId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    public int countByPlace(int placeId) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SQL_COUNT_BY_PLACE)) {
            ps.setInt(1, placeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public int countByVehicule(int vehiculeId) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SQL_COUNT_BY_VEHICULE)) {
            ps.setInt(1, vehiculeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public int countByParking(int parkingId) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SQL_COUNT_BY_PARKING)) {
            ps.setInt(1, parkingId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    @Override
    public void update(Stationnement entity) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            update(entity, c);
        }
    }

    public void update(Stationnement entity, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_UPDATE)) {
            fillInsertOrUpdate(ps, entity);
            ps.setInt(7, entity.getId());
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

    private List<Stationnement> queryList(String sql, Connection c) throws SQLException {
        List<Stationnement> liste = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                liste.add(mapRow(rs));
            }
        }
        return liste;
    }

    private void fillInsertOrUpdate(PreparedStatement ps, Stationnement s) throws SQLException {
        ps.setInt(1, s.getVehiculeId());
        ps.setInt(2, s.getPlaceId());
        ps.setTimestamp(3, Timestamp.valueOf(s.getDateEntree()));
        if (s.getDateSortie() == null) {
            ps.setNull(4, Types.TIMESTAMP);
        } else {
            ps.setTimestamp(4, Timestamp.valueOf(s.getDateSortie()));
        }
        if (s.getMontant() == null) {
            ps.setNull(5, Types.DECIMAL);
        } else {
            ps.setDouble(5, s.getMontant());
        }
        ps.setString(6, s.getStatut().name());
    }

    private Stationnement mapRow(ResultSet rs) throws SQLException {
        Timestamp tsSortie = rs.getTimestamp("date_sortie");
        LocalDateTime dateSortie = (tsSortie == null) ? null : tsSortie.toLocalDateTime();

        // getDouble retourne 0.0 pour un SQL NULL : on verifie rs.wasNull()
        double m = rs.getDouble("montant");
        Double montant = rs.wasNull() ? null : m;

        return new Stationnement(
                rs.getInt("id"),
                rs.getInt("vehicule_id"),
                rs.getInt("place_id"),
                rs.getTimestamp("date_entree").toLocalDateTime(),
                dateSortie,
                montant,
                StatutStationnement.valueOf(rs.getString("statut")));
    }
}
