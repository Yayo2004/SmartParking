-- =====================================================================
-- SmartParking Connect - Script 2/2 : Donnees de demonstration (Q5, Q17)
-- 2 parkings de 10 places chacun (20 places au total), 8 vehicules,
-- places de types differents (STANDARD, ELECTRIQUE, PMR) et d'etats
-- differents (LIBRE, OCCUPEE, HORS_SERVICE).
-- Ce script est REJOUABLE : il remet la base a l'etat de demonstration.
-- =====================================================================

USE smartparking;

SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE stationnement;
TRUNCATE TABLE vehicule;
TRUNCATE TABLE place;
TRUNCATE TABLE parking;
SET FOREIGN_KEY_CHECKS = 1;

-- ---------------------------------------------------------------------
-- 2 parkings : capacite maximale = 10 places chacun
-- ---------------------------------------------------------------------
INSERT INTO parking (id, nom, adresse, capacite) VALUES
    (1, 'Parking Central Gare', 'Avenue Mohammed V, Casablanca', 10),
    (2, 'Parking Place Administrative', 'Boulevard Zerktouni, Casablanca', 10);

-- ---------------------------------------------------------------------
-- 20 places (10 par parking)
-- Parking 1 : 7 LIBRE, 2 OCCUPEE, 1 HORS_SERVICE  -> taux = 2/10 = 20 %
-- Parking 2 : 8 LIBRE, 1 OCCUPEE, 1 HORS_SERVICE  -> taux = 1/10 = 10 %
-- ---------------------------------------------------------------------
INSERT INTO place (id, numero, type, etat, parking_id) VALUES
    -- Parking 1 (id = 1)
    (1,  'A01', 'STANDARD',    'LIBRE',        1),
    (2,  'A02', 'STANDARD',    'LIBRE',        1),
    (3,  'A03', 'STANDARD',    'OCCUPEE',      1),
    (4,  'A04', 'STANDARD',    'LIBRE',        1),
    (5,  'A05', 'STANDARD',    'HORS_SERVICE', 1),
    (6,  'E01', 'ELECTRIQUE',  'LIBRE',        1),
    (7,  'E02', 'ELECTRIQUE',  'OCCUPEE',      1),
    (8,  'E03', 'ELECTRIQUE',  'LIBRE',        1),
    (9,  'P01', 'PMR',         'LIBRE',        1),
    (10, 'P02', 'PMR',         'LIBRE',        1),
    -- Parking 2 (id = 2)
    (11, 'B01', 'STANDARD',    'OCCUPEE',      2),
    (12, 'B02', 'STANDARD',    'LIBRE',        2),
    (13, 'B03', 'STANDARD',    'LIBRE',        2),
    (14, 'B04', 'STANDARD',    'LIBRE',        2),
    (15, 'B05', 'STANDARD',    'LIBRE',        2),
    (16, 'B06', 'STANDARD',    'LIBRE',        2),
    (17, 'B07', 'STANDARD',    'HORS_SERVICE', 2),
    (18, 'E01', 'ELECTRIQUE',  'LIBRE',        2),
    (19, 'E02', 'ELECTRIQUE',  'LIBRE',        2),
    (20, 'P01', 'PMR',         'LIBRE',        2);

-- ---------------------------------------------------------------------
-- 8 vehicules : 4 NON_ELECTRIQUE, 4 ELECTRIQUE ; 2 avec autorisation PMR
-- ---------------------------------------------------------------------
INSERT INTO vehicule (id, immatriculation, proprietaire, type, autorisation_pmr) VALUES
    (1, '1111-A-1', 'Ahmed Alaoui',    'NON_ELECTRIQUE', FALSE), -- en parking 1 (A03)
    (2, '2222-B-2', 'Sara Benali',     'ELECTRIQUE',     FALSE), -- en parking 1 (E02)
    (3, '3333-C-3', 'Youssef Amrani',  'NON_ELECTRIQUE', FALSE), -- en parking 2 (B01)
    (4, '4444-D-4', 'Nadia El Fassi',  'ELECTRIQUE',     FALSE), -- libre
    (5, '5555-E-5', 'Karim Tazi',      'NON_ELECTRIQUE', TRUE),  -- libre, autorisation PMR
    (6, '6666-F-6', 'Meryem Berrada',  'ELECTRIQUE',     TRUE),  -- libre, autorisation PMR
    (7, '7777-G-7', 'Omar Chraibi',    'NON_ELECTRIQUE', FALSE), -- libre
    (8, '8888-H-8', 'Lina Mansouri',   'ELECTRIQUE',     FALSE); -- libre

-- ---------------------------------------------------------------------
-- Stationnements : 3 sessions ACTIVES (coherentes avec les places OCCUPEE)
-- et 4 sessions TERMINEES pour l'historique et les statistiques (T09).
--
-- Calcul manuel des recettes des sessions TERMINEES :
--   Parking 1 : C1 (2 h 15 -> 3 h -> 15 DH) + C2 (11 h -> 55 DH) = 70 DH
--   Parking 2 : C3 (1 h -> 5 DH) + C4 (3 h 30 -> 4 h -> 20 DH) = 25 DH
--   Recettes totales historiques = 95 DH
--   Montants > 50 DH (Q13)       = 1 session (55 DH)
--   Durees (min)                 = 135, 660, 60, 210 -> moyenne = 1065 / 4 = 266,25 min
-- ---------------------------------------------------------------------
INSERT INTO stationnement (id, vehicule_id, place_id, date_entree, date_sortie, montant, statut) VALUES
    (1, 1, 3,  DATE_SUB(NOW(), INTERVAL 90 MINUTE), NULL, NULL,  'ACTIF'),   -- 1111-A-1 sur A03 (P1)
    (2, 2, 7,  DATE_SUB(NOW(), INTERVAL 45 MINUTE), NULL, NULL,  'ACTIF'),   -- 2222-B-2 sur E02 (P1)
    (3, 3, 11, DATE_SUB(NOW(), INTERVAL 2 HOUR),    NULL, NULL,  'ACTIF'),   -- 3333-C-3 sur B01 (P2)
    (4, 7, 1,  '2026-12-20 10:00:00', '2026-12-20 12:15:00', 15.00, 'TERMINE'), -- C1 : 2 h 15 -> 15 DH
    (5, 8, 6,  '2026-12-21 08:00:00', '2026-12-21 19:00:00', 55.00, 'TERMINE'), -- C2 : 11 h -> 55 DH (> 50 DH)
    (6, 4, 12, '2026-12-22 14:00:00', '2026-12-22 15:00:00', 5.00,  'TERMINE'), -- C3 : 1 h -> 5 DH
    (7, 5, 20, '2026-12-23 09:00:00', '2026-12-23 12:30:00', 20.00, 'TERMINE'); -- C4 : 3 h 30 -> 20 DH
