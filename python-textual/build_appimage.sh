#!/bin/bash
# Собирает Proxix TUI (Python + Textual) в AppImage - тот же приём, что
# python-qt/build_appimage.sh, только --windowed не нужен (терминальное
# приложение, а не GUI): PyInstaller onedir-бандл + runProxix.sh +
# собственная сборка tun2socks/tun2proxy-bin, всё внутри одного файла.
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

rm -rf build dist AppDir proxix-tui.spec
# --exclude-module: PyInstaller иначе пытается утянуть PyQt5/PyQt6/
# pandas/IPython/matplotlib из системных site-packages (они там просто
# случайно установлены другими проектами) - код нашего TUI их вообще
# не импортирует, но статический анализ PyInstaller видит их в
# опциональных try/except ImportError веток внутри rich/markdown-it-py
# и пытается собрать хуки для всех сразу, что падает на конфликте
# нескольких Qt-биндингов одновременно.
pyinstaller --name proxix-tui --onedir --noconfirm \
    --exclude-module PyQt5 --exclude-module PyQt6 --exclude-module PySide2 \
    --exclude-module pandas --exclude-module IPython --exclude-module matplotlib \
    --exclude-module gi --exclude-module zmq \
    main.py

mkdir -p AppDir/usr/bin
cp -r dist/proxix-tui/* AppDir/usr/bin/
cp ../runProxix.sh ../proxix-askpass.sh AppDir/usr/bin/
cp "$TUN2SOCKS" "$TUN2PROXY" AppDir/usr/bin/

cat > AppDir/proxix-tui.desktop << 'EOF'
[Desktop Entry]
Type=Application
Name=Proxix TUI
Exec=proxix-tui
Icon=proxix-tui
Categories=Network;
Terminal=true
EOF

cp icon.png AppDir/proxix-tui.png

cat > AppDir/AppRun << 'EOF'
#!/bin/sh
HERE="$(dirname "$(readlink -f "${0}")")"
export PATH="${HERE}/usr/bin:${PATH}"
exec "${HERE}/usr/bin/proxix-tui" "$@"
EOF
chmod +x AppDir/AppRun

rm -f Proxix-TUI-x86_64.AppImage
ARCH=x86_64 "$APPIMAGETOOL" --appimage-extract-and-run --runtime-file "$RUNTIME_FILE" AppDir Proxix-TUI-x86_64.AppImage

echo "Готово: $(pwd)/Proxix-TUI-x86_64.AppImage"
