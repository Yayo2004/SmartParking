-- =====================================================================
-- SmartParking Connect - Script 1/2 : Creation de la base et des tables
-- SGBD : MySQL 8.0+ (moteur InnoDB pour les transactions et verrous)
-- A executer avec : mysql -u root -p < sql/01_schema.sql
-- =====================================================================

CREATE DATABASE IF NOT EXISTS smartparking
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE smartparking;

-- Suppression dans l'ordre inverse des cles etrangeres
DROP TABLE IF EXISTS stationnement;
DROP TABLE IF EXISTS vehicule;
DROP TABLE IF EXISTS place;
DROP TABLE IF EXISTS parking;

-- ---------------------------------------------------------------------
-- Table PARKING
-- ---------------------------------------------------------------------
CREATE TABLE parking (
    id        INT          NOT NULL AUTO_INCREMENT,
    nom       VARCHAR(100) NOT NULL,
    adresse   VARCHAR(255) NOT NULL,
    capacite  INT          NOT NULL,
    CONSTRAINT pk_parking PRIMARY KEY (id),
    CONSTRAINT chk_parking_capacite CHECK (capacite > 0)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------
-- Table PLACE
-- Un numero de place est unique a l'interieur d'un meme parking.
-- ---------------------------------------------------------------------
CREATE TABLE place (
    id         INT         NOT NULL AUTO_INCREMENT,
    numero     VARCHAR(20) NOT NULL,
    type       VARCHAR(20) NOT NULL,
    etat       VARCHAR(20) NOT NULL DEFAULT 'LIBRE',
    parking_id INT         NOT NULL,
    CONSTRAINT pk_place PRIMARY KEY (id),
    CONSTRAINT uq_place_parking_numero UNIQUE (parking_id, numero),
    CONSTRAINT fk_place_parking FOREIGN KEY (parking_id)
        REFERENCES parking (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_place_type CHECK (type IN ('STANDARD', 'ELECTRIQUE', 'PMR')),
    CONSTRAINT chk_place_etat CHECK (etat IN ('LIBRE', 'OCCUPEE', 'HORS_SERVICE'))
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------
-- Table VEHICULE
-- ---------------------------------------------------------------------
CREATE TABLE vehicule (
    id                INT          NOT NULL AUTO_INCREMENT,
    immatriculation   VARCHAR(30)  NOT NULL,
    proprietaire      VARCHAR(100) NOT NULL,
    type              VARCHAR(20)  NOT NULL,
    autorisation_pmr  BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT pk_vehicule PRIMARY KEY (id),
    CONSTRAINT uq_vehicule_immatriculation UNIQUE (immatriculation),
    CONSTRAINT chk_vehicule_type CHECK (type IN ('ELECTRIQUE', 'NON_ELECTRIQUE'))
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------
-- Table STATIONNEMENT
-- Historique conserve : les cles etrangeres utilisent ON DELETE RESTRICT.
-- La regle "une seule session ACTIF par vehicule" et "une seule session
-- ACTIF par place" est aussi garantie par les services (transactions +
-- verrous SELECT ... FOR UPDATE).
-- ---------------------------------------------------------------------
CREATE TABLE stationnement (
    id          INT           NOT NULL AUTO_INCREMENT,
    vehicule_id INT           NOT NULL,
    place_id    INT           NOT NULL,
    date_entree DATETIME      NOT NULL,
    date_sortie DATETIME      NULL,
    montant     DECIMAL(10,2) NULL,
    statut      VARCHAR(20)   NOT NULL DEFAULT 'ACTIF',
    CONSTRAINT pk_stationnement PRIMARY KEY (id),
    CONSTRAINT fk_stat_vehicule FOREIGN KEY (vehicule_id)
        REFERENCES vehicule (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_stat_place FOREIGN KEY (place_id)
        REFERENCES place (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_stat_dates CHECK (date_sortie IS NULL OR date_sortie > date_entree),
    CONSTRAINT chk_stat_montant CHECK (montant IS NULL OR montant >= 0),
    CONSTRAINT chk_stat_statut CHECK (
        (statut = 'ACTIF' AND date_sortie IS NULL)
        OR (statut = 'TERMINE' AND date_sortie IS NOT NULL)
    )
) ENGINE = InnoDB;

-- Index utiles pour les recherches frequentes
CREATE INDEX idx_place_parking_etat ON place (parking_id, etat);
CREATE INDEX idx_stat_vehicule_statut ON stationnement (vehicule_id, statut);
CREATE INDEX idx_stat_place_statut ON stationnement (place_id, statut);
CREATE INDEX idx_stat_statut ON stationnement (statut);
