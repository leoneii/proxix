#!/bin/bash
# Собирает Proxix GUI (Rust + cxx-qt/QML) в AppImage. В отличие от
# python-qt/rust-iced/rust-ratatui (лёгкий бинарник или Python-рантайм),
# здесь нужно ещё притащить сам Qt6-рантайм (libQt6*, платформенный
# плагин xcb, все использованные QML-модули) - для этого используются
# linuxdeploy + linuxdeploy-plugin-qt, а не только appimagetool.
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

# linuxdeploy/linuxdeploy-plugin-qt бандлят собственный старый `strip`
# внутри своих AppImage - на системах с современным glibc/binutils
# (секции релокаций .relr.dyn, DT_RELR) он падает с "unknown type
# section .relr.dyn" на КАЖДОЙ Qt-библиотеке, что валит весь плагин.
# Обходим: распаковываем оба AppImage один раз и подменяем их
# usr/bin/strip симлинком на системный `strip` (умеет .relr.dyn).
LD_DIR="$CACHE_DIR/linuxdeploy-extracted"
LDQT_DIR="$CACHE_DIR/linuxdeploy-plugin-qt-extracted"
WRAPPERS_DIR="$CACHE_DIR/wrappers"
if [ ! -x "$LD_DIR/AppRun" ]; then
    echo "Скачиваю и распаковываю linuxdeploy..."
    curl -sL -o "$CACHE_DIR/linuxdeploy" \
        "https://github.com/linuxdeploy/linuxdeploy/releases/download/continuous/linuxdeploy-x86_64.AppImage"
    chmod +x "$CACHE_DIR/linuxdeploy"
    ( cd "$CACHE_DIR" && rm -rf squashfs-root && ./linuxdeploy --appimage-extract >/dev/null && mv squashfs-root "$LD_DIR" )
    ln -sf "$(command -v strip)" "$LD_DIR/usr/bin/strip"
fi
if [ ! -x "$LDQT_DIR/AppRun" ]; then
    echo "Скачиваю и распаковываю linuxdeploy-plugin-qt..."
    curl -sL -o "$CACHE_DIR/linuxdeploy-plugin-qt" \
        "https://github.com/linuxdeploy/linuxdeploy-plugin-qt/releases/download/continuous/linuxdeploy-plugin-qt-x86_64.AppImage"
    chmod +x "$CACHE_DIR/linuxdeploy-plugin-qt"
    ( cd "$CACHE_DIR" && rm -rf squashfs-root && ./linuxdeploy-plugin-qt --appimage-extract >/dev/null && mv squashfs-root "$LDQT_DIR" )
    ln -sf "$(command -v strip)" "$LDQT_DIR/usr/bin/strip"
fi
mkdir -p "$WRAPPERS_DIR"
# linuxdeploy ищет плагин `linuxdeploy-plugin-qt` по имени на PATH -
# подсовываем обёртку на пропатченную распакованную копию вместо
# исходного (непропатченного) AppImage-файла.
cat > "$WRAPPERS_DIR/linuxdeploy-plugin-qt" << EOF
#!/bin/sh
exec "$LDQT_DIR/AppRun" "\$@"
EOF
chmod +x "$WRAPPERS_DIR/linuxdeploy-plugin-qt"

# Старый CMakeLists.txt внутри cxx-qt-build отказывается работать с
# современным CMake (>=4) без явного минимума политик - см. README.md.
export CMAKE_POLICY_VERSION_MINIMUM=3.5
cargo build --release

rm -rf AppDir Proxix-qt-x86_64.AppImage
mkdir -p AppDir/usr/bin AppDir/usr/share/applications AppDir/usr/share/icons/hicolor/256x256/apps
cp target/release/proxix-qt AppDir/usr/bin/
cp ../runProxix.sh ../proxix-askpass.sh AppDir/usr/bin/
cp "$TUN2SOCKS" "$TUN2PROXY" AppDir/usr/bin/

cat > AppDir/usr/share/applications/proxix-qt.desktop << 'EOF'
[Desktop Entry]
Type=Application
Name=Proxix (Qt/QML)
Exec=proxix-qt
Icon=proxix-qt
Categories=Network;
EOF

magick -size 256x256 xc:'#2e3440' -fill '#5e81ac' -gravity center -pointsize 140 -annotate 0 "P" \
    AppDir/usr/share/icons/hicolor/256x256/apps/proxix-qt.png

# --plugin qt: бандлит libQt6*, платформенный плагин xcb и все QML-
# модули, которые реально использует Main.qml/EditDialog.qml
# (QtQuick.Controls/Layouts) - в отличие от rust-iced/rust-ratatui,
# здесь этого не избежать, т.к. форма переписана на QML (см. README.md).
PATH="$WRAPPERS_DIR:$CACHE_DIR:$PATH" QMAKE=/usr/bin/qmake6 QML_SOURCES_PATHS="$(pwd)/qml" \
    "$LD_DIR/AppRun" \
    --appdir AppDir \
    --executable AppDir/usr/bin/proxix-qt \
    --desktop-file AppDir/usr/share/applications/proxix-qt.desktop \
    --icon-file AppDir/usr/share/icons/hicolor/256x256/apps/proxix-qt.png \
    --plugin qt

ARCH=x86_64 "$APPIMAGETOOL" --appimage-extract-and-run --runtime-file "$RUNTIME_FILE" AppDir Proxix-qt-x86_64.AppImage

echo "Готово: $(pwd)/Proxix-qt-x86_64.AppImage"
