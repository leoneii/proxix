#!/bin/bash
# Компилирует kotlin-qt/ и упаковывает в один запускаемый proxix.jar
# (без Maven/Gradle - kotlinc + jar, тот же приём, что и java-qt/
# build.sh и ix_Projects/kotlin-qt/build.sh).
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

if [ ! -d lib ] || [ -z "$(ls -A lib 2>/dev/null)" ]; then
    echo "==> lib/ пуст - качаю qtjambi+kotlin-stdlib через fetch-libs.sh"
    ./fetch-libs.sh
fi

# JDK 26 (системный default в этом окружении) падает с SIGBUS внутри
# ld-linux-x86-64.so.2 при загрузке нативной библиотеки QtJambi - та же
# несовместимость, что и у java-qt/ (см. build.sh там). kotlinc сам по
# себе прекрасно работает на JDK 26 (используется просто как компилятор,
# запускается отдельно от целевой JVM) - JDK 21 нужен ТОЛЬКО для
# ЗАПУСКА собранного jar'а (run.sh), не для компиляции им.
KOTLINC=kotlinc
JAVA_RUN=java
if [ -x /usr/lib/jvm/java-21-openjdk/bin/java ]; then
    JAVA_RUN=/usr/lib/jvm/java-21-openjdk/bin/java
fi

echo "==> Компиляция ($KOTLINC)"
rm -rf out
mkdir -p out
"$KOTLINC" -cp "$(echo lib/*.jar | tr ' ' ':')" -d out src/*.kt

echo "==> Упаковка (jar)"
CLASSPATH_LINE=""
for f in lib/*.jar; do
    CLASSPATH_LINE="$CLASSPATH_LINE lib/$(basename "$f")"
done
{
    echo "Main-Class: MainWindowKt"
    echo "Class-Path: $CLASSPATH_LINE"
} > out/MANIFEST.MF

jar cfm proxix.jar out/MANIFEST.MF -C out .
# runProxix.sh/proxix-askpass.sh/tun2socks нужны рядом с jar'ом в
# рантайме (ensureInstalled() ищет их там же, где сам jar - см.
# ConnectRunner.kt), сами .ui-файлы - т.к. форма грузится в рантайме
# через QUiLoader, а не статически генерируется (см. README.md).
cp ../runProxix.sh ../proxix-askpass.sh .
cp ../proxis_main_qt.ui ../proxis_qt.ui .

echo "==> Готово: $DIR/proxix.jar (запуск: ./run.sh или JAVA_RUN=$JAVA_RUN java -jar proxix.jar)"
