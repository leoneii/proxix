package proxix;

import io.qt.core.QFile;
import io.qt.core.QIODeviceBase;
import io.qt.core.QStringListModel;
import io.qt.widgets.QAbstractButton;
import io.qt.widgets.QAbstractItemView;
import io.qt.widgets.QApplication;
import io.qt.widgets.QListView;
import io.qt.widgets.QMessageBox;
import io.qt.widgets.QPushButton;
import io.qt.widgets.QTextEdit;
import io.qt.widgets.QToolButton;
import io.qt.widgets.QWidget;
import io.qt.widgets.tools.QUiLoader;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

// Главное окно - proxis_main_qt.ui, загружаемая в рантайме через
// QUiLoader (тот же приём, что и в ix_Projects/java-qt/: ui.findChild
// вместо статической генерации кода из .ui, как в python-qt/).
public class MainWindow {
    private final QWidget widget;
    private final QListView listView;
    private final QToolButton connectBtn;
    private final QAbstractButton editBtn;
    private final QPushButton addBtn, delBtn, quitBtn;
    private final QTextEdit output;

    private final String proxisQtUiPath;
    private final ProxyStore store = new ProxyStore();
    private final QStringListModel model = new QStringListModel();
    private final ConnectRunner runner = new ConnectRunner();

    public MainWindow() {
        String jarPath = MainWindow.class.getProtectionDomain().getCodeSource().getLocation().getPath();
        File jarDir = new File(jarPath).getParentFile();
        // .ui-файлы грузятся в рантайме (не статическая генерация, как в
        // python-qt/) - ищем рядом с jar (так их кладёт build_appimage.sh
        // в AppDir) либо на уровень выше (проект-в-разработке: jar в
        // java-qt/, .ui в корне proxix/).
        File mainUi = new File(jarDir, "proxis_main_qt.ui");
        if (!mainUi.isFile())
            mainUi = new File(jarDir.getParentFile(), "proxis_main_qt.ui");
        File editUi = new File(jarDir, "proxis_qt.ui");
        if (!editUi.isFile())
            editUi = new File(jarDir.getParentFile(), "proxis_qt.ui");
        proxisQtUiPath = editUi.getPath();

        widget = loadForm(mainUi.getPath());
        listView = widget.findChild(QListView.class, "listView_listProxyes");
        connectBtn = widget.findChild(QToolButton.class, "toolButton_connect");
        addBtn = widget.findChild(QPushButton.class, "pushButton_addProxy");
        editBtn = widget.findChild(QAbstractButton.class, "toolButton_editProxy");
        delBtn = widget.findChild(QPushButton.class, "pushButton_delProxy");
        quitBtn = widget.findChild(QPushButton.class, "pushButton_quit");
        output = widget.findChild(QTextEdit.class, "textEdi_output");

        widget.setWindowTitle("Proxix");
        listView.setModel(model);
        listView.setSelectionMode(QAbstractItemView.SelectionMode.SingleSelection);
        connectBtn.setCheckable(true);
        connectBtn.setText("Подключить");
        setConnectColor(false);

        runner.setOnOutput(this::appendLog);
        runner.setOnFinished(this::onConnectionFinished);

        addBtn.clicked.connect(this::addProxy);
        editBtn.clicked.connect(this::editProxy);
        delBtn.clicked.connect(this::delProxy);
        connectBtn.clicked.connect(this::toggleConnect);
        quitBtn.clicked.connect(widget::close);

        refreshModel();
    }

    private static QWidget loadForm(String uiPath) {
        QUiLoader loader = new QUiLoader();
        QFile file = new QFile(uiPath);
        file.open(QIODeviceBase.OpenModeFlag.ReadOnly);
        QWidget w = loader.load(file);
        file.close();
        if (w == null)
            throw new RuntimeException("Не удалось загрузить " + uiPath);
        return w;
    }

    public void show() {
        widget.show();
    }

    private void refreshModel() {
        List<String> names = new ArrayList<>();
        for (Proxy p : store.proxies)
            names.add(p.displayName());
        model.setStringList(names);
    }

    private int selectedIndex() {
        var idx = listView.currentIndex();
        return idx.isValid() ? idx.row() : -1;
    }

    private void addProxy() {
        AddEditDialog dlg = new AddEditDialog(widget, proxisQtUiPath, null);
        if (!dlg.exec())
            return;
        // В proxis_qt.ui нет отдельного поля "название" - имя записи
        // собирается из типа/адреса/порта (см. Proxy.displayName() за
        // тем, как список показывает elevate/tool отдельно).
        String typeLabel = dlg.isHttp() ? "HTTP/S" : "SOCKS5";
        String name = typeLabel + "://" + dlg.host() + ":" + dlg.port();
        store.add(dlg.result(name));
        refreshModel();
    }

    private void editProxy() {
        int index = selectedIndex();
        if (index < 0) {
            QMessageBox.information(widget, "Информация", "Выберите прокси в списке.");
            return;
        }
        Proxy existing = store.proxies.get(index);
        AddEditDialog dlg = new AddEditDialog(widget, proxisQtUiPath, existing);
        if (!dlg.exec())
            return;
        store.update(index, dlg.result(existing.name));
        refreshModel();
    }

    private void delProxy() {
        int index = selectedIndex();
        if (index < 0) {
            QMessageBox.information(widget, "Информация", "Выберите прокси в списке.");
            return;
        }
        String name = store.proxies.get(index).name;
        var answer = QMessageBox.question(widget, "Подтверждение", "Удалить «" + name + "»?");
        if (answer != QMessageBox.StandardButton.Yes)
            return;
        store.remove(index);
        refreshModel();
    }

    private void toggleConnect() {
        if (runner.isRunning()) {
            runner.stop();
            return;
        }
        int index = selectedIndex();
        if (index < 0) {
            QMessageBox.information(widget, "Информация", "Выберите прокси в списке.");
            connectBtn.setChecked(false);
            return;
        }
        Proxy proxy = store.proxies.get(index);
        connectBtn.setText("Отключить");
        setConnectColor(true);
        appendLog("--- Подключение: " + proxy.displayName() + " (" + proxy.iface.toUpperCase() + ") ---");
        runner.start(proxy);
    }

    private void onConnectionFinished(int exitCode) {
        connectBtn.setChecked(false);
        connectBtn.setText("Подключить");
        setConnectColor(false);
        appendLog("--- Соединение завершено (код " + exitCode + ") ---");
    }

    // Приглушённые (не яркие) зелёный/красный - состояние кнопки видно
    // сразу по цвету, не только по тексту.
    private void setConnectColor(boolean connected) {
        String color = connected ? "#5c8c5c" : "#a15959";
        connectBtn.setStyleSheet("QToolButton { background-color: " + color + "; color: white; }");
    }

    private void appendLog(String text) {
        output.append(text);
    }

    public static void main(String[] args) {
        QApplication.initialize(args);
        MainWindow win = new MainWindow();
        win.show();
        QApplication.exec();
    }
}
