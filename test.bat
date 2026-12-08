@echo off
setlocal enabledelayedexpansion
call compile.bat
if errorlevel 1 exit /b 1
if not exist out-test mkdir out-test
if exist test-sources.txt del test-sources.txt
for /f "delims=" %%f in ('dir /s /b test\*.java') do (
    set "p=%%f"
    echo "!p:\=/!">>test-sources.txt
)
javac -encoding UTF-8 -cp out -d out-test @test-sources.txt
if errorlevel 1 (
    del test-sources.txt
    echo Error al compilar las pruebas.
    exit /b 1
)
del test-sources.txt
java -ea -cp "out;out-test" com.flowserve.sgo.SgoSystemTest
