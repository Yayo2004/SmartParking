package smartparking.service;

import smartparking.dao.StationnementDAO;
import smartparking.dao.VehiculeDAO;
import smartparking.enums.TypeVehicule;
import smartparking.exception.OperationInvalideException;
import smartparking.exception.VehiculeIntrouvableException;
import smartparking.model.Vehicule;
import smartparking.util.DataUtils;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;

/**
 * Service metier dedie aux vehicules (CRUD + filtre des vehicules electriques).
 */
public class VehiculeService {
    private final VehiculeDAO vehiculeDAO;
    private final StationnementDAO stationnementDAO;

    public VehiculeService() {
        this(new VehiculeDAO(), new StationnementDAO());
    }

    public VehiculeService(VehiculeDAO vehiculeDAO, StationnementDAO stationnementDAO) {
        this.vehiculeDAO = vehiculeDAO;
        this.stationnementDAO = stationnementDAO;
    }

    public Vehicule ajouterVehicule(Vehicule v) throws OperationInvalideException, SQLException {
        valider(v);
        String immat = normaliserImmat(v.getImmatriculation());
        if (vehiculeDAO.findByImmatriculation(immat).isPresent()) {
            throw new OperationInvalideException("L'immatriculation '" + immat + "' existe deja.");
        }
        try {
            v.setImmatriculation(immat);
            vehiculeDAO.save(v);
            return v;
        } catch (SQLIntegrityConstraintViolationException e) {
            throw new OperationInvalideException("Immatriculation deja utilisee : " + immat);
        }
    }

    public List<Vehicule> listerVehicules() throws SQLException {
        return vehiculeDAO.findAll();
    }

    /**
     * Q13 : filtrage fonctionnel des vehicules electriques via DataUtils.filtrer.
     */
    public List<Vehicule> listerVehiculesElectriques() throws SQLException {
        List<Vehicule> tous = vehiculeDAO.findAll();
        return DataUtils.filtrer(tous, v -> v.getType() == TypeVehicule.ELECTRIQUE);
    }

    public Vehicule obtenirParImmatriculation(String immatriculation)
            throws VehiculeIntrouvableException, SQLException {
        if (immatriculation == null || immatriculation.isBlank()) {
            throw new VehiculeIntrouvableException("L'immatriculation saisie est vide.");
        }
        return vehiculeDAO.findByImmatriculation(normaliserImmat(immatriculation))
                .orElseThrow(() -> new VehiculeIntrouvableException(
                        "Aucun vehicule trouve pour l'immatriculation '" + immatriculation + "'."));
    }

    public void modifierVehicule(int id, String nouvelleImmat, String nouveauProprietaire,
                                 TypeVehicule nouveauType, boolean autorisationPmr)
            throws OperationInvalideException, SQLException {
        Vehicule existant = vehiculeDAO.findById(id)
                .orElseThrow(() -> new OperationInvalideException("Vehicule introuvable (id = " + id + ")."));
        Vehicule maj = new Vehicule(id, nouvelleImmat, nouveauProprietaire, nouveauType, autorisationPmr);
        valider(maj);
        String immat = normaliserImmat(nouvelleImmat);
        if (vehiculeDAO.findByImmatriculation(immat)
                .filter(v -> v.getId() != id).isPresent()) {
            throw new OperationInvalideException("L'immatriculation '" + immat + "' appartient deja a un autre vehicule.");
        }

        // Attention : si le vehicule est actuellement gare, on autorise seulement la mise a jour
        // administrative (le stationnement reference vehicule.id qui ne change pas).
        try {
            existant.setImmatriculation(immat);
            existant.setProprietaire(maj.getProprietaire().trim());
            existant.setType(nouveauType);
            existant.setAutorisationPmr(autorisationPmr);
            vehiculeDAO.update(existant);
        } catch (SQLIntegrityConstraintViolationException e) {
            throw new OperationInvalideException("Conflit d'unicite sur l'immatriculation.");
        }
    }

    public void supprimerVehicule(int id) throws OperationInvalideException, SQLException {
        Vehicule v = vehiculeDAO.findById(id)
                .orElseThrow(() -> new OperationInvalideException("Vehicule introuvable (id = " + id + ")."));
        if (stationnementDAO.findActifByVehicule(id).isPresent()) {
            throw new OperationInvalideException(
                    "Suppression refusee : le vehicule " + v.getImmatriculation() + " est actuellement stationne.");
        }
        if (stationnementDAO.countByVehicule(id) > 0) {
            throw new OperationInvalideException(
                    "Suppression refusee : ce vehicule possede un historique de stationnements.");
        }
        vehiculeDAO.delete(id);
    }

    private void valider(Vehicule v) throws OperationInvalideException {
        if (v == null || v.getImmatriculation() == null || v.getImmatriculation().isBlank()) {
            throw new OperationInvalideException("L'immatriculation est obligatoire.");
        }
        if (v.getProprietaire() == null || v.getProprietaire().isBlank()) {
            throw new OperationInvalideException("Le nom du proprietaire est obligatoire.");
        }
        if (v.getType() == null) {
            throw new OperationInvalideException("Le type du vehicule est obligatoire (ELECTRIQUE ou NON_ELECTRIQUE).");
        }
    }

    private String normaliserImmat(String immat) {
        return immat.trim().toUpperCase();
    }
}
