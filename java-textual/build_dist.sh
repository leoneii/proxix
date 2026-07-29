#!/bin/bash
# Собирает Proxix TUI (Java + Lanterna) в переносимый zip-пакет для
# ручного распространения: jlink-минимальный JRE + proxix.jar + lib/ +
# runProxix.sh/tun2socks/tun2proxy-bin/proxix-askpass.sh + маленький
# launch-скрипт, всё в одной папке, упакованной в zip. В отличие от
# java-qt/build_appimage.sh НЕ заворачивается в AppImage (нет смысла -
# TUI не тянет графический рантайм вроде Qt6, простой jre-каталог рядом
# с jar'ом уже полностью переносим) и НЕ требует именно JDK 21 (Lanterna
# чистая Java, несовместимости с JDK 26 у неё нет - см. README.md).
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

JDK="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
if [ ! -x "$JDK/bin/jlink" ] || [ ! -x "$JDK/bin/jdeps" ]; then
    echo "!! Нужен полный JDK (с jlink/jdeps), не JRE - см. $JDK/bin" >&2
    exit 1
fi

TUN2SOCKS="../tun2socks"
TUN2PROXY="../tun2proxy-bin"
if [ ! -x "$TUN2SOCKS" ] || [ ! -x "$TUN2PROXY" ]; then
    echo "Свои tun2socks/tun2proxy-bin не найдены рядом с репозиторием - собираю из исходников..."
    ../build_own_tools.sh
fi

./build.sh

echo "==> jlink: минимальный JRE"
rm -rf dist-package Proxix-java-textual-linux64.zip jre-tmp
# --multi-release base: lanterna.jar - multi-release jar (версии классов
# под разные Java, META-INF/versions/...), без этого флага jdeps
# отказывается его анализировать ("--multi-release option is not set");
# "base" достаточно - нужен только список используемых модулей, не
# точная version-specific реализация классов.
"$JDK/bin/jdeps" --print-module-deps --ignore-missing-deps --multi-release base -cp "lib/*" -R out/proxix > /tmp/proxix-textual-jlink-modules.$$
MODULES="$(cat /tmp/proxix-textual-jlink-modules.$$)"
rm -f /tmp/proxix-textual-jlink-modules.$$
"$JDK/bin/jlink" --add-modules "$MODULES" --strip-debug --no-header-files --no-man-pages \
    --compress zip-9 --output jre-tmp

PKG_DIR="dist-package/Proxix-java-textual-linux64"
mkdir -p "$PKG_DIR"
mv jre-tmp "$PKG_DIR/jre"
cp proxix.jar "$PKG_DIR/"
cp -r lib "$PKG_DIR/lib"
cp runProxix.sh proxix-askpass.sh "$PKG_DIR/"
cp "$TUN2SOCKS" "$TUN2PROXY" "$PKG_DIR/"
chmod +x "$PKG_DIR/runProxix.sh" "$PKG_DIR/proxix-askpass.sh"

cat > "$PKG_DIR/proxix-textual.sh" << 'EOF'
#!/bin/sh
HERE="$(cd "$(dirname "$0")" && pwd)"
exec "$HERE/jre/bin/java" -jar "$HERE/proxix.jar" "$@"
EOF
chmod +x "$PKG_DIR/proxix-textual.sh"

(cd dist-package && zip -qr ../Proxix-java-textual-linux64.zip "Proxix-java-textual-linux64")

echo "Готово: $(pwd)/Proxix-java-textual-linux64.zip (запуск после распаковки: ./proxix-textual.sh)"
