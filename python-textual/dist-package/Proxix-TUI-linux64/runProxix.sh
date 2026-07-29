#!/bin/sh
# Поднимает TUN/TAP-туннель через tun2socks ИЛИ tun2proxy (выбирается
# аргументом - "универсальный" скрипт, единый для обеих утилит) и
# настраивает маршрутизацию.
#
# Универсальный контракт: этот скрипт - единственное место, которое
# реально трогает сеть с повышенными правами. Все реализации Proxix
# (GUI на любом тулките, TUI, или просто вручную из терминала) зовут
# его одинаково - см. README.md. Намеренно POSIX sh (без бэшизмов) и
# без предположений про systemd/конкретный дистрибутив.
#
# Использование:
#   [sudo|doas] runProxix.sh <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port> [<local:0|1>] [<use_system:0|1>]
#
# <use_system> (по умолчанию 1) - какую копию утилиты (tun2socks или
# tun2proxy - той, что выбрана аргументом $1) запускать: системную
# (найденную на PATH - как и было раньше) или свою (собранную из
# исходников и лежащую рядом со скриптом - см. README.md, раздел
# "Свои tun2socks/tun2proxy"). Режимы взаимоисключающие: при
# use_system=1 self-сборка не рассматривается вообще, и наоборот - не
# путаем системную установку со своей, если обе почему-то есть.
#
# tun2proxy поддерживает только TUN (не TAP) - см. --help; при
# tool=tun2proxy и device=tap скрипт явно откажет, а не тихо
# проигнорирует настройку.
#
# <local> (по умолчанию 0) - "локальный прокси" (запущен на этой же
# машине): добавляет bypass-маршруты для приватных диапазонов (RFC1918
# + loopback) через исходный шлюз, чтобы обычный локальный/LAN-трафик
# не пытался уйти в туннель. Маршрут к самому IP прокси добавляется
# ВСЕГДА (не только для local=1) - иначе после поднятия default-
# маршрута через туннель повторное подключение (переподключение) к
# самому прокси ушло бы в туннель, который для работы как раз и должен
# сначала достучаться до прокси - классическая петля.
#
# Байпас по диапазонам адресов решает только "как достучаться ДО
# прокси". Он НЕ решает вторую половину петли при local=1: приложение-
# прокси (сам процесс, слушающий $PORT, и/или сам "клиент прокси" вроде
# Hiddify/Happ/Koala Clash - это одно и то же приложение) открывает
# СОБСТВЕННЫЕ исходящие соединения к произвольным адресам в интернете
# (это и есть его работа), и эти пакеты ничем не отличаются по адресу
# назначения от обычного трафика - значит маршрутом по адресу их не
# отличить, они уйдут в тот же туннель, который это приложение должно
# обслуживать, и оно потеряет доступ в интернет (баг, найденный
# пользователем вживую). Единственный способ отличить их - по
# ИСТОЧНИКУ, а не по адресу назначения.
#
# Байпасить целиком по UID процесса ОПАСНО: если это UID самого
# пользователя (обычный случай на однопользовательском десктопе - тот
# же UID, под которым работает браузер), байпас "по UID" уведёт из
# туннеля ВООБЩЕ ВЕСЬ трафик пользователя, а не только клиент прокси -
# именно то, ради чего туннель и поднимался, тоже перестанет через
# него ходить (баг, найденный пользователем вживую). У iptables
# `-m owner` в современных ядрах нет сопоставления по конкретному
# PID/имени процесса (убрали как ненадёжное) - только `--uid-owner`/
# `--gid-owner`. Поэтому:
#   - UID 0 (root) байпасить целиком БЕЗОПАСНО - обычный desktop-сеанс
#     никогда не работает под root, браузер и т.п. не заденет.
#   - Любой другой UID байпасим НЕ целиком, а по конкретной cgroup2
#     процесса (`/proc/<pid>/cgroup`) - современные десктопы (GNOME/
#     KDE через systemd) изолируют каждое приложение в свой
#     `app-<имя>@<id>.service`, отдельно от остального сеанса - это
#     даёт `iptables -m cgroup --path ...` точечно, не трогая браузер
#     и остальные приложения того же пользователя. Если у процесса нет
#     отдельной cgroup - пропускаем совсем, не гадая с UID.
set -eu

