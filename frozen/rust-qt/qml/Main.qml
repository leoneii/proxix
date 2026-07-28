// Соответствует proxis_main_qt.ui: список подключений
// (listView_listProxyes), кнопка подключения-переключателя
// (toolButton_connect), добавить/редактировать/удалить
// (pushButton_addProxy/toolButton_editProxy/pushButton_delProxy), лог
// вывода (textEdi_output), выход (pushButton_quit). Список показывает
// backend.proxyNames - уже включает [elevate/tool], см. display_name()
// в rust-common.
import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import com.proxix.qt 1.0

ApplicationWindow {
    id: root
    width: 640
    height: 520
    visible: true
    title: "Proxix"
    color: palette.window

    ProxixApp {
        id: backend
    }

    EditDialog {
        id: editDialog
        backend: backend
    }

    Dialog {
        id: confirmDelete
        title: qsTr("Подтверждение")
        modal: true
        anchors.centerIn: parent
        standardButtons: Dialog.Yes | Dialog.No
        onAccepted: {
            backend.deleteProxy(backend.selectedIndex)
        }
        Label {
            text: qsTr("Удалить выбранное подключение?")
        }
    }

    ColumnLayout {
        anchors.fill: parent
        anchors.margins: 8
        spacing: 8

        RowLayout {
            Layout.fillWidth: true
            Layout.fillHeight: true
            spacing: 8

            ListView {
                id: proxyList
                Layout.fillWidth: true
                Layout.fillHeight: true
                Layout.preferredWidth: 3
                clip: true
                model: backend.proxyNames
                currentIndex: backend.selectedIndex
                highlight: Rectangle { color: palette.highlight }
                delegate: Item {
                    width: proxyList.width
                    height: 28
                    Label {
                        anchors.verticalCenter: parent.verticalCenter
                        anchors.left: parent.left
                        anchors.leftMargin: 6
                        text: modelData
                        color: palette.text
                    }
                    MouseArea {
                        anchors.fill: parent
                        onClicked: {
                            proxyList.currentIndex = index
                            backend.selectedIndex = index
                        }
                    }
                }
                ScrollBar.vertical: ScrollBar {}
            }

            ColumnLayout {
                Layout.preferredWidth: 1
                spacing: 6

                Button {
                    Layout.fillWidth: true
                    text: backend.connecting ? qsTr("Отключить") : qsTr("Подключить")
                    highlighted: true
                    onClicked: backend.toggleConnect()
                    // Приглушённые (не яркие) зелёный/красный - состояние
                    // подключения видно сразу по цвету, не только по
                    // тексту.
                    background: Rectangle {
                        radius: 4
                        color: backend.connecting ? "#5c8c5c" : "#a15959"
                    }
                    contentItem: Label {
                        text: parent.text
                        color: "white"
                        horizontalAlignment: Text.AlignHCenter
                        verticalAlignment: Text.AlignVCenter
                    }
                }
                Button {
                    Layout.fillWidth: true
                    text: qsTr("Добавить")
                    onClicked: editDialog.openForAdd()
                }
                Button {
                    Layout.fillWidth: true
                    text: qsTr("Редактировать")
                    enabled: backend.selectedIndex >= 0
                    onClicked: editDialog.openForEdit(backend.selectedIndex)
                }
                Button {
                    Layout.fillWidth: true
                    text: qsTr("Удалить")
                    enabled: backend.selectedIndex >= 0
                    onClicked: confirmDelete.open()
                }
                Item { Layout.fillHeight: true }
                Button {
                    Layout.fillWidth: true
                    text: qsTr("Выход")
                    onClicked: Qt.quit()
                }
            }
        }

        ScrollView {
            Layout.fillWidth: true
            Layout.preferredHeight: 140
            TextArea {
                id: logArea
                readOnly: true
                wrapMode: TextArea.Wrap
                text: backend.logText
                onTextChanged: cursorPosition = text.length
            }
        }
    }
}
