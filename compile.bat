@echo off
setlocal enabledelayedexpansion
if not exist out mkdir out
if exist sources.txt del sources.txt
for /f "delims=" %%f in ('dir /s /b src\com\*.java') do (
    set "p=%%f"
    echo "!p:\=/!">>sources.txt
)
javac -encoding UTF-8 -d out @sources.txt
if errorlevel 1 (
    del sources.txt
    echo Error al compilar el proyecto.
    exit /b 1
)
del sources.txt
xcopy /E /I /Y resources\web out\web > nul
echo Compilacion exitosa.
