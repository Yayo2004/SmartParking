@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
if not exist "out\smartparking\bonus\ServeurParking.class" call compile.bat
if errorlevel 1 exit /b 1
set "PORT=5050"
if not "%~1"=="" set "PORT=%~1"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "out;lib/*" smartparking.bonus.ServeurParking %PORT%
