# SmartParking Connect

Projet Java console réalisé dans le cadre du Master **BDIoT — ENSAM** (module CPOO / Programmation Java avancée).

- **Langage et version** : Java 17 (`java.version` testée : **17.0.12**)
- **SGBD** : MySQL **8.0.31** (moteur **InnoDB**, jeu de caractères **utf8mb4**), compatible MySQL 8.0+ / 8.4
- **Accès aux données** : **JDBC pur** (`DriverManager`, `Connection`, `PreparedStatement`, `ResultSet`) — **aucun ORM** (pas de JPA, Hibernate, Spring Data), aucune annotation personnalisée, aucune réflexion (`@Override` uniquement)
- **Driver JDBC embarqué** : `lib/mysql-connector-j-26.7.0.jar` (fourni dans l'archive, environ 2,6 Mo)
- **Interface** : console interactive (`Main`), menu `0` à `9`

---

## Sommaire

1. [Présentation et périmètre](#1-présentation-et-périmètre)
2. [Architecture en couches et packages](#2-architecture-en-couches-et-packages)
3. [Prérequis et versions](#3-prérequis-et-versions)
4. [Configuration JDBC externe (Q6)](#4-configuration-jdbc-externe-q6)
5. [Initialisation de la base MySQL](#5-initialisation-de-la-base-mysql)
6. [Lancement sur ce poste et sur un autre poste](#6-lancement-sur-ce-poste-et-sur-un-autre-poste)
7. [Menu console détaillé](#7-menu-console-détaillé)
8. [Règles métier : compatibilité, priorité, tarification](#8-règles-métier--compatibilité-priorité-tarification)
9. [Q8 — Atomicité des modifications et transactions JDBC](#9-q8--atomicité-des-modifications-et-transactions-jdbc)
10. [Exceptions métier et gestion des erreurs (Q9–Q11)](#10-exceptions-métier-et-gestion-des-erreurs-q9q11)
11. [Généricité, lambdas et Stream API (Q12–Q15)](#11-généricité-lambdas-et-stream-api-q12q15)
12. [Jeu de données de démonstration (Q17)](#12-jeu-de-données-de-démonstration-q17)
13. [Tests obligatoires T01 à T10 (Q18)](#13-tests-obligatoires-t01-à-t10-q18)
14. [Bonus A — Threads](#14-bonus-a--threads)
15. [Bonus B — Sockets TCP](#15-bonus-b--sockets-tcp)
16. [Diagrammes UML et documentation](#16-diagrammes-uml-et-documentation)
17. [Correspondance Q1 à Q18 avec le code](#17-correspondance-q1-à-q18-avec-le-code)
18. [Principales décisions techniques et limites](#18-principales-décisions-techniques-et-limites)
19. [Dépannage](#19-dépannage)

---

## 1. Présentation et périmètre

**SmartParking Connect** gère plusieurs parkings urbains (places `STANDARD`, `ELECTRIQUE`, `PMR`), un parc de véhicules (`ELECTRIQUE` ou `NON_ELECTRIQUE`, avec indicateur `autorisationPMR`) et l'historique des sessions de stationnement (`ACTIF` / `TERMINE`).

Le système applique de manière fiable :

- les règles de **compatibilité** véhicule / place et une **priorité d'affectation** explicite et documentée ;
- l'interdiction de la **double entrée** d'un même véhicule et de l'attribution d'une **même place** à deux sessions actives, y compris en concurrence (threads et processus distincts) ;
- la **facturation au tarif de 5 DH par heure commencée** (minimum 1 h) ;
- la **persistance de l'historique** en base MySQL via JDBC pur ;
- une séparation claire entre **erreurs métier** (messages compréhensibles) et **erreurs techniques SQL** (jamais masquées).

Conformément à l'énoncé (section 1) :

- une **interface graphique (GUI)** n'est **pas** demandée et n'est pas implémentée ;
- le **paiement bancaire réel** n'est **pas** demandé (seul le montant à payer est calculé et enregistré) ;
- un **framework web** n'est **pas** demandé (le serveur du bonus B est un serveur TCP/Java brut par `ServerSocket`, sans HTTP ni framework).

---

## 2. Architecture en couches et packages

### 2.1 Sens des dépendances

```text
                smartparking.app (Main)
                         |
                         v
   smartparking.service (ParkingService, VehiculeService,
   StationnementService, StatistiqueService)
                         |
                         v
     smartparking.dao (Repository<T, ID> + 4 DAO JDBC)
                         |
                         v
      smartparking.model (POJO)  +  smartparking.enums

  Transverses : smartparking.util (DatabaseConnection, DataUtils)
                smartparking.exception (5 exceptions métier)
  Extensions   : smartparking.test (TestRunner)
                 smartparking.bonus (SimulationThreads, ServeurParking,
                                     ClientParking, DemoSockets)
```

- Les **entités** (`model`) et **énumérations** (`enums`) ne dépendent d'aucune autre couche du projet (uniquement du JDK, ex. `java.time.LocalDateTime`).
- Les **DAO** implémentent `Repository<T, ID>` et contiennent exclusivement le SQL propre à leur table. Ils ne décident **aucune** règle métier : ils exécutent les requêtes demandées.
- Les **services** portent les **règles métier**, les validations et les **transactions** (`setAutoCommit(false)`, `commit()`, `rollback()`). Pour faire participer plusieurs DAO à une même transaction, ils passent leur `Connection` aux **surcharges transactionnelles** des méthodes DAO.
- `Main` ne contient **aucun SQL** et n'ouvre **aucune** `Connection` : il lit les saisies clavier, appelle les services et intercepte les exceptions (`Q11`).
- Les packages `test` et `bonus` sont des **extensions autonomes** situées au-dessus de la couche service : ils appellent les vrais services et les vrais DAO. La couche métier et persistance (`model`, `enums`, `dao`, `service`, `exception`, `util`) **n'importe et ne dépend jamais** de `test` ni de `bonus` (seul le sous-menu facultatif `9` de `Main` les lance — voir §18).

### 2.2 Arborescence des sources et livrables

```text
SmartParking/
├── src/
│   └── smartparking/
│       ├── app/            Main.java
│       ├── model/          Parking.java, Place.java, Vehicule.java, Stationnement.java
│       ├── enums/          TypePlace.java, EtatPlace.java, TypeVehicule.java, StatutStationnement.java
│       ├── dao/            Repository.java, ParkingDAO.java, PlaceDAO.java,
│       │                   VehiculeDAO.java, StationnementDAO.java
│       ├── service/        ParkingService.java, StationnementService.java,
│       │                   StatistiqueService.java, VehiculeService.java
│       ├── exception/      SmartParkingException.java (abstraite, checked)
│       │                   PlaceIndisponibleException.java, VehiculeIntrouvableException.java,
│       │                   StationnementActifException.java, StationnementIntrouvableException.java,
│       │                   OperationInvalideException.java
│       ├── util/           DatabaseConnection.java, DataUtils.java
│       ├── test/           TestRunner.java  (suite T01 - T10)
│       └── bonus/          SimulationThreads.java, ServeurParking.java,
│                           ClientParking.java, DemoSockets.java
├── lib/                    mysql-connector-j-26.7.0.jar  (driver JDBC inclus)
├── sql/                    01_schema.sql, 02_data.sql
├── docs/
│   ├── diagramme_domaine.puml / .svg / .png
│   ├── diagramme_classes.puml / .svg / .png
│   ├── rapport.md, rapport.html (autonome, images intégrées), rapport.pdf (39 pages A4)
│   └── captures/           8 journaux .txt réels, 19 captures .png, manifest.json
├── presentation/           GUIDE_PRESENTATION_DARIJA.md (guide de soutenance)
├── tools/                  scripts Python de reproduction (captures, rapport)
├── compile.bat, run.bat, tests.bat, setup-db.bat
├── threads-demo.bat, sockets-demo.bat, server.bat, client.bat
├── db.properties.example   modèle de configuration sans mot de passe
├── db.properties           configuration locale (modèle vierge dans l'archive)
├── pom.xml                 facultatif (Maven), SmartParking.iml + .idea/ (IntelliJ)
└── README.md
```

> **Choix d'organisation (Q4)** : tous les packages et classes imposés par la section « Q4 » de l'énoncé existent aux noms exacts. `VehiculeService` a été ajouté dans `smartparking.service` afin de ne pas faire de SQL dans `Main` pour le CRUD des véhicules (sinon `Main` aurait dû instancier `VehiculeDAO` directement et contourner les validations métier). De même, `TestRunner` (`smartparking.test`) et le bonus (`smartparking.bonus`) sont isolés dans des packages séparés sans impact sur le cœur de l'application.

---

## 3. Prérequis et versions

| Composant | Version / exigence | Remarque |
|---|---|---|
| JDK | **Java 17 ou supérieur** (compilé et testé avec **17.0.12**, `C:\Program Files\Java\jdk-17`) | `javac -version` et `java -version` doivent répondre. La méthode `Stream.toList()` (Java 16+) est utilisée. |
| SGBD | **MySQL 8.0+** (testé sur **8.0.31** Community Server) | Moteur **InnoDB** obligatoire (transactions et verrous de lignes `FOR UPDATE`) et support des contraintes `CHECK` (MySQL ≥ 8.0.16). |
| Driver JDBC | **`mysql-connector-j-26.7.0.jar`** | **Déjà inclus dans `lib/`** : aucune connexion Internet n'est nécessaire pour compiler et exécuter le projet. |
| Maven | **Facultatif** | Un `pom.xml` est fourni pour confort (import IDE / `mvn compile`), mais **Maven n'est pas requis** : les scripts `.bat` utilisent directement `javac` et `java`. |
| IntelliJ IDEA | **Facultatif** (testé avec IntelliJ IDEA 2026.2.3) | Fichiers `.idea/` (nettoyés de `workspace.xml`) et `SmartParking.iml` inclus, configurés en UTF-8 avec `src` comme racine de sources et la bibliothèque `lib/mysql-connector-j-26.7.0.jar`. |

Les scripts `.bat` fonctionnent sous **Windows 10 / 11** (`cmd.exe`) et se placent automatiquement dans le dossier du projet (`cd /d "%~dp0"`), quel que soit le dossier depuis lequel on les appelle.

---

## 4. Configuration JDBC externe (Q6)

L'énoncé (Q6) impose que « la configuration du SGBD et les identifiants ne soient pas codés en dur dans les classes métier ».

### 4.1 Principe retenu

Toute la configuration passe par `smartparking.util.DatabaseConnection`. **Aucune classe métier, aucun service et aucun DAO ne contient d'URL, d'utilisateur ou de mot de passe** : tout le monde appelle `DatabaseConnection.getConnection()`, qui lit une configuration externe.

### 4.2 Ordre de priorité exact (du moins prioritaire au plus prioritaire)

1. **Valeurs par défaut** (si aucun fichier n'est trouvé et aucune variable d'environnement n'est définie) :
   - `db.url` = `jdbc:mysql://localhost:3306/smartparking?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true`
   - `db.user` = `root`
   - `db.password` = *(chaîne vide `""`)*
2. **Fichier externe `db.properties`** :
   - **d'abord** `new FileInputStream("db.properties")` → le fichier `db.properties` situé dans le **dossier courant (working directory)** du processus Java ;
   - **en secours** (si le fichier n'existe pas dans le dossier courant) : `/db.properties` sur le **classpath** (`getResourceAsStream("/db.properties")`). `compile.bat` copie automatiquement `db.properties` à la racine vers `out\db.properties` pour que ce secours fonctionne.
3. **Variables d'environnement du système d'exploitation** (surcharge finale, uniquement si définies et non vides/non blanches) :
   - `DB_URL` → remplace `db.url`
   - `DB_USER` → remplace `db.user`
   - `DB_PASSWORD` → remplace `db.password`

Le fichier `db.properties` a le format `Properties` standard Java :

```properties
db.url=jdbc:mysql://localhost:3306/smartparking?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true
db.user=root
db.password=
```

> Les paramètres d'URL `useSSL=false`, `serverTimezone=UTC` et `allowPublicKeyRetrieval=true` évitent les avertissements SSL et erreurs de fuseau horaire / authentification `caching_sha2_password` classiques en local avec MySQL 8.0. Vous pouvez adapter `localhost` ou le port (`3306`) dans `db.url` si votre serveur MySQL est sur une autre machine ou un autre port.

### 4.3 Points importants à connaître

- **Mise en cache par JVM** : `chargerConfiguration()` est `synchronized` et mémorise l'objet `Properties` dans un champ statique `config`. Le fichier `db.properties` et les variables `DB_*` sont donc lus **une seule fois par JVM**. Modifier `db.properties` pendant que `Main` tourne ne prend effet qu'au **prochain lancement** du programme.
- **Une connexion physique par appel** : `getConnection()` ouvre une nouvelle connexion `DriverManager.getConnection(url, user, password)` à chaque appel. L'appelant la ferme systématiquement par `try-with-resources`. Il n'y a pas de pool de connexions (décision assumée, voir §18).
- **IntelliJ IDEA — dossier de travail** : dans la configuration d'exécution de `Main` (`Run | Edit Configurations`), le champ **Working directory** doit pointer vers la **racine du projet** (par défaut `$PROJECT_DIR$`), afin que `db.properties` y soit trouvé. Sinon, le secours `out/db.properties` (copié par `compile.bat`, ou à copier à la main depuis IntelliJ) prend le relais.
- **Tester la connexion en une commande** (sans lancer le menu) :
  ```bat
  java -Dfile.encoding=UTF-8 -cp "out;lib/*" smartparking.util.DatabaseConnection
  ```
  En cas de succès : affiche `[OK] Connexion JDBC reussie.`, le nom de la base (`smartparking`) et la version du SGBD, code retour `0`. En cas d'échec : message d'erreur explicite et code retour `1` (le `main` appelle `System.exit(1)`).
- **Sécurité du mot de passe** :
  - `db.properties` figure dans `.gitignore` et **n'est pas destiné à être publié** avec un mot de passe réel.
  - Dans l'archive de livraison, `db.properties` contient **le modèle vierge** (`db.password=` vide), identique à `db.properties.example`. Le dossier `out/` (qui peut contenir une copie de `db.properties` locale) est **exclu** de l'archive.
  - Sur un autre poste, éditez `db.properties` à la racine après décompression (ou utilisez la variable d'environnement `DB_PASSWORD` pour ne pas écrire le mot de passe dans un fichier).

---

## 5. Initialisation de la base MySQL

Deux scripts SQL sont fournis dans `sql/` :

| Script | Rôle | Portée des suppressions |
|---|---|---|
| `sql/01_schema.sql` | Crée la base `smartparking` (`CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci`) si absente, puis **recrée les 4 tables** `parking`, `place`, `vehicule`, `stationnement` avec PK, FK, `UNIQUE`, `CHECK` et 4 index, moteur **InnoDB**. | Exécute `DROP TABLE IF EXISTS` **uniquement** sur `stationnement`, `vehicule`, `place`, `parking` dans la base `smartparking` (`USE smartparking;`). **Ne touche à aucune autre base ni à aucune autre table.** |
| `sql/02_data.sql` | Insère le jeu de données de démonstration complet (Q17) : 2 parkings de 10 places, 20 places (tous types et états, 2 `HORS_SERVICE`), 8 véhicules, 4 sessions `TERMINE` et 3 sessions `ACTIF` cohérentes avec les places `OCCUPEE`. | Vide **uniquement** les 4 tables de `smartparking` par `TRUNCATE TABLE` (avec `SET FOREIGN_KEY_CHECKS = 0;` pendant l'opération puis réactivation, et réinitialisation des compteurs `AUTO_INCREMENT` pour que les identifiants restent prévisibles). |

### 5.1 Méthode automatique (recommandée) : `setup-db.bat`

Sous Windows, double-cliquez ou lancez dans un terminal :

```bat
setup-db.bat
rem ou avec un autre utilisateur MySQL administrateur :
setup-db.bat mon_utilisateur_mysql
```

- Le script cherche `mysql.exe` dans le `PATH`, puis dans `C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe` ou `...\8.4\bin\mysql.exe`.
- Il demande le mot de passe MySQL de l'utilisateur (par défaut `root`) de manière **interactive et masquée** (`-p` du client mysql, le mot de passe n'apparaît pas en clair dans la ligne de commande) pour chacun des deux scripts.
- Il affiche un avertissement rappelant que les données existantes de `smartparking` seront remplacées.

### 5.2 Méthode manuelle (Windows, Linux, macOS, autre port, autre hôte)

Dans un terminal placé à la racine du projet :

```bash
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 < sql/01_schema.sql
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 < sql/02_data.sql
```

Sous PowerShell (qui ne gère pas l'opérateur `<` de la même façon), utilisez :

```powershell
Get-Content sql\01_schema.sql -Raw | mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4
Get-Content sql\02_data.sql -Raw | mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4
```

L'option `--default-character-set=utf8mb4` garantit le bon encodage des caractères accentués (noms, adresses) à l'insertion.

### 5.3 Rejouer uniquement les données de test

Pour remettre la base exactement à l'état initial de démonstration (par exemple **juste avant une soutenance** ou après avoir fait des entrées/sorties manuelles dans le menu), il suffit de rejouer **`sql/02_data.sql`** : le script est **idempotent et rejouable** grâce aux `TRUNCATE` (aucune erreur de clé dupliquée `Duplicate entry`). Les tests `TestRunner` et les bonus nettoient déjà eux-mêmes leurs données temporaires et n'ont pas besoin de cette réinitialisation.

### 5.4 Résumé du modèle relationnel (Q5)

| Table | Colonnes principales | Contraintes principales |
|---|---|---|
| `parking` | `id` (PK auto-incrément), `nom` VARCHAR(100) NOT NULL, `adresse` VARCHAR(255) NOT NULL, `capacite` INT NOT NULL | `chk_parking_capacite CHECK (capacite > 0)` |
| `place` | `id` PK, `numero` VARCHAR(20) NOT NULL, `type` VARCHAR(20), `etat` VARCHAR(20) DEFAULT `'LIBRE'`, `parking_id` INT NOT NULL | `uq_place_parking_numero UNIQUE (parking_id, numero)` ; FK `fk_place_parking` → `parking(id)` `ON UPDATE RESTRICT ON DELETE RESTRICT` ; `chk_place_type` (`STANDARD`, `ELECTRIQUE`, `PMR`) ; `chk_place_etat` (`LIBRE`, `OCCUPEE`, `HORS_SERVICE`) |
| `vehicule` | `id` PK, `immatriculation` VARCHAR(30) NOT NULL, `proprietaire` VARCHAR(100) NOT NULL, `type` VARCHAR(20), `autorisation_pmr` BOOLEAN DEFAULT FALSE | `uq_vehicule_immatriculation UNIQUE (immatriculation)` ; `chk_vehicule_type` (`ELECTRIQUE`, `NON_ELECTRIQUE`) |
| `stationnement` | `id` PK, `vehicule_id` INT NOT NULL, `place_id` INT NOT NULL, `date_entree` DATETIME NOT NULL, `date_sortie` DATETIME NULL, `montant` DECIMAL(10,2) NULL, `statut` VARCHAR(20) DEFAULT `'ACTIF'` | 2 FK (`fk_stat_vehicule`, `fk_stat_place`) `ON DELETE RESTRICT` ; `chk_stat_dates CHECK (date_sortie IS NULL OR date_sortie > date_entree)` ; `chk_stat_montant CHECK (montant IS NULL OR montant >= 0)` ; `chk_stat_statut` (cohérence `ACTIF` ⇔ `date_sortie IS NULL` et `TERMINE` ⇔ `date_sortie IS NOT NULL`) |

Index secondaires créés : `idx_place_parking_etat (parking_id, etat)`, `idx_stat_vehicule_statut (vehicule_id, statut)`, `idx_stat_place_statut (place_id, statut)`, `idx_stat_statut (statut)`. Les index uniques et clés étrangères disposent automatiquement de leurs index InnoDB.

---

## 6. Lancement sur ce poste et sur un autre poste

### 6.1 Procédure complète sur un poste neuf (hors ligne possible)

1. **Installer un JDK 17+** et **MySQL Server 8.0+** (moteur InnoDB). Vérifier que le service MySQL est démarré (sous Windows : `net start MySQL80`).
2. **Décompresser l'archive** `SmartParking_Complet.zip` où l'on veut (ex. `C:\SmartParking` ou le Bureau). Conserver l'arborescence telle quelle : notamment **`lib/mysql-connector-j-26.7.0.jar`**, `src/`, `sql/` et `db.properties`.
3. **Créer la base et les données de démonstration** :
   - soit lancer `setup-db.bat` (en saisissant le mot de passe de `root` MySQL) ;
   - soit exécuter les commandes `mysql ... < sql/01_schema.sql` puis `< sql/02_data.sql` (voir §5.2).
4. **Renseigner `db.properties`** à la racine avec le mot de passe MySQL de ce poste :
   ```properties
   db.url=jdbc:mysql://localhost:3306/smartparking?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true
   db.user=root
   db.password=MON_MOT_DE_PASSE_LOCAL
   ```
   *(Alternative sans modifier de fichier : définir `DB_PASSWORD` dans l'environnement avant de lancer, ex. `set DB_PASSWORD=MON_MOT_DE_PASSE_LOCAL` sous `cmd`.)*
5. **Compiler et lancer** :
   ```bat
   run.bat
   ```
   `run.bat` appelle systématiquement `compile.bat` (compilation complète de `src/` vers `out/`, rapide : quelques secondes), puis lance `smartparking.app.Main` avec `-cp "out;lib/*"`.

Le projet compile et tourne **sans Internet et sans Maven**, car le driver MySQL JDBC est fourni dans `lib/`.

### 6.2 Les 8 scripts `.bat` fournis

Tous les scripts font `chcp 65001` (console en UTF-8) et se placent à la racine du projet (`cd /d "%~dp0"`). Les scripts qui lancent du Java utilisent `-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "out;lib/*"`. `run.bat`, `tests.bat`, `threads-demo.bat` et `sockets-demo.bat` recompilent **systématiquement** (`call compile.bat` ; arrêt immédiat si `errorlevel 1`). Seuls `server.bat` et `client.bat` ne compilent que si la classe principale correspondante est absente de `out/` : après toute modification du code du serveur ou du client, lancer une fois `compile.bat` avant `server.bat` / `client.bat`.

| Script | Argument(s) | Effet exact |
|---|---|---|
| `compile.bat` | aucun | Compile tous les `.java` de `src/` (`javac -encoding UTF-8 -cp "lib/*" -d "out" @sources.txt`, avec le JDK 17+ du `PATH`), crée `sources.txt` (liste temporaire des sources), copie `db.properties` dans `out\` s'il existe, et supprime `sources.txt`. Code retour `0` si succès, `1` sinon. |
| `run.bat` | aucun, ou `--demo` | Compile systématiquement puis lance `smartparking.app.Main` (avec `%*`, donc `--demo` est transmis). `run.bat --demo` exécute la visite non interactive (parkings, places, véhicules, les 3 filtres Q13, disponibilités, historique, statistiques) puis `TestRunner` (T01–T10) et quitte. |
| `tests.bat` | aucun | Compile systématiquement puis lance `smartparking.test.TestRunner` (T01–T10). Code retour `0` si **10/10** réussissent, `1` sinon. |
| `threads-demo.bat` | aucun | Compile systématiquement puis lance `smartparking.bonus.SimulationThreads` (10 threads simultanés pour 2 places compatibles libres + 1 place `HORS_SERVICE` piège), vérifie l'absence de double attribution en SQL et nettoie. |
| `sockets-demo.bat` | aucun | Compile systématiquement puis lance `smartparking.bonus.DemoSockets` : démarre un `ServeurParking` sur un port libre éphémère dans la JVM, ouvre des connexions `ClientParking`, joue tout le scénario (`LIST_PLACES`, `ENTER`, double `ENTER`, `EXIT 135`, double `EXIT`, commande inconnue, `QUIT`, `STOP`) et nettoie les données de test. |
| `server.bat` | `[port]` (défaut `5050`) | Compile si nécessaire puis lance un serveur de sockets **en processus indépendant** (`ServeurParking`), en attente de clients sur `0.0.0.0:<port>`. S'arrête sur `STOP`, `Ctrl+C` ou fermeture de la console (shutdown hook). |
| `client.bat` | `...` (transmis par `%*`) | Sans argument : mode **interactif** (`client> ` au clavier). `--demo` : joue 5 commandes prédéfinies (voir §15.4, avertissement inclus). `--port <p>`, `--host <h>` : cible un autre port/hôte. Tout autre argument est ajouté comme commande à exécuter — **mettre des guillemets autour de chaque commande contenant des espaces**, ex. `client.bat "LIST_PLACES 1" "QUIT"` ou `client.bat "ENTER 4444-D-4" "EXIT 4444-D-4 135" QUIT`. |
| `setup-db.bat` | `[utilisateur_mysql]` (défaut `root`) | Exécute `sql/01_schema.sql` puis `sql/02_data.sql` via `mysql.exe` avec demande interactive du mot de passe. **Remplace les données de `smartparking`.** |

### 6.3 Commandes Java pures (sans script `.bat`)

Sous Windows `cmd`, depuis la racine du projet :

```bat
if not exist out mkdir out
dir /s /b src\*.java > sources.txt
javac -encoding UTF-8 --release 17 -cp "lib/*" -d out @sources.txt
del sources.txt

java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "out;lib/*" smartparking.app.Main
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "out;lib/*" smartparking.test.TestRunner
```

Sous Linux / macOS, le séparateur de classpath est `:` au lieu de `;` :

```bash
javac -encoding UTF-8 --release 17 -cp "lib/*" -d out $(find src -name "*.java")
java -Dfile.encoding=UTF-8 -cp "out:lib/*" smartparking.app.Main
```

### 6.4 Lancement depuis IntelliJ IDEA

Deux façons au choix :

1. **Ouvrir directement le projet existant** (`File | Open` → sélectionner le dossier `SmartParking`) :
   - `.idea/` et `SmartParking.iml` déclarent `src` comme `sourceFolder`, l'encodage **UTF-8** (`encodings.xml`), le niveau **JDK 17** (`misc.xml` : `languageLevel="JDK_17"`, `project-jdk-name="17"`), la sortie `out/` et la bibliothèque `mysql-connector-j-26.7.0` pointant sur `$PROJECT_DIR$/lib/mysql-connector-j-26.7.0.jar` (chemin relatif, donc **portable**).
   - Si IntelliJ demande un JDK nommé `17`, allez dans `File | Project Structure | Project` et sélectionnez votre JDK 17 installé (ou renommez la référence SDK en `17`).
2. **Importer comme projet Maven** (`File | Open` → choisir `pom.xml` → *Open as Project* / *Trust Project*) :
   - Le `pom.xml` configure `<sourceDirectory>src</sourceDirectory>`, `<release>17</release>`, l'encodage UTF-8 et la dépendance `com.mysql:mysql-connector-j:26.7.0`.
   - *(Première importation Maven nécessite d'avoir le driver dans le dépôt local Maven ou l'accès à Maven Central, sauf à configurer IntelliJ avec la bibliothèque `lib/` déjà présente.)*

Dans les deux cas :
- lancez `smartparking.app.Main` (bouton vert `main`), `smartparking.test.TestRunner`, `smartparking.bonus.SimulationThreads`, `smartparking.bonus.ServeurParking`, `smartparking.bonus.ClientParking` ou `smartparking.bonus.DemoSockets` ;
- vérifiez que **Working directory** vaut `$PROJECT_DIR$` (racine du projet) pour que `db.properties` soit lu ;
- assurez-vous que le fichier `db.properties` de la racine contient le mot de passe local.

### 6.5 Maven (facultatif)

Si Maven est installé et configuré :

```bat
mvn compile
mvn exec:java -Dexec.mainClass="smartparking.app.Main"
```

(Le plugin `exec-maven-plugin` n'étant pas déclaré dans `pom.xml` pour éviter tout téléchargement supplémentaire, `mvn compile` compile dans `target/classes` ; la méthode recommandée reste `run.bat` ou IntelliJ qui utilisent le `lib/` local.)

---

## 7. Menu console détaillé

Le menu principal reprend les libellés exacts de l'énoncé (Q16) pour les options `1` à `8` et `0`, et ajoute l'option `9` (non destructive pour les autres options) pour lancer les tests T01–T10 et les bonus directement depuis la console :

```text
=========== SMARTPARKING CONNECT ===========
1. Gestion des parkings
2. Gestion des places
3. Gestion des vehicules
4. Enregistrer une entree
5. Enregistrer une sortie
6. Places disponibles
7. Historique des stationnements
8. Statistiques
9. Demonstration (Tests T01-T10 et Bonus)
0. Quitter
Votre choix :
```

### 7.1 Règle essentielle de navigation (à connaître absolument pour une démo live)

- Les options **`1`, `2`, `3`, `7` et `9`** ouvrent un **sous-menu en boucle** : après chaque action (ou exception métier interceptée), on **reste dans le sous-menu** et il faut taper **`0`** (*« Retour au menu principal »*) pour revenir au menu principal.
- Les options **`4`, `5`, `6` et `8`** s'exécutent **une seule fois** via `executerAction(...)` puis **reviennent DIRECTEMENT au menu principal**, **sans sous-menu**. Il ne faut donc **pas** taper `0` pour « revenir » après ces options : un `0` tapé à ce moment-là serait lu comme **`0. Quitter`** par le menu principal !
- Une exception métier interceptée affiche son message et **ne quitte jamais l'application** (sauf en cas de fermeture de l'entrée standard `EOF` / `Ctrl+Z` sous Windows).
- Les saisies numériques utilisent `lireEntier` (reboucle tant que la saisie n'est pas un entier valide, ex. on tape `abc` puis `1`) et `lireEntierDefaut` (Entrée vide = valeur entre crochets `[...]`, valeur non numérique = valeur par défaut). Les booléens acceptent `o`/`oui`/`true` et `n`/`non`/`false` (insensibles à la casse). La locale d'affichage est `Locale.FRANCE` (nombres décimaux avec virgule, ex. `95,00 DH`).

### 7.2 Tableau récapitulatif du menu principal

| Option | Libellé | Comportement et retour | Saisies demandées dans l'ordre |
|---|---|---|---|
| `1` | Gestion des parkings | Sous-menu (retour par `0`) | Voir 7.3 |
| `2` | Gestion des places | Sous-menu (retour par `0`) | Voir 7.3 |
| `3` | Gestion des vehicules | Sous-menu (retour par `0`) | Voir 7.3 |
| `4` | Enregistrer une entree | **Retour direct** au menu principal | 1) `Immatriculation du vehicule (ex : 4444-D-4) :`<br>2) `Id du parking choisi :` (`1` ou `2`)<br>3) Affichage informatif : véhicule trouvé (s'il existe), places libres compatibles triées par priorité, **toutes** les places du parking avec leur `id` et leur état.<br>4) `0 = affectation AUTOMATIQUE selon priorite, ou id d'une place precise [0] :` → taper **`0`** pour l'affectation automatique, ou l'**`id` numérique** d'une place précise (ex. `5` pour la place `A05` `HORS_SERVICE`, `9` pour la place `P01` `PMR`).<br>⚠ **Cette 4e invite est posée même si le véhicule est inconnu** (pas de bloc « Vehicule trouve » mais liste des places et invite affichés quand même) : il faut répondre (`0` ou un id) pour déclencher `VehiculeIntrouvableException`.<br>Imprime `CONFIRMATION D'ENTREE` (session id, parking, place, date). |
| `5` | Enregistrer une sortie | **Retour direct** au menu principal | 1) Affichage des véhicules en stationnement (`ACTIF`).<br>2) `Immatriculation du vehicule qui sort (ex : 1111-A-1) :`<br>3) `Choix [1] :` → `1` = sortie maintenant (heure système réelle), `2` = simulation d'une durée.<br>4) Si `2` : `Duree simulee en minutes depuis l'entree (ex : 135) :` → taper `135` pour 2 h 15 → **15,00 DH**.<br>Imprime le `TICKET DE SORTIE` (place libérée `LIBRE`, durée réelle, heures commencées, `MONTANT A PAYER : XX,XX DH`, statut `TERMINE`).<br>⚠ La simulation calcule `dateSortie = dateEntreeReelleDeLaSession + dureeMinutes` : elle s'appuie sur l'heure d'entrée de la session, donc la durée facturée est exactement `dureeMinutes` (ex. `135` min → toujours `15,00 DH`, même si l'entrée date d'il y a 90 minutes !). |
| `6` | Places disponibles | **Retour direct** au menu principal | Une seule saisie : `Id du parking pour filtrer (0 = tous les parkings) :` (`1`, `2` ou `0`). Utilise `ParkingService.listerPlacesLibres` qui appelle **`DataUtils.filtrer`** (Q13), affiche le détail des places `LIBRE` et la répartition par type (`STANDARD`, `ELECTRIQUE`, `PMR`) via `Collectors.groupingBy`. |
| `7` | Historique des stationnements | Sous-menu (retour par `0`) | Voir 7.3 |
| `8` | Statistiques | **Retour direct** au menu principal | Aucune saisie. Affiche total places, répartition `groupingBy`, taux d'occupation global (formule énoncé) et recettes totales, durée moyenne, détail par parking (taux officiel + variante hors HS, recettes, durée moyenne) et les 2 classements des parkings (recettes décroissantes, taux d'occupation décroissant). |
| `9` | Demonstration (Tests T01-T10 et Bonus) | Sous-menu (retour par `0`) | Voir 7.3 |
| `0` | Quitter | Quitte proprement le programme | Aucune |

### 7.3 Détail des sous-menus (`1`, `2`, `3`, `7`, `9`)

Tous se terminent par **`0. Retour au menu principal`** (`Choix : `).

| Sous-menu | Options et saisies exactes |
|---|---|
| **`1` — Gestion des parkings** | `1. Lister les parkings` → aucune saisie (affiche id, nom, capacité, adresse, taux d'occupation, résumé `L=..., O=..., HS=...`).<br>`2. Ajouter un parking` → `Nom :`, `Adresse :`, `Capacite maximale (entier > 0) :`.<br>`3. Modifier un parking` → `Id du parking a modifier :`, `Nouveau nom [...] :` (Entrée = garder), `Nouvelle adresse [...] :`, `Nouvelle capacite [...] :` (refusée si inférieure au nombre de places déjà créées).<br>`4. Supprimer un parking` → `Id du parking a supprimer :` (refusée si le parking contient des places ou apparaît dans l'historique). |
| **`2` — Gestion des places** | `1. Lister les places (toutes ou par parking)` → `Id du parking (0 = tous les parkings) :`.<br>`2. Ajouter une place` → `Id du parking :`, `Numero de la place (unique dans ce parking, ex : C05) :`, `Type de place : 1 = STANDARD, 2 = ELECTRIQUE, 3 = PMR` puis `Choix [1] :` (`1`/`2`/`3` ou nom, `STANDARD`/`ELECTRIQUE`/`PMR` acceptés), `Etat [1] :` (`1` = LIBRE, `2` = HORS_SERVICE). Refus si capacité max atteinte, numéro déjà pris dans ce parking, ou état initial `OCCUPEE`.<br>`3. Modifier une place (numero / type)` → `Id de la place a modifier :`, `Nouveau numero [...] :`, `Choix [1] :` (type). Refus si place `OCCUPEE` ou numéro déjà pris.<br>`4. Mettre une place HORS_SERVICE` → `Id de la place a mettre HORS_SERVICE :` (transactionnel ; refus si `OCCUPEE` ou session active → `OperationInvalideException`).<br>`5. Remettre une place en service (LIBRE)` → `Id de la place a remettre en service :` (remet à `LIBRE` ; refus si session active).<br>`6. Supprimer une place` → `Id de la place a supprimer :` (refus si `OCCUPEE` ou présente dans l'historique). |
| **`3` — Gestion des vehicules** | `1. Lister les vehicules` → aucune saisie (affiche type, `autorisationPMR`, état `STATIONNE (place id=...)` ou `aucune session active`).<br>`2. Ajouter un vehicule` → `Immatriculation (ex : 9999-Z-9) :`, `Proprietaire :`, `Type de vehicule : 1 = NON_ELECTRIQUE (par defaut), 2 = ELECTRIQUE` puis `Choix [1] :` (`1`/`2` ou `NON_ELECTRIQUE`/`ELECTRIQUE`), `Autorisation PMR (o/n) [n] :` (`o` ou `n`).<br>`3. Modifier un vehicule` → `Id du vehicule a modifier :`, `Immatriculation [...] :`, `Proprietaire [...] :`, `Choix [1] :` (type), `Autorisation PMR (o/n) [...] :`.<br>`4. Supprimer un vehicule` → `Id du vehicule a supprimer :` (refus si actuellement stationné ou possédant un historique).<br>`5. Filtrer les vehicules electriques (Q13 - DataUtils.filtrer)` → aucune saisie : exécute `DataUtils.filtrer(tous, v -> v.getType() == TypeVehicule.ELECTRIQUE)` et affiche `4 vehicule(s) electrique(s) sur 8` sur le jeu initial. |
| **`7` — Historique des stationnements** | `1. Tout l'historique` → aucune saisie.<br>`2. Historique par parking` → `Id du parking :`.<br>`3. Historique par vehicule (immatriculation)` → `Immatriculation :` (lève `VehiculeIntrouvableException` si inconnue).<br>`4. Stationnements de montant > 50 DH (Q13 - DataUtils.filtrer)` → aucune saisie : exécute `DataUtils.filtrer(tous, s -> s.getMontant() != null && s.getMontant() > 50.0)`. |
| **`9` — Demonstration** | `1. Lancer les tests obligatoires T01 - T10` → exécute `TestRunner.executer()` (auto-nettoyé, conserve le sous-menu).<br>`2. Bonus A : Simulation Threads (10 vehicules simultanes pour 2 places)` → exécute `SimulationThreads.executerSimulation()` (auto-nettoyé).<br>`3. Bonus B : Demonstration Sockets client/serveur complete` → exécute `DemoSockets.executer()` (serveur embarqué sur port libre, client socket réel, auto-nettoyé).<br>`4. Infos pour lancer le serveur de sockets en processus independant` → affiche les commandes `server.bat` / `client.bat` et la liste des commandes du protocole. |

---

## 8. Règles métier : compatibilité, priorité, tarification

### 8.1 Compatibilité véhicule / place (`StationnementService.estCompatible`)

Méthode statique pure : `public static boolean estCompatible(Vehicule v, Place p)`.

| Type de place \ Type de véhicule + droits | `NON_ELECTRIQUE` (`autorisationPMR=false`) | `NON_ELECTRIQUE` (`autorisationPMR=true`) | `ELECTRIQUE` (`autorisationPMR=false`) | `ELECTRIQUE` (`autorisationPMR=true`) |
|---|:---:|:---:|:---:|:---:|
| **`STANDARD`** | ✅ Oui | ✅ Oui | ✅ Oui | ✅ Oui |
| **`ELECTRIQUE`** | ❌ Non | ❌ Non | ✅ Oui | ✅ Oui |
| **`PMR`** | ❌ Non | ✅ Oui | ❌ Non | ✅ Oui |

Traduction exacte du code :
1. Si la place est `PMR` → compatible **si et seulement si** `v.isAutorisationPmr()` est `true`, **quel que soit** le type du véhicule (électrique ou non).
2. Sinon si la place est `ELECTRIQUE` → compatible **si et seulement si** `v.getType() == TypeVehicule.ELECTRIQUE`.
3. Sinon (place `STANDARD`) → compatible pour tout véhicule (conformément à l'énoncé 3.3 : « un véhicule ELECTRIQUE peut utiliser STANDARD ou ELECTRIQUE »).
4. Si `v` ou `p` est `null` (ou l'un de leurs types est `null`) → `false` (sécurité défensive).

Uniquement les places dont l'état est **`LIBRE`** sont candidates à l'entrée (`etat = 'LIBRE'` filtré par SQL `findLibresByParking` et revérifié en Java) : une place **`HORS_SERVICE`** ou **`OCCUPEE`** n'est jamais proposée en automatique et est **refusée explicitement** en choix manuel (`PlaceIndisponibleException`).

### 8.2 Priorité d'affectation (obligatoire à documenter selon l'énoncé 3.3)

Lorsque plusieurs places compatibles sont `LIBRE` dans le parking choisi, l'affectation automatique (`enregistrerEntree`) sélectionne la meilleure place par :

```java
placesLibres.stream()
        .filter(p -> estCompatible(vehicule, p))
        .min(comparateurPriorite(vehicule))
        .orElseThrow(() -> new PlaceIndisponibleException(...));
```

avec :

```java
public static int rangPriorite(Vehicule v, Place p) {
    if (!estCompatible(v, p)) return Integer.MAX_VALUE;
    if (p.getType() == TypePlace.PMR) return 2;
    if (v.getType() == TypeVehicule.ELECTRIQUE && p.getType() == TypePlace.ELECTRIQUE) return 0;
    if (v.getType() == TypeVehicule.NON_ELECTRIQUE && p.getType() == TypePlace.STANDARD) return 0;
    return 1; // ELECTRIQUE utilisant une place STANDARD
}

public static Comparator<Place> comparateurPriorite(Vehicule v) {
    return Comparator.comparingInt((Place p) -> rangPriorite(v, p))
            .thenComparing(Place::getNumero);
}
```

| Cas véhicule / place compatible | Rang `rangPriorite` | Ordre de préférence |
|---|---|---|
| `NON_ELECTRIQUE` + place `STANDARD` | **0** | 1er choix |
| `ELECTRIQUE` + place `ELECTRIQUE` | **0** | 1er choix (on utilise d'abord les bornes de recharge prévues pour les EV) |
| `ELECTRIQUE` + place `STANDARD` | **1** | 2e choix (repli si aucune place `ELECTRIQUE` libre) |
| N'importe quel type **avec `autorisationPMR=true`** + place `PMR` | **2** | Dernier choix automatique |
| Place incompatible | `Integer.MAX_VALUE` (écarté aussi par `filter`) | Jamais choisi |

**Départage à rang égal** : `thenComparing(Place::getNumero)` → ordre **alphabétique croissant du numéro** de place (ex. `A01` avant `A02` avant `A04`). Le numéro est formaté sur 2 chiffres (`A01`, `B02`...), l'ordre lexicographique correspond donc à l'ordre numérique. Choix déterministe : le même état initial produit toujours la même place.

**Justification métier de cette priorité** :
1. Les places **PMR** (rang 2) sont les **plus rares et réservées** aux personnes à mobilité réduite : on les préserve dans l'affectation automatique et on ne les attribue qu'en tout dernier recours (ou explicitement par l'opérateur via l'id de la place).
2. Les places **ELECTRIQUE** (bornes) sont réservées aux véhicules électriques (un `NON_ELECTRIQUE` n'y a pas accès) et constituent le **choix naturel n° 0** d'un véhicule `ELECTRIQUE` ; une borne libre n'est donc pas « gaspillée » sur une place standard tant qu'une place `ELECTRIQUE` est libre.

> **Exemple concret à retenir pour la soutenance (souvent demandé par le professeur)** :
> Le véhicule `5555-E-5` est `NON_ELECTRIQUE` **avec** `autorisationPMR = true`. En affectation **automatique** (`placeChoisie = 0`), quelle place obtient-il ?
> **Réponse : une place `STANDARD` (ex. `A01`, id=1)**, parce que `STANDARD` a le rang **0** et `PMR` a le rang **2** ! Même chose pour `6666-F-6` (`ELECTRIQUE` + PMR) : il prendra une `ELECTRIQUE` libre (rang 0, ex. `E01`), pas une `PMR`.
> Pour lui faire prendre explicitement une place `PMR`, il faut saisir **l'id précis de la place PMR** à l'invite finale de l'option 4 : `9` pour `P01` du parking 1 (ou `10` pour `P02`, ou `20` pour `P01` du parking 2).

### 8.3 Unicité des sessions actives (rappel règle 3.2 et section 4)

Un véhicule ne peut avoir **qu'un seul stationnement `ACTIF`** à la fois (contrôle `verifierAbsenceSessionActive` sous verrou de la ligne `vehicule`), et une place ne peut accueillir **qu'un seul stationnement `ACTIF`** (sérialisation des entrées sur la ligne `parking` via `parkingDAO.lockById` + vérification de l'état `LIBRE` et de l'absence de session active). Détails transactionnels en §9.

### 8.4 Tarification et sortie (énoncé 3.4)

- **Tarif** : `TARIF_PAR_HEURE = 5.0` DH par **heure commencée**, **minimum 1 heure**.
- **Condition de date** : `date_sortie` doit être **strictement postérieure** à `date_entree` (`dateSortie.isAfter(dateEntree)`). Sinon `OperationInvalideException` est levée **avant toute écriture SQL** (et de plus la contrainte SQL `chk_stat_dates CHECK (date_sortie IS NULL OR date_sortie > date_entree)` protège la base en dernier recours).
- **Formule exacte** (`calculerHeuresCommencees`) :
  ```java
  long secondes = Duration.between(dateEntree, dateSortie).getSeconds();
  long heures = Math.max(1L, (secondes + 3599L) / 3600L); // division entiere = arrondi superieur
  double montant = heures * TARIF_PAR_HEURE; // 5 DH * heures
  ```
  - Pourquoi `(secondes + 3599) / 3600` ? En division entière Java, ajouter `diviseur - 1` (`3599` secondes) réalise un **plafond (arrondi supérieur)** exact sans passer par des flottants (`Math.ceil`), même pour des durées arbitraires en secondes (ex. `1 h 0 min 30 s` = 3630 s → `(3630 + 3599) / 3600 = 2 h`). On utilise `getSeconds()` et non `toMinutes()` pour ne pas sous-facturer une durée de `1 h 0 min 30 s` (qui compterait pour 60 min si on tronquait à la minute). `Math.max(1L, ...)` garantit le minimum d'une heure.
- **Exemples de l'énoncé** (tous vérifiés en test) :

  | Durée réelle | Secondes | Calcul `(s + 3599) / 3600` | Heures commencées | Montant |
  |---|---:|---|---:|---:|
  | 20 min (20 min 0 s) | 1200 | `4799 / 3600 = 1` | 1 h (min. 1 h) | **5 DH** |
  | 1 h (60 min) | 3600 | `7199 / 3600 = 1` | 1 h | **5 DH** |
  | 1 h 01 min | 3660 | `7259 / 3600 = 2` | 2 h | **10 DH** |
  | 2 h 15 min (135 min, cas **T05**) | 8100 | `11699 / 3600 = 3` | 3 h | **15 DH** |
  | 3 h 30 min (210 min) | 12600 | `16199 / 3600 = 4` | 4 h | **20 DH** |
  | 11 h (660 min, seed C2) | 39600 | `43199 / 3600 = 11` | 11 h | **55 DH** |

- **Clôture atomique** : à la sortie réussie, dans la **même transaction JDBC** :
  1. `session.dateSortie` renseignée, `session.montant` calculé, `session.statut = TERMINE` → `stationnementDAO.update(session, c)` ;
  2. `place.etat = LIBRE` → `placeDAO.update(place, c)` ;
  3. `c.commit()`.
  Aucun paiement bancaire n'est effectué : on affiche le ticket `MONTANT A PAYER : ... DH`.
- **Tant qu'une session est `ACTIF`** : `date_sortie` est `NULL` et `montant` est `NULL` en base (champ Java `Double montant` nullable), ce qui est garanti par `chk_stat_statut`. Elle n'entre donc ni dans les recettes (qui ne comptent que `TERMINE` et `montant != null`) ni dans la durée moyenne des sessions clôturées.
- **Normalisations** : les immatriculations sont normalisées par `trim().toUpperCase()` (ex. `" 4444-d-4 "` → `"4444-D-4"`) et les `LocalDateTime` stockés sont tronqués à la seconde (`.withNano(0)`), car MySQL `DATETIME` (sans précision fractionnaire) stocke à la seconde. Cela évite tout décalage entre la date Java en mémoire et la date relue depuis MySQL.

---

## 9. Q8 — Atomicité des modifications et transactions JDBC

Cette section répond explicitement à la question posée par Q8 de l'énoncé : *« Implémentez `enregistrerEntree` et `enregistrerSortie` dans `StationnementService` avec `commit`/`rollback`. Expliquez dans le README quelles modifications doivent être atomiques. »*

### 9.1 Quelles modifications doivent être atomiques et pourquoi ?

Une opération métier est **atomique** si elle est traitée comme **une seule unité indivisible** : **soit toutes ses écritures SQL sont validées (`commit`), soit aucune ne l'est (`rollback`)**. Il ne doit jamais exister d'état intermédiaire visible ou persistant « à moitié appliqué ».

| Opération métier | Écritures SQL qui doivent réussir **ensemble** | Que se passerait-il SANS transaction (mode `autoCommit=true`) ? | Ce que garantit le `rollback` |
|---|---|---|---|
| **ENTRÉE**<br>`enregistrerEntree(...)` et `enregistrerEntreeSurPlace(...)` (`finaliserEntree`) | **1.** `INSERT INTO stationnement (...)` créant la session de statut `'ACTIF'` (`date_sortie = NULL`, `montant = NULL`).<br>**2.** `UPDATE place SET etat = 'OCCUPEE' ... WHERE id = ?` passant la place de `'LIBRE'` à `'OCCUPEE'`. | **Scénario A** : le `INSERT` réussit (commit immédiat) puis l'`UPDATE` de la place échoue (panne, contrainte, timeout, coupure) → **une session `ACTIF` existe en base alors que la place est encore `LIBRE`** : la place pourrait être attribuée une 2e fois !<br>**Scénario B (ordre inverse)** : la place passe à `OCCUPEE` puis le `INSERT` échoue → **place bloquée `OCCUPEE` sans aucune session active** (place perdue, impossible à libérer normalement par sortie). | Toute erreur sur l'une des 2 écritures (ou une règle métier en amont) annule les deux : aucune session `ACTIF` fantôme, aucune place bloquée. |
| **SORTIE**<br>`enregistrerSortie(...)` | **1.** `UPDATE stationnement SET date_sortie = ?, montant = ?, statut = 'TERMINE' ... WHERE id = ?` (clôture de la session).<br>**2.** `UPDATE place SET etat = 'LIBRE' ... WHERE id = ?` (libération de la place). | **Scénario A** : session clôturée en `TERMINE` mais place restée `OCCUPEE` → le véhicule n'a plus de session active (il pourrait réentrer ailleurs) mais sa place reste bloquée indéfiniment.<br>**Scénario B** : place repassée à `LIBRE` mais session encore `ACTIF` → **la place peut être attribuée à un autre véhicule pendant qu'une session `ACTIF` pointe encore dessus** (violation directe de la règle « 1 seule session active par place ») !<br>Note : dans `enregistrerSortie`, le calcul du montant (`calculerHeuresCommencees`, qui valide aussi `date_sortie > date_entree`) est effectué **avant** la première écriture SQL. | Si la 2e mise à jour échoue, la clôture de session est annulée : la session redevient `ACTIF` et la place reste cohérente avec elle (`OCCUPEE`). L'historique et l'état des places ne divergent jamais. |
| **MISE HORS SERVICE / REMISE EN SERVICE**<br>`ParkingService.changerEtatManuel` (`mettreHorsService`, `remettreEnService`) | Vérification sous verrou de l'absence de session `ACTIF` (`stationnement`) et d'état `OCCUPEE` (`place`), puis `UPDATE place SET etat = 'HORS_SERVICE'` (ou `'LIBRE'`). | Passer une place `HORS_SERVICE` alors qu'une session vient d'être ouverte concurrentiellement bloquerait un véhicule réellement stationné ; inversement, remettre en service une place encore liée à une session `ACTIF` créerait une place « LIBRE » occupée. | La lecture de contrôle et la mise à jour sont sérialisées par rapport aux entrées/sorties du parking via le verrou sur la ligne `parking`. |
| **AJOUT D'UNE PLACE**<br>`ParkingService.ajouterPlace` | Verrouillage du `parking` (`FOR UPDATE`), vérification `countByParking < capacite` et unicité du `numero` dans le parking, puis `INSERT INTO place`. | Deux ajouts concurrents pouvaient lire tous les deux `9` places créées pour une capacité de `10` et insérer chacun une place → **11 places pour une capacité de 10**. Une `CHECK` de ligne ne peut pas comparer un `COUNT(*)` d'une autre table à `parking.capacite`. | La sérialisation sur le verrou de la ligne `parking` garantit le respect de la capacité maximale, tout en gardant l'insertion atomique. |
| **NETTOYAGE DES DONNÉES DE TEST**<br>`TestRunner` (bloc `finally`) | Suppression des `stationnement` de test, puis `place` de test, puis `vehicule` de test, puis `parking` de test (dans le sens inverse des FK). | Des suppressions partielles laisseraient des lignes orphelines ou des `stationnement` pointant vers des véhicules supprimés (erreur FK). | Tout le nettoyage réussit ensemble ou rien n'est supprimé. |

> **À retenir en une phrase pour la soutenance** : *« Lors d'une entrée, la création de la session ACTIF dans `stationnement` et le passage de la place à OCCUPEE dans `place` sont atomiques ; lors d'une sortie, la clôture de la session (`statut=TERMINE`, `date_sortie`, `montant`) et la libération de la place (`etat=LIBRE`) sont atomiques. On ne peut jamais avoir une des deux tables mise à jour sans l'autre. »*

### 9.2 Pourquoi les clés étrangères, `UNIQUE` et `CHECK` ne suffisent PAS (section 4 de l'énoncé)

L'énoncé précise : *« Les contraintes "une seule session active par véhicule" et "une seule session active par place" doivent être garanties par le code et une stratégie transactionnelle adaptée ; les seules clés étrangères ne suffisent pas. »*

Voici exactement ce que garantit chaque outil SQL — et sa limite :

| Mécanisme SQL présent dans `01_schema.sql` | Ce qu'il garantit | Ce qu'il ne garantit PAS |
|---|---|---|
| Clés étrangères `fk_stat_vehicule`, `fk_stat_place` (`ON DELETE RESTRICT`) | `vehicule_id` et `place_id` désignent des lignes **existantes** ; interdit de supprimer un véhicule/une place encore référencé. | **Rien sur le nombre de sessions** : on peut insérer **50 lignes `ACTIF`** différentes pour le **même** `vehicule_id` ou la **même** `place_id`, elles sont toutes valides vis-à-vis des FK ! Ne dit rien non plus sur `place.etat`. |
| `UNIQUE (immatriculation)` | Deux véhicules ne peuvent pas avoir la même immatriculation. | Ne concerne pas la table `stationnement`. |
| `UNIQUE (parking_id, numero)` | Deux places d'un même parking ne portent pas le même numéro. | N'empêche pas 2 sessions `ACTIF` sur la même `place_id`. |
| `CHECK` (`chk_parking_capacite`, `chk_place_type`, `chk_place_etat`, `chk_vehicule_type`, `chk_stat_dates`, `chk_stat_montant`, `chk_stat_statut`) | Contraintes sur les **colonnes d'une même ligne** : domaines de valeurs, `capacite > 0`, `date_sortie > date_entree` si renseignée, cohérence `statut`/`date_sortie`, `montant >= 0`. | Une `CHECK` ne peut pas référencer d'autres lignes ou d'autres tables (`COUNT` interdit dans `CHECK`) : elle ne compte pas les sessions `ACTIF`, ne compare pas `COUNT(place)` à `parking.capacite` et ne synchronise pas `place.etat` avec `stationnement`. |
| `PRIMARY KEY (id)` | Unicité de l'identifiant technique auto-incrémenté de chaque ligne. | Deux sessions `ACTIF` ont des `id` différents et sont toutes deux valides. |

**Pourquoi ne pas simplement créer un `UNIQUE` en SQL ?**
- `UNIQUE (vehicule_id, statut)` serait **faux** : il interdirait au véhicule d'avoir deux sessions historiques `TERMINE` !
- MySQL **ne supporte pas les index uniques partiels (filtrés)** de type `CREATE UNIQUE INDEX ... WHERE statut = 'ACTIF'` (contrairement à PostgreSQL ou SQL Server).
- L'énoncé demande précisément de garantir ces règles **par le code et une stratégie transactionnelle adaptée**. De plus, une règle qui croise `stationnement` et `place.etat` (et `parking`) ne se résume pas à un seul index : elle exige une transaction qui lit et écrit de manière cohérente les deux tables.
- *(Piste théorique non retenue : une colonne générée nullable `cle_active_vehicule INT GENERATED ALWAYS AS (IF(statut='ACTIF', vehicule_id, NULL))` indexée en `UNIQUE` profiterait du fait que MySQL autorise plusieurs `NULL` dans un index unique. Mais elle ne garantirait toujours pas à elle seule la synchronisation de `place.etat`, et l'énoncé privilégie explicitement la stratégie transactionnelle applicative.)*

### 9.3 Stratégie transactionnelle complète implémentée

Dans `StationnementService` (et `ParkingService` pour les opérations sur places) :

1. **Connexion unique partagée par toute l'opération** :
   - Le service ouvre **une seule** `Connection` via `ouvrirConnexionTransactionnelle()` et la passe en paramètre (`Connection c`) à toutes les méthodes DAO appelées pendant l'opération : `vehiculeDAO.lockByImmatriculation(immat, c)`, `parkingDAO.lockById(parkingId, c)`, `placeDAO.findLibresByParking(..., c)`, `stationnementDAO.save(session, c)`, `placeDAO.update(place, c)`, etc.
   - Les DAO proposent deux familles de méthodes : celles de `Repository<T, ID>` (qui ouvrent leur propre connexion en `try-with-resources` pour les opérations simples non transactionnelles comme `findById`, `findAll`) et des **surcharges prenant `Connection c`** (qui **ne ferment PAS** la connexion du service et participent à sa transaction). Sans cela, chaque DAO aurait commité sa propre connexion indépendamment et `rollback()` du service n'aurait rien annulé !
2. **Ordre d'initialisation exact** :
   ```java
   Connection c = DatabaseConnection.getConnection();
   // 1) Niveau d'isolation AVANT de commencer la transaction :
   c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
   // 2) Désactivation de l'auto-commit (sinon chaque requête serait commitée aussitôt) :
   c.setAutoCommit(false);
   ```
   Pourquoi régler l'isolation **avant** `setAutoCommit(false)` ? Sous MySQL, changer le niveau d'isolation alors qu'une transaction est ouverte entraîne un **commit implicite**. Ici la transaction n'est pas encore commencée (`autoCommit` est encore à `true`), donc l'opération est propre. En fin d'opération, on restaure la valeur initiale de `getAutoCommit()` (généralement `true`).
3. **Verrous de lignes InnoDB `SELECT ... FOR UPDATE` dans un ordre global fixe** :
   - Toutes les entrées et sorties prennent les verrous **dans l'ordre strict : ① `VEHICULE` puis ② `PARKING`** :
     - `VehiculeDAO.lockByImmatriculation` → `SELECT id, immatriculation, ... FROM vehicule WHERE immatriculation = ? FOR UPDATE` ;
     - `ParkingDAO.lockById` → `SELECT ... FROM parking WHERE id = ? FOR UPDATE`.
   - Pourquoi un ordre fixe **anti-deadlock** ? Si la transaction T1 verrouillait `PARKING` puis attendait `VEHICULE` pendant qu'une T2 verrouille `VEHICULE` puis attend `PARKING`, on obtient un interblocage circulaire (cycle d'attente). En imposant à **tout le monde** de prendre `VEHICULE` **avant** `PARKING`, un cycle est impossible. (`changerEtatManuel` verrouille `PARKING` sans jamais demander de verrou `VEHICULE` ensuite : aucun cycle ne peut non plus s'y former.)
   - À quoi sert chacun des deux verrous ?
     - **Verrou sur `VEHICULE`** : deux requêtes d'entrée simultanées pour la **même immatriculation** (même depuis 2 processus différents) sont **sérialisées**. La seconde attend en base que la première termine (`commit`/`rollback`). Quand elle obtient le verrou, elle vérifie `findActifByVehicule` : elle voit la session `ACTIF` créée par la première et lève `StationnementActifException` → `rollback` → **1 seule session active par véhicule**, sans doublon.
     - **Verrou sur `PARKING`** : sérialise **toutes les affectations de places d'un même parking**. Deux véhicules différents qui entrent en même temps dans le parking 1 ne peuvent pas lire en même temps la liste des places `LIBRE` et choisir toutes les deux la même `A01`. Le premier qui tient le verrou `PARKING` choisit sa place, fait `INSERT` + `UPDATE place → OCCUPEE` et `commit` ; le second se réveille ensuite et lit la liste des places `LIBRE` **déjà actualisée** (grâce à `READ_COMMITTED`).
4. **Pourquoi le niveau d'isolation `READ_COMMITTED` est-il choisi explicitement ?**
   - Par défaut MySQL InnoDB est en `REPEATABLE READ`, où une lecture simple (non verrouillante) réutilise le *snapshot* (vue cohérente) de la transaction, qui peut dater d'avant l'attente d'un verrou de ligne.
   - `findActifByVehicule` et `findLibresByParking` sont des `SELECT` simples (sans `FOR UPDATE`) : sous `READ_COMMITTED`, **chaque lecture non verrouillante lit la toute dernière version commitée en base**. Ainsi, après avoir attendu le verrou `PARKING` ou `VEHICULE`, nos contrôles `findLibresByParking` et `findActifByVehicule` voient **immédiatement** les modifications commitées par la transaction concurrente qui nous a précédés.
   - `READ_COMMITTED` suffit ici grâce à la combinaison verrous `FOR UPDATE` (sérialisation des écrivains) + lectures fraîches après acquisition des verrous. Il évite de devoir gérer les phénomènes d'*snapshot* ancien.
5. **Validation explicite (`commit`) et annulation (`rollback`) sans masquage d'erreur** :
   ```java
   try (Connection c = ouvrirConnexionTransactionnelle()) {
       boolean autoCommitInitial = true;
       try {
           // verrous + controles metier (qui peuvent lever des exceptions) + ecritures SQL
           ...
           c.commit(); // commit EXPLICITE des ecritures ensemble
           return session;
       } catch (VehiculeIntrouvableException | StationnementActifException
                | PlaceIndisponibleException | OperationInvalideException e) {
           rollbackSansMasquer(c, e);
           throw e;
       } catch (SQLException e) {
           rollbackSansMasquer(c, e);
           throw e;
       } finally {
           restaurerAutoCommit(c, autoCommitInitial);
       }
   }
   ```
   - `c.commit()` est appelé **explicitement** à la fin de `finaliserEntree` (et dans `enregistrerSortie`) : on ne s'en remet **jamais** à un commit implicite de `setAutoCommit(true)`.
   - `rollbackSansMasquer(Connection c, Exception origine)` :
     ```java
     private void rollbackSansMasquer(Connection c, Exception origine) {
         try {
             if (!c.isClosed()) c.rollback();
         } catch (SQLException rb) {
             origine.addSuppressed(rb); // conserve l'erreur d'origine ET l'echec du rollback
         }
     }
     ```
     Pourquoi `addSuppressed(rb)` ? Si `rollback()` lui-même échoue (par exemple parce que le réseau est coupé — c'est peut-être justement la cause de l'erreur initiale !), on ne veut **pas** lancer cette nouvelle `SQLException` à la place de l'exception métier/SQL d'origine (qui explique *pourquoi* la transaction a échoué). `Throwable.addSuppressed` attache l'échec du rollback comme exception « supprimée » à l'exception d'origine, consultable par `e.getSuppressed()`, tout en relançant `throw e` (l'exception d'origine).
   - `finally` appelle `restaurerAutoCommit` (qui ignore une éventuelle erreur car la connexion est de toute façon refermée immédiatement) et le **try-with-resources** ferme la `Connection` (`c.close()`), retournant proprement les ressources physiques au SGBD et libérant tout verrou résiduel. Sous InnoDB, la fermeture d'une connexion ayant une transaction non commitée provoque de toute façon un rollback côté serveur (filet de sécurité supplémentaire).
6. **Portée et durée des transactions (bonne pratique)** :
   - Les transactions ne contiennent **aucune saisie clavier** (`Scanner`) et **aucun réseau lent** : uniquement des requêtes SQL et des calculs purs rapides. Les verrous `FOR UPDATE` sont donc tenus quelques millisecondes seulement, ce qui évite les blocages prolongés et la contention.

### 9.4 Preuves réelles que la stratégie fonctionne

| Test / preuve | Protocole réellement exécuté | Résultat observé sur MySQL réel |
|---|---|---|
| **T10 (rollback forcé en cours de transaction)** | Ouverture d'une `Connection` brute en `setAutoCommit(false)` : ① `placeDAO.update(place, c)` passe `RB1` à `OCCUPEE` ; ② tentative d'`INSERT INTO stationnement` SQL avec `date_sortie = debut.minusHours(1)` (antérieure à `date_entree`) → violation volontaire de **`chk_stat_dates`** ; `commit()` jamais atteint ; `c.rollback()` exécuté. | Exception SQL `SQLIntegrityConstraintViolationException` capturée ; après `rollback`, vérification en base : place `RB1` toujours **`LIBRE`** et **0 session** créée → `[T10] ... -> PASSED`. |
| **Bonus A — 10 threads sur 2 places** | 10 véhicules threads partent en même temps (`CountDownLatch`) sur un parking de test n'ayant que 2 places compatibles `LIBRE` + 1 place `HORS_SERVICE` piège. Chaque thread appelle le vrai `StationnementService` (donc sa propre connexion et sa propre transaction). | Exactement **2 succès sur 2 places distinctes**, **8 `PlaceIndisponibleException`**, **0 erreur inattendue**, contrôle SQL `GROUP BY place_id HAVING COUNT(*) > 1` sur les `ACTIF` = **0 doublon**, place piège toujours `HORS_SERVICE`. |
| **Test complémentaire — 2 processus JVM indépendants** | Deux processus `java ... smartparking.app.Main` séparés lancés simultanément sur une seule place `U01` libre. | Processus A réussit son entrée (`Session id : 8`, `PROC-AAA-1`, place `U01`) ; processus B reçoit **`[ERREUR METIER - PlaceIndisponibleException]`** ; vérification SQL directe : **1 seule ligne** pour `U01`, `etat_place=OCCUPEE`, `immatriculation=PROC-AAA-1`, `statut=ACTIF` (**1 seule session `ACTIF`**). Prouve que la protection vient des verrous **MySQL InnoDB** et non d'un verrou Java local. (Log complet : `docs/captures/08_concurrence_multiprocessus.txt`.) |

---

## 10. Exceptions métier et gestion des erreurs (Q9–Q11)

### 10.1 Hiérarchie d'exceptions (Q9)

```text
java.lang.Exception                         (exception CHECKED : le compilateur impose de la gérer ou de la déclarer)
   └── smartparking.exception.SmartParkingException   (classe ABSTRAITE : sert de socle commun, non instanciable)
          ├── PlaceIndisponibleException
          ├── VehiculeIntrouvableException
          ├── StationnementActifException
          ├── StationnementIntrouvableException
          └── OperationInvalideException
```

Choix d'une super-classe **abstraite `extends Exception`** (et non `extends RuntimeException`) :
- Elle est **checked** : les signatures de méthodes des services déclarent explicitement `throws VehiculeIntrouvableException, ...` — l'appelant est obligé par le compilateur de les traiter ou de les propager, ce qui évite qu'une erreur métier passe silencieusement à travers une `catch` générique de programmation.
- Elle est **abstraite** parce qu'elle représente une catégorie conceptuelle : on lance toujours une exception métier précise (l'une des 5 sous-classes), jamais une « SmartParkingException » vague.
- `SmartParkingException` et chacune des 5 sous-classes fournissent deux constructeurs publics : `(String message)` et `(String message, Throwable cause)`, ce qui permet de créer une exception métier avec un message explicite et, si besoin, d'y encapsuler l'exception technique d'origine (`cause`). L'usage d'un message obligatoire renforce Q11 (un message clair à afficher à l'utilisateur).

### 10.2 Cas de déclenchement (Q10)

| Exception (`smartparking.exception`) | Quand est-elle levée exactement ? | Endroit principal du code | Test associé |
|---|---|---|---|
| `VehiculeIntrouvableException` | Entrée ou sortie avec une immatriculation inconnue de la table `vehicule` ; historique par véhicule d'une immatriculation inconnue. | `StationnementService.lockByImmatriculation(...).orElseThrow(...)`, `historiqueParVehicule` | **T02** |
| `StationnementActifException` | Tentative de **2e entrée** pour un véhicule qui possède déjà une ligne `stationnement` avec `statut = 'ACTIF'`. | `StationnementService.verifierAbsenceSessionActive` | **T03**, Bonus Threads (si même véhicule), Sockets (`double ENTER`) |
| `PlaceIndisponibleException` | ① Aucune place `LIBRE` compatible dans le parking (`enregistrerEntree`) ;<br>② Choix explicite (`enregistrerEntreeSurPlace`) d'une place `HORS_SERVICE`, `OCCUPEE` (ou ayant une session active), `incompatible` avec le véhicule, `introuvable` ou `appartenant à un autre parking`. | `StationnementService.enregistrerEntree` (`orElseThrow`) et `enregistrerEntreeSurPlace` (contrôles explicites `if (...) throw new PlaceIndisponibleException(...)`) | **T04**, **T07** (refus attribution `HORS_SERVICE`) |
| `StationnementIntrouvableException` | Demande de **sortie** (`enregistrerSortie`) pour un véhicule connu qui n'a **aucune session `ACTIF`**, ou incohérence de place de session active. | `StationnementService.enregistrerSortie` (`findActifByVehicule(...).orElseThrow`) | **T06** (double sortie) |
| `OperationInvalideException` | Paramètres invalides ou opération interdite par l'état : immatriculation vide/blanche, capacité `<= 0` ou réduite sous le nombre de places existantes, parking/place/vehicule introuvable en gestion CRUD, place `HORS_SERVICE` demandée sur une place **`OCCUPEE`** (`mettreHorsService`), ajout d'une place au-delà de la capacité max, numéro en doublon, suppression refusée (historique ou place/vehicule occupé), `date_sortie <= date_entree`, durée simulée `<= 0`. | `ParkingService`, `VehiculeService`, `StationnementService` (`calculerHeuresCommencees`, `normaliserImmatriculation`) | **T07** (mise hors service d'une place occupée) |

### 10.3 Séparation erreurs métier / erreurs techniques dans `Main` (Q11)

Dans `smartparking.app.Main`, toutes les actions du menu sont enveloppées par la méthode **`executerAction(ActionMenu action)`** (interface fonctionnelle interne `@FunctionalInterface` `void executer() throws Exception`, utilisée avec des références de méthode `this::actionEntree` et des lambdas) :

```java
private void executerAction(ActionMenu action) {
    try {
        action.executer();
    } catch (VehiculeIntrouvableException | StationnementActifException
             | StationnementIntrouvableException | PlaceIndisponibleException
             | OperationInvalideException e) {
        // 1. ERREUR METIER attendue -> message clair sur System.out, pas de stack trace anxiogène
        System.out.println("\n[ERREUR METIER - " + e.getClass().getSimpleName() + "] " + e.getMessage());
    } catch (SQLException e) {
        // 2. ERREUR TECHNIQUE SQL -> jamais masquee : SQLState, code vendeur, message, pile d'appel
        System.err.println("\n[ERREUR TECHNIQUE SQL] " + e.getClass().getSimpleName()
                + " | SQLState=" + e.getSQLState() + " | Code=" + e.getErrorCode());
        System.err.println("Message : " + e.getMessage());
        e.printStackTrace(System.err);
    } catch (Exception e) {
        // 3. Filet de securite pour toute autre exception inattendue
        System.err.println("\n[ERREUR INATTENDUE] " + e.getClass().getName() + " : " + e.getMessage());
        e.printStackTrace(System.err);
    }
}
```

Points clés évalués par Q11 :
- **Interception séparée** : `catch` multi-catch des 5 exceptions métier d'un côté (message fonctionnel compréhensible + nom exact de la classe d'exception entre crochets), `catch (SQLException e)` de l'autre (`SQLState`, code d'erreur MySQL, message et **stack trace complète** sur `System.err`).
- **On ne masque jamais les erreurs techniques** : on n'a nulle part un `catch (Exception e) { }` vide ou un simple « Erreur » qui avalerait une panne de connexion MySQL, un mot de passe erroné (`SQLState=08001` ou `28000`) ou une violation de contrainte SQL.
- **Saisies clavier robustes** : une saisie non numérique dans un champ entier est interceptée localement par `lireEntier` (`NumberFormatException` → nouvelle invite) sans faire planter le menu ; l'exception métier provoquée par une règle interdite est affichée proprement et le programme continue.

---

## 11. Généricité, lambdas et Stream API (Q12–Q15)

### 11.1 Interface générique `Repository<T, ID>` et implémentation DAO (Q7)

Fichier : `src/smartparking/dao/Repository.java`. Signature **identique au mot près** à l'énoncé :

```java
package smartparking.dao;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface Repository<T, ID> {
    void save(T entity) throws SQLException;
    Optional<T> findById(ID id) throws SQLException;
    List<T> findAll() throws SQLException;
    void update(T entity) throws SQLException;
    void delete(ID id) throws SQLException;
}
```

Implémentations :

| Interface générique instanciée | Classe | Table SQL gérée | Méthodes spécifiques propres à sa table (en plus des 5 méthodes génériques) |
|---|---|---|---|
| `Repository<Parking, Integer>` | `ParkingDAO` | `parking` | `lockById(int id, Connection c)` (`SELECT ... FOR UPDATE`) |
| `Repository<Place, Integer>` | `PlaceDAO` | `place` | `findByParking`, `findLibresByParking`, `findByNumero`, `countByParking` |
| `Repository<Vehicule, Integer>` | `VehiculeDAO` | `vehicule` | `findByImmatriculation`, `lockById`, `lockByImmatriculation` |
| `Repository<Stationnement, Integer>` | `StationnementDAO` | `stationnement` | `findByVehicule`, `findByParking`, `findActifByVehicule`, `findActifByPlace`, `countByPlace`, `countByVehicule`, `countByParking` |

Principes JDBC respectés dans **tous** les DAO :
- **`PreparedStatement`** avec paramètres `?` partout (aucune concaténation de valeur métier dans le SQL → **protection contre l'injection SQL** et meilleure gestion des types/dates via `setTimestamp(..., Timestamp.valueOf(...))` ou `setObject`, `setInt`, `setString`, `setBoolean`, `setDouble`).
- **Try-with-resources** sur `Connection` (pour les méthodes sans `Connection` externe), `PreparedStatement` et `ResultSet` : fermeture automatique garantie même en cas d'exception.
- **`save`** utilise `Statement.RETURN_GENERATED_KEYS` et lit `ps.getGeneratedKeys()` pour **renseigner l'`id` auto-incrémenté** sur l'objet Java passé en paramètre (`entity.setId(...)`), afin que l'appelant dispose immédiatement de l'identifiant (utilisé ensuite pour `session.getId()`, etc.).
- **`Optional<T>`** au lieu de `null` pour `findById` (et recherches unitaires) : l'appelant doit traiter explicitement l'absence (`orElseThrow`, `isPresent`, `ifPresent`), ce qui rend les erreurs « introuvable » explicites. Les listes `findAll` renvoient une liste vide `[]` plutôt que `null` lorsqu'il n'y a aucun résultat.
- **`NULL` SQL et `Double` Java** : pour `montant` (`DECIMAL(10,2)` nullable), le mapping fait `double m = rs.getDouble("montant"); Double montant = rs.wasNull() ? null : m;`. C'est indispensable car `ResultSet.getDouble` renvoie `0.0` sur une valeur SQL `NULL` : sans `rs.wasNull()`, une session `ACTIF` non facturée semblerait avoir un montant de `0 DH` au lieu de `null` ! Pour l'écriture de `montant` nullable, `setObject(i, entity.getMontant())` transmet `NULL` en SQL quand la valeur Java est `null`.
- **Deux séries de méthodes (choix documenté)** :
  - les méthodes du contrat `Repository` (sans `Connection`) ouvrent leur propre connexion et la ferment immédiatement ;
  - les surcharges avec `Connection c` utilisent la connexion fournie par le service **sans la fermer** (`try (PreparedStatement ps = c.prepareStatement(sql)) { ... }` — seuls `PreparedStatement` et `ResultSet` sont dans le try-with-resources, jamais `c` !). C'est la clé technique qui permet à `enregistrerEntree` de faire un `rollback` global sur les opérations de 2 DAO différents (sinon fermer `c` dans le DAO fermerait la transaction du service !).

### 11.2 Méthode générique `DataUtils.filtrer` (Q12) et ses 3 usages (Q13)

Dans `src/smartparking/util/DataUtils.java`, signature **exactement conforme** au squelette de l'énoncé :

```java
public static <T> List<T> filtrer(List<T> elements, Predicate<T> condition) {
    return elements.stream()
            .filter(condition)
            .toList();
}
```

- **`<T>`** est le paramètre de type de la méthode (indépendant de toute classe générique, puisque `DataUtils` est une classe utilitaire finale non générique) : la **même méthode** fonctionne pour `List<Place>`, `List<Vehicule>`, `List<Stationnement>` ou n'importe quelle autre liste, sans duplication de code et sans cast.
- **`Predicate<T>`** (`java.util.function.Predicate`) est une **interface fonctionnelle** dont la méthode abstraite unique est `boolean test(T t)`. Passer un `Predicate<T>` en paramètre, c'est passer **un comportement (une règle de filtrage)** à une méthode : c'est la base de la programmation fonctionnelle en Java. On l'appelle ensuite par `.filter(condition)` sur le stream.
- **Lambdas** : `p -> p.getEtat() == EtatPlace.LIBRE` est une lambda qui implémente `Predicate<Place>` sans écrire de classe anonyme. Forme générale `(parametre) -> expression` (ici parenthèses optionnelles pour 1 paramètre unique).
- **`.toList()`** (Java 16+) collecte les éléments conservés dans une **nouvelle `List` immuable** (non modifiable : un `add`/`remove` sur la liste retournée lèverait `UnsupportedOperationException`). La liste d'entrée n'est **jamais modifiée** (principe d'immutabilité et d'absence d'effet de bord).
- Méthode générique complémentaire ajoutée dans `DataUtils` (bonus de propreté, non exigé) :
  `public static <T, R extends Comparable<R>> List<T> trierPar(List<T> elements, Function<T, R> extracteurCle)` — deux paramètres de types `<T, R>`, borne supérieure `R extends Comparable<R>` pour garantir qu'on peut comparer les clés extraites, `Comparator.comparing(extracteurCle)` et tri d'une **copie** de la liste.

Les **3 filtres exigés par Q13** utilisent bien `DataUtils.filtrer` (on peut le constater dans le code et à l'exécution) :

| Filtre Q13 | Lambda `Predicate<T>` exacte | Emplacement exact dans le code | Chemin dans le menu console | Résultat sur le jeu de données initial |
|---|---|---|---|---|
| **Places libres** (`etat == LIBRE`) | `p -> p.getEtat() == EtatPlace.LIBRE` | `ParkingService.listerPlacesLibres(int parkingId)` (ligne ~237)<br>et rappelé dans `Main.actionPlacesDisponibles` (option 6) ainsi que dans `Main.lancerDemonstrationNonInteractive` (`run.bat --demo`) | Option **`6` → Places disponibles** (saisir `1`, `2` ou `0`), ou `run.bat --demo` | **`15`** places libres au total (7 au parking 1, 8 au parking 2) ; répartition des 15 libres : `STANDARD=8`, `ELECTRIQUE=4`, `PMR=3` |
| **Véhicules électriques** (`type == ELECTRIQUE`) | `v -> v.getType() == TypeVehicule.ELECTRIQUE` | `VehiculeService.listerVehiculesElectriques()` (ligne 55) et `Main.filtrerVehiculesElectriquesConsole()` (ligne 406) | Option **`3` → `5. Filtrer les vehicules electriques`** | **`4`** véhicules électriques sur 8 (`2222-B-2`, `4444-D-4`, `6666-F-6`, `8888-H-8`) |
| **Stationnements de montant > 50 DH** | `s -> s.getMontant() != null && s.getMontant() > 50.0` | `Main.menuHistorique` cas `"4"` (lignes ~586–588), `Main.lancerDemonstrationNonInteractive` (ligne ~734) et `TestRunner` (T09) | Option **`7` → `4. Stationnements de montant > 50 DH`** | **`1`** session : celle de **55,00 DH** (11 h). Les sessions `ACTIF` (`montant == null`) sont écartées sans `NullPointerException` grâce au test court-circuit `s.getMontant() != null && ...` |

### 11.3 Stream API, références de méthode, `Comparator` et `groupingBy` (Q14, Q15)

Toutes les méthodes statistiques pures de `src/smartparking/service/StatistiqueService.java` prennent des `List<...>` en paramètre (faciles à tester avec des données connues, cf. T09) et utilisent des pipelines **Stream** déclaratifs (`.stream()` → `.filter()` → `.mapToDouble()` / `.mapToLong()` → `.sum()` / `.average()` / `collect(...)` / `.sorted()` / `.toList()`). Des méthodes de façade surchargées sans argument de liste (ex. `tauxOccupationParking(int parkingId)`, `recettesTotales()`) chargent simplement les listes via les DAO puis appellent ces mêmes méthodes pures.

| Indicateur demandé (Q14) | Méthode dans `StatistiqueService` | Pipeline Stream / opérations utilisés | Exigence Q15 illustrée |
|---|---|---|---|
| **Taux d'occupation** | `tauxOccupation(List<Place> places)` | `places.stream().filter(p -> p.getEtat() == EtatPlace.OCCUPEE).count()` puis `100.0 * nbOccupees / places.size()` (`0.0` si liste vide pour éviter une division par 0). | Lambda `Predicate<Place>` |
| **Variante hors HS (complément)** | `tauxOccupationPlacesUtilisables(List<Place> places)` | Deux `stream().filter(...) .count()` : numérateur `etat == OCCUPEE`, dénominateur `etat != HORS_SERVICE`. | Lambdas |
| **Recettes** (sessions clôturées uniquement) | `calculerRecettes(List<Stationnement> sessions)` | `.stream().filter(s -> s.getStatut() == StatutStationnement.TERMINE && s.getMontant() != null).mapToDouble(Stationnement::getMontant).sum()` | **Référence de méthode** `Stationnement::getMontant` (équivalent de `s -> s.getMontant()` mais non ambigu et direct) + `DoubleStream.sum()` |
| **Recettes par parking** | `recettesParParking(List<Stationnement> sessions, List<Place> places)` | 1) Table d'association `places.stream().collect(Collectors.toMap(Place::getId, Place::getParkingId, (a, b) -> a))` ;<br>2) `.collect(Collectors.groupingBy(s -> parkingParPlace.get(s.getPlaceId()), Collectors.summingDouble(Stationnement::getMontant)))` ;<br>3) complétion à `0.0` des parkings sans session clôturée pour garantir une clé par parking. | **`Collectors.groupingBy`** (clé classifieur `Function<Stationnement, Integer>` + collecteur en aval *downstream* `summingDouble`), **2 références de méthode** (`Place::getId`, `Place::getParkingId`, `Stationnement::getMontant`) |
| **Durée moyenne des sessions clôturées** | `dureeMoyenneMinutes(List<Stationnement> sessions)` (et `dureeMoyenneHeures` = `/ 60.0`) | `.stream().filter(s -> s.getStatut() == TERMINE && s.getDateEntree() != null && s.getDateSortie() != null).mapToLong(s -> Duration.between(s.getDateEntree(), s.getDateSortie()).toMinutes()).average().orElse(0.0)` | `mapToLong` → `OptionalDouble.average().orElse(0.0)` (pas de moyenne `NaN` ni de division par zéro si aucune session clôturée) |
| **Répartition des places par type** | `repartitionPlacesParType(List<Place> places)` | `places.stream().collect(Collectors.groupingBy(Place::getType, Collectors.counting()))` → `Map<TypePlace, Long>` | **`Collectors.groupingBy`** avec référence de méthode `Place::getType` comme classifieur et `Collectors.counting()` en aval |
| **Classement des parkings par recettes** | `classementParkingsParRecettes(...)` | `Comparator.comparingDouble((Parking p) -> recettes.getOrDefault(p.getId(), 0.0)).reversed().thenComparingInt(Parking::getId)` puis `parkings.stream().sorted(parRecettes).toList()`. | **`Comparator`** (`comparingDouble`, `.reversed()`, `thenComparingInt`), **référence de méthode** `Parking::getId`, lambda avec type explicite pour lever l'ambiguïté de surcharge du compilateur |
| **Classement par taux d'occupation** | `classementParkingsParOccupation(...)` | `Collectors.groupingBy(Place::getParkingId)` pour regrouper les places par parking, puis `Comparator.comparingDouble((Parking p) -> tauxOccupation(...)).reversed().thenComparingInt(Parking::getId)` et `.sorted(...).toList()`. | `groupingBy` + `Comparator` + référence de méthode |

**Références de méthode (`::`) utilisées dans le projet** : `Stationnement::getMontant`, `Place::getId`, `Place::getParkingId`, `Place::getType`, `Place::getNumero`, `Parking::getId`, `Place::getParkingId`. Une expression `Classe::methode` désigne la méthode sans l'exécuter sur une instance précise : elle est passée en tant qu'objet fonctionnel (`Function`, `ToDoubleFunction`, `Supplier`...) et exécutée plus tard par le Stream sur chaque élément. Syntaxe équivalente à une lambda, plus concise et typée. En outre, `Main` utilise des **références de méthode sur `this`** (`this::actionEntree`, `this::afficherParkings`, etc.) pour passer des actions au gestionnaire `executerAction`.

**Pourquoi `(Parking p) -> ...` avec le type `Parking` écrit explicitement dans certains `Comparator.comparingDouble` ?** Parce que `Comparator.comparingDouble` attend un `ToDoubleFunction<? super T, ? extends Double>` ; sans type explicite sur `p`, le compilateur Java ne peut pas toujours inférer `T` en chaînant `.reversed()` sur une expression non typée. Le type explicite `(Parking p)` lève cette ambiguïté de compilation — explication fréquente en Q/R.

### 11.4 Choix expliqué du taux d'occupation : places `HORS_SERVICE` incluses au dénominateur

L'énoncé (section 5, Partie IV, précision) impose :

> *« Le taux d'occupation actuel est `100 × nombre de places OCCUPEE / nombre total de places du parking`. Expliquez si les places HORS_SERVICE sont incluses ou non dans votre indicateur. »*

**Choix retenu et implémenté dans `tauxOccupation`** : les places **`HORS_SERVICE` sont INCLUSES au dénominateur** (conformément à la formule littérale « nombre **total** de places du parking »), avec **`nbOccupees` au numérateur** (seules les places d'état `OCCUPEE` comptent au numérateur — ni `LIBRE` ni `HORS_SERVICE`).

- **Justification** : le parc physique total d'un parking possède une capacité donnée (`capacite`) et `N` places créées ; les places `HORS_SERVICE` font partie de l'infrastructure du parking (elles ne sont temporairement pas utilisables, pas supprimées). La formule donnée par l'énoncé mesure la proportion de places totales effectivement occupées.
- **Limite / interprétation de ce choix** : ce taux **sous-estime** le remplissage de la capacité *réellement exploitable* le temps d'une panne ou d'un travail de maintenance, et **diverge volontairement de `capacite` si le nombre de places créées diffère de la capacité maximale** (notre calcul porte sur les places réellement enregistrées en table `place`, c'est-à-dire `100 × nb(OCCUPEE) / placeDAO.countByParking(...)` sur la liste des places du parking).
- **Variante complémentaire fournie pour répondre aux deux visions** : `tauxOccupationPlacesUtilisables(List<Place>)` exclut les `HORS_SERVICE` du dénominateur (`100 × OCCUPEE / (LIBRE + OCCUPEE)`). L'écran **Statistiques (option 8)** affiche **les deux valeurs côte à côte** pour chaque parking (`Taux d'occupation (HORS_SERVICE inclus) : ... | variante hors HS : ...`), ce qui permet de montrer au professeur que l'impact de l'inclusion est parfaitement maîtrisé.

Exemple chiffré sur le jeu initial (parking 1 : 10 places dont 2 `OCCUPEE` et 1 `HORS_SERVICE`) :
- Taux officiel (formule énoncé) = `100 × 2 / 10` = **20,00 %** (affiché `20,0 %` dans la liste des parkings) ;
- Variante hors HS = `100 × 2 / (10 - 1)` = `200 / 9` = **22,22 %**.

---

## 12. Jeu de données de démonstration (Q17)

Le fichier `sql/02_data.sql` insère exactement les données demandées par Q17 : **au moins 2 parkings de 10 places chacun** (capacité 10 et 10 places créées chacun) et **8 véhicules**, avec des places de types différents (`STANDARD`, `ELECTRIQUE`, `PMR`) et d'états différents (`LIBRE`, `OCCUPEE`, `HORS_SERVICE`).

### 12.1 Les 2 parkings

| `id` | `nom` | `adresse` | `capacite` (max) | Répartition des 10 places | Taux occupation (officiel) | Taux occupation (hors HS) |
|---|---|---|---|---|---|---|
| **1** | `Parking Central Gare` | `Avenue Mohammed V, Casablanca` | 10 | 7 `LIBRE`, 2 `OCCUPEE`, 1 `HORS_SERVICE` | `100 × 2/10` = **20,00 %** | `100 × 2/9` = **22,22 %** |
| **2** | `Parking Place Administrative` | `Boulevard Zerktouni, Casablanca` | 10 | 8 `LIBRE`, 1 `OCCUPEE`, 1 `HORS_SERVICE` | `100 × 1/10` = **10,00 %** | `100 × 1/9` = **11,11 %** |

### 12.2 Les 20 places

| `id` | `numero` | `type` | `etat` initial | Parking (`parking_id`) |
|---:|---|---|---|---|
| 1 | `A01` | `STANDARD` | `LIBRE` | 1 |
| 2 | `A02` | `STANDARD` | `LIBRE` | 1 |
| 3 | `A03` | `STANDARD` | `OCCUPEE` | 1 |
| 4 | `A04` | `STANDARD` | `LIBRE` | 1 |
| 5 | `A05` | `STANDARD` | **`HORS_SERVICE`** | 1 |
| 6 | `E01` | `ELECTRIQUE` | `LIBRE` | 1 |
| 7 | `E02` | `ELECTRIQUE` | `OCCUPEE` | 1 |
| 8 | `E03` | `ELECTRIQUE` | `LIBRE` | 1 |
| 9 | `P01` | `PMR` | `LIBRE` | 1 |
| 10 | `P02` | `PMR` | `LIBRE` | 1 |
| 11 | `B01` | `STANDARD` | `OCCUPEE` | 2 |
| 12 | `B02` | `STANDARD` | `LIBRE` | 2 |
| 13 | `B03` | `STANDARD` | `LIBRE` | 2 |
| 14 | `B04` | `STANDARD` | `LIBRE` | 2 |
| 15 | `B05` | `STANDARD` | `LIBRE` | 2 |
| 16 | `B06` | `STANDARD` | `LIBRE` | 2 |
| 17 | `B07` | `STANDARD` | **`HORS_SERVICE`** | 2 |
| 18 | `E01` | `ELECTRIQUE` | `LIBRE` | 2 |
| 19 | `E02` | `ELECTRIQUE` | `LIBRE` | 2 |
| 20 | `P01` | `PMR` | `LIBRE` | 2 |

Répartition totale des types sur les 20 places : **`STANDARD = 12`** (5 en P1 + 7 en P2), **`ELECTRIQUE = 5`** (3 en P1 + 2 en P2), **`PMR = 3`** (2 en P1 + 1 en P2). Les 2 places `HORS_SERVICE` sont **`id=5` (`A05`)** et **`id=17` (`B07`)** — très utiles pour tester T07 ou le refus de place hors service en direct.

### 12.3 Les 8 véhicules

| `id` | `immatriculation` | `proprietaire` | `type` | `autorisationPMR` | État initial au chargement du seed |
|---:|---|---|---|---|---|
| 1 | `1111-A-1` | Ahmed Alaoui | `NON_ELECTRIQUE` | `false` | **Stationné** sur place `id=3` (`A03`, parking 1) — session `ACTIF` 1 |
| 2 | `2222-B-2` | Sara Benali | `ELECTRIQUE` | `false` | **Stationné** sur place `id=7` (`E02`, parking 1) — session `ACTIF` 2 |
| 3 | `3333-C-3` | Youssef Amrani | `NON_ELECTRIQUE` | `false` | **Stationné** sur place `id=11` (`B01`, parking 2) — session `ACTIF` 3 |
| 4 | `4444-D-4` | Nadia El Fassi | `ELECTRIQUE` | `false` | **Libre** (aucune session `ACTIF`) — idéal pour démo entrée EV |
| 5 | `5555-E-5` | Karim Tazi | `NON_ELECTRIQUE` | `true` | **Libre** — idéal pour démo priorité `STANDARD` en auto ou choix `PMR` explicite |
| 6 | `6666-F-6` | Meryem Berrada | `ELECTRIQUE` | `true` | **Libre** — `ELECTRIQUE` avec autorisation PMR |
| 7 | `7777-G-7` | Omar Chraibi | `NON_ELECTRIQUE` | `false` | **Libre** |
| 8 | `8888-H-8` | Lina Mansouri | `ELECTRIQUE` | `false` | **Libre** |

Total : **4 `NON_ELECTRIQUE` + 4 `ELECTRIQUE`** ; **2 véhicules avec `autorisationPMR = true`** (`5555-E-5` et `6666-F-6`) ; **3 stationnés** et **5 libres**.

### 12.4 Les 7 sessions de stationnement initiales

Les 3 sessions **`ACTIF`** ont leur `date_entree` calculée par rapport à l'heure d'exécution du script (`DATE_SUB(NOW(), INTERVAL ...)`), `date_sortie = NULL` et `montant = NULL` :

| `id` | Véhicule (`vehicule_id` / immat) | Place (`place_id` / numéro) | `date_entree` | `date_sortie` | `montant` | `statut` |
|---:|---|---|---|---|---|---|
| 1 | 1 / `1111-A-1` | 3 / `A03` (P1) | `NOW() - 90 min` | `NULL` | `NULL` | `ACTIF` |
| 2 | 2 / `2222-B-2` | 7 / `E02` (P1) | `NOW() - 45 min` | `NULL` | `NULL` | `ACTIF` |
| 3 | 3 / `3333-C-3` | 11 / `B01` (P2) | `NOW() - 2 heures` | `NULL` | `NULL` | `ACTIF` |

Les 4 sessions **`TERMINE`** (historique figé à des dates fixes) ont des dates, montants et durées **connus et vérifiables à la main** :

| `id` | Véhicule (immat) | Place (`id`, numéro, parking) | `date_entree` | `date_sortie` | Durée réelle | Heures commencées | `montant` | Pourquoi ce cas est intéressant |
|---:|---|---|---|---|---|---:|---:|---|
| 4 (C1) | `7777-G-7` | 1 (`A01`, P1) | `2026-12-20 10:00:00` | `2026-12-20 12:15:00` | **135 min** (2 h 15) | 3 h | **15,00 DH** | Cas d'exemple exact de l'énoncé (2 h 15 → 15 DH) |
| 5 (C2) | `8888-H-8` | 6 (`E01`, P1) | `2026-12-21 08:00:00` | `2026-12-21 19:00:00` | **660 min** (11 h) | 11 h | **55,00 DH** | **Seul montant strictement `> 50 DH`** du jeu initial (filtre Q13) |
| 6 (C3) | `4444-D-4` | 12 (`B02`, P2) | `2026-12-22 14:00:00` | `2026-12-22 15:00:00` | **60 min** (1 h) | 1 h | **5,00 DH** | Cas minimal exact d'1 heure (5 DH) ; le véhicule `4444-D-4` est désormais **libre** car cette ancienne session est `TERMINE` |
| 7 (C4) | `5555-E-5` | 20 (`P01`, P2, `PMR`) | `2026-12-23 09:00:00` | `2026-12-23 12:30:00` | **210 min** (3 h 30) | 4 h | **20,00 DH** | Montre un véhicule PMR autorisé sur place `PMR` ; session terminée donc place actuellement `LIBRE` |

*(Les 4 places visées par des sessions `TERMINE` sont aujourd'hui `LIBRE` — parfaitement cohérent avec la sortie qui libère la place — et les 3 places visées par des sessions `ACTIF` sont `OCCUPEE`.)*

### 12.5 Valeurs de référence attendues sur ce seed (option 8 / `run.bat --demo`)

Ces valeurs permettent de vérifier visuellement l'application avant toute entrée/sortie manuelle (et après `setup-db.bat` ou `sql/02_data.sql`) :

| Indicateur | Calcul manuel | Valeur exacte |
|---|---|---|
| Nombre de parkings / places / véhicules | — | 2 / 20 / 8 |
| Taux d'occupation P1 (HORS_SERVICE inclus) | `100 × 2 / 10` | **20,00 %** (formaté `20,00 %` en option 8, `20,0 %` en option 1) |
| Taux d'occupation P2 (HORS_SERVICE inclus) | `100 × 1 / 10` | **10,00 %** |
| Taux d'occupation **global** (officiel) | `100 × (2 + 1) / 20` = `300 / 20` | **15,00 %** |
| Variante hors HS : P1 / P2 | `200/9` et `100/9` | **22,22 %** et **11,11 %** |
| Recettes parking 1 | `15 + 55` (sessions 4 et 5) | **70,00 DH** |
| Recettes parking 2 | `5 + 20` (sessions 6 et 7) | **25,00 DH** |
| **Recettes totales** | `15 + 55 + 5 + 20` (ou `70 + 25`) | **95,00 DH** |
| **Durée moyenne** des sessions clôturées | `(135 + 660 + 60 + 210) / 4` = `1065 / 4` | **266,25 min** (affiché `266,25 min (environ 4 h 26 min)`) |
| Répartition par type (`groupingBy`) | 12 STANDARD, 5 ELECTRIQUE, 3 PMR | `{STANDARD=12, ELECTRIQUE=5, PMR=3}` (ordre de l'enum dans la map) |
| Filtre places libres | 7 (P1) + 8 (P2) | **15** places libres (`STANDARD=8`, `ELECTRIQUE=4`, `PMR=3`) |
| Filtre véhicules électriques | `2222-B-2`, `4444-D-4`, `6666-F-6`, `8888-H-8` | **4** véhicules électriques |
| Filtre montant > 50 DH | Seule la session de 55 DH dépasse 50 DH | **1** session (55,00 DH) |
| Classement par recettes | 70 DH > 25 DH | 1. Parking Central Gare (70,00 DH), 2. Parking Place Administrative (25,00 DH) |
| Classement par taux d'occupation | 20 % > 10 % | 1. Parking Central Gare (20,00 %), 2. Parking Place Administrative (10,00 %) |

---

## 13. Tests obligatoires T01 à T10 (Q18)

### 13.1 Comment exécuter la suite

Trois façons équivalentes (toutes appellent la même classe `smartparking.test.TestRunner`) :

```bat
tests.bat
```

ou depuis le menu principal de l'application : option **`9`** → option **`1. Lancer les tests obligatoires T01 - T10`** (puis `0` pour revenir au menu principal) ;

ou directement en ligne de commande après compilation :

```bat
java -Dfile.encoding=UTF-8 -cp "out;lib/*" smartparking.test.TestRunner
```

**Code retour (exit code)** : `TestRunner.main` fait `System.exit(code)` avec `code = 0` **uniquement si `nbReussis == 10` et `nbEchoues == 0`** (sinon `1`). Cela permet de l'utiliser dans un script d'intégration ou un pipeline.

### 13.2 Isolation, rejouabilité et non-altération du jeu de données (points importants)

1. **Données temporaires isolées** : chaque exécution calcule un `suffixe = 10000 + (System.currentTimeMillis() % 89999)` unique (ex. `71884`). Tous les parkings créés pour les tests s'appellent `PARKING_TEST_...` et tous les véhicules de test ont une immatriculation suffixée (`T01V-<suffixe>`, `ZZZ-<suffixe>`, etc.). Aucun véhicule ni parking du seed `02_data.sql` n'est modifié par les tests. *(Exception de lecture : T05 et T09 créent leurs propres listes/données contrôlées ; T09 réaffiche ensuite à titre illustratif les statistiques de la base courante avant nettoyage, voir §13.4.)*
2. **Mémorisation des identifiants créés** : trois listes `parkingIdsCrees`, `placeIdsCrees`, `vehiculeIdsCrees` enregistrent les clés primaires de toutes les entités temporaires au moment de leur insertion (et non par `LIKE '%...%'` risqué sur des données réelles).
3. **Nettoyage systématique en `finally` et en UNE transaction** : que les tests réussissent, échouent ou qu'une exception bloquante survienne, le bloc `finally` de `executer()` appelle `nettoyerDonneesTest()`, qui :
   - ouvre une `Connection` avec `setAutoCommit(false)` ;
   - supprime dans l'ordre inverse des clés étrangères : `stationnement` où `vehicule_id IN (...)` (tous les véhicules de test, y compris ceux rattachés à des places de test), puis les `place` créées par `id IN (...)`, puis les `vehicule` par `id IN (...)`, puis les `parking` par `id IN (...)` (avec `PreparedStatement` et paramètres `?` construits dynamiquement selon le nombre d'éléments) ;
   - fait `c.commit()` si tout réussit, `c.rollback()` si une `SQLException` survient, et referme par try-with-resources.
4. **Résultat** : on peut relancer `tests.bat` **dix fois de suite** ou l'appeler 10 fois depuis le menu `9 → 1` : il obtient **10/10 PASSED** à chaque fois et laisse en base exactement les mêmes **20 places, 8 véhicules, 3 sessions `ACTIF` et 95,00 DH de recettes `TERMINE`** que le script `02_data.sql`. Vérifié par requêtes SQL après exécution.

### 13.3 Résumé des 10 scénarios et résultats obtenus

Le tableau complet détaillé (attendu officiel de l'énoncé, dispositif, résultat réel et ligne exacte du journal `docs/captures/03_tests_T01_T10.txt`) se trouve dans **`docs/rapport.md` / `docs/rapport.html`**.

| Test | Scénario officiel (énoncé) | Attendu officiel | Résultat réel obtenu (exécuté sur MySQL 8.0.31) | Verdict |
|---|---|---|---|---|
| **T01** | Entrée d'un véhicule connu, place disponible | Place `OCCUPEE` et session `ACTIF` créée | Session créée (`statut=ACTIF`, `montant=null`, `dateSortie=null`), place `T01A` passe à `OCCUPEE` en base, aperçu et persistance conformes | **PASSED** |
| **T02** | Entrée d'un véhicule inconnu | `VehiculeIntrouvableException` | `VehiculeIntrouvableException` levée pour `ZZZ-<suffixe>` ; nombre total de sessions `ACTIF` en base **strictement inchangé** (compté avant/après par SQL) | **PASSED** |
| **T03** | Deuxième entrée d'un véhicule déjà stationné | `StationnementActifException` | 1re entrée OK ; 2e entrée → `StationnementActifException` ; nombre de sessions `ACTIF` de ce véhicule en SQL = **exactement 1** | **PASSED** |
| **T04** | Aucune place compatible libre | `PlaceIndisponibleException` | Parking de 2 places : `S01` STANDARD (prise par un occupant) et `P01` PMR `LIBRE` mais véhicule testé `autorisationPMR=false` → aucune place compatible libre → `PlaceIndisponibleException` ; `P01` reste **`LIBRE`** (non volée) et 0 session créée pour ce véhicule | **PASSED** |
| **T05** | Sortie après 2 h 15 | `15 DH` ; session clôturée ; place `LIBRE` | Entrée à `2026-12-28 10:00`, sortie à `12:15` (135 min) → montant = **15,0 DH**, session **`TERMINE`**, `dateSortie` non nulle, place **`LIBRE`**. Contrôles bonus internes : 20 min → 5 DH et 1 h → 5 DH | **PASSED** |
| **T06** | Sortie sans session active | `StationnementIntrouvableException` | Véhicule connu sans session `ACTIF` → `enregistrerSortie` lève `StationnementIntrouvableException` ; 0 session modifiée | **PASSED** |
| **T07** | Attribution d'une place `HORS_SERVICE` | Opération refusée | **3 sous-contrôles vérifiés** : ① demande explicite de la place `HS1` (`HORS_SERVICE`) via `enregistrerEntreeSurPlace` → `PlaceIndisponibleException` ; ② en affectation automatique dans ce parking, la place `OK1` (`LIBRE`) est choisie et jamais `HS1` ; ③ `mettreHorsService` sur une place `OCCUPEE` → `OperationInvalideException`. Puis sortie normale | **PASSED** |
| **T08** | Entrée d'un véhicule électrique | Affectation compatible, conforme à la priorité définie | Parking test avec `A-STD` (`STANDARD`), `Z-EL1` et `Z-EL2` (`ELECTRIQUE`), `P01` (`PMR`), véhicule `ELECTRIQUE` avec `autorisationPMR=false` : ① EV1 → **`Z-EL1`** (borne électrique prioritaire malgré un nom alphabétiquement après `A-STD` !) ; ② EV2 → **`Z-EL2`** ; ③ EV3 (quand les 2 bornes sont prises) → **`A-STD`** (repli `STANDARD`). Prouve que c'est le **type/priorité** qui décide et non l'ordre alphabétique des numéros (seul départage à rang égal) | **PASSED** |
| **T09** | Statistiques sur données connues | Résultats vérifiables manuellement | Méthodes pures testées sur des **listes en mémoire entièrement maîtrisées** : taux P1 = **30,00 %** (`OCCUPEE=3/10`, avec HS incluses), variante hors HS = **37,5 %** (`3/8`), répartition des 20 places `STANDARD=18, ELECTRIQUE=1, PMR=1` (1 HS), recettes totales = **95,00 DH** (`P1=70,00`, `P2=25,00`) avec **1 session `ACTIF` exclue** des recettes, durée moyenne = **266,25 min**, classement par recettes `[id 101, id 102]`, filtres `DataUtils.filtrer` (15 libres, 2 EV sur 3, 1 session > 50 DH de 55 DH). Tous les écarts à 0 vérifiés par assertions | **PASSED** |
| **T10** | Erreur simulée en cours de transaction | Rollback : aucune modification partielle | `Connection` manuelle en `setAutoCommit(false)` : ① `placeDAO.update` met `RB1` à `OCCUPEE` ; ② `INSERT` SQL d'une session avec `date_sortie = debut.minusHours(1)` → **échec volontaire de la 2e requête** par la contrainte réelle MySQL `chk_stat_dates` (`SQLIntegrityConstraintViolationException`) ; `c.rollback()` exécuté. Relecture en base : place `RB1` **`LIBRE`** et **0 session** associée → aucune modification partielle persistée | **PASSED** |

**Bilan global obtenu** (log réel `docs/captures/03_tests_T01_T10.txt`) :
`BILAN : 10 test(s) reussi(s), 0 echec(s) sur 10.` — `RESULTAT GLOBAL : TOUS LES TESTS OBLIGATOIRES SONT VALIDES [OK]`.

### 13.4 Deux précisions honnêtes pour la soutenance sur T09 et T10

- **Pourquoi voit-on des lignes `PARKING_TEST_*` dans le bloc « stats actuelles de la base MySQL » de T09 ?**
  Les assertions de T09 (celles qui décident du verdict `PASSED`) sont calculées sur les **listes Java construites en mémoire** dans la méthode `t09_statistiquesDonneesConnues()` (listes de 20 places et de 5 sessions créées spécialement pour le test). Après ces vérifications réussies, la méthode affiche un bloc purement **illustratif** intitulé `[A titre d'illustration - stats actuelles de la base MySQL]`, lisant la base réelle via les DAO **à ce moment précis**. Comme T01 à T08 ont créé des données temporaires qui ne sont nettoyées **qu'à la fin de `executer()` dans le bloc `finally`**, ce bloc illustratif montre transitoirement les parkings de test en cours d'existence (y compris `PARKING_TEST_*`) **en plus** des parkings initiaux. Juste après l'affichage, le bloc `finally` supprime toutes ces données temporaires : la base est immédiatement revenue au seed exact. *(Vérifié par SQL après `tests.bat` : 2 parkings, 20 places, 8 véhicules, 95,00 DH.)*
- **Pourquoi T10 utilise-t-il une `Connection` SQL brute plutôt que d'appeler simplement `enregistrerEntree` ?**
  Parce que dans le service `enregistrerEntree` et `enregistrerSortie`, **tous les contrôles métier** (`date_sortie > date_entree`, compatibilité, capacité...) sont validés **avant** la première écriture SQL (bonne pratique : fail-fast). Une erreur métier préalable n'écrit rien du tout, ce qui ne prouve pas que `rollback` annule une **première écriture déjà effectuée** ! Pour tester réellement le mécanisme de rollback JDBC après une écriture partielle, T10 fait volontairement passer la **1re écriture** (`UPDATE place` → `OCCUPEE`) en transaction non commitée, puis provoque l'**échec de la 2e écriture** par une contrainte SQL réelle (`chk_stat_dates` via un `INSERT` avec `date_sortie` antérieure à `date_entree`), puis appelle `c.rollback()` et vérifie que la **1re écriture a bien été annulée** (place redevenue `LIBRE`). C'est la preuve directe que le SGBD annule l'ensemble de la transaction non commitée.

---

## 14. Bonus A — Threads

### 14.1 Code et principe

Fichier : `src/smartparking/bonus/SimulationThreads.java`. Lancement : `threads-demo.bat`, menu `9 → 2`, ou `java -cp "out;lib/*" smartparking.bonus.SimulationThreads`. Le fonctionnement principal de l'application **ne dépend pas** de cette classe.

1. **Création d'un terrain de concurrence isolé et temporaire** :
   - Un parking temporaire `PARKING_THREADS_<suffixe>` (capacité 3) contenant **2 places `STANDARD` `LIBRE`** (`S1`, `S2`) et **1 place `STANDARD` `HORS_SERVICE` piège** (`HS`) ;
   - **10 véhicules `NON_ELECTRIQUE` distincts** (`TH01-<suffixe>` à `TH10-<suffixe>`), chacun ayant une immatriculation unique, sans stationnement actif. On utilise **10 véhicules différents** pour tester précisément la règle « **la même place n'est jamais attribuée à deux véhicules** » (et non la règle de double entrée d'un même véhicule qui est couverte par T03).
2. **Synchronisation du départ réellement simultané** :
   - Un pool de **10 threads fixes** (`Executors.newFixedThreadPool(10)`) exécute les demandes.
   - Deux verrous de synchronisation `CountDownLatch` :
     - `tousPrets = new CountDownLatch(10)` : chaque thread fait `countDown()` dès qu'il démarre et appelle ensuite `ligneDepart.await()` ; le thread principal attend `tousPrets.await(5, TimeUnit.SECONDS)` pour être certain que **les 10 threads sont effectivement lancés et en attente** (sinon les premiers threads auraient pris les places avant même que les derniers soient créés, ce qui ne serait pas un vrai test de simultanéité !).
     - `ligneDepart = new CountDownLatch(1)` : barrière de départ fermée (`1`) ; tous les threads sont bloqués sur `ligneDepart.await()` ; le thread principal appelle **une seule fois** `ligneDepart.countDown()` → la barrière passe à `0` et **tous les threads se réveillent en même temps** pour appeler `stationnementService.enregistrerEntree(immat, parking.getId())`.
   - Les résultats sont collectés dans une **`ConcurrentLinkedQueue<ResultatThread>`** (collection thread-safe non bloquante : pas de `ArrayList` partagée sans synchronisation qui risquerait de perdre des éléments ou de corrompre sa structure sous écritures concurrentes). Chaque thread mesure aussi sa latence via `System.nanoTime()`.
   - Le thread principal attend la fin de chaque tâche par `f.get(60, TimeUnit.SECONDS)` sur les `Future<?>` (protection contre un blocage infini), puis `pool.shutdown()` et `pool.awaitTermination(...)`.
3. **Chaque thread passe par le VRAI service métier et sa PROPRE connexion JDBC** :
   - `stationnementService` n'est pas verrouillé par un `synchronized` Java ; chaque appel à `enregistrerEntree` ouvre une nouvelle `Connection` physique (`autoCommit=false`, `READ_COMMITTED`), pose `SELECT ... FOR UPDATE` sur `vehicule` puis `parking`, choisit une place libre compatible, insère la session, met la place à `OCCUPEE` et fait `commit`. Les transactions se sérialisent **dans MySQL** grâce aux verrous InnoDB.
4. **Six critères de succès tous vérifiés** (code retour `0` uniquement si les 6 sont vrais) :
   - `nbSucces == 2` exactement ;
   - `nbRefusPlace == 8` exactement (toutes les 8 autres requêtes ont reçu une **`PlaceIndisponibleException`** métier normale, pas un crash) ;
   - `nbErreursInattendues == 0` (aucune `SQLException` de deadlock non résolu, timeout, `NullPointerException`, etc.) ;
   - `placesAttribuees.size() == nbSucces` (les 2 succès portent sur **2 `placeId` distincts** : `S1` et `S2`) ;
   - requête **SQL directe en base** comptant les places ayant plus d'une session `ACTIF` :
     `SELECT COUNT(*) FROM (SELECT place_id FROM stationnement WHERE place_id IN (...) AND statut = 'ACTIF' GROUP BY place_id HAVING COUNT(*) > 1) AS doubles` → **résultat = 0** ;
   - la place piège `HS` est toujours **`HORS_SERVICE`** après la rafale (`parkingService.obtenirPlace(hs.getId()).getEtat()`).
5. **Nettoyage** : bloc `finally` supprimant toutes les sessions, places, véhicules et le parking temporaires dans une transaction (`commit`/`rollback`) → le seed reste intact.

### 14.2 Résultat réel obtenu

Journal complet : `docs/captures/04_bonus_threads.txt` (et capture `04_bonus_threads_simulation_complete.png`).
- `Nombre de SUCCES : 2 (attendu 2)`
- `Refus PlaceIndisponible : 8 (attendu 8)`
- `Erreurs inattendues : 0 (attendu 0)`
- `Places distinctes attribuees: 2 (doit etre egal au nombre de succes)`
- `Verification SQL (GROUP BY place_id HAVING COUNT(*)>1 sur ACTIF) : 0 place(s) en double (attendu 0)`
- `Etat place piege HORS_SERVICE apres concurrence : HORS_SERVICE (attendu HORS_SERVICE)`
- `[SUCCES] Aucune place n'a ete attribuee a deux vehicules. La coherence BD est garantie.`

### 14.3 Pourquoi un simple `synchronized` local ne protège pas plusieurs processus sur le même SGBD (explication exigée par l'énoncé)

C'est un point explicitement demandé dans la section « Bonus A » de l'énoncé. Voici l'argumentaire complet et rigoureux :

1. **La portée mémoire d'un mot-clé Java `synchronized`** :
   - En Java, `synchronized` verrouille un **moniteur (mutex) associé à un objet Java précis situé dans le tas (heap) de la JVM courante**. C'est un mécanisme du système d'exécution Java *local à un processus OS*.
   - Un verrou Java ne connaît **rien** de la base de données MySQL et MySQL ne connaît **rien** des moniteurs Java.
2. **Cas 1 : plusieurs threads dans la MÊME JVM — `synchronized` ne suffit que si toutes les instances partagent LE MÊME verrou** :
   - Si l'on écrit `synchronized (this)` ou `synchronized (place)` dans une méthode d'un `StationnementService` ou d'une `Place` : ici `new StationnementService()` est créé dans plusieurs endroits (ou chaque thread a sa propre instance de service) → verrouiller `this` verrouille des **objets différents** ! Deux threads synchronisés sur deux instances différentes `s1` et `s2` entrent en même temps dans leur bloc `synchronized` et croient tous les deux que la place est libre !
   - Même sur un objet `Place` chargé par `findById` : deux threads font deux `SELECT` séparés → **deux objets Java `Place` distincts** en mémoire représentant la **même ligne SQL**. Synchroniser sur `place` (l'objet Java) ne synchronise pas les deux threads ! Pour que `synchronized` marche dans une seule JVM, il faudrait un **verrou unique statique global** (`private static final Object VERROU = new Object();` ou méthode `synchronized` statique) partagé par toute la JVM — ce qui créerait un goulot d'étranglement mondial (sérialisation de tous les parkings sans distinction, pas de parallélisme même sur des parkings indépendants) et ne marcherait toujours que dans une seule JVM.
3. **Cas 2 : plusieurs PROCESSUS / JVM différentes sur le même SGBD — `synchronized` est totalement aveugle** :
   - Imaginez deux applications Java lancées sur le même poste (deux `java.exe`, donc **deux JVM et deux tas mémoire distincts**) ou sur **deux machines différentes**, toutes deux connectées au même serveur MySQL.
   - La JVM A a son objet `VERROU` en adresse mémoire `0x7f...A` ; la JVM B a son propre objet `VERROU` en adresse `0x7f...B`. Verrouiller `VERROU` dans A n'empêche **en aucun cas** le thread de B de passer son propre `synchronized` **au même instant**.
   - Scénario d'erreur sans protection BDD (même si toutes les JVM étaient parfaitement `synchronized` en interne) :
     - t=1 : Processus A lit `SELECT etat FROM place WHERE id=6` → `LIBRE` ;
     - t=2 : Processus B lit `SELECT etat FROM place WHERE id=6` → `LIBRE` (il ne sait pas que A est dans son bloc `synchronized` !) ;
     - t=3 : Processus A fait `INSERT stationnement` + `UPDATE place etat='OCCUPEE'` → commit ;
     - t=4 : Processus B (qui a lu `LIBRE` à t=2) fait `INSERT stationnement` + `UPDATE place etat='OCCUPEE'` → commit.
     - Résultat : **2 sessions `ACTIF` pointent sur la même place `id=6`**, et 2 véhicules différents croient chacun avoir réservé la place `E01` ! C'est la classique **condition de compétition (*race condition*) de type « lecture-modification-écriture »** : la vérification et l'écriture ne forment pas une opération indivisible face aux autres processus.
4. **La bonne solution : déplacer l'exclusion mutuelle là où est la donnée partagée, c'est-à-dire dans le SGBD** :
   - Toutes les transactions de tous les processus et de toutes les machines passent par le **même serveur MySQL**.
   - `SELECT ... FOR UPDATE` demande à **InnoDB** (moteur transactionnel de MySQL, côté serveur) de poser un **verrou exclusif de ligne persistant jusqu'au `commit` ou `rollback` de la transaction**. Ce verrou est **global au serveur MySQL** : il est respecté par **tous** les clients, qu'ils soient dans la même JVM, dans des processus OS différents ou sur des machines physiques différentes.
   - Le second processus qui tente `SELECT ... WHERE id = ? FOR UPDATE` est **bloqué par MySQL lui-même** (file d'attente de verrous InnoDB) jusqu'à la fin de la transaction du premier ; à son réveil, sous `READ_COMMITTED`, ses lectures voient l'état commité par le premier (`OCCUPEE` / place non libre) et il lève proprement `PlaceIndisponibleException`.
   - Ainsi, **atomicité transactionnelle + verrous de base de données** protègent à la fois les threads d'une même JVM **et** les processus indépendants.

---

## 15. Bonus B — Sockets TCP

### 15.1 Code fourni

Package `smartparking.bonus` (3 classes, totalement indépendantes du fonctionnement principal) :

| Fichier | Rôle |
|---|---|
| `ServeurParking.java` | Serveur TCP utilisant **`java.net.ServerSocket`**. Écoute sur le port **`5050`** par défaut (`public static final int PORT_PAR_DEFAUT = 5050`, modifiable par argument : `ServeurParking` ou `server.bat [port]`). Appelle les **services métier réels** (`ParkingService`, `StationnementService`). |
| `ClientParking.java` | Client TCP utilisant **`java.net.Socket`**. Peut fonctionner en mode interactif (saisie clavier `client> `), en mode `--demo`, ou exécuter une liste de commandes passées en arguments. Fournit la méthode statique réutilisable `ClientParking.executerCommandes(String host, int port, List<String> commandes)` et la classe `ClientParking.Reponse` (`boolean ok`, `List<String> lignes`). |
| `DemoSockets.java` | Démonstration automatique et auto-nettoyée : trouve un **port libre** (`new ServerSocket(0)` → port éphémère attribué par l'OS), lance un `ServeurParking` sur un thread dédié en arrière-plan (`daemon`), attend son démarrage effectif (`attendreDemarrage()` basé sur un `CountDownLatch`), exécute une séquence complète de commandes via `ClientParking` sur un vrai socket TCP, vérifie toutes les réponses et l'état final en base, arrête le serveur proprement par `STOP` et supprime les données temporaires. |

Lancement :
- **Démo automatique tout-en-un** : `sockets-demo.bat` (ou menu `9 → 3`).
- **Vrai client / serveur en 2 processus (2 terminaux)** :
  - Terminal 1 : `server.bat` (ou `server.bat 5050` ou `server.bat 6060`) ;
  - Terminal 2 : `client.bat` (interactif), `client.bat --demo`, ou `client.bat --port 5050 "LIST_PLACES 2" "ENTER 7777-G-7 2" "EXIT 7777-G-7 135" QUIT`.

### 15.2 Format du protocole applicatif (documenté conformément à l'énoncé)

Protocole **texte simple en UTF-8** sur TCP (`java.net.Socket`), s'inspirant du principe des protocoles textuels ligne par ligne (style SMTP/FTP mais minimaliste et à délimiteur explicite) :

- **Encodage** : `StandardCharsets.UTF_8` partout (`InputStreamReader` et `OutputStreamWriter` construits explicitement avec `StandardCharsets.UTF_8` des deux côtés → aucun problème d'encodage machine dépendant du poste).
- **Framing (découpage des messages)** : TCP est un **flux d'octets continu sans frontière de message** : un seul `write` peut arriver en deux morceaux ou fusionné avec un autre. On utilise donc des **`BufferedReader` / `PrintWriter` orientés ligne** avec des **marqueurs explicites de fin de message** :
  - Le **client** envoie **une commande par ligne** terminée par un retour à la ligne (`\n`, via `out.println(commande)` où `PrintWriter` a `autoFlush = true`).
  - Le **serveur** lit chaque ligne complète avec `in.readLine()`, la découpe en mots par `commande.split("\\s+")` (un ou plusieurs espaces/tabs), et met le **verbe en majuscules** (`mots[0].toUpperCase(Locale.ROOT)` → les verbes sont **insensibles à la casse**, `enter` et `ENTER` sont équivalents).
- **Deux types de réponses du serveur**, **toujours** terminées par une ligne contenant exactement **`END`** :

  **1) Succès** :
  ```text
  OK\n
  <ligne de données 1>\n
  ...
  <ligne de données N>\n
  END\n
  ```
  (Le nombre de lignes de données peut être nul : il y a toujours au moins le statut `OK` puis `END`.)

  **2) Erreur (métier, format, paramètre numérique ou technique SQL)** :
  ```text
  ERR <message d'erreur sur une seule ligne>\n
  END\n
  ```
  Les retours à la ligne éventuels dans `message` sont remplacés par des espaces (`message.replace('\n', ' ')` dans `repondreErreur`) pour garantir que `ERR ...` tient **toujours sur une seule ligne** — le client sait ainsi que tout texte jusqu'à `END` fait partie du message.

- **Pourquoi le délimiteur `END` est indispensable** :
  > **Lecture des journaux (`05`, `06`) — ne pas confondre fil réseau et affichage console** : sur le **réseau**, une erreur arrive bien sous la forme d'une seule ligne `ERR <message>` suivie de `END`. En revanche, lorsque `ClientParking.executerCommandes` **affiche** la réponse à l'écran, il appelle `Reponse.toString()` qui réimprime joliment `OK` ou `ERR` sur sa propre ligne, puis chaque ligne de contenu préfixée de 3 espaces (`\n   `). C'est pour cela que dans les captures on lit `ERR` puis en dessous `   [StationnementActifException] ...` : c'est la ré-édition conviviale du message reçu, pas le format brut du socket.

  Sans `END`, comment le client saurait-il qu'il a reçu **toute** la réponse ? Pour `LIST_PLACES`, le nombre de lignes varie (20 places, 10 places, 0...). Si le client lisait jusqu'à fermeture du flux (`readLine()` → `null`), cela imposerait de **fermer la connexion TCP après chaque commande** (coûteux : nouvelle poignée de main TCP + nouveau socket à chaque fois). Grâce au marqueur `END` :
  - la boucle de lecture du client (`while ((ligne = in.readLine()) != null) { if (ligne.equals("END")) return rep; ... }`) sait **exactement** quand la réponse courante est complète ;
  - la **connexion TCP reste ouverte (persistante)** et le client peut envoyer immédiatement une deuxième, troisième... commande sur **le même socket** (session conversationnelle). Nous l'avons démontré concrètement dans `DemoSockets` et `06` où **7 commandes** passent sur un **seul** socket (on voit d'ailleurs le même `socket local port` au début et une seule ligne `Socket ferme` à la fin du cycle côté serveur).
- **Message d'accueil** : dès qu'un client se connecte, le serveur lui envoie immédiatement (avant même la première commande) une trame au même format :
  ```text
  OK
  Bienvenue sur SmartParking Server. Commandes : LIST_PLACES [parkingId], ENTER <immat> [parkingId], EXIT <immat> [min], QUIT
  END
  ```
  Le client lit ce message d'accueil **avant** d'envoyer sa première commande (pour ne pas confondre l'accueil avec la réponse à `LIST_PLACES`).

### 15.3 Commandes supportées, réponses réelles et codes d'erreur

| Commande (verbe insensible à la casse) | Paramètres | Effet côté serveur (vrais services métier appelés) | Réponse `OK` typique (contenu avant `END`) |
|---|---|---|---|
| `LIST_PLACES` | aucun | Liste les 20 places de tous les parkings via `parkingService.listerPlaces()` | `Nombre de places : 20` puis une ligne par place : `parkingId=1 (Parking Central Gare) \| placeId=1 \| numero=A01 \| type=STANDARD \| etat=LIBRE` *(les espaces autour de `|` existent dans la sortie réelle)* |
| `LIST_PLACES 1` (ou `2`, etc.) | `parkingId` entier | Vérifie que le parking existe (`obtenirParking`) puis liste ses places via `listerPlacesParParking` | `Nombre de places : 10` puis les 10 lignes du parking demandé |
| `ENTER <immatriculation>` | `immatriculation` (obligatoire) | Appelle `stationnementService.enregistrerEntree(immat, parkingId)` **sans préciser de parking** : parcourt les parkings dans l'ordre (`parkingService.listerParkings()`) et tente une entrée dans chacun jusqu'à trouver une place compatible libre (attrape `PlaceIndisponibleException` d'un parking pour essayer le suivant ; si aucun parking n'a de place compatible, lève `PlaceIndisponibleException` avec le dernier motif). `StationnementActifException` (déjà stationné) et `VehiculeIntrouvableException` (inconnu) **remontent aussitôt** sans essayer d'autres parkings. | `Entree acceptee pour 4444-D-4 : parking 'Parking Central Gare' (id=1), place E01 (ELECTRIQUE, id=6), session id=8` |
| `ENTER <immatriculation> <parkingId>` | `immat` + `parkingId` entier | Entrée directement dans le parking précisé (mêmes règles et transactions qu'en console) | Même format `Entree acceptee pour ...` avec le parking demandé |
| `EXIT <immatriculation>` | `immatriculation` | Sortie **réelle** à l'heure système actuelle : `enregistrerSortie(immat)`. Le montant dépend de la durée écoulée depuis `date_entree` de la session. | `Sortie acceptee pour <immat> : montant=<montant avec point> DH, statut=TERMINE, place <numero> -> LIBRE` (ex. `montant=10.00 DH` après 90 min passées depuis le seed) |
| `EXIT <immatriculation> <minutes>` | `immat` + durée simulée en minutes (`long`) | **Sortie simulée** : appelle `enregistrerSortieSimulee(immat, minutes)` → sortie à `dateEntree + minutes`. Ex. `EXIT 7777-G-7 135` → 135 min = 2 h 15 → 3 h commencées → **15,00 DH** (affiché `15.00` car formaté avec `Locale.ROOT` côté serveur). | `Sortie acceptee pour 7777-G-7 : montant=15.00 DH, statut=TERMINE, place B02 -> LIBRE` *(ligne réellement capturée dans le log `06`)* |
| `QUIT` | aucun | Ferme **uniquement la session de ce client** (`break` de la boucle de lecture du client, fermeture de son socket par try-with-resources). Le serveur continue de tourner pour les autres clients ! | `OK` + `Connexion fermee par le client. Au revoir.` + `END` |
| `STOP` | aucun | Commande d'administration locale : envoie la réponse OK puis appelle `arreter()` sur le serveur (fermeture de l'écoute TCP et arrêt du pool de threads). Le serveur s'arrête **pour tout le monde**. | `OK` + `Arret du serveur demande.` + `END` |

*(À noter sur `STOP` : `arreter()` est appelée depuis le thread de traitement du client juste après l'envoi de la réponse `END` et exécute `poolClients.shutdownNow()`. La réponse `OK / Arret du serveur demande. / END` est bien envoyée et reçue dans notre test réel, mais par précaution `DemoSockets` entoure l'envoi de `STOP` d'un `try/catch` tolérant une fermeture rapide de socket. `arreter()` est **idempotente** : elle vérifie `!serverSocket.isClosed()` et `poolClients != null`, donc l'appeler deux fois — notamment depuis `STOP` puis depuis le shutdown hook à la sortie de la JVM — est totalement sans risque.)*

**Gestion structurée des erreurs du serveur** (toutes renvoyées au format `ERR <message>\nEND\n` sans faire tomber le thread serveur ni fermer brutalement la connexion du client, qui peut continuer à dialoguer) :

| Situation | Ligne `ERR` renvoyée au client (réellement observée) |
|---|---|
| Commande inconnue (ex. `COMMANDE_INVALIDE`) | `ERR Commande inconnue 'COMMANDE_INVALIDE'. Commandes : LIST_PLACES, ENTER, EXIT, QUIT.` |
| Commande vide (ligne d'espaces) | `ERR Commande vide.` |
| Mauvais nombre d'arguments (ex. `ENTER` sans immat, `LIST_PLACES 1 2`) | `ERR Format attendu : ENTER <immatriculation> [parkingId]` (ou le format correspondant) |
| Paramètre numérique non entier (ex. `ENTER 4444-D-4 abc`, `EXIT 4444-D-4 xyz`) | `ERR Parametre numerique invalide : For input string: "abc"` (capture de `NumberFormatException`) |
| Erreur métier (`SmartParkingException` et ses 5 sous-classes) | `ERR [VehiculeIntrouvableException] Vehicule inconnu : l'immatriculation 'INCONNU-DEMO' n'est pas enregistree.`<br>`ERR [StationnementActifException] Le vehicule '7777-G-7' possede deja une session active (stationnement id=8, place id=12). Double entree interdite.`<br>`ERR [StationnementIntrouvableException] Aucune session de stationnement active pour le vehicule '4444-D-4' : sortie impossible.` |
| Erreur technique SQL (`SQLException`) | `ERR [Erreur technique SQL] <message SQL>` renvoyé au client + **stack trace SQL complète affichée sur `System.err` du serveur** (comme Q11, on ne masque pas les erreurs techniques). |

Note côté client : `ClientParking` lit la première ligne, déduit `ok = premiere.equals("OK")` (sinon `false` et retire le préfixe `"ERR "` pour ne garder que le message), puis accumule les lignes suivantes dans `rep.lignes` jusqu'à `"END"`. Il lève une `IOException` explicite si le serveur ferme la connexion de façon inattendue avant `END` (`Fin de flux inattendue avant la ligne END.`). En mode `executerCommandes`, un délai maximal de lecture `socket.setSoTimeout(15000)` (15 secondes) évite qu'un client reste bloqué indéfiniment si un serveur plante.

### 15.4 Fermeture des connexions (exigence explicite de l'énoncé)

C'est l'un des deux points à documenter obligatoirement pour le bonus B. Voici tous les mécanismes mis en œuvre :

1. **Côté serveur — fermeture systématique des ressources de chaque client par `try-with-resources`** (`ServeurParking.traiterClient`) :
   ```java
   try (Socket s = socket;
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        PrintWriter out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true)) {
       ... // boucle de lecture des commandes
   }
   ```
   À la sortie du bloc `try` — **que ce soit par `QUIT` (`break`), par déconnexion du client (`readLine()` retourne `null`), par fermeture brutale du client (`IOException` : socket fermé sans `QUIT`) ou par arrêt du serveur** — Java ferme automatiquement dans l'ordre inverse les flux puis le `Socket`. La fermeture du socket libère le port local éphémère côté serveur et signale la fin de flux (FIN TCP) au client. Le message `[Serveur] Socket ferme pour <IP>` dans le `finally` confirme la fin de traitement (log réel : chaque `QUIT` s'accompagne de `Socket ferme` et le serveur continue d'accepter les clients suivants).
2. **Côté client — `try-with-resources` également** :
   - `ClientParking.executerCommandes` (utilisé par `--demo`, par les commandes en arguments et par `DemoSockets`) : ouvre `Socket`, `BufferedReader`, `PrintWriter` dans un `try-with-resources` et appelle `break` après avoir lu la réponse de `QUIT` ou `STOP`. Ainsi, même si l'utilisateur n'a pas tapé `QUIT` dans sa liste d'arguments, **le socket est fermé proprement à la fin de l'appel**. Affiche `[Client] Fermeture du socket.`
   - Mode interactif (`ClientParking.main` sans commande) : `try (Socket socket = new Socket(host, port))` autour de toute la boucle `client> ` ; quitte la boucle sur `QUIT`, `STOP` ou fin du flux d'entrée (`!clavier.hasNextLine()`), puis ferme le socket et affiche `Client deconnecte, socket ferme.`
3. **Commande `QUIT` explicite vs simple fermeture de socket** : `QUIT` permet un **arrêt en douceur** (le client reçoit une réponse de confirmation avant de fermer, le serveur sort de sa boucle normalement) ; mais même sans `QUIT` (copie de console fermée à la main), le `catch (IOException)` et le `try-with-resources` garantissent qu'aucune connexion ni flux n'est laissé ouvert côté serveur.
4. **Fermeture du serveur lui-même (`ServerSocket`, pool de threads, shutdown hook)** :
   - `ServeurParking` lie son `ServerSocket` sur `0.0.0.0` (toutes les interfaces réseau, permettant à un client d'un autre poste de se connecter via l'adresse IP du serveur) avec `setReuseAddress(true)` **avant** `bind(...)` (permet de relancer immédiatement le serveur sur le même port sans erreur `Address already in use` due à des sockets précédents en état `TIME_WAIT` de TCP).
   - Les clients connectés sont traités par un pool `Executors.newCachedThreadPool` dont les threads sont **daemon (`t.setDaemon(true)`)** : un thread client bloqué en lecture sur un client silencieux **n'empêche pas la JVM du serveur de se terminer** une fois la boucle principale arrêtée.
   - `arreter()` positionne `actif.set(false)`, **ferme `serverSocket`** (ce qui débloque immédiatement l'appel bloquant `serverSocket.accept()` par une `IOException` contrôlée, interrompant la boucle d'acceptation) et appelle `poolClients.shutdownNow()`.
   - **Shutdown hook JVM dans `ServeurParking.main`** :
     ```java
     Runtime.getRuntime().addShutdownHook(new Thread(() -> {
         System.out.println("\n[ShutdownHook] Fermeture du serveur...");
         serveur.arreter();
     }));
     ```
     Si on appuie sur **`Ctrl+C`** dans le terminal du serveur (ou si la JVM s'arrête normalement après `demarrer()`), la JVM exécute ce hook avant de mourir : le `ServerSocket` et les clients sont fermés proprement au lieu d'être abandonnés. *(Dans le log `06` lignes 142–147, après `STOP`, le serveur s'est arrêté et la JVM a déclenché ce shutdown hook qui a rejoué `arreter()` sans problème grâce à son idempotence — on voit `[ShutdownHook] Fermeture du serveur...` dans le log.)*
   - Côté connexions SQL : chaque commande métier ouvre et ferme ses propres `Connection` JDBC par try-with-resources dans les DAO et services (aucune connexion MySQL n'est gardée ouverte indéfiniment entre deux commandes d'un client).

### 15.5 Détail important sur `client.bat --demo` (piège à connaître)

Le code de `ClientParking.java` (`case "--demo"`) exécute exactement ces **5 commandes** :

```java
script = List.of(
        "LIST_PLACES",
        "LIST_PLACES 1",
        "ENTER INCONNU-DEMO",
        "EXIT 4444-D-4",
        "QUIT"
);
```

- `LIST_PLACES` (lecture seule) et `LIST_PLACES 1` (lecture seule) listent les places.
- `ENTER INCONNU-DEMO` tente une entrée avec une immatriculation volontairement inconnue → **`ERR [VehiculeIntrouvableException]`** → ne modifie rien en base.
- `EXIT 4444-D-4` (sans argument `minutes` → **sortie réelle**) : sur une base au seed initial, `4444-D-4` n'a **pas** de session active → **`ERR [StationnementIntrouvableException]`** → ne modifie rien en base. C'est pour cela que la séquence est présentée comme « sans modifier l'historique » sur le jeu initial (c'est exactement ce que montre le log réel `06_sockets_deux_terminaux.txt`, lignes 7–62).
- ⚠ **Avertissement honnête (à retenir avant la soutenance)** : si vous avez **préalablement fait entrer `4444-D-4`** via le menu console (donc `4444-D-4` possède une session `ACTIF` au moment où vous lancez `client.bat --demo`), alors `EXIT 4444-D-4` **réussira et clôturera réellement** sa session à l'heure système ! La mention « sans modifier l'historique » ne vaut donc que lorsque `4444-D-4` est libre (cas du seed propre). Pour tester `ENTER`/`EXIT` réussis sans toucher aux 8 véhicules du seed ni aux 20 places initiales, utilisez **`sockets-demo.bat`** (données isolées + nettoyage automatique) ou un véhicule créé spécialement pour la démo. *(En mode interactif `client.bat`, les véhicules entrés/sortis sur le seed modifient bien entendu réellement les données, puisque le serveur utilise les vrais services métier — rejouez `sql/02_data.sql` après démo pour remettre à zéro.)*

### 15.6 Preuves d'exécution réelles du bonus B

Deux séries de tests réels ont été effectuées et capturées :

1. **Démo intégrée auto-nettoyée** (`sockets-demo.bat` → `docs/captures/05_bonus_sockets_demo_integree.txt` et PNG `05a` / `05b`) :
   - Serveur sur port éphémère libre, parking temporaire `PARKING_SOCKET_...` (3 places : `S01`, `S02` STANDARD libres, `E01` électrique libre — véhicule `NON_ELECTRIQUE` donc affecté à `S01`), client `SOCK-<suffixe>`.
   - 7 commandes sur **une seule connexion TCP persistante** : `LIST_PLACES <pid>` (OK), `ENTER <immat> <pid>` (OK, place `S01`), `ENTER <immat> <pid>` (refusé : `StationnementActifException`), `EXIT <immat> 135` (OK, **15,00 DH**), `EXIT <immat>` (refusé : `StationnementIntrouvableException`), `COMMANDE_INVALIDE` (refusée), `QUIT` (OK puis fermeture du socket). Puis nouvelle connexion pour `STOP` (arrêt serveur OK) et vérification `place finale LIBRE en BD=true` et nettoyage complet.
2. **Vrai client/serveur en processus séparés** (`server.bat 5050` dans un processus dédié et plusieurs lancements indépendants de `client.bat` → `docs/captures/06_sockets_deux_terminaux.txt` et PNG `06a` / `06b`) :
   - `client.bat --demo` sur le seed : `LIST_PLACES` → 20 places, `LIST_PLACES 1` → 10 places, `ENTER INCONNU-DEMO` → refus métier, `EXIT 4444-D-4` → refus métier, `QUIT` → fermeture propre. Aucune modification de la base.
   - Deuxième client séparé : `client.bat --port 5050 "LIST_PLACES 2" "ENTER 7777-G-7 2" "ENTER 7777-G-7 2" "EXIT 7777-G-7 135" "QUIT"` → entrée sur `B02` (id=12) au parking 2, double entrée refusée (`StationnementActifException`), sortie 135 min = **`montant=15.00 DH`**, place `B02 -> LIBRE`, `QUIT`. *(Cette manipulation précise laisse bien une session `TERMINE` de 15 DH dans l'historique du véhicule `7777-G-7`, ce qui est normal car on teste le vrai serveur sur la vraie base ; `sql/02_data.sql` remet l'état initial si souhaité.)*
   - Troisième client : `STOP` → `OK / Arret du serveur demande. / END`, serveur arrêté, log serveur complet présenté avec la trace de toutes les connexions acceptées et sockets fermés.

---

## 16. Diagrammes UML et documentation fournie

### 16.1 Fichiers fournis dans `docs/` et `presentation/`

| Fichier | Description |
|---|---|
| `docs/diagramme_classes.puml` | Source **PlantUML** complet du diagramme de classes (code Java + enums + DAO + `Repository<T, ID>` + services + exceptions + utilitaires + `Main`), annotations de visibilité (`+` public, `-` privé, `#` protégé), stéréotypes `<<enumeration>>`, `<<interface>>`, `<<abstract>>`, stéréotype `<<T, ID>>` sur `Repository`, types génériques en texte de méthodes/attributs. |
| `docs/diagramme_classes.svg` / `.png` | Diagramme de classes rendu (SVG vectoriel textuel + PNG haute résolution `200 dpi`). |
| `docs/diagramme_domaine.puml` | Source **PlantUML** du diagramme de domaine / modèle conceptuel (orienté métier et correspondance relationnelle : `Parking`, `Place`, `Vehicule`, `Stationnement`, leurs enums, cardinalités et contraintes d'unicité « session active »). |
| `docs/diagramme_domaine.svg` / `.png` | Diagramme de domaine rendu (SVG + PNG `200 dpi`). |
| `docs/rapport.md` | Rapport de projet complet en français (Markdown, liens d'images relatifs vers `diagramme_*.png` et `captures/*.png` valides directement dans GitHub/VS Code) : conception, architecture, règles métier, transactions Q8, tableau T01–T10 complet avec résultats réels ligne par ligne, bonus A/B, protocole sockets, concurrence multi-JVM, décisions et limites, et annexe des 19 planches. |
| `docs/rapport.html` | Version **HTML autonome** et imprimable en PDF (CSS `@page` A4, couverture et sommaire sur 1 page chacun, `thead` répétés, `break-inside: avoid` sur figures et lignes de tableaux) du rapport, intégrant **directement en base64** les **2 diagrammes UML** et les **19 captures PNG** (**21 images embarquées**, aucune ressource externe ni connexion internet requise). Pour régénérer un PDF : ouvrir dans Chrome/Edge → `Ctrl+P` → « Enregistrer au format PDF ». |
| `docs/rapport.pdf` | Version **PDF A4 prête à déposer sur Classroom** (39 pages, générée directement à partir de `docs/rapport.html` par Chrome headless : couverture p. 1, sommaire p. 2, corps p. 3–24, 2 diagrammes UML p. 5–6, annexe des 19 planches p. 25–39, pagination « Page X / 39 » en pied de page). |
| `docs/captures/*.txt` (8 fichiers) | Journaux de sortie **réels et non retouchés** (hors en-têtes de délimitation de terminaux pour le log multi-processus `06`/`08`) de vraies exécutions sur MySQL 8.0.31 et JDK 17.0.12 : `01` consultation/stats, `02` entrées/sorties/règles métier, `03` tests T01–T10, `04` bonus Threads, `05` bonus Sockets intégré, `06` Sockets en processus séparés (`server.bat` + 3 lancements `client.bat`), `07` vérification SQL directe (tables, FK, CHECK, recettes, doublons), `08` concurrence entre 2 processus JVM distincts. |
| `docs/captures/*.png` (19 fichiers) + `docs/captures/manifest.json` | Planches de captures **générées automatiquement uniquement à partir des 8 fichiers `.txt` réels** par le script reproductible `tools/render_captures.py` (aucune saisie manuelle ni simulation d'image). Chaque planche indique en pied de page son **fichier source `.txt`** et les **numéros de lignes exacts** qu'elle reproduit, avec un séparateur explicite `[ ... lignes X a Y non reproduites sur cette planche ... ]` lorsque deux extraits non contigus sont réunis sur une même planche. `manifest.json` liste pour chaque PNG sa source, ses plages de lignes, son titre et ses dimensions. |
| `tools/render_captures.py` | Script Python 3 (stdlib + Pillow) régénérant les 19 PNG à partir des `.txt` : `python tools/render_captures.py`. |
| `tools/build_rapport_html.py` | Script Python 3 (bibliothèque standard uniquement, aucun paquet pip requis) régénérant `docs/rapport.html` autonome à partir de `docs/rapport.md` et des PNG locaux de `docs/` (toutes les images référencées sont converties en `data:image/png;base64,...` embarqué). Pour régénérer aussi `docs/rapport.pdf` en ligne de commande : `chrome --headless --disable-gpu --no-pdf-header-footer --print-to-pdf=docs/rapport.pdf docs/rapport.html` (ou `Ctrl+P` dans le navigateur). |
| `presentation/GUIDE_PRESENTATION_DARIJA.md` | Guide de préparation à la soutenance oral : déroulé chronométré, pitch, analogies, 35+ questions probables du professeur avec réponse type en français, script de démo live clavier par clavier, dépannage. |

### 16.2 Architecture et multiplicités du modèle objet (Q3)

Le modèle de domaine (`smartparking.model`) comporte exactement les 4 classes demandées (POJO / classes entité simples sans annotation ni dépendance JDBC) :

- **`Parking`** : `int id`, `String nom`, `String adresse`, `int capacite` (+ `toString`, `equals`/`hashCode` sur l'id, getters/setters, constructeurs sans arg, avec champs métier, complet).
- **`Place`** : `int id`, `String numero`, `TypePlace type` (enum), `EtatPlace etat` (enum), `int parkingId` (clé étrangère portée par un identifiant simple en Java, pas de graphe d'objets cyclique → évite les boucles infinies dans `toString` et les chargements récursifs non maîtrisés).
- **`Vehicule`** : `int id`, `String immatriculation`, `String proprietaire`, `TypeVehicule type` (enum), `boolean autorisationPmr` (colonne SQL `autorisation_pmr` en `snake_case`).
- **`Stationnement`** : `int id`, `int vehiculeId`, `int placeId`, `LocalDateTime dateEntree`, `LocalDateTime dateSortie` (nullable), `Double montant` (`Double` objet et non `double` primitif → représente `NULL` SQL), `StatutStationnement statut` (enum).

Pourquoi porter des `parkingId`, `vehiculeId`, `placeId` plutôt que des objets `Parking`, `Vehicule`, `Place` imbriqués dans `Place` et `Stationnement` ?
- C'est un choix classique en **JDBC simple sans ORM** : chaque ligne `ResultSet` se convertit directement en un objet sans devoir charger tout le graphe relationnel (pas de *lazy loading* fantôme, pas de `NullPointerException` cachés, pas de récursion infinie `parking → places → stationnements → place...`).
- Les services font la jonction métier en interrogeant explicitement les DAO (`parkingDAO.findById(p.getParkingId())`, etc.), ce qui rend le coût SQL visible et maîtrisé.

**Associations, rôles et multiplicités** (représentées explicitement dans les deux diagrammes `.puml` par des flèches UML reliées aux identifiants, avec notes de contraintes) :

| Association (sens de navigation par clé) | Multiplicité source → cible | Signification métier | Contrainte complémentaire (intégrité) |
|---|---|---|---|
| `Parking` 1 ——— 0..* `Place` | **Un `Parking` possède 0 à * `Place` ; chaque `Place` appartient exactement à 1 seul `Parking`** (composition métier : la place n'existe que dans un parking) | `Place.parkingId` → `Parking.id` ; FK `fk_place_parking` `ON DELETE RESTRICT`. Le nombre total de places d'un parking ne peut pas dépasser `Parking.capacite` (contrôle service sous verrou `FOR UPDATE`). |
| `Vehicule` 1 ——— 0..* `Stationnement` | **Un `Vehicule` possède 0 à * `Stationnement` dans son historique ; chaque `Stationnement` concerne exactement 1 `Vehicule`** | `Stationnement.vehiculeId` → `Vehicule.id` ; FK `fk_stat_vehicule` `ON DELETE RESTRICT`. **Contrainte métier OCL / textuelle** : `{ il existe au plus UN Stationnement s tel que s.vehiculeId = id AND s.statut = ACTIF }` (1 véhicule ↔ **0..1 session `ACTIF`** à un instant donné). |
| `Place` 1 ——— 0..* `Stationnement` | **Une `Place` apparaît dans 0 à * `Stationnement` au fil du temps ; chaque `Stationnement` occupe exactement 1 `Place`** | `Stationnement.placeId` → `Place.id` ; FK `fk_stat_place` `ON DELETE RESTRICT`. **Contrainte métier** : `{ au plus UN Stationnement s avec s.placeId = id AND s.statut = ACTIF }` (1 place ↔ **0..1 session `ACTIF`** à un instant donné). |
| `Stationnement` ——— `StatutStationnement`, `TypeVehicule`… | Usage de types énumérés (dépendance / attribut typé) | `TypePlace {STANDARD, ELECTRIQUE, PMR}`, `EtatPlace {LIBRE, OCCUPEE, HORS_SERVICE}`, `TypeVehicule {ELECTRIQUE, NON_ELECTRIQUE}`, `StatutStationnement {ACTIF, TERMINE}`. |

Ces contraintes « au plus une session `ACTIF` simultanée » ne sont **pas des multiplicités d'associations globales** (`Vehicule` et `Stationnement` restent en `1` — `0..*` sur l'historique complet) : ce sont des **invariants temporels d'état**, explicités par des notes dans les diagrammes PlantUML et garantis en base par la stratégie transactionnelle Q8 (§9) et non par de simples FK.

### 16.3 Génération reproductible des UML (facultatif)

Les fichiers `.svg` et `.png` sont déjà fournis prêts à l'emploi. Pour les régénérer après modification d'un `.puml` (avec PlantUML v1.2024.8 et le moteur de mise en page ELK, `!pragma layout elk` présent en tête des deux `.puml`) :

```bat
java -jar plantuml.jar -charset UTF-8 docs\diagramme_classes.puml docs\diagramme_domaine.puml
java -jar plantuml.jar -charset UTF-8 -Sdpi=200 docs\diagramme_classes.puml docs\diagramme_domaine.puml
```

---

## 17. Correspondance avec les questions Q1 à Q18 de l'énoncé

| Question | Exigence de l'énoncé | Réponse dans le projet (fichiers / classes) | Section doc |
|---|---|---|---|
| **Q1** | Classes `Parking`, `Place`, `Vehicule`, `Stationnement` dans `smartparking.model` (constructeurs, accesseurs) | `src/smartparking/model/` (4 fichiers) : constructeurs vide / complet / champs principaux, getters/setters, `toString`, `equals`/`hashCode` | §2, §16.2 |
| **Q2** | Enums `TypePlace`, `EtatPlace`, `TypeVehicule`, `StatutStationnement` dans `smartparking.enums` | `src/smartparking/enums/` : `TypePlace` (`STANDARD`, `ELECTRIQUE`, `PMR`), `EtatPlace` (`LIBRE`, `OCCUPEE`, `HORS_SERVICE`), `TypeVehicule` (`ELECTRIQUE`, `NON_ELECTRIQUE`), `StatutStationnement` (`ACTIF`, `TERMINE`) — typage fort, pas de chaînes magiques | §2, §8 |
| **Q3** | Diagramme de classes avec associations et multiplicités | `docs/diagramme_classes.puml/.svg/.png` et `docs/diagramme_domaine.puml/.svg/.png` (0..* historique, 0..1 session active, multiplicités annotées) | §16 |
| **Q4** | Organisation exacte en packages sous `smartparking` | `model` (4), `enums` (4), `dao` (`Repository` + 4 DAO), `service` (`ParkingService`, `StationnementService`, `StatistiqueService` + `VehiculeService`), `exception` (5 classes + super-classe abstraite), `util` (`DatabaseConnection`, `DataUtils`), `app` (`Main`). Ajouts justifiés et sans dépendance inverse : `test` (`TestRunner`) et `bonus` (Threads/Sockets) — **le cœur ne dépend jamais de `test` ni de `bonus`** | §2, §18 |
| **Q5** | Script SQL de création des tables, clés, contraintes + données de démonstration | `sql/01_schema.sql` (4 tables InnoDB utf8mb4, PK, FK `ON DELETE RESTRICT`, `UNIQUE`, 7 `CHECK`, index) et `sql/02_data.sql` (jeu complet rejouable) + `setup-db.bat` | §5, §12 |
| **Q6** | `DatabaseConnection` (`smartparking.util`), identifiants non codés en dur dans les classes métier | `src/smartparking/util/DatabaseConnection.java` : lecture externe `db.properties` (dossier courant puis classpath) et variables d'environnement `DB_URL`, `DB_USER`, `DB_PASSWORD` ; valeurs par défaut locales non sensibles (`root`, mot de passe vide) ; aucun mot de passe dans les services, DAO ou modèles ; cache statique par JVM | §4 |
| **Q7** | Interface générique `Repository<T, ID>` (`save`, `findById` → `Optional`, `findAll`, `update`, `delete` `throws SQLException`) puis DAO métier | `src/smartparking/dao/Repository.java` conforme au caractère près ; `ParkingDAO`, `PlaceDAO`, `VehiculeDAO`, `StationnementDAO` avec `PreparedStatement`, try-with-resources, SQL explicite par table (pas de mini-ORM générique réflexif) + surcharges `Connection c` | §11.1 |
| **Q8** | `enregistrerEntree` et `enregistrerSortie` dans `StationnementService` avec `commit`/`rollback` ; expliquer dans le README les modifications atomiques | `StationnementService.java` (`finaliserEntree` et `enregistrerSortie` : `setTransactionIsolation(READ_COMMITTED)` puis `setAutoCommit(false)`, verrous `SELECT ... FOR UPDATE` ordre `VEHICULE → PARKING`, `commit()` explicite, `rollbackSansMasquer` avec `addSuppressed`, restauration `autoCommit` en `finally`, try-with-resources) | **§9** (explication complète) |
| **Q9** | Les 5 exceptions dans `smartparking.exception` | `PlaceIndisponibleException`, `VehiculeIntrouvableException`, `StationnementActifException`, `StationnementIntrouvableException`, `OperationInvalideException` + `SmartParkingException` abstraite `extends Exception` | §10.1 |
| **Q10** | Lever une exception explicite dans chaque cas interdit | Véhicule inconnu → `VehiculeIntrouvableException` ; aucune place compatible / place HS / occupée → `PlaceIndisponibleException` ; double entrée → `StationnementActifException` ; sortie sans session → `StationnementIntrouvableException` ; paramètres / opérations interdits → `OperationInvalideException` | §10.2 |
| **Q11** | Dans `Main`, intercepter séparément erreurs métier et `SQLException`, message compréhensible, ne pas masquer les erreurs techniques | `Main.executerAction` : multi-catch métier sur `System.out` (`[ERREUR METIER - NomClasse] message`), `catch (SQLException)` séparé sur `System.err` (SQLState + code MySQL + message + stack trace), `catch (Exception)` de secours | §10.3 |
| **Q12** | `DataUtils.filtrer(List<T>, Predicate<T>)` générique | `src/smartparking/util/DataUtils.java` : `public static <T> List<T> filtrer(List<T> elements, Predicate<T> condition)` via `elements.stream().filter(condition).toList()` | §11.2 |
| **Q13** | L'utiliser sur places libres, véhicules électriques, stationnements > 50 DH | 3 appels effectifs dans `ParkingService.listerPlacesLibres`, `VehiculeService.listerVehiculesElectriques` / `Main.filtrerVehiculesElectriquesConsole`, et `Main` option `7→4` (historique > 50 DH) + mode `--demo` + T09 | §11.2 |
| **Q14** | `StatistiqueService` en Stream API : taux occupation, recettes, durée moyenne des clôturées, classement parkings | `StatistiqueService.java` : toutes ces méthodes (pures sur listes + façades par parking/globales) implémentées en pipelines `stream()` ; inclut la formule officielle `100 × OCCUPEE / total` | §11.3, §11.4 |
| **Q15** | Au moins une référence de méthode (`::`), un `Comparator` et `Collectors.groupingBy` | Références de méthode (`Stationnement::getMontant`, `Place::getType`, `Place::getNumero`, `Parking::getId`...), `Comparator.comparingDouble(...).reversed().thenComparingInt(...)` et `Comparator.comparingInt(...)`, `Collectors.groupingBy(..., Collectors.counting()/summingDouble(...))` — tous réellement utilisés et affichés | §11.3 |
| — | Précision taux d'occupation (`HORS_SERVICE` au dénominateur ?) | Formule officielle implémentée avec `HORS_SERVICE` inclus au dénominateur (choix expliqué et justifié), variante hors HS fournie en plus et affichée à côté dans l'option 8 | §11.4 |
| **Q16** | Menu console avec les 8 options et `0. Quitter` | `src/smartparking/app/Main.java` : libellés 1–8 et `0. Quitter` strictement conformes, + option supplémentaire `9` non intrusive pour lancer tests et bonus en soutenance | §7 |
| **Q17** | Au moins 2 parkings de 10 places chacun et 8 véhicules, types et états variés | `sql/02_data.sql` : exactement 2 parkings de 10 places (20 places : 12 STANDARD, 5 ELECTRIQUE, 3 PMR ; 15 LIBRE, 3 OCCUPEE, 2 HORS_SERVICE) et 8 véhicules (4 EV, 4 NON_EV, 2 autorisés PMR) + 7 sessions (3 ACTIF, 4 TERMINE) | §12 |
| **Q18** | Exécuter les tests obligatoires T01–T10 et présenter leurs résultats dans le rapport | `src/smartparking/test/TestRunner.java` (`tests.bat` ou menu `9→1`) : **10/10 PASSED**, code retour `0`, auto-nettoyage transactionnel ; résultats complets dans `docs/rapport.md` / `rapport.html` et `docs/captures/03*` | §13, `rapport` |

### 17.1 Correspondance bonus

- **Bonus A — Threads** : `src/smartparking/bonus/SimulationThreads.java` (`threads-demo.bat` ou menu `9→2`) ; explication du partage de concurrence et de l'insuffisance de `synchronized` local entre processus en **§14** ; code et résultats réels dans `docs/rapport.*` et `docs/captures/04*`.
- **Bonus B — Sockets** : `src/smartparking/bonus/ServeurParking.java`, `ClientParking.java`, `DemoSockets.java` (`sockets-demo.bat`, `server.bat`, `client.bat` ou menu `9→3`) ; protocole requêtes/réponses, fermeture des connexions en **§15** ; code et résultats réels dans `docs/rapport.*` et `docs/captures/05*` et `06*`.

---

## 18. Décisions de conception, écarts assumés et limites connues

### 18.1 Décisions structurantes

1. **JDBC pur, zéro ORM, zéro réflexion, zéro annotation métier** : conformité stricte à l'interdiction de JPA/Hibernate/Spring Data et aux conseils « il ne s'agit pas de développer un mini-ORM ». Chaque DAO écrit ses propres requêtes SQL explicites et mappe lui-même son `ResultSet` (`mapRow(rs)` privé propre à chaque DAO, sans réflexion). Seules les annotations Java standard `@Override` et `@FunctionalInterface` (annotation standard du JDK pour documenter une interface fonctionnelle) apparaissent — `@Override` étant explicitement admis.
2. **Pourquoi un `VehiculeService` supplémentaire dans `smartparking.service` alors que Q4 liste 3 services ?**
   Q4 indique : `service/ ParkingService, StationnementService, StatistiqueService`. Le modèle métier a pourtant **4 entités** (dont `Vehicule` et son CRUD : ajout, modification, suppression contrôlée, recherche, filtre Q13 des véhicules électriques).
   - Soit on mettait le CRUD `vehicule` dans `ParkingService` (moins cohésif : un service « parking » qui gérerait les véhicules) ou directement dans `Main` (violant la séparation en couches et mélangeant IHM et métier) ;
   - soit on ajoute une classe `VehiculeService` **dans le package prévu `smartparking.service`**, qui **réutilise les mêmes règles** (validation, `OperationInvalideException`, contrôle de non-suppression d'un véhicule stationné ou ayant un historique).
   - Les 3 services imposés existent tous avec leur rôle exact ; l'ajout de `VehiculeService` respecte le découpage en couches exigé par l'énoncé (section 2 : « Organisée en couches ») et n'introduit aucune dépendance vers `test` ou `bonus`. C'est un écart **additif et mineur** que nous assumons et savons justifier.
3. **Pourquoi les packages `smartparking.test` et `smartparking.bonus` ne violent pas l'organisation Q4** : leur intégration est **strictement additive et périphérique**. Les packages métier et de persistance (`model`, `enums`, `dao`, `service`, `exception`, `util`) **n'importent aucune classe de `test` ni de `bonus`**. Seul `Main` (point d'entrée de présentation) référence `TestRunner` et les lanceurs de bonus dans son **sous-menu optionnel `9`** : les options `1` à `8` et `0` (tout le périmètre exigé par Q16) n'ont aucune dépendance fonctionnelle envers eux (aucune instanciation, aucun appel dans les traitements 1–8). Même si l'on supprimait la branche `case "9"` de `Main`, tout le périmètre obligatoire fonctionnerait à l'identique. De plus, l'énoncé lui-même demande d'« exécuter les tests » (Q18) et autorise l'« exploration optionnelle : threads ... sockets » : ils doivent bien résider quelque part — les isoler dans des packages dédiés `test` et `bonus` est plus propre que de les mélanger à `service` ou `app`.
4. **Choix `Integer` comme type `ID` dans les DAO** : `Repository<Parking, Integer>`, etc., car les PK MySQL sont `INT AUTO_INCREMENT`. Toutes les tables ont une clé primaire technique `id` et des clés naturelles (`immatriculation` unique, `(parking_id, numero)` unique) conservées par des méthodes de recherche spécifiques.
5. **`place.parking_id` géré comme `int parkingId`** plutôt qu'objet `Parking` (voir §16.2) : évite les cycles d'objets, simplifie le mapping JDBC et correspond au `parking_id` relationnel. De même `Stationnement` porte `vehiculeId` et `placeId`.
6. **Double statut cohérent `place.etat` et `stationnement.statut`** : `etat` (`LIBRE` / `OCCUPEE` / `HORS_SERVICE`) représente l'état physique courant de la place, tandis que `statut` (`ACTIF` / `TERMINE`) représente le cycle de vie de la session de stationnement. On pourrait déduire qu'une place est occupée en comptant les sessions `ACTIF` et supprimer `etat = OCCUPEE`, mais l'énoncé impose explicitement `etat` parmi `(LIBRE, OCCUPEE, HORS_SERVICE)` et le tri par `LIBRE`. Nous gardons donc les deux colonnes exigées et **les synchronisons de manière atomique dans les mêmes transactions** (et par les `CHECK` de cohérence sur `stationnement`).
7. **Suppressions interdites par la couche service pour préserver l'historique** : l'énoncé demande de *« conserver l'historique des stationnements »* et `01_schema.sql` utilise `ON DELETE RESTRICT` sur toutes les FK. Ainsi :
   - `VehiculeService.supprimerVehicule` refuse s'il a une session `ACTIF` ou tout historique (`countByVehicule > 0`) ;
   - `ParkingService.supprimerPlace` refuse si elle est `OCCUPEE` ou figure dans l'historique (`countByPlace > 0`) ;
   - `ParkingService.supprimerParking` refuse s'il contient des places ou apparaît dans l'historique (`countByParking > 0`).
   Les méthodes `delete` des DAO existent et fonctionnent (testables sur des entités vierges créées à la volée), mais l'application métier protège la traçabilité et évite toute exception SQL brute de FK à l'utilisateur (elle lève une `OperationInvalideException` explicite). De plus, la suppression logique « désactiver / HORS_SERVICE » est couverte pour les places par `mettreHorsService`.
8. **Cohérence `parking.capacite` vs nombre de places créées** : `capacite` est le nombre **maximal** de places que le parking peut contenir (énoncé 3.1), pas obligatoirement le nombre de lignes déjà insérées dans `place` (`COUNT(*) <= capacite`). `01_schema.sql` permet `COUNT(*) < capacite` (ex. parking d'autorisation 200 places dont 150 places sont saisies dans l'application). `ParkingService.ajouterPlace` applique `countByParking < capacite` sous verrou `FOR UPDATE`, et `modifierParking` interdit de fixer une capacité inférieure au nombre de places déjà créées. Sur le jeu de démonstration, `capacite = 10` et 10 places sont créées dans chaque parking, donc les deux coïncident. Le taux d'occupation suit strictement l'énoncé (`100 × OCCUPEE / nombre total de places du parking`, c'est-à-dire sur les places enregistrées), pas `capacite`.
9. **Horodatage des tests (`T05` à heure fixe de 10:00 vs `LocalDateTime.now()`)** : les tests de tarification (`T05`) utilisent des dates de référence fixes et tronquées à la seconde (`withNano(0)`), tandis que les entrées réelles du menu utilisent l'heure système (`LocalDateTime.now().withNano(0)`), garantissant `date_sortie > date_entree` et évitant les erreurs d'arrondi dus aux nanosecondes non stockées par `DATETIME` MySQL.
10. **Pas de pool de connexions tiers (HikariCP…) volontairement** : `DatabaseConnection.getConnection()` appelle `DriverManager.getConnection(...)`. Cela réduit les dépendances (`lib/` contient uniquement `mysql-connector-j`) et garantit la transparence JDBC pure exigée par l'énoncé (création/fermeture explicites par try-with-resources, isolation réglée par connexion de transaction). Limite associée : ouverture d'une connexion TCP+MySQL à chaque transaction (quelques millisecondes en local), ce qui est tout à fait acceptable pour une application console mono-poste ou un petit serveur de sockets de démonstration (cf. latence mesurée de ~140–210 ms par transaction concurrente avec verrous dans le log Threads `04`).
11. **Montants en `double` (`Double`) plutôt que `BigDecimal` en Java** : l'option Java `Double` (et `double` dans les Streams `mapToDouble`/`summingDouble`) est lisible et conforme aux attentes pédagogiques de Stream API. En SQL, la colonne est `DECIMAL(10,2)` (exacte côté MySQL, sans erreur binaire de flottant), et les montants facturés étant des multiples entiers de `5.0 DH`, ils sont représentables exactement en binaire (`5, 10, 15, 20, 25...` sont des entiers ! Seules les divisions statistiques comme la moyenne ou les recettes fractionnaires fictives pourraient produire des décimales non exactes en `double`, ce qui est assumé et indiqué). Pour une application financière de production réelle, on utiliserait `BigDecimal` avec `MathContext` et `toBigInteger`/`BigDecimal::add` en Stream.

### 18.2 Limites connues et pistes d'amélioration (honnêteté technique pour la soutenance)

- **Pas de concurrence répartie inter-tables verrouillées au-delà du couple (`VEHICULE`, `PARKING`)** : notre protocole de verrouillage couvre intégralement l'entrée et la sortie de véhicules (toutes les opérations critiques passent par `VEHICULE` puis `PARKING` dans cet ordre, et `mettreHorsService`/`remettreEnService` verrouillent `PARKING` sans demander `VEHICULE` ensuite → pas de cycle d'attente). En revanche, une modification directe en SQL hors application (via un client MySQL externe) échapperait évidemment aux contrôles Java applicatifs (comme pour toute application où l'invariant « session active » est garanti par code transactionnel et non par trigger SQL). Des **triggers MySQL** (`BEFORE INSERT` / `BEFORE UPDATE` sur `stationnement`) constitueraient une piste complémentaire de défense en profondeur côté SGBD, mais l'énoncé privilégie explicitement le code Java transactionnel.
- **Serveur Sockets sans authentification réseau et `STOP` accessible à tout client TCP joignant le port** : `ServeurParking` est un bonus de démonstration LAN/localhost ; il écoute sur `0.0.0.0` pour permettre le test multi-poste et accepte `STOP` sans mot de passe (comme indiqué dans le bandeau de démarrage). En production réelle, on limiterait l'écoute à `127.0.0.1`, on ajouterait authentification TLS et autorisation admin pour `STOP`. De même `EXIT` simulé via socket est un outil de démonstration.
- **SQLite ou autre SGBD non testé** : le SQL est écrit pour MySQL 8 (`ENGINE=InnoDB`, `AUTO_INCREMENT`, `CHECK` natifs MySQL 8.0.16+, syntaxe `DATE_SUB(NOW(), INTERVAL ...)`). Il ne prétend pas être portable tel quel vers PostgreSQL ou Oracle sans adaptation du script `01_schema.sql`.
- **Sécurité des identifiants locaux** : `db.properties` (exclu du ZIP livré) n'est pas chiffré ; sur un poste de développement c'est l'usage standard de stocker le mot de passe local de MySQL dans un fichier hors contrôle de version (`.gitignore`). Pour une soutenance, on peut aussi ne rien stocker sur disque et passer `DB_PASSWORD` en variable d'environnement (prioritaire sur `db.properties`).

---

## 19. Dépannage (problèmes fréquents et solutions)

| Symptôme / message affiché | Cause probable | Solution exacte |
|---|---|---|
| `java n'est pas reconnu comme une commande interne` ou `javac n'est pas reconnu` | JDK non installé ou dossier `bin` du JDK absent du `PATH` | Installer un **JDK 17+** (Temurin, Oracle JDK…). Vérifier `java -version` et `javac -version`. Sous Windows ajouter `C:\Program Files\Java\jdk-17\bin` au `PATH` utilisateur/système (ou ouvrir IntelliJ IDEA qui embarque un JDK). |
| `Exception in thread "main" java.sql.SQLException: Access denied for user 'root'@'localhost' (using password: NO)` ou `using password: YES` (`SQLState=28000`, `Code=1045`) | Mot de passe MySQL incorrect dans `db.properties` (ou `db.properties` absent et mot de passe local non vide) | Éditer `db.properties` à la racine : renseigner `db.user` et `db.password` (sans espaces autour du `=`), sauvegarder, puis relancer. Ou définir les variables d'environnement `DB_USER` et `DB_PASSWORD` (qui ont la priorité maximale). Vérifier la connexion : `java -cp "out;lib/*" smartparking.util.DatabaseConnection`. |
| `Communications link failure` / `Connection refused: connect` (`SQLState=08S01`, `Code=0`) | Service MySQL arrêté ou port différent de 3306 | Démarrer MySQL sous Windows (PowerShell administrateur : `Start-Service MySQL80`, ou services.msc → MySQL80 → Démarrer). Vérifier le port dans `my.ini` (`port=3306`) et adapter `db.url` en conséquence. |
| `Unknown database 'smartparking'` (`SQLState=3D000`, `Code=1049`) | La base `smartparking` n'a pas encore été créée | Lancer `setup-db.bat` (crée la base, les tables et le jeu de démonstration) ou exécuter manuellement `sql/01_schema.sql` puis `sql/02_data.sql` dans MySQL Workbench / client `mysql`. |
| `Table 'smartparking.stationnement' doesn't exist` (`Code=1146`) | La base existe mais le script `01_schema.sql` n'a pas été exécuté | Exécuter `setup-db.bat` ou `sql/01_schema.sql` (pensez que `01_schema.sql` supprime et recrée les 4 tables de `smartparking` : à réserver à l'initialisation ou au reset complet). |
| `check constraint 'chk_stat_dates' is violated` (`Code=3819`) en dehors du test T10 | Insertion manuelle en SQL d'une session avec `date_sortie <= date_entree` (c'est la protection qui fonctionne !) | C'est normal et voulu : corriger la date de sortie pour qu'elle soit strictement postérieure à la date d'entrée, ou laisser `NULL` pour une session `ACTIF`. Via l'application Java, le service contrôle déjà cette règle avant SQL et lève `OperationInvalideException`. |
| `No suitable driver found for jdbc:mysql://...` | Driver JDBC MySQL absent du classpath (`lib/mysql-connector-j-26.7.0.jar` manquant ou mauvais `-cp`) | Vérifier que le dossier `lib/` contient bien `mysql-connector-j-26.7.0.jar` et lancer avec `-cp "out;lib/*"` (Windows, séparateur `;`) ou `run.bat` qui s'en charge. Sous Linux/Mac le séparateur est `:` (`-cp "out:lib/*"`). |
| Les accents ou symboles (`DH`, `é`, `à`, `×`, `→`) s'affichent en caractères bizarres (`├⌐`, `?`) dans `cmd.exe` | Page de codes Windows non UTF-8 | Utiliser les fichiers `.bat` fournis qui font `chcp 65001` et passent `-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8`. Dans IntelliJ IDEA, `Settings → Editor → File Encodings → Global/Project = UTF-8`. Dans Windows Terminal / PowerShell 7, l'UTF-8 est natif. |
| `Address already in use: bind` au lancement de `server.bat` | Un autre serveur (ou une instance précédente de `ServeurParking`) écoute déjà sur le port 5050 | Choisir un autre port : `server.bat 5051` puis `client.bat --port 5051` (le client accepte aussi `--port`). Ou trouver/arrêter le processus : `netstat -ano \| findstr :5050` puis `taskkill /PID <pid> /F` (ou envoyer `client.bat --port 5050 STOP` si c'est notre serveur). |
| Le programme quitte « tout seul » après une entrée ou sortie en démo | On a tapé `0` pour « revenir au menu principal » après l'option `4`, `5`, `6` ou `8` | Rappel §7.1 : les options `4`, `5`, `6`, `8` reviennent **automatiquement** au menu principal sans sous-menu ! Seules `1`, `2`, `3`, `7`, `9` demandent `0` (*Retour au menu principal*). Relancer `run.bat` (aucune donnée corrompue par une simple sortie du menu). |
| Une sortie « maintenant » donne un montant différent de celui calculé mentalement | `date_entree` de la session `ACTIF` correspond à l'heure du chargement du seed (`NOW() - 90 min` etc.), et l'heure système avance | C'est exact : les heures **commencées** sont arrondies au supérieur (`1 h 1 min → 2 h → 10 DH`, `2 h 31 min → 3 h → 15 DH`). Pour obtenir un montant **déterministe** en démo, choisir `2` (simulation) puis taper la durée exacte en minutes (`20` → 5 DH, `135` → 15 DH). |
| Je ne vois plus les 2 parkings initiaux / recettes différentes de 95 DH après mes manipulations | Des entrées/sorties réelles ont modifié les données (normal : tout est persisté en base) | Rejouer uniquement les données sans toucher au schéma : `mysql -u root -p --default-character-set=utf8mb4 smartparking < sql/02_data.sql` (ou exécuter `sql/02_data.sql` dans Workbench). Pour tout réinitialiser structurellement : `setup-db.bat`. |
| `Access denied` dans `setup-db.bat` | Mauvais mot de passe saisi à l'invite `Enter password:` de `mysql.exe` (ou utilisateur non `root`) | Relancer `setup-db.bat` et saisir le mot de passe MySQL (rien ne s'affiche à l'écran pendant la frappe du mot de passe — c'est normal sous `mysql.exe` — taper puis Entrée). Utiliser `setup-db.bat autre_user` si l'utilisateur MySQL n'est pas `root`. |
| `PARKING_TEST_*` visibles dans l'affichage illustratif de T09 | Les tests T01–T09 sont encore en cours d'exécution et ne nettoient qu'à la toute fin | Normal et documenté (§13.4) : le nettoyage transactionnel s'effectue dans le bloc `finally` de `TestRunner.executer()` (lignes `90–91` du log `03`). Attendre la fin de `tests.bat` ; vérifier ensuite que `SELECT COUNT(*) FROM parking` retourne bien `2`. |
| `s.getMontant() > 50` lève une erreur ou un `NullPointerException` quand on modifie soi-même une lambda | Déréférencement d'un `Double` nullable sur une session `ACTIF` (`montant == null`) | Toujours tester la nullité **en premier** dans l'expression booléenne (évaluation paresseuse `&&`) : `s.getMontant() != null && s.getMontant() > 50.0`, ou filtrer d'abord `s.getStatut() == StatutStationnement.TERMINE`. |
