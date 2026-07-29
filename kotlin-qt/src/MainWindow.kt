import io.qt.core.QFile
import io.qt.core.QIODeviceBase
import io.qt.core.QStringListModel
import io.qt.widgets.QAbstractButton
import io.qt.widgets.QAbstractItemView
import io.qt.widgets.QApplication
import io.qt.widgets.QListView
import io.qt.widgets.QMessageBox
import io.qt.widgets.QPushButton
import io.qt.widgets.QTextEdit
import io.qt.widgets.QToolButton
import io.qt.widgets.QWidget
import io.qt.widgets.tools.QUiLoader
import java.io.File

// Главное окно - proxis_main_qt.ui, загружаемая в рантайме через
// QUiLoader (тот же приём, что и в java-qt/ и ix_Projects/kotlin-qt/:
// findChild вместо статической генерации кода из .ui, как в
// python-qt/). Портировано с java-qt/MainWindow.java.
class MainWindow {
    private val widget: QWidget
    private val listView: QListView
    private val connectBtn: QToolButton
    private val editBtn: QAbstractButton
    private val addBtn: QPushButton
    private val delBtn: QPushButton
    private val quitBtn: QPushButton
    private val output: QTextEdit

    private val proxisQtUiPath: String
    private val store = ProxyStore()
    private val model = QStringListModel()
    private val runner = ConnectRunner()

    init {
        val jarPath = MainWindow::class.java.protectionDomain.codeSource.location.path
        val jarDir = File(jarPath).parentFile
        // .ui-файлы грузятся в рантайме (не статическая генерация) -
        // ищем рядом с jar (так их кладёт build_appimage.sh в AppDir)
        // либо на уровень выше (проект-в-разработке: jar в kotlin-qt/,
        // .ui в корне proxix/).
        var mainUi = File(jarDir, "proxis_main_qt.ui")
        if (!mainUi.isFile) mainUi = File(jarDir.parentFile, "proxis_main_qt.ui")
        var editUi = File(jarDir, "proxis_qt.ui")
        if (!editUi.isFile) editUi = File(jarDir.parentFile, "proxis_qt.ui")
        proxisQtUiPath = editUi.path

        widget = loadForm(mainUi.path)
        listView = widget.findChild(QListView::class.java, "listView_listProxyes")
        connectBtn = widget.findChild(QToolButton::class.java, "toolButton_connect")
        addBtn = widget.findChild(QPushButton::class.java, "pushButton_addProxy")
        editBtn = widget.findChild(QAbstractButton::class.java, "toolButton_editProxy")
        delBtn = widget.findChild(QPushButton::class.java, "pushButton_delProxy")
        quitBtn = widget.findChild(QPushButton::class.java, "pushButton_quit")
        output = widget.findChild(QTextEdit::class.java, "textEdi_output")

        widget.windowTitle = "Proxix"
        listView.setModel(model)
        listView.setSelectionMode(QAbstractItemView.SelectionMode.SingleSelection)
        connectBtn.isCheckable = true
        connectBtn.text = "Подключить"
        setConnectColor(false)

        runner.onOutput = { text -> appendLog(text) }
        runner.onFinished = { code -> onConnectionFinished(code) }

        addBtn.clicked.connect(this::addProxy)
        editBtn.clicked.connect(this::editProxy)
        delBtn.clicked.connect(this::delProxy)
        connectBtn.clicked.connect(this::toggleConnect)
        quitBtn.clicked.connect(widget::close)

        refreshModel()
    }

    fun show() = widget.show()

    private fun refreshModel() {
        model.setStringList(store.proxies.map { it.displayName() })
    }

    private fun selectedIndex(): Int {
        val idx = listView.currentIndex()
        return if (idx.isValid) idx.row() else -1
    }

    private fun addProxy() {
        val dlg = AddEditDialog(widget, proxisQtUiPath, null)
        if (!dlg.exec()) return
        // В proxis_qt.ui нет отдельного поля "название" - имя записи
        // собирается из типа/адреса/порта (см. Proxy.displayName() за
        // тем, как список показывает elevate/tool отдельно).
        val typeLabel = if (dlg.isHttp()) "HTTP/S" else "SOCKS5"
        val name = "$typeLabel://${dlg.host()}:${dlg.port()}"
        store.add(dlg.result(name))
        refreshModel()
    }

    private fun editProxy() {
        val index = selectedIndex()
        if (index < 0) {
            QMessageBox.information(widget, "Информация", "Выберите прокси в списке.")
            return
        }
        val existing = store.proxies[index]
        val dlg = AddEditDialog(widget, proxisQtUiPath, existing)
        if (!dlg.exec()) return
        store.update(index, dlg.result(existing.name))
        refreshModel()
    }

    private fun delProxy() {
        val index = selectedIndex()
        if (index < 0) {
            QMessageBox.information(widget, "Информация", "Выберите прокси в списке.")
            return
        }
        val name = store.proxies[index].name
        val answer = QMessageBox.question(widget, "Подтверждение", "Удалить «$name»?")
        if (answer != QMessageBox.StandardButton.Yes) return
        store.remove(index)
        refreshModel()
    }

    private fun toggleConnect() {
        if (runner.isRunning()) {
            runner.stop()
            return
        }
        val index = selectedIndex()
        if (index < 0) {
            QMessageBox.information(widget, "Информация", "Выберите прокси в списке.")
            connectBtn.isChecked = false
            return
        }
        val proxy = store.proxies[index]
        connectBtn.text = "Отключить"
        setConnectColor(true)
        appendLog("--- Подключение: ${proxy.displayName()} (${proxy.iface.uppercase()}) ---")
        runner.start(proxy)
    }

    private fun onConnectionFinished(exitCode: Int) {
        connectBtn.isChecked = false
        connectBtn.text = "Подключить"
        setConnectColor(false)
        appendLog("--- Соединение завершено (код $exitCode) ---")
    }

    // Приглушённые (не яркие) зелёный/красный - состояние кнопки видно
    // сразу по цвету, не только по тексту.
    private fun setConnectColor(connected: Boolean) {
        val color = if (connected) "#5c8c5c" else "#a15959"
        connectBtn.setStyleSheet("QToolButton { background-color: $color; color: white; }")
    }

    private fun appendLog(text: String) {
        output.append(text)
    }

    companion object {
        private fun loadForm(uiPath: String): QWidget {
            val loader = QUiLoader()
            val file = QFile(uiPath)
            file.open(QIODeviceBase.OpenModeFlag.ReadOnly)
            val w = loader.load(file)
            file.close()
            return w ?: throw RuntimeException("Не удалось загрузить $uiPath")
        }
    }
}

fun main(args: Array<String>) {
    QApplication.initialize(args)
    val win = MainWindow()
    win.show()
    QApplication.exec()
}
