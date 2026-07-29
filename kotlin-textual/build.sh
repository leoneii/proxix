#!/bin/bash
# Компилирует kotlin-textual/ и упаковывает в один запускаемый
# proxix.jar (без Maven/Gradle - kotlinc + jar, тот же приём, что и в
# ix_Projects/kotlin-qt/build.sh). Как и java-textual/ - НЕ нужен
# именно JDK 21: Lanterna чистая Java без нативных библиотек,
# несовместимости с новым JDK (как у QtJambi) тут нет.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

if [ ! -d lib ] || [ -z "$(ls -A lib 2>/dev/null)" ]; then
    echo "==> lib/ пуст - качаю lanterna через fetch-libs.sh"
    ./fetch-libs.sh
fi

echo "==> Компиляция (kotlinc)"
rm -rf out
mkdir -p out
kotlinc -cp "$(echo lib/*.jar | tr ' ' ':')" -d out src/*.kt

echo "==> Упаковка (jar)"
CLASSPATH_LINE=""
for f in lib/*.jar; do
    CLASSPATH_LINE="$CLASSPATH_LINE lib/$(basename "$f")"
done
{
    echo "Main-Class: TuiAppKt"
    echo "Class-Path: $CLASSPATH_LINE"
} > out/MANIFEST.MF

jar cfm proxix.jar out/MANIFEST.MF -C out .
# runProxix.sh/proxix-askpass.sh нужны рядом с jar'ом в рантайме
# (ensureInstalled() ищет их там же, где сам jar - см.
# ConnectRunner.kt) - копия для локального запуска.
cp ../runProxix.sh ../proxix-askpass.sh .

echo "==> Готово: $DIR/proxix.jar (запуск: ./run.sh или java -jar proxix.jar)"
