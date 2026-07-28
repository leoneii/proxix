// Соответствует proxis_qt.ui: способ повышения прав
// (radioButton_doas/sudo/root), интерфейс (radioButton_tun/tap), тип
// прокси (radioButton=SOCKS5/radioButton_2=HTTP-S), утилита
// туннелирования (radioButton_tun2socks/tun2proxy), адрес
// (lineEdit_ipProxy/lineEdit_portProxy), локальный прокси
// (checkBox_localProxy), сохранить/отмена (pushButton_save/cancel).
import QtQuick
import QtQuick.Controls
import QtQuick.Layouts

Dialog {
    id: dialog
    title: editingIndex < 0 ? qsTr("Добавить прокси") : qsTr("Редактировать прокси")
    modal: true
    anchors.centerIn: parent
    standardButtons: Dialog.NoButton
    width: 520

    property var backend: null
    property int editingIndex: -1

    function openForAdd() {
        editingIndex = -1
        elevateGroup.checkedButton = elevateDoas
        ifaceGroup.checkedButton = ifaceTun
        typeGroup.checkedButton = typeSocks5
        toolGroup.checkedButton = toolTun2socks
        elevateSudo.checked = true
        ifaceTun.checked = true
        typeSocks5.checked = true
        toolTun2socks.checked = true
        localProxyCheck.checked = false
        sysTun2socksCheck.checked = true
        sysTun2proxyCheck.checked = true
        hostField.text = ""
        portField.text = ""
        open()
    }

    function openForEdit(index) {
        if (index < 0 || backend === null) {
            return
        }
        editingIndex = index
        const elevate = backend.getElevate(index)
        const iface = backend.getIface(index)
        const proxyType = backend.getProxyType(index)
        const tool = backend.getTool(index)
        elevateDoas.checked = (elevate === "doas")
        elevateSudo.checked = (elevate === "sudo")
        elevateRoot.checked = (elevate === "root")
        ifaceTun.checked = (iface === "tun")
        ifaceTap.checked = (iface === "tap")
        typeSocks5.checked = (proxyType === "socks5")
        typeHttp.checked = (proxyType === "http")
        toolTun2socks.checked = (tool === "tun2socks")
        toolTun2proxy.checked = (tool === "tun2proxy")
        localProxyCheck.checked = backend.getLocalProxy(index)
        sysTun2socksCheck.checked = backend.getSysTun2socks(index)
        sysTun2proxyCheck.checked = backend.getSysTun2proxy(index)
        hostField.text = backend.getHost(index)
        portField.text = backend.getPort(index)
        open()
    }

    function elevateValue() {
        if (elevateDoas.checked) return "doas"
        if (elevateRoot.checked) return "root"
        return "sudo"
    }
    function ifaceValue() {
        return ifaceTap.checked ? "tap" : "tun"
    }
    function proxyTypeValue() {
        return typeHttp.checked ? "http" : "socks5"
    }
    function toolValue() {
        return toolTun2proxy.checked ? "tun2proxy" : "tun2socks"
    }

    ColumnLayout {
        anchors.fill: parent
        spacing: 8

        GridLayout {
            columns: 4
            columnSpacing: 16
            Layout.fillWidth: true

            ColumnLayout {
                Label { text: qsTr("Инструмент повышения прав"); font.bold: true }
                ButtonGroup { id: elevateGroup }
                RadioButton { id: elevateDoas; text: "doas"; ButtonGroup.group: elevateGroup }
                RadioButton { id: elevateSudo; text: "sudo"; checked: true; ButtonGroup.group: elevateGroup }
                RadioButton { id: elevateRoot; text: "i'm root )"; ButtonGroup.group: elevateGroup }
            }

            ColumnLayout {
                Label { text: qsTr("Интерфейс"); font.bold: true }
                ButtonGroup { id: ifaceGroup }
                RadioButton { id: ifaceTun; text: "TUN"; checked: true; ButtonGroup.group: ifaceGroup }
                RadioButton { id: ifaceTap; text: "TAP"; ButtonGroup.group: ifaceGroup }
            }

            ColumnLayout {
                Label { text: qsTr("Тип прокси"); font.bold: true }
                ButtonGroup { id: typeGroup }
                RadioButton { id: typeSocks5; text: "SOCKS 5"; checked: true; ButtonGroup.group: typeGroup }
                RadioButton { id: typeHttp; text: "HTTP/S"; ButtonGroup.group: typeGroup }
            }

            ColumnLayout {
                Label { text: qsTr("Утилита туннелирования"); font.bold: true }
                ButtonGroup { id: toolGroup }
                RadioButton { id: toolTun2socks; text: "tun2socks"; checked: true; ButtonGroup.group: toolGroup }
                CheckBox { id: sysTun2socksCheck; text: qsTr("Системный t2s"); checked: true }
                RadioButton { id: toolTun2proxy; text: "tun2proxy"; ButtonGroup.group: toolGroup }
                CheckBox { id: sysTun2proxyCheck; text: qsTr("Системный t2p"); checked: true }
            }
        }

        RowLayout {
            Layout.fillWidth: true
            spacing: 16

            ColumnLayout {
                Layout.fillWidth: true
                Label { text: qsTr("IP адрес прокси") }
                TextField { id: hostField; Layout.fillWidth: true; placeholderText: "203.0.113.10" }
            }
            ColumnLayout {
                Layout.fillWidth: true
                Label { text: qsTr("Порт") }
                TextField { id: portField; Layout.fillWidth: true; placeholderText: "1080" }
            }
        }

        CheckBox {
            id: localProxyCheck
            text: qsTr("Локальный прокси")
        }

        RowLayout {
            Layout.alignment: Qt.AlignRight
            spacing: 8
            Button {
                text: qsTr("Сохранить")
                highlighted: true
                onClicked: {
                    if (backend === null) {
                        return
                    }
                    if (editingIndex < 0) {
                        backend.addProxy(elevateValue(), ifaceValue(), proxyTypeValue(), toolValue(),
                                          localProxyCheck.checked, sysTun2socksCheck.checked, sysTun2proxyCheck.checked,
                                          hostField.text, portField.text)
                    } else {
                        backend.editProxy(editingIndex, elevateValue(), ifaceValue(), proxyTypeValue(), toolValue(),
                                           localProxyCheck.checked, sysTun2socksCheck.checked, sysTun2proxyCheck.checked,
                                           hostField.text, portField.text)
                    }
                    dialog.close()
                }
            }
            Button {
                text: qsTr("Отмена")
                onClicked: dialog.close()
            }
        }
    }
}
