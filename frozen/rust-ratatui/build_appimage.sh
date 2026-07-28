#!/bin/bash
# Собирает Proxix TUI (Rust + ratatui) в AppImage - тот же приём, что и
# у остальных реализаций: release-бинарник + runProxix.sh + собственная
# сборка tun2socks/tun2proxy-bin + proxix-askpass.sh, всё внутри одного
# файла.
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

cargo build --release

rm -rf AppDir Proxix-ratatui-x86_64.AppImage
mkdir -p AppDir/usr/bin
cp target/release/proxix-ratatui AppDir/usr/bin/
cp ../runProxix.sh ../proxix-askpass.sh AppDir/usr/bin/
cp "$TUN2SOCKS" "$TUN2PROXY" AppDir/usr/bin/

cat > AppDir/proxix-ratatui.desktop << 'EOF'
[Desktop Entry]
Type=Application
Name=Proxix (ratatui)
Exec=proxix-ratatui
Icon=proxix-ratatui
Categories=Network;
Terminal=true
EOF

magick -size 256x256 xc:'#3b4252' -fill '#a3be8c' -gravity center -pointsize 140 -annotate 0 "P" AppDir/proxix-ratatui.png

cat > AppDir/AppRun << 'EOF'
#!/bin/sh
HERE="$(dirname "$(readlink -f "${0}")")"
export PATH="${HERE}/usr/bin:${PATH}"
exec "${HERE}/usr/bin/proxix-ratatui" "$@"
EOF
chmod +x AppDir/AppRun

ARCH=x86_64 "$APPIMAGETOOL" --appimage-extract-and-run --runtime-file "$RUNTIME_FILE" AppDir Proxix-ratatui-x86_64.AppImage

echo "Готово: $(pwd)/Proxix-ratatui-x86_64.AppImage"
