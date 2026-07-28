"""Proxix - TUI на Textual. Тот же контракт runProxix.sh и тот же
формат ~/.config/proxix/proxies.json (свой, не общий с python-qt/ - см.
README.md), что и в GUI-версии, просто другой фронтенд."""
from typing import Optional

from textual.app import App, ComposeResult
from textual.containers import Horizontal, Vertical
from textual.screen import ModalScreen
from textual.widgets import (
    Button, Checkbox, Footer, Header, Input, Label, ListItem, ListView, Log, RadioButton, RadioSet, Static,
)

from connect_runner import ConnectRunner
from proxy_store import Proxy, ProxyStore

PROXY_TYPE_LABELS = {"socks5": "SOCKS5", "http": "HTTP/S"}
IFACE_LABELS = {"tun": "TUN", "tap": "TAP"}
ELEVATE_VALUES = ["doas", "sudo", "root"]
IFACE_VALUES = ["tun", "tap"]
PROXY_TYPE_VALUES = ["socks5", "http"]
TOOL_VALUES = ["tun2socks", "tun2proxy"]


def display_name(proxy: Proxy) -> str:
    """Строка для списка подключений - включает elevate/tool, т.к. один и
    тот же прокси может быть сохранён несколькими записями, отличающимися
    только способом повышения прав и/или туннельной утилитой. sys/self
    перед именем утилиты показывает, используется системная копия или
    наша собственная сборка (см. Proxy.use_system_tool())."""
    kind = "sys" if proxy.use_system_tool() else "self"
    return f"{PROXY_TYPE_LABELS[proxy.proxy_type]}://{proxy.host}:{proxy.port} [{proxy.elevate}/{kind} {proxy.tool}]"


class AddEditScreen(ModalScreen[Optional[Proxy]]):
    """Диалог добавления/редактирования - аналог proxis_qt.ui."""

    CSS = """
    AddEditScreen {
        align: center middle;
    }
    #dialog {
        width: 60;
        height: auto;
        border: round $primary;
        padding: 1 2;
        background: $surface;
    }
    """

    def __init__(self, proxy: Optional[Proxy] = None):
        super().__init__()
        self.proxy = proxy or Proxy(name="", elevate="sudo", iface="tun", proxy_type="socks5", host="", port="")

    def compose(self) -> ComposeResult:
        with Vertical(id="dialog"):
            yield Label("Инструмент повышения прав")
            with RadioSet(id="elevate"):
                yield RadioButton("doas", value=self.proxy.elevate == "doas")
                yield RadioButton("sudo", value=self.proxy.elevate == "sudo")
                yield RadioButton("i'm root )", value=self.proxy.elevate == "root")
            yield Label("Интерфейс")
            with RadioSet(id="iface"):
                yield RadioButton("TUN", value=self.proxy.iface == "tun")
                yield RadioButton("TAP", value=self.proxy.iface == "tap")
            yield Label("Тип прокси")
            with RadioSet(id="proxy_type"):
                yield RadioButton("SOCKS 5", value=self.proxy.proxy_type == "socks5")
                yield RadioButton("HTTP/S", value=self.proxy.proxy_type == "http")
            yield Label("Утилита туннелирования")
            with RadioSet(id="tool"):
                yield RadioButton("tun2socks", value=self.proxy.tool == "tun2socks")
                yield RadioButton("tun2proxy", value=self.proxy.tool == "tun2proxy")
            yield Checkbox("Системный tun2socks", value=self.proxy.sys_tun2socks, id="sys_tun2socks")
            yield Checkbox("Системный tun2proxy", value=self.proxy.sys_tun2proxy, id="sys_tun2proxy")
            yield Label("IP адрес прокси")
            yield Input(value=self.proxy.host, id="host")
            yield Label("Порт")
            yield Input(value=self.proxy.port, id="port")
            yield Checkbox("Локальный прокси", value=self.proxy.local_proxy, id="local_proxy")
            with Horizontal():
                yield Button("Сохранить", variant="primary", id="save")
                yield Button("Отмена", id="cancel")

    def on_button_pressed(self, event: Button.Pressed) -> None:
        if event.button.id == "cancel":
            self.dismiss(None)
            return
        elevate = ELEVATE_VALUES[self.query_one("#elevate", RadioSet).pressed_index]
        iface = IFACE_VALUES[self.query_one("#iface", RadioSet).pressed_index]
        proxy_type = PROXY_TYPE_VALUES[self.query_one("#proxy_type", RadioSet).pressed_index]
        tool = TOOL_VALUES[self.query_one("#tool", RadioSet).pressed_index]
        local_proxy = self.query_one("#local_proxy", Checkbox).value
        sys_tun2socks = self.query_one("#sys_tun2socks", Checkbox).value
        sys_tun2proxy = self.query_one("#sys_tun2proxy", Checkbox).value
        host = self.query_one("#host", Input).value.strip()
        port = self.query_one("#port", Input).value.strip()
        # В проектной форме нет отдельного поля "название" - собираем
        # его из типа/адреса/порта, как и в python-qt/ (см. display_name()
        # за тем, как список показывает elevate/tool отдельно).
        name = f"{PROXY_TYPE_LABELS[proxy_type]}://{host}:{port}"
        self.dismiss(Proxy(
            name=name, elevate=elevate, iface=iface, proxy_type=proxy_type, host=host, port=port,
            tool=tool, local_proxy=local_proxy,
            sys_tun2socks=sys_tun2socks, sys_tun2proxy=sys_tun2proxy,
        ))


