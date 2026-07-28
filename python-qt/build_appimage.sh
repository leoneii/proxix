#!/bin/bash
# Собирает Proxix (Python + PySide6) в AppImage: PyInstaller onedir-
# бандл + runProxix.sh + собственная сборка tun2socks/tun2proxy-bin
# (см. ../build_own_tools.sh), всё внутри одного файла - пользователю
# не нужно ставить Python/PySide6/tun2socks отдельно.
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

rm -rf build dist AppDir proxix.spec
pyinstaller --name proxix --onedir --windowed --noconfirm main.py

mkdir -p AppDir/usr/bin
cp -r dist/proxix/* AppDir/usr/bin/
cp ../runProxix.sh ../proxix-askpass.sh AppDir/usr/bin/
cp "$TUN2SOCKS" "$TUN2PROXY" AppDir/usr/bin/

cat > AppDir/proxix.desktop << 'EOF'
[Desktop Entry]
Type=Application
Name=Proxix
Exec=proxix
Icon=proxix
Categories=Network;
EOF

cp icon.png AppDir/proxix.png

cat > AppDir/AppRun << 'EOF'
#!/bin/sh
HERE="$(dirname "$(readlink -f "${0}")")"
export PATH="${HERE}/usr/bin:${PATH}"
exec "${HERE}/usr/bin/proxix" "$@"
EOF
chmod +x AppDir/AppRun

rm -f Proxix-x86_64.AppImage
ARCH=x86_64 "$APPIMAGETOOL" --appimage-extract-and-run --runtime-file "$RUNTIME_FILE" AppDir Proxix-x86_64.AppImage

echo "Готово: $(pwd)/Proxix-x86_64.AppImage"
