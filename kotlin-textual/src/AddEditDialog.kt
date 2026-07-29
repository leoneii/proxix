import com.googlecode.lanterna.TerminalSize
import com.googlecode.lanterna.gui2.BasicWindow
import com.googlecode.lanterna.gui2.Button
import com.googlecode.lanterna.gui2.CheckBox
import com.googlecode.lanterna.gui2.Direction
import com.googlecode.lanterna.gui2.Label
import com.googlecode.lanterna.gui2.LinearLayout
import com.googlecode.lanterna.gui2.Panel
import com.googlecode.lanterna.gui2.RadioBoxList
import com.googlecode.lanterna.gui2.TextBox
import com.googlecode.lanterna.gui2.Window
import com.googlecode.lanterna.gui2.WindowBasedTextGUI

// Диалог добавления/редактирования одной записи прокси - текстовый
// аналог proxis_qt.ui (портировано с java-textual/AddEditDialog.java) -
// компоненты Lanterna, свободная раскладка, не точная копия grid'а из
// .ui (как и в rust-ratatui/python-textual/java-textual).
class AddEditDialog(existing: Proxy?) {
    companion object {
        private val ELEVATE_VALUES = arrayOf("doas", "sudo", "root")
        private val IFACE_VALUES = arrayOf("tun", "tap")
        private val TYPE_VALUES = arrayOf("socks5", "http")
        private val TOOL_VALUES = arrayOf("tun2socks", "tun2proxy")

        private fun indexOf(values: Array<String>, value: String, fallback: Int): Int {
            val i = values.indexOf(value)
            return if (i >= 0) i else fallback
        }
    }

    private val window = BasicWindow(if (existing != null) "Редактировать прокси" else "Добавить прокси")
    private val elevateBox = RadioBoxList<String>()
    private val ifaceBox = RadioBoxList<String>()
    private val typeBox = RadioBoxList<String>()
    private val toolBox = RadioBoxList<String>()
    private val localProxyCheck = CheckBox("Локальный прокси")
    private val sysTun2socksCheck = CheckBox("Системный tun2socks")
    private val sysTun2proxyCheck = CheckBox("Системный tun2proxy")
    private val hostField = TextBox(TerminalSize(28, 1))
    private val portField = TextBox(TerminalSize(10, 1))
    private var accepted = false

    init {
        window.setHints(listOf(Window.Hint.CENTERED, Window.Hint.MODAL))

        val p = existing ?: Proxy("", "sudo", "tun", "socks5", "", "", "tun2socks", false, true, true)

        elevateBox.addItem("doas").addItem("sudo").addItem("i'm root )")
        elevateBox.setCheckedItemIndex(indexOf(ELEVATE_VALUES, p.elevate, 1))

        ifaceBox.addItem("TUN").addItem("TAP")
        ifaceBox.setCheckedItemIndex(indexOf(IFACE_VALUES, p.iface, 0))

        typeBox.addItem("SOCKS5").addItem("HTTP/S")
        typeBox.setCheckedItemIndex(indexOf(TYPE_VALUES, p.proxyType, 0))

        toolBox.addItem("tun2socks").addItem("tun2proxy")
        toolBox.setCheckedItemIndex(indexOf(TOOL_VALUES, p.tool, 0))

        localProxyCheck.isChecked = p.localProxy
        sysTun2socksCheck.isChecked = p.sysTun2socks
        sysTun2proxyCheck.isChecked = p.sysTun2proxy
        hostField.text = p.host
        portField.text = p.port

        val main = Panel(LinearLayout(Direction.VERTICAL))
        main.addComponent(Label("Способ повышения прав"))
        main.addComponent(elevateBox)
        main.addComponent(Label("Интерфейс"))
        main.addComponent(ifaceBox)
        main.addComponent(Label("Тип прокси"))
        main.addComponent(typeBox)
        main.addComponent(Label("Утилита туннелирования"))
        main.addComponent(toolBox)
        main.addComponent(sysTun2socksCheck)
        main.addComponent(sysTun2proxyCheck)
        main.addComponent(localProxyCheck)
        main.addComponent(Label("IP адрес прокси"))
        main.addComponent(hostField)
        main.addComponent(Label("Порт"))
        main.addComponent(portField)

        val buttons = Panel(LinearLayout(Direction.HORIZONTAL))
        buttons.addComponent(Button("Сохранить") {
            accepted = true
            window.close()
        })
        buttons.addComponent(Button("Отмена") { window.close() })
        main.addComponent(buttons)

        window.component = main
    }

    // Показывает диалог (блокирует вызывающий поток, пока диалог не
    // закроют - тот же приём, что и у Lanterna-встроенных диалогов
    // вроде MessageDialog) и возвращает результат, либо null, если
    // нажата "Отмена".
    fun showAndGetResult(gui: WindowBasedTextGUI): Proxy? {
        gui.addWindowAndWait(window)
        if (!accepted) return null
        val elevate = ELEVATE_VALUES[elevateBox.checkedItemIndex]
        val iface = IFACE_VALUES[ifaceBox.checkedItemIndex]
        val proxyType = TYPE_VALUES[typeBox.checkedItemIndex]
        val tool = TOOL_VALUES[toolBox.checkedItemIndex]
        val host = hostField.text.trim()
        val port = portField.text.trim()
        // В проектной форме нет отдельного поля "название" - собираем
        // его из типа/адреса/порта, как и в остальных реализациях (см.
        // Proxy.displayName() за тем, как список показывает elevate/
        // tool/sys-self отдельно).
        val typeLabel = if (proxyType == "http") "HTTP/S" else "SOCKS5"
        val name = "$typeLabel://$host:$port"
        return Proxy(
            name = name, elevate = elevate, iface = iface, proxyType = proxyType,
            host = host, port = port, tool = tool,
            localProxy = localProxyCheck.isChecked,
            sysTun2socks = sysTun2socksCheck.isChecked,
            sysTun2proxy = sysTun2proxyCheck.isChecked,
        )
    }
}
