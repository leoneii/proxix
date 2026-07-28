package proxix;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.gui2.BasicWindow;
import com.googlecode.lanterna.gui2.Border;
import com.googlecode.lanterna.gui2.Borders;
import com.googlecode.lanterna.gui2.Button;
import com.googlecode.lanterna.gui2.Direction;
import com.googlecode.lanterna.gui2.LinearLayout;
import com.googlecode.lanterna.gui2.MultiWindowTextGUI;
import com.googlecode.lanterna.gui2.Panel;
import com.googlecode.lanterna.gui2.TextBox;
import com.googlecode.lanterna.gui2.WindowBasedTextGUI;
import com.googlecode.lanterna.gui2.Window;
import com.googlecode.lanterna.gui2.ActionListBox;
import com.googlecode.lanterna.gui2.dialogs.MessageDialog;
import com.googlecode.lanterna.gui2.dialogs.MessageDialogButton;
import com.googlecode.lanterna.graphics.SimpleTheme;
import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.DefaultTerminalFactory;
import com.googlecode.lanterna.terminal.Terminal;

import java.io.IOException;
import java.util.List;

// Proxix - TUI на Java + Lanterna. Тот же контракт runProxix.sh и тот
// же формат ~/.config/proxix/proxies.json (свой, не общий с другими
// реализациями - см. README.md), что и везде, просто другой фронтенд -
// ближайший аналог по духу к python-textual/ (а не к java-qt/: здесь
// нет ни Qt, ни .ui-файлов, форма строится программно, как и в
// rust-ratatui/).
public class TuiApp {
    // Приглушённые (не яркие) зелёный/красный - те же RGB, что и в
    // остальных реализациях (rust-iced/rust-ratatui/python-qt/java-qt),
    // для единообразия внешнего вида кнопки подключения.
    private static final TextColor CONNECTED_COLOR = new TextColor.RGB(92, 140, 92);
    private static final TextColor DISCONNECTED_COLOR = new TextColor.RGB(161, 89, 89);

    private final ProxyStore store = new ProxyStore();
    private final ConnectRunner runner = new ConnectRunner();

    private WindowBasedTextGUI gui;
    private ActionListBox proxyList;
    private Button connectButton;
    private TextBox logBox;

    public static void main(String[] args) throws IOException {
        new TuiApp().run(new DefaultTerminalFactory().createTerminal());
    }

    // Terminal передаётся параметром (не создаётся внутри) специально
    // для headless-тестируемости - тесты подставляют
    // DefaultVirtualTerminal вместо реального PTY.
    public void run(Terminal terminal) throws IOException {
        Screen screen = new TerminalScreen(terminal);
        screen.startScreen();
        try {
            gui = new MultiWindowTextGUI(screen);

            BasicWindow mainWindow = new BasicWindow("Proxix");
            mainWindow.setHints(List.of(Window.Hint.FULL_SCREEN));

            proxyList = new ActionListBox();
            refreshList();

            connectButton = new Button("Подключить", this::toggleConnect);
            setConnectColor(false);

            Panel controls = new Panel(new LinearLayout(Direction.VERTICAL));
            controls.addComponent(connectButton);
            controls.addComponent(new Button("Добавить", this::addProxy));
            controls.addComponent(new Button("Редактировать", this::editProxy));
            controls.addComponent(new Button("Удалить", this::deleteProxy));
            controls.addComponent(new Button("Выход", mainWindow::close));

            Border proxyListBordered = proxyList.withBorder(Borders.singleLine("Прокси"));
            Border controlsBordered = controls.withBorder(Borders.singleLine("Действия"));

            Panel top = new Panel(new LinearLayout(Direction.HORIZONTAL));
            top.addComponent(proxyListBordered);
            top.addComponent(controlsBordered);

            logBox = new TextBox(new TerminalSize(70, 12), TextBox.Style.MULTI_LINE);
            logBox.setReadOnly(true);

            Panel main = new Panel(new LinearLayout(Direction.VERTICAL));
            main.addComponent(top);
            main.addComponent(logBox.withBorder(Borders.singleLine("Логи и вывод скриптов")));

            mainWindow.setComponent(main);

            runner.setOnOutput(this::appendLogAsync);
            runner.setOnFinished(this::onFinishedAsync);

            gui.addWindowAndWait(mainWindow);
        } finally {
            screen.stopScreen();
        }
    }

    private void refreshList() {
        proxyList.clearItems();
        for (Proxy p : store.proxies) {
            proxyList.addItem(p.displayName(), () -> {
            });
        }
    }

    private int selectedIndex() {
        return proxyList.getSelectedIndex();
    }

    private void addProxy() {
        Proxy result = new AddEditDialog(null).showAndGetResult(gui);
        if (result == null)
            return;
        store.add(result);
        refreshList();
    }

    private void editProxy() {
        int index = selectedIndex();
        if (index < 0) {
            appendLog("Выберите прокси в списке.");
            return;
        }
        Proxy existing = store.proxies.get(index);
        Proxy result = new AddEditDialog(existing).showAndGetResult(gui);
        if (result == null)
            return;
        store.update(index, result);
        refreshList();
    }

    private void deleteProxy() {
        int index = selectedIndex();
        if (index < 0) {
            appendLog("Выберите прокси в списке.");
            return;
        }
        Proxy p = store.proxies.get(index);
        MessageDialogButton answer = MessageDialog.showMessageDialog(gui, "Подтверждение",
                "Удалить «" + p.displayName() + "»?", MessageDialogButton.Yes, MessageDialogButton.No);
        if (answer != MessageDialogButton.Yes)
            return;
        store.remove(index);
        refreshList();
    }

    private void toggleConnect() {
        if (runner.isRunning()) {
            runner.stop();
            return;
        }
        int index = selectedIndex();
        if (index < 0) {
            appendLog("Выберите прокси в списке.");
            return;
        }
        Proxy p = store.proxies.get(index);
        connectButton.setLabel("Отключить");
        setConnectColor(true);
        appendLog("--- Подключение: " + p.displayName() + " (" + p.iface.toUpperCase() + ") ---");
        runner.start(p);
    }

    // ConnectRunner зовёт эти колбэки из своего фонового потока чтения
    // stdout - Lanterna-компоненты можно трогать только из GUI-потока,
    // поэтому оборачиваем в invokeLater() (тот же принцип, что и
    // CxxQtThread в rust-qt/ или qt_thread.send() в python-qt/).
    private void appendLogAsync(String text) {
        gui.getGUIThread().invokeLater(() -> appendLog(text));
    }

    private void onFinishedAsync(int exitCode) {
        gui.getGUIThread().invokeLater(() -> {
            connectButton.setLabel("Подключить");
            setConnectColor(false);
            appendLog("--- Соединение завершено (код " + exitCode + ") ---");
        });
    }

    private void appendLog(String text) {
        logBox.addLine(text);
        logBox.setCaretPosition(logBox.getLineCount() - 1, 0);
    }

    private void setConnectColor(boolean connected) {
        TextColor color = connected ? CONNECTED_COLOR : DISCONNECTED_COLOR;
        connectButton.setTheme(SimpleTheme.makeTheme(
                false, TextColor.ANSI.WHITE, color, TextColor.ANSI.WHITE, color, TextColor.ANSI.WHITE, color, color));
    }
}
