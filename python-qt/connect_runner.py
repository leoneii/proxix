"""Запускает/останавливает runProxix.sh (см. README.md за полным
контрактом) - в отличие от ix_Projects' CommandRunner это не очередь
коротких команд, а один долгоживущий процесс: runProxix.sh сам
запускает tun2socks в фоне, поднимает интерфейс и остаётся в foreground
(`wait`) до сигнала завершения - GUI шлёт ему SIGTERM по повторному
нажатию кнопки подключения ("отключиться"), скрипт сам подчищает
интерфейс через trap.

**Важно про AppImage**: если приложение запущено как AppImage, его
файлы примонтированы через FUSE в /tmp/.mount_XXXXXX/ - это точка
монтирования, принадлежащая ТЕКУЩЕМУ пользователю, и root (через sudo/
doas) физически не может прочитать/выполнить файлы внутри нее, даже
если у файла стоит +x (без общесистемной опции allow_other, которую
нельзя требовать от пользователя). Поэтому перед первым подключением
runProxix.sh/tun2socks/proxix-askpass.sh копируются в стабильный
каталог на обычной ФС (~/.cache/proxix/tools/), и именно оттуда уже
запускаются с повышением прав - см. ensure_installed()."""
import os
import shutil
import sys
from pathlib import Path

from PySide6.QtCore import QObject, QProcess, QProcessEnvironment, Signal

SCRIPT_NAME = "runProxix.sh"
ASKPASS_NAME = "proxix-askpass.sh"
TOOL_NAMES = (SCRIPT_NAME, "tun2socks", "tun2proxy-bin", ASKPASS_NAME)


def _source_dir() -> Path:
    if getattr(sys, "frozen", False):
        # Собранный PyInstaller/AppImage бинарник - build_appimage.sh
        # кладёт runProxix.sh/tun2socks рядом с исполняемым файлом.
        return Path(sys.executable).resolve().parent
    # Режим разработки - рядом с корнем проекта (на уровень выше
    # python-qt/, см. README.md). proxix-askpass.sh там же лежит.
    return Path(__file__).resolve().parent.parent


def _cache_dir() -> Path:
    xdg_cache_home = os.environ.get("XDG_CACHE_HOME") or str(Path.home() / ".cache")
    return Path(xdg_cache_home) / "proxix" / "tools"


def ensure_installed() -> Path:
    """Копирует runProxix.sh/tun2socks/proxix-askpass.sh (какие найдёт)
    из _source_dir() в стабильный, доступный root'у каталог, обновляя
    копию, если исходник новее. Возвращает этот каталог."""
    src_dir = _source_dir()
    dst_dir = _cache_dir()
    dst_dir.mkdir(parents=True, exist_ok=True)
    for name in TOOL_NAMES:
        src = src_dir / name
        if not src.is_file():
            continue
        dst = dst_dir / name
        if not dst.exists() or dst.stat().st_mtime < src.stat().st_mtime:
            shutil.copy2(src, dst)
            dst.chmod(0o755)
    return dst_dir


class ConnectRunner(QObject):
    output = Signal(str)
    finished = Signal(int)   # код возврата (или -1, если не удалось запустить)
    started = Signal()

    def __init__(self, parent=None):
        super().__init__(parent)
        self.process: QProcess | None = None

    def is_running(self) -> bool:
        return self.process is not None and self.process.state() != QProcess.ProcessState.NotRunning

    def start(self, proxy) -> None:
        if self.is_running():
            return
        tools_dir = ensure_installed()
        script = tools_dir / SCRIPT_NAME
        if not script.is_file():
            self.output.emit(f"!! Не найден {SCRIPT_NAME} (см. README.md - контракт скрипта подключения)")
            self.finished.emit(-1)
            return
        script = str(script)

        # Позиционные аргументы, как ожидает runProxix.sh:
        # <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port>
        # <local:0|1> <use_system:0|1>.
        script_args = [
            proxy.tool, proxy.iface, proxy.proxy_type, proxy.host, proxy.port,
            "1" if proxy.local_proxy else "0",
            "1" if proxy.use_system_tool() else "0",
        ]

        env = QProcessEnvironment.systemEnvironment()

        if proxy.elevate == "sudo":
            # -A: пароль через SUDO_ASKPASS (см. proxix-askpass.sh) -
            # без этого sudo, запущенный как дочерний процесс GUI без
            # терминала, сразу падает с "требуется терминал".
            askpass = tools_dir / ASKPASS_NAME
            env.insert("SUDO_ASKPASS", str(askpass))
            program, args = "sudo", ["-A", script, *script_args]
        elif proxy.elevate == "doas":
            # У doas нет аналога -A/askpass - пароль он может спросить
            # только у реального терминала. Работает только если для
            # этой команды настроен `permit nopass` в doas.conf, либо
            # если сам GUI запущен из терминала, унаследовавшего tty.
            program, args = "doas", [script, *script_args]
        else:
            program, args = script, script_args

        self.process = QProcess(self)
        self.process.setProcessEnvironment(env)
        self.process.setProcessChannelMode(QProcess.ProcessChannelMode.MergedChannels)
        self.process.readyReadStandardOutput.connect(self._on_output)
        self.process.finished.connect(self._on_finished)
        self.process.errorOccurred.connect(self._on_error)
        self.output.emit(f"$ {program} {' '.join(args)}")
        self.process.start(program, args)
        self.started.emit()

    def stop(self) -> None:
        if not self.is_running():
            return
        self.process.terminate()

    def _on_output(self) -> None:
        data = bytes(self.process.readAllStandardOutput()).decode("utf-8", errors="replace")
        text = data.rstrip("\n")
        if text:
            self.output.emit(text)

    def _on_finished(self, exit_code, exit_status) -> None:
        self.finished.emit(exit_code)

    def _on_error(self, error) -> None:
        if error == QProcess.ProcessError.FailedToStart:
            self.output.emit(f"!! Не удалось запустить процесс: {self.process.program()}")
            self.finished.emit(-1)
