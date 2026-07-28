#!/bin/bash
# Скачивает lanterna.jar в lib/ напрямую с Maven Central - без Maven/
# Gradle (их тут нет), просто curl. Lanterna - чистая Java (никаких
# нативных библиотек), в отличие от java-qt/fetch-libs.sh (QtJambi) не
# нужно сверять версию ни с чем системным - один-единственный jar без
# транзитивных зависимостей.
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

echo "Готово: $DIR"
