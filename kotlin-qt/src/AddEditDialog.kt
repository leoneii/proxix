import io.qt.core.QFile
import io.qt.core.QIODeviceBase
import io.qt.widgets.QCheckBox
import io.qt.widgets.QDialog
import io.qt.widgets.QLineEdit
import io.qt.widgets.QPushButton
import io.qt.widgets.QRadioButton
import io.qt.widgets.QWidget
import io.qt.widgets.tools.QUiLoader

// Диалог добавления/редактирования одной записи прокси - proxis_qt.ui
// (портировано с java-qt/AddEditDialog.java). radioButton/radioButton_2
// - это SOCKS5/HTTP-S (так названы в форме Designer'ом по умолчанию,
// без переименования).
class AddEditDialog(parent: QWidget?, uiPath: String, existing: Proxy?) {
    private val dialog: QDialog
    private val elevateDoas: QRadioButton
    private val elevateSudo: QRadioButton
    private val elevateRoot: QRadioButton
    private val ifaceTun: QRadioButton
    private val ifaceTap: QRadioButton
    private val typeSocks5: QRadioButton
    private val typeHttp: QRadioButton
    private val toolTun2socks: QRadioButton
    private val toolTun2proxy: QRadioButton
    private val localProxyCheck: QCheckBox
    private val sysTun2socksCheck: QCheckBox
    private val sysTun2proxyCheck: QCheckBox
    private val hostField: QLineEdit
    private val portField: QLineEdit

    init {
        dialog = loadForm(uiPath, parent) as QDialog
        dialog.windowTitle = if (existing != null) "Редактировать прокси" else "Добавить прокси"

        elevateDoas = dialog.findChild(QRadioButton::class.java, "radioButton_doas")
        elevateSudo = dialog.findChild(QRadioButton::class.java, "radioButton_sudo")
        elevateRoot = dialog.findChild(QRadioButton::class.java, "radioButton_root")
        ifaceTun = dialog.findChild(QRadioButton::class.java, "radioButton_tun")
        ifaceTap = dialog.findChild(QRadioButton::class.java, "radioButton_tap")
        typeSocks5 = dialog.findChild(QRadioButton::class.java, "radioButton")
        typeHttp = dialog.findChild(QRadioButton::class.java, "radioButton_2")
        toolTun2socks = dialog.findChild(QRadioButton::class.java, "radioButton_tun2socks")
        toolTun2proxy = dialog.findChild(QRadioButton::class.java, "radioButton_tun2proxy")
        localProxyCheck = dialog.findChild(QCheckBox::class.java, "checkBox_localProxy")
        sysTun2socksCheck = dialog.findChild(QCheckBox::class.java, "checkBox_sysT2s")
        sysTun2proxyCheck = dialog.findChild(QCheckBox::class.java, "checkBox_sysT2p")
        hostField = dialog.findChild(QLineEdit::class.java, "lineEdit_ipProxy")
        portField = dialog.findChild(QLineEdit::class.java, "lineEdit_portProxy")

        val p = existing ?: Proxy("", "sudo", "tun", "socks5", "", "", "tun2socks", false, true, true)
        setChecked(elevateDoas, elevateSudo, elevateRoot, p.elevate, "doas", "sudo", "root")
        setChecked(ifaceTun, ifaceTap, null, p.iface, "tun", "tap", null)
        setChecked(typeSocks5, typeHttp, null, p.proxyType, "socks5", "http", null)
        setChecked(toolTun2socks, toolTun2proxy, null, p.tool, "tun2socks", "tun2proxy", null)
        localProxyCheck.isChecked = p.localProxy
        sysTun2socksCheck.isChecked = p.sysTun2socks
        sysTun2proxyCheck.isChecked = p.sysTun2proxy
        hostField.setText(p.host)
        portField.setText(p.port)

        val saveBtn = dialog.findChild(QPushButton::class.java, "pushButton_save")
        val cancelBtn = dialog.findChild(QPushButton::class.java, "pushButton_cancel")
        saveBtn.clicked.connect(dialog::accept)
        cancelBtn.clicked.connect(dialog::reject)
    }

    private fun setChecked(
        a: QRadioButton?, b: QRadioButton?, c: QRadioButton?, value: String,
        va: String, vb: String, vc: String?,
    ) {
        if (a != null && va == value) a.isChecked = true
        else if (b != null && vb == value) b.isChecked = true
        else if (c != null && vc != null && vc == value) c.isChecked = true
    }

    fun exec(): Boolean = dialog.exec() == QDialog.DialogCode.Accepted.value()

    fun result(name: String): Proxy {
        val elevate = if (elevateDoas.isChecked) "doas" else if (elevateRoot.isChecked) "root" else "sudo"
        val iface = if (ifaceTap.isChecked) "tap" else "tun"
        val proxyType = if (typeHttp.isChecked) "http" else "socks5"
        val tool = if (toolTun2proxy.isChecked) "tun2proxy" else "tun2socks"
        return Proxy(
            name = name, elevate = elevate, iface = iface, proxyType = proxyType,
            host = hostField.text(), port = portField.text(), tool = tool,
            localProxy = localProxyCheck.isChecked,
            sysTun2socks = sysTun2socksCheck.isChecked,
            sysTun2proxy = sysTun2proxyCheck.isChecked,
        )
    }

    fun host(): String = hostField.text()
    fun port(): String = portField.text()
    fun isHttp(): Boolean = typeHttp.isChecked

    companion object {
        // Родителя передаём загрузчику СРАЗУ (а не через
        // widget.setParent(...) постфактум) - однопараметровый
        // QWidget.setParent() сбрасывает флаги окна и превращает диалог
        // в обычный дочерний виджет вместо отдельного всплывающего окна
        // (тот же баг, что описан в java-qt/AddEditDialog.java).
        private fun loadForm(uiPath: String, parent: QWidget?): QWidget {
            val loader = QUiLoader()
            val file = QFile(uiPath)
            file.open(QIODeviceBase.OpenModeFlag.ReadOnly)
            val w = loader.load(file, parent)
            file.close()
            return w ?: throw RuntimeException("Не удалось загрузить $uiPath")
        }
    }
}
