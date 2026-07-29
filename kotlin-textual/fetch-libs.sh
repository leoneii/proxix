#!/bin/bash
# Скачивает lanterna.jar в lib/ напрямую с Maven Central - без Maven/
# Gradle, просто curl (тот же приём и та же версия, что и в
# java-textual/fetch-libs.sh - Kotlin и Java делят JVM-рантайм, и
# Lanterna не нужно ничего пересобирать под Kotlin отдельно). Плюс
# копирует kotlin-stdlib.jar из системной установки kotlinc - без него
# скомпилированный .kt-байткод не запустится в рантайме
# (NoClassDefFoundError: kotlin/jvm/internal/Intrinsics) - тот же приём,
# что и в ix_Projects/kotlin-qt/fetch-libs.sh.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib"
mkdir -p "$DIR"
cd "$DIR"

VERSION="3.1.5"
out="lanterna-$VERSION.jar"
if [ -s "$out" ]; then
    echo "==> lanterna $VERSION (уже есть)"
else
    echo "==> lanterna $VERSION"
    curl -sfL -o "$out.part" "https://repo1.maven.org/maven2/com/googlecode/lanterna/lanterna/$VERSION/$out"
    mv "$out.part" "$out"
fi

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