TOOL="${1:?usage: runProxix.sh <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port> [<local:0|1>]}"
DEVICE="${2:?usage: runProxix.sh <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port> [<local:0|1>]}"
PTYPE="${3:?usage: runProxix.sh <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port> [<local:0|1>]}"
IP="${4:?usage: runProxix.sh <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port> [<local:0|1>]}"
PORT="${5:?usage: runProxix.sh <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port> [<local:0|1>]}"
LOCAL="${6:-0}"
USE_SYSTEM="${7:-1}"

# tun2socks/tun2proxy открывают отдельный сокет на каждое проксируемое
# TCP/UDP-соединение - при обычной нагрузке (браузер с кучей вкладок и
# т.п.) это легко упирается в дефолтный лимит открытых файлов (обычно
# 1024) и роняет соединения с "Too many open files" (баг, найденный
# пользователем вживую). Поднимаем лимит для этого процесса и его
# потомков (tun2socks/tun2proxy), раз уже работаем с правами root -
# сначала пробуем щедрое фиксированное значение, если не вышло - хотя
# бы до текущего hard-лимита; если и это не удалось, не падаем - лучше
# попытаться с дефолтным лимитом, чем не запуститься вовсе.
ulimit -n 65536 2>/dev/null || ulimit -n "$(ulimit -Hn)" 2>/dev/null || true

# <ip> может быть именем хоста, а не числовым адресом (например,
# "localhost" - именно так его вводят в UI для локального прокси).
# `ip route get`/CIDR-байпас (`${IP}/32`) работают только с числовым
# IP - с именем хоста они молча ничего не находят/не добавляют, и
# ВЕСЬ байпас (не только по UID) перестаёт работать, хотя сам
# tun2socks/tun2proxy запускается нормально (резолвит имя сам) -
# маскируя проблему (баг, найденный пользователем вживую). Резолвим
# один раз здесь и дальше везде используем уже числовой адрес.
if ! echo "$IP" | grep -qE '^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$'; then
    RESOLVED_IP="$(getent ahostsv4 "$IP" 2>/dev/null | awk '{print $1; exit}')"
    if [ -n "$RESOLVED_IP" ]; then
        IP="$RESOLVED_IP"
    else
        echo "!! Не удалось резолвить '$IP' в числовой IPv4-адрес - байпас-маршруты работать не будут" >&2
    fi
fi

IFACE_NAME="tunproxix"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

# Ищет исполняемый файл ЛИБО на PATH (системная установка - sudo/doas
# по умолчанию сбрасывают PATH (env_reset), так что явный `command -v`
# всё равно нужен, полагаться на унаследованный PATH ненадёжно), ЛИБО
# рядом со скриптом (собственная сборка - см. build_appimage.sh
# каждой реализации и README.md, раздел "Свои tun2socks/tun2proxy") -
# режимы взаимоисключающие (USE_SYSTEM), а не "сначала одно, потом
# другое": пользователь явно выбирает чекбоксом, какую именно копию
# запускать, и если выбранной нет - это ошибка, а не повод тихо
# подставить другую.
find_bin() {
    name="$1"
    if [ "$USE_SYSTEM" = "1" ]; then
        command -v "$name" 2>/dev/null
    elif [ -x "$SCRIPT_DIR/$name" ]; then
        echo "$SCRIPT_DIR/$name"
    fi
}

# Исходный (до туннеля) маршрут К САМОМУ IP ПРОКСИ - нужен ТОЛЬКО чтобы
# провести bypass-маршрут на сам прокси через тот же путь, каким к нему
# шли бы без туннеля. Если прокси локальный (127.0.0.1/localhost -
# именно для этого случая и существует чекбокс "Локальный прокси"),
# `ip route get` вернёт `dev lo` БЕЗ шлюза - это ВЕРНО для доступа к
# самому прокси, но НИКУДА НЕ ГОДИТСЯ как "исходный путь в интернет" -
# см. DEFAULT_GW/DEFAULT_DEV ниже, которые используются для всего
# остального байпаса именно поэтому.
ORIG_ROUTE="$(ip -4 route get "$IP" 2>/dev/null || true)"
ORIG_DEV="$(echo "$ORIG_ROUTE" | sed -n 's/.* dev \([^ ]*\).*/\1/p' | head -1)"
ORIG_GW="$(echo "$ORIG_ROUTE" | sed -n 's/.* via \([^ ]*\).*/\1/p' | head -1)"

