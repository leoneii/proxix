"""Запускает/останавливает runProxix.sh - см. README.md за полным
контрактом. В отличие от python-qt/connect_runner.py (QProcess +
сигналы Qt) здесь всё завязано на asyncio - естественный event loop
самого Textual, никакой сигнальной обвязки не нужно.

**Важно про AppImage**: если приложение запущено как AppImage, его
файлы примонтированы через FUSE в /tmp/.mount_XXXXXX/ - точка
монтирования принадлежит текущему пользователю, и root (через sudo/
doas) физически не может выполнить файлы внутри неё, даже с +x (без
общесистемной опции allow_other). Поэтому перед первым подключением
runProxix.sh/tun2socks/proxix-askpass.sh копируются в стабильный
каталог на обычной ФС (~/.cache/proxix/tools/) - см. ensure_installed()."""
import asyncio
import os
import shutil
import signal
import sys
from pathlib import Path
from typing import Callable, Optional

SCRIPT_NAME = "runProxix.sh"
ASKPASS_NAME = "proxix-askpass.sh"
TOOL_NAMES = (SCRIPT_NAME, "tun2socks", "tun2proxy-bin", ASKPASS_NAME)


def _source_dir() -> Path:
    if getattr(sys, "frozen", False):
        return Path(sys.executable).resolve().parent
    return Path(__file__).resolve().parent.parent


def _cache_dir() -> Path:
    xdg_cache_home = os.environ.get("XDG_CACHE_HOME") or str(Path.home() / ".cache")
    return Path(xdg_cache_home) / "proxix" / "tools"


def ensure_installed() -> Path:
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


class ConnectRunner:
    def __init__(self, on_output: Callable[[str], None], on_finished: Callable[[int], None]):
        self.on_output = on_output
        self.on_finished = on_finished
        self.process: Optional[asyncio.subprocess.Process] = None

    def is_running(self) -> bool:
        return self.process is not None and self.process.returncode is None

    async def start(self, proxy) -> None:
        if self.is_running():
            return
        tools_dir = ensure_installed()
        script = tools_dir / SCRIPT_NAME
        if not script.is_file():
            self.on_output(f"!! Не найден {SCRIPT_NAME} (см. README.md - контракт скрипта подключения)")
            self.on_finished(-1)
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

        env = dict(os.environ)
        if proxy.elevate == "sudo":
            # -A: пароль через SUDO_ASKPASS - без этого sudo без
            # терминала сразу падает с "требуется терминал". В TUI
            # процесс обычно запущен из реального терминала, так что
            # sudo может спросить пароль и без -A, но с ним работает
            # единообразно что в GUI, что в TUI.
            askpass = tools_dir / ASKPASS_NAME
            env["SUDO_ASKPASS"] = str(askpass)
            program, args = "sudo", ["-A", script, *script_args]
        elif proxy.elevate == "doas":
            # У doas нет аналога -A/askpass - пароль он спрашивает
            # только у реального терминала (что здесь, в отличие от
            # GUI, обычно и есть - TUI без терминала не запустить).
            program, args = "doas", [script, *script_args]
        else:
            program, args = script, script_args

        self.on_output(f"$ {program} {' '.join(args)}")
        try:
            self.process = await asyncio.create_subprocess_exec(
                program, *args,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.STDOUT,
                env=env,
            )
        except FileNotFoundError:
            self.on_output(f"!! Не удалось запустить процесс: {program}")
            self.on_finished(-1)
            return

        asyncio.create_task(self._pump_output())

    async def _pump_output(self) -> None:
        assert self.process is not None and self.process.stdout is not None
        while True:
            line = await self.process.stdout.readline()
            if not line:
                break
            self.on_output(line.decode("utf-8", errors="replace").rstrip("\n"))
        exit_code = await self.process.wait()
        self.on_finished(exit_code)

    def stop(self) -> None:
        if not self.is_running():
            return
        self.process.send_signal(signal.SIGTERM)
