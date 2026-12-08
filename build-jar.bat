@echo off
setlocal
call compile.bat
if errorlevel 1 exit /b 1
if not exist dist mkdir dist
jar cfe dist\flowserve-sgo-inventario-1.0.0.jar com.flowserve.sgo.Main -C out .
if errorlevel 1 (
    echo Error al empaquetar el archivo JAR.
    exit /b 1
)
echo JAR ejecutable creado en dist\flowserve-sgo-inventario-1.0.0.jar
