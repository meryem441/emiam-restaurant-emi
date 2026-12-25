@echo off
rem Tests automatiques des regles de gestion (base H2 en memoire)
chcp 65001 >nul
cd /d "%~dp0"
call build.bat
if errorlevel 1 exit /b 1
if exist out-test rmdir /s /q out-test
mkdir out-test
javac -encoding UTF-8 --release 17 -cp "out;lib/*" -d out-test "src/test/java/ma/emi/emiam/AutoTests.java"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "out;out-test;lib/*" ma.emi.emiam.AutoTests
pause
