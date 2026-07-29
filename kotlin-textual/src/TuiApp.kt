import com.googlecode.lanterna.TerminalSize
import com.googlecode.lanterna.TextColor
import com.googlecode.lanterna.gui2.ActionListBox
import com.googlecode.lanterna.gui2.BasicWindow
import com.googlecode.lanterna.gui2.Borders
import com.googlecode.lanterna.gui2.Button
import com.googlecode.lanterna.gui2.Direction
import com.googlecode.lanterna.gui2.LinearLayout
import com.googlecode.lanterna.gui2.MultiWindowTextGUI
import com.googlecode.lanterna.gui2.Panel
import com.googlecode.lanterna.gui2.TextBox
import com.googlecode.lanterna.gui2.Window
import com.googlecode.lanterna.gui2.WindowBasedTextGUI
import com.googlecode.lanterna.gui2.dialogs.MessageDialog
import com.googlecode.lanterna.gui2.dialogs.MessageDialogButton
import com.googlecode.lanterna.graphics.SimpleTheme
import com.googlecode.lanterna.screen.Screen
import com.googlecode.lanterna.screen.TerminalScreen
import com.googlecode.lanterna.terminal.DefaultTerminalFactory
import com.googlecode.lanterna.terminal.Terminal

// Proxix - TUI на Kotlin + Lanterna, портировано с java-textual/
// TuiApp.java. Тот же контракт runProxix.sh и тот же формат
// ~/.config/proxix/proxies.json, что и везде - см. README.md.
class TuiApp {
    companion object {
        // Приглушённые (не яркие) зелёный/красный - те же RGB, что и в
        // остальных реализациях (rust-iced/rust-ratatui/python-qt/
        // java-qt/java-textual), для единообразия внешнего вида
        // кнопки подключения.
        private val CONNECTED_COLOR = TextColor.RGB(92, 140, 92)
        private val DISCONNECTED_COLOR = TextColor.RGB(161, 89, 89)
    }

    private val store = ProxyStore()
    private val runner = ConnectRunner()

    private lateinit var gui: WindowBasedTextGUI
    private lateinit var proxyList: ActionListBox
    private lateinit var connectButton: Button
    private lateinit var logBox: TextBox

    // Terminal передаётся параметром (не создаётся внутри) специально
    // для headless-тестируемости - тесты подставляют
    // DefaultVirtualTerminal вместо реального PTY.
    fun run(terminal: Terminal) {
        val screen: Screen = TerminalScreen(terminal)
        screen.startScreen()
        try {
            gui = MultiWindowTextGUI(screen)

            val mainWindow = BasicWindow("Proxix")
            mainWindow.setHints(listOf(Window.Hint.FULL_SCREEN))

            proxyList = ActionListBox()
            refreshList()

            connectButton = Button("Подключить") { toggleConnect() }
            setConnectColor(false)

            val controls = Panel(LinearLayout(Direction.VERTICAL))
            controls.addComponent(connectButton)
            controls.addComponent(Button("Добавить") { addProxy() })
            controls.addComponent(Button("Редактировать") { editProxy() })
            controls.addComponent(Button("Удалить") { deleteProxy() })
            controls.addComponent(Button("Выход") { mainWindow.close() })

            val proxyListBordered = proxyList.withBorder(Borders.singleLine("Прокси"))
            val controlsBordered = controls.withBorder(Borders.singleLine("Действия"))

            val top = Panel(LinearLayout(Direction.HORIZONTAL))
            top.addComponent(proxyListBordered)
            top.addComponent(controlsBordered)

            logBox = TextBox(TerminalSize(70, 12), TextBox.Style.MULTI_LINE)
            logBox.isReadOnly = true

            val main = Panel(LinearLayout(Direction.VERTICAL))
            main.addComponent(top)
            main.addComponent(logBox.withBorder(Borders.singleLine("Логи и вывод скриптов")))

            mainWindow.component = main

            runner.onOutput = { text -> appendLogAsync(text) }
            runner.onFinished = { code -> onFinishedAsync(code) }

            gui.addWindowAndWait(mainWindow)
        } finally {
            screen.stopScreen()
        }
    }

    private fun refreshList() {
        proxyList.clearItems()
        for (p in store.proxies) {
            proxyList.addItem(p.displayName()) {}
        }
    }

    private fun selectedIndex(): Int = proxyList.selectedIndex

    private fun addProxy() {
        val result = AddEditDialog(null).showAndGetResult(gui) ?: return
        store.add(result)
        refreshList()
    }

    private fun editProxy() {
        val index = selectedIndex()
        if (index < 0) {
            appendLog("Выберите прокси в списке.")
            return
        }
        val existing = store.proxies[index]
        val result = AddEditDialog(existing).showAndGetResult(gui) ?: return
        store.update(index, result)
        refreshList()
    }

    private fun deleteProxy() {
        val index = selectedIndex()
        if (index < 0) {
            appendLog("Выберите прокси в списке.")
            return
        }
        val p = store.proxies[index]
        val answer = MessageDialog.showMessageDialog(
            gui, "Подтверждение", "Удалить «${p.displayName()}»?",
            MessageDialogButton.Yes, MessageDialogButton.No
        )
        if (answer != MessageDialogButton.Yes) return
        store.remove(index)
        refreshList()
    }

    private fun toggleConnect() {
        if (runner.isRunning()) {
            runner.stop()
            return
        }
        val index = selectedIndex()
        if (index < 0) {
            appendLog("Выберите прокси в списке.")
            return
        }
        val p = store.proxies[index]
        connectButton.label = "Отключить"
        setConnectColor(true)
        appendLog("--- Подключение: ${p.displayName()} (${p.iface.uppercase()}) ---")
        runner.start(p)
    }

    // ConnectRunner зовёт эти колбэки из своего фонового потока чтения
    // stdout - Lanterna-компоненты можно трогать только из GUI-потока,
    // поэтому оборачиваем в invokeLater() (тот же принцип, что и
    // CxxQtThread в rust-qt/ или qt_thread.send() в python-qt/).
    private fun appendLogAsync(text: String) {
        gui.guiThread.invokeLater { appendLog(text) }
    }

    private fun onFinishedAsync(exitCode: Int) {
        gui.guiThread.invokeLater {
            connectButton.label = "Подключить"
            setConnectColor(false)
            appendLog("--- Соединение завершено (код $exitCode) ---")
        }
    }

    private fun appendLog(text: String) {
        logBox.addLine(text)
        logBox.setCaretPosition(logBox.lineCount - 1, 0)
    }

    private fun setConnectColor(connected: Boolean) {
        val color = if (connected) CONNECTED_COLOR else DISCONNECTED_COLOR
        connectButton.theme = SimpleTheme.makeTheme(
            false, TextColor.ANSI.WHITE, color, TextColor.ANSI.WHITE, color, TextColor.ANSI.WHITE, color, color
        )
    }
}

fun main() {
    TuiApp().run(DefaultTerminalFactory().createTerminal())
}
