#!/bin/bash
# Собирает Proxix GUI (Java + QtJambi) в AppImage. Бандлит: минимальный
# JRE (через jlink, JDK 21 - см. build.sh за объяснением, почему не JDK
# 26), proxix.jar + qtjambi jar'ы, runProxix.sh/proxix-askpass.sh/
# собственную сборку tun2socks/tun2proxy-bin, и сами
# proxis_main_qt.ui/proxis_qt.ui - в отличие от
# python-qt/ (статическая генерация из .ui) здесь форма грузится в
# рантайме через QUiLoader (см. README.md), так что .ui-файлы должны
# физически лежать рядом с jar и в собранном пакете.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

CACHE_DIR="${HOME}/.cache/proxix-build"
mkdir -p "$CACHE_DIR"

APPIMAGETOOL="$CACHE_DIR/appimagetool"
if [ ! -x "$APPIMAGETOOL" ]; then
    echo "Скачиваю appimagetool..."
    curl -sL -o "$APPIMAGETOOL" \
        "https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage"
    chmod +x "$APPIMAGETOOL"
fi

RUNTIME_FILE="$CACHE_DIR/runtime-x86_64"
if [ ! -f "$RUNTIME_FILE" ]; then
    echo "Скачиваю AppImage runtime..."
    curl -sL -o "$RUNTIME_FILE" \
        "https://github.com/AppImage/type2-runtime/releases/download/continuous/runtime-x86_64"
fi

TUN2SOCKS="../tun2socks"
TUN2PROXY="../tun2proxy-bin"
if [ ! -x "$TUN2SOCKS" ] || [ ! -x "$TUN2PROXY" ]; then
    echo "Свои tun2socks/tun2proxy-bin не найдены рядом с репозиторием - собираю из исходников..."
    ../build_own_tools.sh
fi

JDK21=/usr/lib/jvm/java-21-openjdk
if [ ! -x "$JDK21/bin/javac" ]; then
    echo "!! Нужен JDK 21 (/usr/lib/jvm/java-21-openjdk) - см. build.sh за объяснением" >&2
    exit 1
fi

./build.sh

echo "==> jlink: минимальный JRE"
rm -rf AppDir Proxix-java-x86_64.AppImage jre-tmp
"$JDK21/bin/jdeps" --print-module-deps --ignore-missing-deps -cp "lib/*" -R out/proxix > /tmp/proxix-jlink-modules.$$
MODULES="$(cat /tmp/proxix-jlink-modules.$$)"
rm -f /tmp/proxix-jlink-modules.$$
"$JDK21/bin/jlink" --add-modules "$MODULES" --strip-debug --no-header-files --no-man-pages \
    --compress zip-9 --output jre-tmp

mkdir -p AppDir/usr/bin AppDir/usr/share/applications AppDir/usr/share/icons/hicolor/256x256/apps
mv jre-tmp AppDir/usr/jre
cp proxix.jar AppDir/usr/bin/
cp -r lib AppDir/usr/bin/lib
cp ../runProxix.sh ../proxix-askpass.sh AppDir/usr/bin/
cp "$TUN2SOCKS" "$TUN2PROXY" AppDir/usr/bin/
cp ../proxis_main_qt.ui ../proxis_qt.ui AppDir/usr/bin/

cat > AppDir/usr/share/applications/proxix-java.desktop << 'EOF'
[Desktop Entry]
Type=Application
Name=Proxix (Java/QtJambi)
Exec=proxix-java
Icon=proxix-java
Categories=Network;
EOF

magick -size 256x256 xc:'#4c1d95' -fill '#f59e0b' -gravity center -pointsize 140 -annotate 0 "P" \
    AppDir/usr/share/icons/hicolor/256x256/apps/proxix-java.png
cp AppDir/usr/share/icons/hicolor/256x256/apps/proxix-java.png AppDir/proxix-java.png
cp AppDir/usr/share/applications/proxix-java.desktop AppDir/proxix-java.desktop

cat > AppDir/AppRun << 'EOF'
#!/bin/sh
HERE="$(dirname "$(readlink -f "${0}")")"
CLASSPATH="${HERE}/usr/bin/proxix.jar"
for j in "${HERE}"/usr/bin/lib/*.jar; do
    CLASSPATH="${CLASSPATH}:${j}"
done
exec "${HERE}/usr/jre/bin/java" -cp "$CLASSPATH" proxix.MainWindow "$@"
EOF
chmod +x AppDir/AppRun

ARCH=x86_64 "$APPIMAGETOOL" --appimage-extract-and-run --runtime-file "$RUNTIME_FILE" AppDir Proxix-java-x86_64.AppImage

echo "Готово: $(pwd)/Proxix-java-x86_64.AppImage"
