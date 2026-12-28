package smartparking.dao;

import smartparking.enums.EtatPlace;
import smartparking.enums.TypePlace;
import smartparking.model.Place;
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
 * DAO JDBC pour la table place.
 */
public class PlaceDAO implements Repository<Place, Integer> {

    private static final String SQL_INSERT =
            "INSERT INTO place (numero, type, etat, parking_id) VALUES (?, ?, ?, ?)";
    private static final String SQL_SELECT_BY_ID =
            "SELECT id, numero, type, etat, parking_id FROM place WHERE id = ?";
    private static final String SQL_SELECT_ALL =
            "SELECT id, numero, type, etat, parking_id FROM place ORDER BY parking_id, numero";
    private static final String SQL_UPDATE =
            "UPDATE place SET numero = ?, type = ?, etat = ?, parking_id = ? WHERE id = ?";
    private static final String SQL_DELETE =
            "DELETE FROM place WHERE id = ?";
    private static final String SQL_BY_PARKING =
            "SELECT id, numero, type, etat, parking_id FROM place WHERE parking_id = ? ORDER BY numero";
    private static final String SQL_LIBRES_BY_PARKING =
            "SELECT id, numero, type, etat, parking_id FROM place WHERE parking_id = ? AND etat = 'LIBRE' ORDER BY numero";
    private static final String SQL_BY_PARKING_AND_NUMERO =
            "SELECT id, numero, type, etat, parking_id FROM place WHERE parking_id = ? AND numero = ?";
    private static final String SQL_COUNT_BY_PARKING =
            "SELECT COUNT(*) FROM place WHERE parking_id = ?";

    @Override
    public void save(Place entity) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            save(entity, c);
        }
    }

    public void save(Place entity, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, entity.getNumero());
            ps.setString(2, entity.getType().name());
            ps.setString(3, entity.getEtat().name());
            ps.setInt(4, entity.getParkingId());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    entity.setId(keys.getInt(1));
                }
            }
        }
    }

    @Override
    public Optional<Place> findById(Integer id) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findById(id, c);
        }
    }

    public Optional<Place> findById(Integer id, Connection c) throws SQLException {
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
    public List<Place> findAll() throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findAll(c);
        }
    }

    public List<Place> findAll(Connection c) throws SQLException {
        List<Place> places = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(SQL_SELECT_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                places.add(mapRow(rs));
            }
        }
        return places;
    }

    public List<Place> findByParking(int parkingId) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findByParking(parkingId, c);
        }
    }

    public List<Place> findByParking(int parkingId, Connection c) throws SQLException {
        List<Place> places = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(SQL_BY_PARKING)) {
            ps.setInt(1, parkingId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    places.add(mapRow(rs));
                }
            }
        }
        return places;
    }

    /**
     * Retourne les places LIBRE du parking.
     * Appele dans la transaction d'entree apres verrouillage de la ligne parking :
     * aucune autre entree concurrente sur ce parking ne peut modifier ces places
     * avant le commit/rollback.
     */
    public List<Place> findLibresByParking(int parkingId, Connection c) throws SQLException {
        List<Place> places = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(SQL_LIBRES_BY_PARKING)) {
            ps.setInt(1, parkingId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    places.add(mapRow(rs));
                }
            }
        }
        return places;
    }

    public Optional<Place> findByNumero(int parkingId, String numero) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return findByNumero(parkingId, numero, c);
        }
    }

    public Optional<Place> findByNumero(int parkingId, String numero, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_BY_PARKING_AND_NUMERO)) {
            ps.setInt(1, parkingId);
            ps.setString(2, numero);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    public int countByParking(int parkingId) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            return countByParking(parkingId, c);
        }
    }

    public int countByParking(int parkingId, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_COUNT_BY_PARKING)) {
            ps.setInt(1, parkingId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }
        return 0;
    }

    @Override
    public void update(Place entity) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection()) {
            update(entity, c);
        }
    }

    public void update(Place entity, Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_UPDATE)) {
            ps.setString(1, entity.getNumero());
            ps.setString(2, entity.getType().name());
            ps.setString(3, entity.getEtat().name());
            ps.setInt(4, entity.getParkingId());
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

    private Place mapRow(ResultSet rs) throws SQLException {
        return new Place(
                rs.getInt("id"),
                rs.getString("numero"),
                TypePlace.valueOf(rs.getString("type")),
                EtatPlace.valueOf(rs.getString("etat")),
                rs.getInt("parking_id"));
    }
}
