#!/usr/bin/env bash
# Compile Emiam (JDK 17 ou plus requis).
set -e
cd "$(dirname "$0")"
rm -rf out && mkdir -p out
javac -encoding UTF-8 --release 17 -cp "lib/*" -sourcepath src/main/java -d out src/main/java/ma/emi/emiam/Main.java
cp -r src/main/resources/* out/
echo "Compilation terminée : dossier out/"