class ConfirmScreen(ModalScreen[bool]):
    CSS = """
    ConfirmScreen {
        align: center middle;
    }
    #dialog {
        width: 60;
        height: auto;
        border: round $warning;
        padding: 1 2;
        background: $surface;
    }
    """

    def __init__(self, message: str):
        super().__init__()
        self.message = message

    def compose(self) -> ComposeResult:
        with Vertical(id="dialog"):
            yield Static(self.message)
            with Horizontal():
                yield Button("Да", variant="warning", id="yes")
                yield Button("Нет", id="no")

    def on_button_pressed(self, event: Button.Pressed) -> None:
        self.dismiss(event.button.id == "yes")


class ProxixApp(App):
    TITLE = "Proxix"
    CSS = """
    #main {
        height: 1fr;
    }
    #list_panel {
        width: 1fr;
        height: 1fr;
    }
    #controls {
        width: 30;
        height: 1fr;
    }
    #log {
        height: 12;
        border: round $primary;
    }
    /* Приглушённые (не яркие) зелёный/красный - состояние кнопки
       подключения видно сразу по цвету, не только по тексту. */
    #connect.-connected {
        background: #5c8c5c;
        color: white;
    }
    #connect.-disconnected {
        background: #a15959;
        color: white;
    }
    """
    BINDINGS = [("q", "quit", "Выход")]

    def __init__(self):
        super().__init__()
        self.store = ProxyStore()
        self.runner = ConnectRunner(self._on_output, self._on_finished)

    def compose(self) -> ComposeResult:
        yield Header()
        with Horizontal(id="main"):
            with Vertical(id="list_panel"):
                yield ListView(id="proxy_list")
            with Vertical(id="controls"):
                yield Button("Подключить", id="connect", classes="-disconnected")
                yield Button("Добавить", id="add")
                yield Button("Редактировать", id="edit")
                yield Button("Удалить", id="delete")
        yield Log(id="log")
        yield Footer()

    def on_mount(self) -> None:
        self.refresh_list()

    def refresh_list(self) -> None:
        list_view = self.query_one("#proxy_list", ListView)
        list_view.clear()
        for p in self.store.proxies:
            list_view.append(ListItem(Label(display_name(p))))

    def selected_index(self) -> Optional[int]:
        list_view = self.query_one("#proxy_list", ListView)
        return list_view.index

    def append_log(self, text: str) -> None:
        self.query_one("#log", Log).write_line(text)

    def on_button_pressed(self, event: Button.Pressed) -> None:
        if event.button.id == "add":
            self.run_worker(self._add_proxy(), exclusive=False)
        elif event.button.id == "edit":
            self.run_worker(self._edit_proxy(), exclusive=False)
        elif event.button.id == "delete":
            self.run_worker(self._delete_proxy(), exclusive=False)
        elif event.button.id == "connect":
            self.run_worker(self._toggle_connect(), exclusive=False)

    async def _add_proxy(self) -> None:
        result = await self.push_screen_wait(AddEditScreen())
        if result is None:
            return
        self.store.add(result)
        self.refresh_list()

    async def _edit_proxy(self) -> None:
        index = self.selected_index()
        if index is None:
            self.append_log("Выберите прокси в списке.")
            return
        existing = self.store.proxies[index]
        result = await self.push_screen_wait(AddEditScreen(proxy=existing))
        if result is None:
            return
        self.store.update(index, result)
        self.refresh_list()

    async def _delete_proxy(self) -> None:
        index = self.selected_index()
        if index is None:
            self.append_log("Выберите прокси в списке.")
            return
        name = self.store.proxies[index].name
        if not await self.push_screen_wait(ConfirmScreen(f"Удалить «{name}»?")):
            return
        self.store.remove(index)
        self.refresh_list()

    async def _toggle_connect(self) -> None:
        connect_btn = self.query_one("#connect", Button)
        if self.runner.is_running():
            self.runner.stop()
            return
        index = self.selected_index()
        if index is None:
            self.append_log("Выберите прокси в списке.")
            return
        proxy = self.store.proxies[index]
        connect_btn.label = "Отключить"
        connect_btn.remove_class("-disconnected")
        connect_btn.add_class("-connected")
        self.append_log(f"--- Подключение: {display_name(proxy)} ({IFACE_LABELS[proxy.iface]}) ---")
        await self.runner.start(proxy)

    def _on_output(self, text: str) -> None:
        # ConnectRunner работает на том же asyncio event loop'е, что и
        # сам Textual - в отличие от python-qt/ (сигналы Qt) здесь не
        # нужна отдельная маршализация колбэка в поток GUI.
        self.append_log(text)

    def _on_finished(self, exit_code: int) -> None:
        connect_btn = self.query_one("#connect", Button)
        connect_btn.label = "Подключить"
        connect_btn.remove_class("-connected")
        connect_btn.add_class("-disconnected")
        self.append_log(f"--- Соединение завершено (код {exit_code}) ---")


if __name__ == "__main__":
    ProxixApp().run()