# НАСТОЯЩИЙ маршрут по умолчанию (как машина реально ходит в интернет/
# LAN) - принципиально ДРУГОЕ, чем ORIG_GW/ORIG_DEV выше, когда прокси
# локальный: путать их - конкретный баг, найденный пользователем
# вживую (при local=1 байпас по источнику "настраивался" без единой
# ошибки, но байпасящееся приложение - Hiddify/Happ - теряло доступ в
# интернет: RFC1918-байпас и таблица байпаса по источнику получали
# `dev lo` вместо реального шлюза, потому что оба использовали
# ORIG_GW/ORIG_DEV, посчитанные от IP прокси = 127.0.0.1). Используется
# для (а) RFC1918/loopback-байпаса при local=1 и (б) таблицы байпаса по
# источнику - но НЕ для байпаса на сам IP прокси (тот, наоборот, должен
# идти именно через lo, если прокси локальный). Исключаем маршруты
# через сам $IFACE_NAME на случай, если предыдущий запуск скрипта был
# убит жёстко и его default-маршрут через tunproxix ещё не подчищен
# (та же причина, по которой остальные маршруты используют `replace`,
# а не `add`).
DEFAULT_ROUTE="$(ip -4 route show default 2>/dev/null | grep -v " dev $IFACE_NAME " | head -1)"
DEFAULT_DEV="$(echo "$DEFAULT_ROUTE" | sed -n 's/.* dev \([^ ]*\).*/\1/p' | head -1)"
DEFAULT_GW="$(echo "$DEFAULT_ROUTE" | sed -n 's/.* via \([^ ]*\).*/\1/p' | head -1)"

BYPASS_ROUTES=""
add_bypass_route() {
    cidr="$1"
    gw="$2"
    dev="$3"
    if [ -n "$gw" ] && [ -n "$dev" ]; then
        if ip route replace "$cidr" via "$gw" dev "$dev" 2>/dev/null; then
            BYPASS_ROUTES="$BYPASS_ROUTES $cidr"
        fi
    elif [ -n "$dev" ]; then
        if ip route replace "$cidr" dev "$dev" 2>/dev/null; then
            BYPASS_ROUTES="$BYPASS_ROUTES $cidr"
        fi
    fi
}

# Метка/таблица для байпаса по источнику (см. пояснение выше) -
# фиксированные числа, свои для tunproxix, чтобы не конфликтовать со
# сторонними правилами на той же машине.
OWNER_FWMARK=787878
OWNER_RT_TABLE=787878
OWNER_BYPASS_TABLE_ADDED=0
OWNER_BYPASS_RULE_ADDED=0
OWNER_BYPASS_IPTABLES_SELECTORS=""

# Известные приложения-клиенты прокси - байпасятся при local=1 ДАЖЕ
# если не слушают $PORT напрямую (пополняется по мере необходимости,
# через пробел, имена как в `ps`/`pgrep`, т.е. как в comm процесса, до
# 15 символов).
BYPASS_PROCESS_NAMES="happ hiddify koala-clash"

# Селекторы для байпаса - каждый либо "uid:0" (см. пояснение выше про
# безопасность байпаса по root), либо "cgroup:<путь>" (байпас именно
# этого процесса/группы, не всего пользователя). Дубликаты схлопываются.
OWNER_SELECTORS=""
add_owner_selector() {
    sel="$1"
    case " $OWNER_SELECTORS " in
        *" $sel "*) ;;
        *) OWNER_SELECTORS="$OWNER_SELECTORS $sel" ;;
    esac
}

add_pid_owner_selector() {
    pid="$1"
    pid_uid="$(stat -c %u "/proc/$pid" 2>/dev/null || true)"
    if [ -z "$pid_uid" ]; then
        return 0
    fi
    if [ "$pid_uid" = "0" ]; then
        add_owner_selector "uid:0"
        return 0
    fi
    # cgroup2 unified hierarchy: строка вида "0::/путь/до/cgroup".
    cg="$(sed -n 's/^0::\(.*\)$/\1/p' "/proc/$pid/cgroup" 2>/dev/null | head -1)"
    if [ -n "$cg" ] && [ "$cg" != "/" ]; then
        add_owner_selector "cgroup:$cg"
    fi
    # Иначе - у процесса нет отдельной cgroup (например, старый
    # дистрибутив без per-app systemd-scope) - намеренно ничего не
    # добавляем: байпас по общему с пользователем UID был бы опаснее,
    # чем полное отсутствие байпаса для этого процесса.
}

