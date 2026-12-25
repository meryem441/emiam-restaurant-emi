#!/usr/bin/env bash
# Tests automatiques des règles de gestion (base H2 en mémoire par défaut).
# Autre base (VIDE) : ./tests.sh jdbc:postgresql://localhost:5432/emiamtest emiam emiam
cd "$(dirname "$0")"
./build.sh >/dev/null
rm -rf out-test && mkdir out-test
javac -encoding UTF-8 --release 17 -cp "out:lib/*" -d out-test src/test/java/ma/emi/emiam/AutoTests.java
ARGS=()
[ -n "$1" ] && ARGS=(-Demiam.test.db.url="$1" -Demiam.test.db.user="${2:-sa}" -Demiam.test.db.password="${3:-}")
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 "${ARGS[@]}" -cp "out:out-test:lib/*" ma.emi.emiam.AutoTests
