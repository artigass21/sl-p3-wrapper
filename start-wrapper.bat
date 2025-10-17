@echo off
setlocal

REM Script para iniciar la aplicacion Spring Boot del wrapper
set APP_DIR=%~dp0
cd /d "%APP_DIR%"

if not exist target\sl-p3-wrapper-1.0.0.jar (
    echo No se encontro target\sl-p3-wrapper-1.0.0.jar
    echo Ejecuta "mvn -DskipTests package" antes de lanzar el wrapper.
    exit /b 1
)

echo Iniciando wrapper en el puerto 8081...
java -Djava.awt.headless=false -jar target\sl-p3-wrapper-1.0.0.jar --server.port=8081
