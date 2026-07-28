"""Читает/пишет ~/.config/proxix/proxies.json (XDG Base Directory) -
в отличие от ix_Projects, у каждой языковой реализации Proxix свой
конфиг, не общий - см. README.md (проект будет паковаться в AppImage,
общий файл в дереве репозитория для этого не подходит)."""
import json
import os
from dataclasses import dataclass, asdict
from pathlib import Path


def config_path() -> Path:
    xdg_config_home = os.environ.get("XDG_CONFIG_HOME") or str(Path.home() / ".config")
    return Path(xdg_config_home) / "proxix" / "proxies.json"


@dataclass
class Proxy:
    name: str
    elevate: str      # doas | sudo | root
    iface: str        # tun | tap
    proxy_type: str    # socks5 | http
    host: str
    port: str
    tool: str = "tun2socks"    # tun2socks | tun2proxy
    local_proxy: bool = False  # прокси на этой же машине - см. README.md
    sys_tun2socks: bool = True  # True - системный tun2socks, False - своя сборка
    sys_tun2proxy: bool = True  # True - системный tun2proxy, False - своя сборка

    def use_system_tool(self) -> bool:
        return self.sys_tun2proxy if self.tool == "tun2proxy" else self.sys_tun2socks


class ProxyStore:
    def __init__(self, path: Path | None = None):
        self.path = path or config_path()
        self.proxies: list[Proxy] = []
        self.load()

    def load(self) -> None:
        self.proxies = []
        if not self.path.exists():
            return
        try:
            data = json.loads(self.path.read_text(encoding="utf-8"))
        except (json.JSONDecodeError, OSError):
            return
        for entry in data.get("proxies", []):
            self.proxies.append(Proxy(
                name=entry.get("name", ""),
                elevate=entry.get("elevate", "sudo"),
                iface=entry.get("iface", "tun"),
                proxy_type=entry.get("proxy_type", "socks5"),
                host=entry.get("host", ""),
                port=entry.get("port", ""),
                tool=entry.get("tool", "tun2socks"),
                local_proxy=entry.get("local_proxy", False),
                sys_tun2socks=entry.get("sys_tun2socks", True),
                sys_tun2proxy=entry.get("sys_tun2proxy", True),
            ))

    def save(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        data = {"proxies": [asdict(p) for p in self.proxies]}
        self.path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    def add(self, proxy: Proxy) -> None:
        self.proxies.append(proxy)
        self.save()

    def update(self, index: int, proxy: Proxy) -> None:
        self.proxies[index] = proxy
        self.save()

    def remove(self, index: int) -> None:
        del self.proxies[index]
        self.save()
