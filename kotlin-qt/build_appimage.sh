#!/bin/bash
# Собирает Proxix GUI (Kotlin + QtJambi) в AppImage. Бандлит:
# минимальный JRE (через jlink, JDK 21 - см. build.sh за объяснением,
# почему не JDK 26), proxix.jar + qtjambi/kotlin-stdlib jar'ы,
# runProxix.sh/proxix-askpass.sh/собственную сборку tun2socks/
# tun2proxy-bin, и сами proxis_main_qt.ui/proxis_qt.ui (форма грузится
# в рантайме через QUiLoader - см. README.md). Тот же приём, что и в
# java-qt/build_appimage.sh.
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
rm -rf AppDir Proxix-kotlin-x86_64.AppImage jre-tmp
# --multi-release base: kotlin-stdlib.jar - multi-release jar (версии
# классов под разные Java, META-INF/versions/...), без этого флага
# jdeps отказывается его анализировать - та же причина, что и у
# lanterna.jar в java-textual/build_dist.sh; "base" достаточно, нужен
# только список используемых модулей.
"$JDK21/bin/jdeps" --print-module-deps --ignore-missing-deps --multi-release base -cp "lib/*" -R out > /tmp/proxix-kotlin-jlink-modules.$$
MODULES="$(cat /tmp/proxix-kotlin-jlink-modules.$$)"
rm -f /tmp/proxix-kotlin-jlink-modules.$$
"$JDK21/bin/jlink" --add-modules "$MODULES" --strip-debug --no-header-files --no-man-pages \
    --compress zip-9 --output jre-tmp

mkdir -p AppDir/usr/bin AppDir/usr/share/applications AppDir/usr/share/icons/hicolor/256x256/apps
mv jre-tmp AppDir/usr/jre
cp proxix.jar AppDir/usr/bin/
cp -r lib AppDir/usr/bin/lib
cp ../runProxix.sh ../proxix-askpass.sh AppDir/usr/bin/
cp "$TUN2SOCKS" "$TUN2PROXY" AppDir/usr/bin/
cp ../proxis_main_qt.ui ../proxis_qt.ui AppDir/usr/bin/

cat > AppDir/usr/share/applications/proxix-kotlin.desktop << 'EOF'
[Desktop Entry]
Type=Application
Name=Proxix (Kotlin/QtJambi)
Exec=proxix-kotlin
Icon=proxix-kotlin
Categories=Network;
EOF

magick -size 256x256 xc:'#7f52ff' -fill '#f59e0b' -gravity center -pointsize 140 -annotate 0 "P" \
    AppDir/usr/share/icons/hicolor/256x256/apps/proxix-kotlin.png
cp AppDir/usr/share/icons/hicolor/256x256/apps/proxix-kotlin.png AppDir/proxix-kotlin.png
cp AppDir/usr/share/applications/proxix-kotlin.desktop AppDir/proxix-kotlin.desktop

cat > AppDir/AppRun << 'EOF'
#!/bin/sh
HERE="$(dirname "$(readlink -f "${0}")")"
CLASSPATH="${HERE}/usr/bin/proxix.jar"
for j in "${HERE}"/usr/bin/lib/*.jar; do
    CLASSPATH="${CLASSPATH}:${j}"
done
exec "${HERE}/usr/jre/bin/java" -cp "$CLASSPATH" MainWindowKt "$@"
EOF
chmod +x AppDir/AppRun

ARCH=x86_64 "$APPIMAGETOOL" --appimage-extract-and-run --runtime-file "$RUNTIME_FILE" AppDir Proxix-kotlin-x86_64.AppImage

echo "Готово: $(pwd)/Proxix-kotlin-x86_64.AppImage"
