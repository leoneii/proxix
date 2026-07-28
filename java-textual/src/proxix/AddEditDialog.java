package proxix;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.BasicWindow;
import com.googlecode.lanterna.gui2.Button;
import com.googlecode.lanterna.gui2.CheckBox;
import com.googlecode.lanterna.gui2.Direction;
import com.googlecode.lanterna.gui2.Label;
import com.googlecode.lanterna.gui2.LinearLayout;
import com.googlecode.lanterna.gui2.Panel;
import com.googlecode.lanterna.gui2.RadioBoxList;
import com.googlecode.lanterna.gui2.TextBox;
import com.googlecode.lanterna.gui2.Window;
import com.googlecode.lanterna.gui2.WindowBasedTextGUI;

import java.util.List;

// Диалог добавления/редактирования одной записи прокси - текстовый
// аналог proxis_qt.ui (та же логика, что и java-qt/AddEditDialog.java,
// но не форма из Designer'а, а компоненты Lanterna, как и в
// rust-ratatui/python-textual - свободная раскладка, не точная копия
// grid'а из .ui).
public class AddEditDialog {
    private static final String[] ELEVATE_VALUES = {"doas", "sudo", "root"};
    private static final String[] IFACE_VALUES = {"tun", "tap"};
    private static final String[] TYPE_VALUES = {"socks5", "http"};
    private static final String[] TOOL_VALUES = {"tun2socks", "tun2proxy"};

    private final BasicWindow window;
    private final RadioBoxList<String> elevateBox = new RadioBoxList<>();
    private final RadioBoxList<String> ifaceBox = new RadioBoxList<>();
    private final RadioBoxList<String> typeBox = new RadioBoxList<>();
    private final RadioBoxList<String> toolBox = new RadioBoxList<>();
    private final CheckBox localProxyCheck = new CheckBox("Локальный прокси");
    private final CheckBox sysTun2socksCheck = new CheckBox("Системный tun2socks");
    private final CheckBox sysTun2proxyCheck = new CheckBox("Системный tun2proxy");
    private final TextBox hostField = new TextBox(new TerminalSize(28, 1));
    private final TextBox portField = new TextBox(new TerminalSize(10, 1));
    private boolean accepted = false;

    public AddEditDialog(Proxy existing) {
        window = new BasicWindow(existing != null ? "Редактировать прокси" : "Добавить прокси");
        window.setHints(List.of(Window.Hint.CENTERED, Window.Hint.MODAL));

        Proxy p = existing != null ? existing
                : new Proxy("", "sudo", "tun", "socks5", "", "", "tun2socks", false, true, true);

        elevateBox.addItem("doas").addItem("sudo").addItem("i'm root )");
        elevateBox.setCheckedItemIndex(indexOf(ELEVATE_VALUES, p.elevate, 1));

        ifaceBox.addItem("TUN").addItem("TAP");
        ifaceBox.setCheckedItemIndex(indexOf(IFACE_VALUES, p.iface, 0));

        typeBox.addItem("SOCKS5").addItem("HTTP/S");
        typeBox.setCheckedItemIndex(indexOf(TYPE_VALUES, p.proxyType, 0));

        toolBox.addItem("tun2socks").addItem("tun2proxy");
        toolBox.setCheckedItemIndex(indexOf(TOOL_VALUES, p.tool, 0));

        localProxyCheck.setChecked(p.localProxy);
        sysTun2socksCheck.setChecked(p.sysTun2socks);
        sysTun2proxyCheck.setChecked(p.sysTun2proxy);
        hostField.setText(p.host);
        portField.setText(p.port);

        Panel main = new Panel(new LinearLayout(Direction.VERTICAL));
        main.addComponent(new Label("Способ повышения прав"));
        main.addComponent(elevateBox);
        main.addComponent(new Label("Интерфейс"));
        main.addComponent(ifaceBox);
        main.addComponent(new Label("Тип прокси"));
        main.addComponent(typeBox);
        main.addComponent(new Label("Утилита туннелирования"));
        main.addComponent(toolBox);
        main.addComponent(sysTun2socksCheck);
        main.addComponent(sysTun2proxyCheck);
        main.addComponent(localProxyCheck);
        main.addComponent(new Label("IP адрес прокси"));
        main.addComponent(hostField);
        main.addComponent(new Label("Порт"));
        main.addComponent(portField);

        Panel buttons = new Panel(new LinearLayout(Direction.HORIZONTAL));
        buttons.addComponent(new Button("Сохранить", () -> {
            accepted = true;
            window.close();
        }));
        buttons.addComponent(new Button("Отмена", window::close));
        main.addComponent(buttons);

        window.setComponent(main);
    }

    private static int indexOf(String[] values, String value, int fallback) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value))
                return i;
        }
        return fallback;
    }

    // Показывает диалог (блокирует вызывающий поток, пока диалог не
    // закроют - тот же приём, что и у Lanterna-встроенных диалогов
    // вроде MessageDialog) и возвращает результат, либо null, если
    // нажата "Отмена".
    public Proxy showAndGetResult(WindowBasedTextGUI gui) {
        gui.addWindowAndWait(window);
        if (!accepted)
            return null;
        String elevate = ELEVATE_VALUES[elevateBox.getCheckedItemIndex()];
        String iface = IFACE_VALUES[ifaceBox.getCheckedItemIndex()];
        String proxyType = TYPE_VALUES[typeBox.getCheckedItemIndex()];
        String tool = TOOL_VALUES[toolBox.getCheckedItemIndex()];
        String host = hostField.getText().strip();
        String port = portField.getText().strip();
        // В проектной форме нет отдельного поля "название" - собираем
        // его из типа/адреса/порта, как и в остальных реализациях (см.
        // Proxy.displayName() за тем, как список показывает elevate/
        // tool/sys-self отдельно).
        String typeLabel = "http".equals(proxyType) ? "HTTP/S" : "SOCKS5";
        String name = typeLabel + "://" + host + ":" + port;
        return new Proxy(name, elevate, iface, proxyType, host, port, tool,
                localProxyCheck.isChecked(), sysTun2socksCheck.isChecked(), sysTun2proxyCheck.isChecked());
    }
}
