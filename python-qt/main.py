import sys

from PySide6.QtCore import QStringListModel
from PySide6.QtWidgets import QApplication, QDialog, QMessageBox

from connect_runner import ConnectRunner
from proxis_main_qt_ui import Ui_MainDialog
from proxis_qt_ui import Ui_AddEditDialog
from proxy_store import Proxy, ProxyStore

PROXY_TYPE_LABELS = {"socks5": "SOCKS5", "http": "HTTP/S"}
IFACE_LABELS = {"tun": "TUN", "tap": "TAP"}


def display_name(proxy: Proxy) -> str:
    """Строка для списка подключений - включает elevate/tool, т.к. один и
    тот же прокси может быть сохранён несколькими записями, отличающимися
    только способом повышения прав и/или туннельной утилитой. sys/self
    перед именем утилиты показывает, используется системная копия или
    наша собственная сборка (см. use_system_tool())."""
    kind = "sys" if proxy.use_system_tool() else "self"
    return f"{PROXY_TYPE_LABELS[proxy.proxy_type]}://{proxy.host}:{proxy.port} [{proxy.elevate}/{kind} {proxy.tool}]"


class AddEditDialog(QDialog, Ui_AddEditDialog):
    """Диалог добавления/редактирования одной записи прокси -
    proxis_qt.ui. radioButton/radioButton_2 - это SOCKS5/HTTP-S (так
    названы в форме Designer'ом по умолчанию, без переименования)."""

    def __init__(self, parent=None, proxy: Proxy | None = None):
        super().__init__(parent)
        self.setupUi(self)
        self.setWindowTitle("Редактировать прокси" if proxy else "Добавить прокси")

        proxy = proxy or Proxy(name="", elevate="sudo", iface="tun", proxy_type="socks5", host="", port="")
        {"doas": self.radioButton_doas, "sudo": self.radioButton_sudo, "root": self.radioButton_root}[
            proxy.elevate].setChecked(True)
        {"tun": self.radioButton_tun, "tap": self.radioButton_tap}[proxy.iface].setChecked(True)
        {"socks5": self.radioButton, "http": self.radioButton_2}[proxy.proxy_type].setChecked(True)
        {"tun2socks": self.radioButton_tun2socks, "tun2proxy": self.radioButton_tun2proxy}[proxy.tool].setChecked(True)
        self.checkBox_localProxy.setChecked(proxy.local_proxy)
        self.checkBox_sysT2s.setChecked(proxy.sys_tun2socks)
        self.checkBox_sysT2p.setChecked(proxy.sys_tun2proxy)
        self.lineEdit_ipProxy.setText(proxy.host)
        self.lineEdit_portProxy.setText(proxy.port)

        self.pushButton_save.clicked.connect(self.accept)
        self.pushButton_cancel.clicked.connect(self.reject)

    def result_proxy(self, name: str) -> Proxy:
        elevate = "doas" if self.radioButton_doas.isChecked() else "sudo" if self.radioButton_sudo.isChecked() else "root"
        iface = "tun" if self.radioButton_tun.isChecked() else "tap"
        proxy_type = "socks5" if self.radioButton.isChecked() else "http"
        tool = "tun2proxy" if self.radioButton_tun2proxy.isChecked() else "tun2socks"
        return Proxy(
            name=name, elevate=elevate, iface=iface, proxy_type=proxy_type,
            host=self.lineEdit_ipProxy.text().strip(), port=self.lineEdit_portProxy.text().strip(),
            tool=tool, local_proxy=self.checkBox_localProxy.isChecked(),
            sys_tun2socks=self.checkBox_sysT2s.isChecked(),
            sys_tun2proxy=self.checkBox_sysT2p.isChecked(),
        )


