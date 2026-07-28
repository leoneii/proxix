package proxix;

import io.qt.core.QFile;
import io.qt.core.QIODeviceBase;
import io.qt.widgets.QCheckBox;
import io.qt.widgets.QDialog;
import io.qt.widgets.QLineEdit;
import io.qt.widgets.QRadioButton;
import io.qt.widgets.QWidget;
import io.qt.widgets.tools.QUiLoader;

// Диалог добавления/редактирования одной записи прокси - proxis_qt.ui.
// radioButton/radioButton_2 - это SOCKS5/HTTP-S (так названы в форме
// Designer'ом по умолчанию, без переименования).
public class AddEditDialog {
    private final QDialog dialog;
    private final QRadioButton elevateDoas, elevateSudo, elevateRoot;
    private final QRadioButton ifaceTun, ifaceTap;
    private final QRadioButton typeSocks5, typeHttp;
    private final QRadioButton toolTun2socks, toolTun2proxy;
    private final QCheckBox localProxyCheck;
    private final QCheckBox sysTun2socksCheck, sysTun2proxyCheck;
    private final QLineEdit hostField, portField;

    public AddEditDialog(QWidget parent, String uiPath, Proxy existing) {
        dialog = (QDialog) loadForm(uiPath, parent);
        dialog.setWindowTitle(existing != null ? "Редактировать прокси" : "Добавить прокси");

        elevateDoas = dialog.findChild(QRadioButton.class, "radioButton_doas");
        elevateSudo = dialog.findChild(QRadioButton.class, "radioButton_sudo");
        elevateRoot = dialog.findChild(QRadioButton.class, "radioButton_root");
        ifaceTun = dialog.findChild(QRadioButton.class, "radioButton_tun");
        ifaceTap = dialog.findChild(QRadioButton.class, "radioButton_tap");
        typeSocks5 = dialog.findChild(QRadioButton.class, "radioButton");
        typeHttp = dialog.findChild(QRadioButton.class, "radioButton_2");
        toolTun2socks = dialog.findChild(QRadioButton.class, "radioButton_tun2socks");
        toolTun2proxy = dialog.findChild(QRadioButton.class, "radioButton_tun2proxy");
        localProxyCheck = dialog.findChild(QCheckBox.class, "checkBox_localProxy");
        sysTun2socksCheck = dialog.findChild(QCheckBox.class, "checkBox_sysT2s");
        sysTun2proxyCheck = dialog.findChild(QCheckBox.class, "checkBox_sysT2p");
        hostField = dialog.findChild(QLineEdit.class, "lineEdit_ipProxy");
        portField = dialog.findChild(QLineEdit.class, "lineEdit_portProxy");

        Proxy p = existing != null ? existing
                : new Proxy("", "sudo", "tun", "socks5", "", "", "tun2socks", false, true, true);
        setChecked(elevateDoas, elevateSudo, elevateRoot, p.elevate, "doas", "sudo", "root");
        setChecked(ifaceTun, ifaceTap, null, p.iface, "tun", "tap", null);
        setChecked(typeSocks5, typeHttp, null, p.proxyType, "socks5", "http", null);
        setChecked(toolTun2socks, toolTun2proxy, null, p.tool, "tun2socks", "tun2proxy", null);
        localProxyCheck.setChecked(p.localProxy);
        sysTun2socksCheck.setChecked(p.sysTun2socks);
        sysTun2proxyCheck.setChecked(p.sysTun2proxy);
        hostField.setText(p.host);
        portField.setText(p.port);

        QWidget saveBtn = dialog.findChild(QWidget.class, "pushButton_save");
        QWidget cancelBtn = dialog.findChild(QWidget.class, "pushButton_cancel");
        ((io.qt.widgets.QPushButton) saveBtn).clicked.connect(dialog::accept);
        ((io.qt.widgets.QPushButton) cancelBtn).clicked.connect(dialog::reject);
    }

    private static void setChecked(QRadioButton a, QRadioButton b, QRadioButton c, String value,
                                    String va, String vb, String vc) {
        if (a != null && va.equals(value)) a.setChecked(true);
        else if (b != null && vb.equals(value)) b.setChecked(true);
        else if (c != null && vc != null && vc.equals(value)) c.setChecked(true);
    }

    // Родителя передаём загрузчику СРАЗУ (а не через widget.setParent(...)
    // постфактум) - однопараметровый QWidget.setParent() сбрасывает
    // флаги окна и превращает диалог в обычный дочерний виджет, встроенный
    // в родителя, вместо отдельного всплывающего окна (баг, найденный
    // вручную: элементы формы редактирования отображались прямо на
    // главном окне вместо нового диалога).
    private static QWidget loadForm(String uiPath, QWidget parent) {
        QUiLoader loader = new QUiLoader();
        QFile file = new QFile(uiPath);
        file.open(QIODeviceBase.OpenModeFlag.ReadOnly);
        QWidget w = loader.load(file, parent);
        file.close();
        if (w == null)
            throw new RuntimeException("Не удалось загрузить " + uiPath);
        return w;
    }

    public boolean exec() {
        return dialog.exec() == QDialog.DialogCode.Accepted.value();
    }

    public Proxy result(String name) {
        String elevate = elevateDoas.isChecked() ? "doas" : elevateRoot.isChecked() ? "root" : "sudo";
        String iface = ifaceTap.isChecked() ? "tap" : "tun";
        String proxyType = typeHttp.isChecked() ? "http" : "socks5";
        String tool = toolTun2proxy.isChecked() ? "tun2proxy" : "tun2socks";
        return new Proxy(name, elevate, iface, proxyType, hostField.text(), portField.text(),
                tool, localProxyCheck.isChecked(),
                sysTun2socksCheck.isChecked(), sysTun2proxyCheck.isChecked());
    }

    public String host() {
        return hostField.text();
    }

    public String port() {
        return portField.text();
    }

    public boolean isHttp() {
        return typeHttp.isChecked();
    }
}
