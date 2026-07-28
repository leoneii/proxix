#!/bin/bash
# Компилирует java-textual/ и упаковывает в один запускаемый proxix.jar
# (без Maven/Gradle - только javac/jar из JDK), тот же приём, что и в
# java-qt/build.sh. В отличие от java-qt здесь НЕ нужен именно JDK 21 -
# Lanterna чистая Java без нативных библиотек, несовместимости с JDK 26
# (как у QtJambi) тут нет, годится любой установленный JDK.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

if [ ! -d lib ] || [ -z "$(ls -A lib 2>/dev/null)" ]; then
    echo "==> lib/ пуст - качаю lanterna через fetch-libs.sh"
    ./fetch-libs.sh
fi

echo "==> Компиляция (javac)"
rm -rf out
mkdir -p out
javac -cp "lib/*" -d out src/proxix/*.java

echo "==> Упаковка (jar)"
CLASSPATH_LINE=""
for f in lib/*.jar; do
    CLASSPATH_LINE="$CLASSPATH_LINE lib/$(basename "$f")"
done
{
    echo "Main-Class: proxix.TuiApp"
    echo "Class-Path: $CLASSPATH_LINE"
} > out/MANIFEST.MF

jar cfm proxix.jar out/MANIFEST.MF -C out proxix
# runProxix.sh/proxix-askpass.sh нужны рядом с jar'ом в рантайме
# (ensureInstalled() ищет их там же, где сам jar - см.
# ConnectRunner.java) - копия для локального запуска (build_appimage.sh
# кладёт их в AppDir независимо).
cp ../runProxix.sh ../proxix-askpass.sh .

echo "==> Готово: $DIR/proxix.jar (запуск: ./run.sh или java -jar proxix.jar)"