class MainWindow(QDialog, Ui_MainDialog):
    """Главное окно - proxis_main_qt.ui (Ui_MainDialog)."""

    def __init__(self):
        super().__init__()
        self.setupUi(self)
        self.setWindowTitle("Proxix")

        self.store = ProxyStore()
        self.model = QStringListModel()
        self.listView_listProxyes.setModel(self.model)
        self.refresh_model()

        self.runner = ConnectRunner(self)
        self.runner.output.connect(self._append_log)
        self.runner.finished.connect(self._on_connection_finished)

        self.toolButton_connect.setCheckable(True)
        self.toolButton_connect.setText("Подключить")
        self._set_connect_color(False)

        self.pushButton_addProxy.clicked.connect(self.add_proxy)
        self.toolButton_editProxy.clicked.connect(self.edit_proxy)
        self.pushButton_delProxy.clicked.connect(self.del_proxy)
        self.toolButton_connect.clicked.connect(self.toggle_connect)
        self.pushButton_quit.clicked.connect(self.close)

    def refresh_model(self) -> None:
        self.model.setStringList([display_name(p) for p in self.store.proxies])

    def selected_index(self) -> int | None:
        indexes = self.listView_listProxyes.selectedIndexes()
        return indexes[0].row() if indexes else None

    def add_proxy(self) -> None:
        dlg = AddEditDialog(self)
        if dlg.exec() != QDialog.DialogCode.Accepted:
            return
        # В proxis_qt.ui нет отдельного поля "название" - имя записи
        # собирается из типа/адреса/порта (см. display_name() за тем, как
        # список показывает elevate/tool отдельно).
        proxy_type = "socks5" if dlg.radioButton.isChecked() else "http"
        name = f"{PROXY_TYPE_LABELS[proxy_type]}://{dlg.lineEdit_ipProxy.text().strip()}:{dlg.lineEdit_portProxy.text().strip()}"
        self.store.add(dlg.result_proxy(name))
        self.refresh_model()

    def edit_proxy(self) -> None:
        index = self.selected_index()
        if index is None:
            QMessageBox.information(self, "Информация", "Выберите прокси в списке.")
            return
        existing = self.store.proxies[index]
        dlg = AddEditDialog(self, proxy=existing)
        if dlg.exec() != QDialog.DialogCode.Accepted:
            return
        self.store.update(index, dlg.result_proxy(existing.name))
        self.refresh_model()

    def del_proxy(self) -> None:
        index = self.selected_index()
        if index is None:
            QMessageBox.information(self, "Информация", "Выберите прокси в списке.")
            return
        name = self.store.proxies[index].name
        if QMessageBox.question(self, "Подтверждение", f"Удалить «{name}»?") != QMessageBox.StandardButton.Yes:
            return
        self.store.remove(index)
        self.refresh_model()

    def toggle_connect(self) -> None:
        if self.runner.is_running():
            self.runner.stop()
            return
        index = self.selected_index()
        if index is None:
            QMessageBox.information(self, "Информация", "Выберите прокси в списке.")
            self.toolButton_connect.setChecked(False)
            return
        proxy = self.store.proxies[index]
        self.toolButton_connect.setText("Отключить")
        self._set_connect_color(True)
        self._append_log(f"--- Подключение: {display_name(proxy)} ({IFACE_LABELS[proxy.iface]}) ---")
        self.runner.start(proxy)

    def _on_connection_finished(self, exit_code: int) -> None:
        self.toolButton_connect.setChecked(False)
        self.toolButton_connect.setText("Подключить")
        self._set_connect_color(False)
        self._append_log(f"--- Соединение завершено (код {exit_code}) ---")

    def _set_connect_color(self, connected: bool) -> None:
        # Приглушённые (не яркие) зелёный/красный - состояние кнопки видно
        # сразу по цвету, не только по тексту.
        color = "#5c8c5c" if connected else "#a15959"
        self.toolButton_connect.setStyleSheet(
            f"QToolButton {{ background-color: {color}; color: white; }}"
        )

    def _append_log(self, text: str) -> None:
        self.textEdi_output.append(text)


def main():
    app = QApplication(sys.argv)
    window = MainWindow()
    window.show()
    sys.exit(app.exec())


if __name__ == "__main__":
    main()
