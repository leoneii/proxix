#!/bin/bash
# Собирает Proxix TUI (Python + Textual) в переносимый zip-пакет для
# ручного распространения - в отличие от build_appimage.sh НЕ
# заворачивает результат в AppImage (не нужен squashfs/appimagetool),
# просто PyInstaller onedir-бандл + runProxix.sh + tun2socks/
# tun2proxy-bin + proxix-askpass.sh в одной папке, упакованной в zip.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

TUN2SOCKS="../tun2socks"
TUN2PROXY="../tun2proxy-bin"
if [ ! -x "$TUN2SOCKS" ] || [ ! -x "$TUN2PROXY" ]; then
    echo "Свои tun2socks/tun2proxy-bin не найдены рядом с репозиторием - собираю из исходников..."
    ../build_own_tools.sh
fi

rm -rf build dist dist-package proxix-tui.spec Proxix-TUI-linux64.zip
pyinstaller --name proxix-tui --onedir --noconfirm \
    --exclude-module PyQt5 --exclude-module PyQt6 --exclude-module PySide2 \
    --exclude-module pandas --exclude-module IPython --exclude-module matplotlib \
    --exclude-module gi --exclude-module zmq \
    main.py

PKG_DIR="dist-package/Proxix-TUI-linux64"
mkdir -p "$PKG_DIR"
cp -r dist/proxix-tui/* "$PKG_DIR/"
cp ../runProxix.sh ../proxix-askpass.sh "$PKG_DIR/"
cp "$TUN2SOCKS" "$TUN2PROXY" "$PKG_DIR/"
chmod +x "$PKG_DIR/runProxix.sh" "$PKG_DIR/proxix-askpass.sh" "$PKG_DIR/proxix-tui"

(cd dist-package && zip -qr ../Proxix-TUI-linux64.zip "Proxix-TUI-linux64")

echo "Готово: $(pwd)/Proxix-TUI-linux64.zip (запуск после распаковки: ./proxix-tui)"
