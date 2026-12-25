#!/usr/bin/env bash
# Lance Emiam sur http://localhost:8080 (voir config/emiam.properties).
cd "$(dirname "$0")"
[ -f out/ma/emi/emiam/Main.class ] || ./build.sh || exit 1
exec java -Dfile.encoding=UTF-8 -cp "out:lib/*" ma.emi.emiam.Main