# Заполняет OWNER_SELECTORS - и для того, кто слушает $PORT, и для
# всех процессов из BYPASS_PROCESS_NAMES.
collect_owner_selectors() {
    port_pid="$(ss -H -tlnpe "sport = :${PORT}" 2>/dev/null | grep -oE 'pid=[0-9]+' | head -1 | cut -d= -f2 || true)"
    if [ -n "$port_pid" ]; then
        add_pid_owner_selector "$port_pid"
    fi
    for name in $BYPASS_PROCESS_NAMES; do
        for pid in $(pgrep "$name" 2>/dev/null || true); do
            add_pid_owner_selector "$pid"
        done
    done
}

cleanup() {
    # cleanup() сам по себе никогда не убивал tun2socks/tun2proxy-bin -
    # только сеть за ним. При отключении сигнал доходит до самого
    # runProxix.sh, но не всегда доходит до его ДОЧЕРНЕГО процесса
    # (форвардинг сигнала через doas/sudo не гарантирован), и утилита
    # остаётся висеть в процессах (баг, найденный пользователем вживую).
    # Сначала - точечно, по уже известному PID; killall по имени -
    # подстраховка на случай, если PID почему-то не тот (например,
    # доас/sudo расщепили дерево процессов иначе, чем ожидалось).
    if [ -n "${TOOL_PID:-}" ]; then
        kill "$TOOL_PID" 2>/dev/null || true
    fi
    if command -v killall >/dev/null 2>&1; then
        killall -q tun2socks tun2proxy-bin tun2proxy 2>/dev/null || true
    fi
    ip link del "$IFACE_NAME" 2>/dev/null || true
    for cidr in $BYPASS_ROUTES; do
        ip route del "$cidr" 2>/dev/null || true
    done
    for sel in $OWNER_BYPASS_IPTABLES_SELECTORS; do
        case "$sel" in
            uid:*)
                iptables -t mangle -D OUTPUT -m owner --uid-owner "${sel#uid:}" -j MARK --set-mark "$OWNER_FWMARK" 2>/dev/null || true
                ;;
            cgroup:*)
                iptables -t mangle -D OUTPUT -m cgroup --path "${sel#cgroup:}" -j MARK --set-mark "$OWNER_FWMARK" 2>/dev/null || true
                ;;
        esac
    done
    if [ "$OWNER_BYPASS_RULE_ADDED" = "1" ]; then
        ip rule del fwmark "$OWNER_FWMARK" table "$OWNER_RT_TABLE" 2>/dev/null || true
    fi
    if [ "$OWNER_BYPASS_TABLE_ADDED" = "1" ]; then
        ip route flush table "$OWNER_RT_TABLE" 2>/dev/null || true
    fi
}
trap cleanup EXIT INT TERM

