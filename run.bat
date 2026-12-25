@echo off
rem Lance Emiam sur http://localhost:8080 (voir config\emiam.properties)
chcp 65001 >nul
cd /d "%~dp0"
if not exist "out\ma\emi\emiam\Main.class" (
  call build.bat
  if errorlevel 1 (
    echo.
    echo Impossible de demarrer : la compilation a echoue ^(voir le message ci-dessus^).
    pause
    exit /b 1
  )
)
java -Dfile.encoding=UTF-8 -cp "out;lib/*" ma.emi.emiam.Main
pause
