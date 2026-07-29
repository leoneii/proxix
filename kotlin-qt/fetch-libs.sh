#!/bin/bash
# Скачивает qtjambi jar'ы в lib/ напрямую с Maven Central - без Maven/
# Gradle, просто curl (тот же приём, что и java-qt/fetch-libs.sh -
# Kotlin работает на JVM и переиспользует тот же QtJambi без изменений).
# Версия должна точно совпадать с системным Qt6 (проверить:
# pkg-config --modversion Qt6Core) - у QtJambi нативная библиотека
# использует часть приватного Qt ABI, несовпадение минорной версии
# ломает загрузку. Плюс копирует kotlin-stdlib.jar из системной
# установки kotlinc - без него скомпилированный .kt-байткод не
# запустится в рантайме (тот же приём, что и в kotlin-textual/
# fetch-libs.sh и ix_Projects/kotlin-qt/fetch-libs.sh).
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib"
mkdir -p "$DIR"
cd "$DIR"

QT_VERSION="$(pkg-config --modversion Qt6Core)"
BASE="https://repo1.maven.org/maven2/io/qtjambi"

for module in qtjambi qtjambi-native-linux-x64 qtjambi-uitools qtjambi-uitools-native-linux-x64; do
    out="$module-$QT_VERSION.jar"
    if [ -s "$out" ]; then
        echo "==> $module $QT_VERSION (уже есть)"
        continue
    fi
    echo "==> $module $QT_VERSION"
    curl -sfL -o "$out.part" "$BASE/$module/$QT_VERSION/$out"
    mv "$out.part" "$out"
done

KOTLINC_LIB=""
for candidate in /usr/share/kotlin/lib/kotlin-stdlib.jar /usr/lib/kotlin/lib/kotlin-stdlib.jar \
        "$(dirname "$(readlink -f "$(command -v kotlinc)")")/../lib/kotlin-stdlib.jar"; do
    if [ -f "$candidate" ]; then
        KOTLINC_LIB="$candidate"
        break
    fi
done
if [ -n "$KOTLINC_LIB" ]; then
    cp -f "$KOTLINC_LIB" "$DIR/"
    echo "==> kotlin-stdlib.jar (скопирован из $KOTLINC_LIB)"
else
    echo "Не найден kotlin-stdlib.jar - поищите его сами рядом с установкой kotlinc" >&2
    exit 1
fi

echo "Готово: $DIR"
