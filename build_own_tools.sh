#!/bin/bash
# Пересобирает "свои" tun2socks/tun2proxy-bin из исходников (в отличие
# от build_appimage.sh каждой реализации, который просто СКАЧИВАЕТ
# готовый релизный tun2socks - см. README.md, раздел "Свои tun2socks/
# tun2proxy"). Результат кладётся рядом с этим скриптом (tun2socks,
# tun2proxy-bin) - именно эти файлы бандлятся во все AppImage как
# self-сборка, и именно их находит runProxix.sh при use_system=0.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

WORKDIR="$(mktemp -d)"
trap 'rm -rf "$WORKDIR"' EXIT

echo "==> tun2socks (Go, xjasonlyu/tun2socks)"
git clone --depth 1 https://github.com/xjasonlyu/tun2socks.git "$WORKDIR/tun2socks"

# GOPROXY=direct: в некоторых окружениях сам инструмент `go` не может
# резолвить DNS напрямую (raw UDP), хотя git/curl в том же окружении
# работают нормально (проверено вживую) - похоже на намеренное
# ограничение сетевого доступа именно у go-тулчейна. `direct` заставляет
# `go` доставать зависимости через git вместо своего HTTP-клиента и
# module-прокси. Для доменов-алиасов (golang.org/x/*, go.uber.org/*,
# gvisor.dev/gvisor), у которых ещё и есть отдельный шаг HTTP-дискавери
# (go-get meta-тег) ДО обращения к git, - см. блок replace в go.mod
# ниже, который подставляет их официальные зеркала на GitHub напрямую,
# минуя дискавери. Если ваше окружение резолвит DNS нормально и для
# `go` - можно просто убрать GOPROXY=direct/GOSUMDB=off и replace-блок.
(
    cd "$WORKDIR/tun2socks"
    cat >> go.mod << 'EOF'

replace (
	go.uber.org/atomic => github.com/uber-go/atomic v1.11.0
	go.uber.org/zap => github.com/uber-go/zap v1.28.0
	go.uber.org/multierr => github.com/uber-go/multierr v1.11.0
	golang.org/x/crypto => github.com/golang/crypto v0.53.0
	golang.org/x/sys => github.com/golang/sys v0.46.0
	golang.org/x/time => github.com/golang/time v0.15.0
	golang.org/x/exp => github.com/golang/exp v0.0.0-20260611194520-c48552f49976
	gvisor.dev/gvisor => github.com/google/gvisor v0.0.0-20260701204157-69c2d17aea96
)
EOF
    GOPROXY=direct GOSUMDB=off GOFLAGS=-mod=mod CGO_ENABLED=0 \
        go build -trimpath -ldflags "-w -s" -o tun2socks .
)
cp "$WORKDIR/tun2socks/tun2socks" ./tun2socks
chmod +x ./tun2socks

echo "==> tun2proxy-bin (Rust, blechschmidt/tun2proxy)"
git clone --depth 1 https://github.com/blechschmidt/tun2proxy.git "$WORKDIR/tun2proxy"
(
    cd "$WORKDIR/tun2proxy"
    # Тот же CMAKE_POLICY_VERSION_MINIMUM, что и в build_appimage.sh
    # rust-qt/ - на случай, если какая-то из транзитивных C-зависимостей
    # тоже собирается через CMake со старым CMakeLists.txt.
    CMAKE_POLICY_VERSION_MINIMUM=3.5 cargo build --release --bin tun2proxy-bin
)
strip -o ./tun2proxy-bin "$WORKDIR/tun2proxy/target/release/tun2proxy-bin"
chmod +x ./tun2proxy-bin

echo "Готово: $(pwd)/tun2socks, $(pwd)/tun2proxy-bin"
./tun2socks --version 2>&1 | head -1 || true
./tun2proxy-bin --version
