@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
if not exist "out\smartparking\bonus\ClientParking.class" call compile.bat
if errorlevel 1 exit /b 1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "out;lib/*" smartparking.bonus.ClientParking %*
