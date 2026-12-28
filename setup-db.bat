@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

set "MYSQL_EXE=mysql"
where mysql >nul 2>&1
if errorlevel 1 (
    if exist "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" (
        set "MYSQL_EXE=C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
    ) else if exist "C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe" (
        set "MYSQL_EXE=C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe"
    ) else (
        echo [ERREUR] mysql.exe est introuvable dans le PATH.
        echo Ajoutez le dossier bin de MySQL au PATH ou modifiez setup-db.bat.
        exit /b 1
    )
)

set "DB_USER=root"
if not "%~1"=="" set "DB_USER=%~1"

echo ==============================================================
echo  Initialisation de la base MySQL "smartparking"
echo  Attention : 01_schema.sql recree les tables (les donnees
echo  existantes de smartparking seront remplacees).
echo ==============================================================
echo.

echo [1/2] Execution de sql\01_schema.sql ...
"%MYSQL_EXE%" -h 127.0.0.1 -P 3306 -u %DB_USER% -p --default-character-set=utf8mb4 < "sql\01_schema.sql"
if errorlevel 1 (
    echo [ERREUR] Echec du script 01_schema.sql ^(mot de passe ou service MySQL ?^).
    exit /b 1
)

echo [2/2] Execution de sql\02_data.sql ...
"%MYSQL_EXE%" -h 127.0.0.1 -P 3306 -u %DB_USER% -p --default-character-set=utf8mb4 < "sql\02_data.sql"
if errorlevel 1 (
    echo [ERREUR] Echec du script 02_data.sql.
    exit /b 1
)

echo [OK] Base "smartparking" creee et peuplee avec succes.
echo Pensez a verifier db.user et db.password dans le fichier db.properties.
