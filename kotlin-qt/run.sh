#!/bin/bash
# Запуск Proxix (Kotlin + QtJambi, GUI). Собирает proxix.jar, если его
# ещё нет или исходники новее уже собранного jar'а, и запускает его.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

if [ ! -f proxix.jar ] || [ -n "$(find src -newer proxix.jar 2>/dev/null)" ]; then
    ./build.sh
fi

# См. build.sh за объяснением, почему предпочитаем JDK 21 (несовместимость
# QtJambi с JDK 26 - та же, что и у java-qt/).
JAVA=java
if [ -x /usr/lib/jvm/java-21-openjdk/bin/java ]; then
    JAVA=/usr/lib/jvm/java-21-openjdk/bin/java
fi
exec "$JAVA" -jar proxix.jar
