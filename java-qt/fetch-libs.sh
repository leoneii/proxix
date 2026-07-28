#!/bin/bash
# Скачивает нужные jar-файлы QtJambi в lib/ напрямую с Maven Central -
# без Maven/Gradle (их тут нет), просто curl. Версия должна точно
# совпадать с системным Qt6 (проверить: pkg-config --modversion Qt6Core)
# - у QtJambi нативная библиотека использует часть приватного Qt ABI,
# несовпадение минорной версии ломает загрузку (undefined symbol). Тот
# же приём, что и в ix_Projects/java-qt/fetch-libs.sh.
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

echo "Готово: $DIR"
