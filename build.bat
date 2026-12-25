@echo off
rem Compile Emiam (JDK 17 ou plus requis). Fonctionne meme si le chemin contient des espaces.
cd /d "%~dp0"
where javac >nul 2>nul
if errorlevel 1 (
  echo ERREUR : javac est introuvable. Installez un JDK 17 ou plus ^(pas un JRE^) et cochez "Add to PATH".
  exit /b 1
)
if exist out rmdir /s /q out
mkdir out
javac -encoding UTF-8 --release 17 -cp "lib/*" -sourcepath "src/main/java" -d out "src/main/java/ma/emi/emiam/Main.java"
if errorlevel 1 (
  echo ERREUR : la compilation a echoue. Envoyez ce message complet.
  rmdir /s /q out
  exit /b 1
)
xcopy /s /e /y /q "src\main\resources\*" "out\" >nul
echo Compilation terminee : dossier out
