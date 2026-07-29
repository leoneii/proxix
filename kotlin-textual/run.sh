#!/bin/bash
# Запуск Proxix (Kotlin + Lanterna, TUI). Собирает proxix.jar, если его
# ещё нет или исходники новее уже собранного jar'а, и запускает его.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

if [ ! -f proxix.jar ] || [ -n "$(find src -newer proxix.jar 2>/dev/null)" ]; then
    ./build.sh
fi

exec java -jar proxix.jar
