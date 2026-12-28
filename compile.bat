@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
if not exist "out" mkdir "out"
echo Compilation des sources Java (Java 17+)...
dir /s /b src\*.java > sources.txt
javac -encoding UTF-8 -cp "lib/*" -d "out" @sources.txt
if errorlevel 1 (
    echo [ERREUR] La compilation a echoue. Verifiez que JDK 17+ est installe et dans le PATH ^(javac -version^).
    del sources.txt >nul 2>&1
    exit /b 1
)
del sources.txt >nul 2>&1
if exist "db.properties" copy /Y "db.properties" "out\db.properties" >nul
echo [OK] Compilation reussie dans le dossier out\.
