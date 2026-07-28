#!/bin/bash
# Компилирует java-qt/ и упаковывает в один запускаемый proxix.jar (без
# Maven/Gradle - только javac/jar из JDK). Тот же приём, что и в
# ix_Projects/java-qt/build.sh.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

if [ ! -d lib ] || [ -z "$(ls -A lib 2>/dev/null)" ]; then
    echo "==> lib/ пуст - качаю qtjambi через fetch-libs.sh"
    ./fetch-libs.sh
fi

# JDK 26 (системный default в этом окружении) падает с SIGBUS внутри
# ld-linux-x86-64.so.2 при загрузке нативной библиотеки QtJambi -
# воспроизводится даже на уже собранном ix_Projects/java-qt/, значит не
# баг в этом коде, а несовместимость QtJambi 6.11.1 с самой свежей JDK.
# JDK 21 (LTS) грузит те же .so без проблем - предпочитаем её, если она
# есть, иначе используем то, что найдётся на PATH (может не заработать
# на очень новых JDK).
JAVAC=javac
if [ -x /usr/lib/jvm/java-21-openjdk/bin/javac ]; then
    JAVAC=/usr/lib/jvm/java-21-openjdk/bin/javac
fi

echo "==> Компиляция ($JAVAC)"
rm -rf out
mkdir -p out
"$JAVAC" -cp "lib/*" -d out src/proxix/*.java

echo "==> Упаковка (jar)"
CLASSPATH_LINE=""
for f in lib/*.jar; do
    CLASSPATH_LINE="$CLASSPATH_LINE lib/$(basename "$f")"
done
{
    echo "Main-Class: proxix.MainWindow"
    echo "Class-Path: $CLASSPATH_LINE"
} > out/MANIFEST.MF

jar cfm proxix.jar out/MANIFEST.MF -C out proxix
# runProxix.sh/proxix-askpass.sh/tun2socks нужны рядом с jar'ом в
# рантайме (ensure_installed() ищет их там же, где сам jar - см.
# ConnectRunner.java) - копия для локального запуска (build_appimage.sh
# кладёт их в AppDir независимо).
cp ../runProxix.sh ../proxix-askpass.sh .

echo "==> Готово: $DIR/proxix.jar (запуск: ./run.sh или java -jar proxix.jar)"
