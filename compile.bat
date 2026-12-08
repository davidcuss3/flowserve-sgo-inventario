@echo off
setlocal
if not exist out mkdir out
dir /s /b src\com\*.java > sources.txt
javac -encoding UTF-8 -d out @sources.txt
if errorlevel 1 (
    del sources.txt
    echo Error al compilar el proyecto.
    exit /b 1
)
del sources.txt
xcopy /E /I /Y resources\web out\web > nul
echo Compilacion exitosa.
