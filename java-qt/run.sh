#!/bin/bash
# Запуск Proxix (Java + QtJambi). Собирает proxix.jar, если его ещё нет
# или исходники новее уже собранного jar'а, и запускает его.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

if [ ! -f proxix.jar ] || [ -n "$(find src -newer proxix.jar 2>/dev/null)" ]; then
    ./build.sh
fi

# См. build.sh за объяснением, почему предпочитаем JDK 21.
JAVA=java
if [ -x /usr/lib/jvm/java-21-openjdk/bin/java ]; then
    JAVA=/usr/lib/jvm/java-21-openjdk/bin/java
fi
exec "$JAVA" -jar proxix.jar