# Маршрут к самому прокси - всегда (см. пояснение про петлю выше).
# Именно через ORIG_GW/ORIG_DEV (путь К ПРОКСИ), а не DEFAULT_GW/
# DEFAULT_DEV - если прокси локальный, это должно остаться "через lo".
add_bypass_route "${IP}/32" "$ORIG_GW" "$ORIG_DEV"
if [ "$LOCAL" = "1" ]; then
    # "Локальный прокси" - дополнительно выводим приватные диапазоны и
    # loopback из-под туннеля, чтобы обычный LAN-трафик и обращения к
    # локальным сервисам продолжали ходить напрямую. Через DEFAULT_GW/
    # DEFAULT_DEV (реальный путь в интернет/LAN), НЕ ORIG_GW/ORIG_DEV -
    # см. пояснение выше про то, почему это разные вещи, когда прокси
    # локальный.
    add_bypass_route "127.0.0.0/8" "$DEFAULT_GW" "$DEFAULT_DEV"
    add_bypass_route "10.0.0.0/8" "$DEFAULT_GW" "$DEFAULT_DEV"
    add_bypass_route "172.16.0.0/12" "$DEFAULT_GW" "$DEFAULT_DEV"
    add_bypass_route "192.168.0.0/16" "$DEFAULT_GW" "$DEFAULT_DEV"

    # Байпас по источнику: см. collect_owner_selectors() выше. Если не
    # нашли ни одного селектора или не получилось настроить fwmark/
    # policy routing - не падаем, просто работаем без этой части
    # байпаса (лучше туннель без него, чем никакого). Таблица тоже
    # через DEFAULT_GW/DEFAULT_DEV, а не ORIG_GW/ORIG_DEV - иначе
    # собственный трафик Hiddify/Happ к интернету уходил бы через lo и
    # никуда не доходил (баг, найденный пользователем вживую - см.
    # пояснение про DEFAULT_GW/DEFAULT_DEV выше).
    collect_owner_selectors
    if [ -n "$OWNER_SELECTORS" ]; then
        if [ -n "$DEFAULT_GW" ] && [ -n "$DEFAULT_DEV" ]; then
            if ip route replace default via "$DEFAULT_GW" dev "$DEFAULT_DEV" table "$OWNER_RT_TABLE" 2>/dev/null; then
                OWNER_BYPASS_TABLE_ADDED=1
            fi
        elif [ -n "$DEFAULT_DEV" ]; then
            if ip route replace default dev "$DEFAULT_DEV" table "$OWNER_RT_TABLE" 2>/dev/null; then
                OWNER_BYPASS_TABLE_ADDED=1
            fi
        fi
        if [ "$OWNER_BYPASS_TABLE_ADDED" = "1" ]; then
            if ip rule add fwmark "$OWNER_FWMARK" table "$OWNER_RT_TABLE" priority 100 2>/dev/null; then
                OWNER_BYPASS_RULE_ADDED=1
            fi
            for sel in $OWNER_SELECTORS; do
                case "$sel" in
                    uid:*)
                        ok=1
                        iptables -t mangle -A OUTPUT -m owner --uid-owner "${sel#uid:}" -j MARK --set-mark "$OWNER_FWMARK" 2>/dev/null || ok=0
                        ;;
                    cgroup:*)
                        ok=1
                        iptables -t mangle -A OUTPUT -m cgroup --path "${sel#cgroup:}" -j MARK --set-mark "$OWNER_FWMARK" 2>/dev/null || ok=0
                        ;;
                    *)
                        ok=0
                        ;;
                esac
                if [ "$ok" = "1" ]; then
                    OWNER_BYPASS_IPTABLES_SELECTORS="$OWNER_BYPASS_IPTABLES_SELECTORS $sel"
                fi
            done
        fi
        if [ -n "$OWNER_BYPASS_IPTABLES_SELECTORS" ]; then
            echo "Байпас по источнику ($OWNER_BYPASS_IPTABLES_SELECTORS) настроен - их собственный исходящий трафик пойдёт напрямую, а не в туннель"
        else
            echo "!! Не удалось настроить байпас по источнику ($OWNER_SELECTORS) - собственный трафик прокси-приложений может пойти в туннель (нужны iptables и права root)" >&2
        fi
    else
        echo "!! Не нашёл ни процесс на порту $PORT, ни известные прокси-приложения ($BYPASS_PROCESS_NAMES) с собственной cgroup - байпас по источнику не настроен (см. README.md)" >&2
    fi
fi

TOOL_KIND="системный"
if [ "$USE_SYSTEM" != "1" ]; then
    TOOL_KIND="собственной сборки (self)"
fi

case "$TOOL" in
    tun2socks)
        BIN="$(find_bin tun2socks)"
        if [ -z "$BIN" ]; then
            if [ "$USE_SYSTEM" = "1" ]; then
                echo "!! Не найден $TOOL_KIND tun2socks на PATH - установите его или снимите галочку \"Системный\" в записи прокси" >&2
            else
                echo "!! Не найден $TOOL_KIND tun2socks рядом со скриптом ($SCRIPT_DIR) - см. README.md, раздел \"Свои tun2socks/tun2proxy\", или поставьте галочку \"Системный\"" >&2
            fi
            exit 1
        fi
        # --device/--proxy (двойной дефис), НЕ -device/-proxy: tun2socks
        # разбирает флаги через spf13/pflag (GNU/POSIX getopt-стиль), где
        # одиночный дефис перед многобуквенным словом читается как КЛАСТЕР
        # однобуквенных шортходов - "-device" разбирается как "-d" (шортход
        # для device) + "evice" в качестве ЗНАЧЕНИЯ этого флага, а сам
        # адрес интерфейса остаётся нераспознанным позиционным аргументом
        # (баг, найденный пользователем вживую - tun2socks получал device/
        # proxy равными "evice"/"roxy" и падал с "интерфейс не появился";
        # воспроизведено и подтверждено в изоляции, не зависит от того,
        # системная это копия tun2socks или наша собственная сборка).
        "$BIN" --device "${DEVICE}://${IFACE_NAME}" --proxy "${PTYPE}://${IP}:${PORT}" &
        TOOL_PID=$!
        ;;
    tun2proxy)
        if [ "$DEVICE" = "tap" ]; then
            echo "!! tun2proxy поддерживает только TUN - TAP недоступен для tun2proxy (выберите tun2socks)" >&2
            exit 1
        fi
        BIN="$(find_bin tun2proxy-bin)"
        if [ -z "$BIN" ]; then
            BIN="$(find_bin tun2proxy)"
        fi
        if [ -z "$BIN" ]; then
            if [ "$USE_SYSTEM" = "1" ]; then
                echo "!! Не найден $TOOL_KIND tun2proxy(-bin) на PATH - установите его или снимите галочку \"Системный\" в записи прокси" >&2
            else
                echo "!! Не найден $TOOL_KIND tun2proxy-bin рядом со скриптом ($SCRIPT_DIR) - см. README.md, раздел \"Свои tun2socks/tun2proxy\", или поставьте галочку \"Системный\"" >&2
            fi
            exit 1
        fi
        # Без --setup: собственный --setup у tun2proxy на Linux, помимо
        # адреса/маршрута, БЕЗУСЛОВНО пытается перемонтировать/переписать
        # /etc/resolv.conf под DNS через туннель (tproxy-config крейт,
        # setup_resolv_conf() вызывается всегда, независимо от -d/--dns) -
        # на системах с read-only /etc (immutable-дистрибутивы, /etc на
        # ro-точке монтирования) это валит весь процесс с EROFS ещё до
        # того, как успевает подняться сам туннель (баг, найденный
        # пользователем вживую). Поэтому поднимаем адрес/маршрут вручную,
        # как и для tun2socks (см. ниже) - DNS не трогаем вообще.
        #
        # -d over-tcp: DNS-стратегия по умолчанию у tun2proxy - "direct"
        # ("Do not handle DNS by relying on DNS server bypassing" - по
        # исходникам), т.е. САМ tun2proxy для DNS ничего не делает и
        # рассчитывает, что DNS-сервер выведен из-под туннеля отдельно
        # (как раз то, что раньше настраивал --setup через resolv.conf,
        # а мы его отключили). Без этого DNS-запросы (UDP) идут через
        # тот же SOCKS5, что и остальной трафик - и если сам прокси-сервер
        # (за happ/hiddify и т.п.) не поддерживает SOCKS5 UDP ASSOCIATE
        # (частое ограничение), резолвинг молча не работает - и никакой
        # сайт не открывается, хотя сам туннель "поднят" (баг, найденный
        # пользователем вживую). over-tcp заворачивает DNS-запросы в TCP
        # поверх того же прокси - TCP через SOCKS5 работает практически
        # везде, в отличие от UDP ASSOCIATE.
        "$BIN" --proxy "${PTYPE}://${IP}:${PORT}" --tun "$IFACE_NAME" -d over-tcp &
        TOOL_PID=$!
        ;;
    *)
        echo "!! Неизвестная утилита туннелирования: $TOOL (ожидается tun2socks или tun2proxy)" >&2
        exit 1
        ;;
esac

# Утилита создаёт интерфейс не мгновенно после старта - poll с
# таймаутом надёжнее фиксированного sleep.
iface_ready=0
i=0
while [ "$i" -lt 50 ]; do
    if ip link show "$IFACE_NAME" >/dev/null 2>&1; then
        iface_ready=1
        break
    fi
    sleep 0.1
    i=$((i + 1))
done
if [ "$iface_ready" -eq 0 ]; then
    echo "!! Интерфейс $IFACE_NAME не появился - $TOOL не запустился?" >&2
    kill "$TOOL_PID" 2>/dev/null || true
    exit 1
fi

# Ни tun2socks, ни tun2proxy (без --setup) не трогают адрес/маршрут
# сами - поднимаем вручную для обеих утилит одинаково. Для tun2proxy
# это же и обходит его собственный --setup, который на Linux вдобавок
# безусловно лезет переписывать /etc/resolv.conf (см. комментарий выше).
ip addr add 127.254.254.1/32 dev "$IFACE_NAME"
ip link set "$IFACE_NAME" up
ip route replace default dev "$IFACE_NAME" metric 50

echo "Туннель поднят: $IFACE_NAME ($TOOL, $DEVICE, $PTYPE://$IP:$PORT)"
wait "$TOOL_PID"
