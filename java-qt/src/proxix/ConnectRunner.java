package proxix;

import io.qt.core.QProcess;
import io.qt.core.QProcessEnvironment;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

// Запускает/останавливает runProxix.sh - см. README.md за полным
// контрактом. QProcess (реальный, из QtJambi) - long-running процесс,
// который сам runProxix.sh держит в foreground, пока соединение активно;
// повторное нажатие кнопки подключения посылает SIGTERM (terminate()).
//
// **Важно про AppImage**: файлы примонтированы через FUSE в
// /tmp/.mount_XXXXXX/ - точка монтирования принадлежит текущему
// пользователю, и root (через sudo/doas) физически не может выполнить
// файлы внутри неё, даже с +x. Поэтому перед первым подключением
// runProxix.sh/tun2socks/proxix-askpass.sh копируются в стабильный
// каталог на обычной ФС (~/.cache/proxix/tools/) - см. ensureInstalled().
public class ConnectRunner {
    private static final String SCRIPT_NAME = "runProxix.sh";
    private static final String ASKPASS_NAME = "proxix-askpass.sh";
    private static final String[] TOOL_NAMES = {SCRIPT_NAME, "tun2socks", "tun2proxy-bin", ASKPASS_NAME};

    private QProcess process;
    private Consumer<String> onOutput = line -> { };
    private IntConsumer onFinished = code -> { };

    public void setOnOutput(Consumer<String> handler) {
        this.onOutput = handler;
    }

    public void setOnFinished(IntConsumer handler) {
        this.onFinished = handler;
    }

    public boolean isRunning() {
        return process != null && process.state() != QProcess.ProcessState.NotRunning;
    }

    private static File sourceDir() {
        // Рядом с proxix.jar - и в режиме разработки (build.sh копирует
        // runProxix.sh/proxix-askpass.sh туда же), и внутри AppImage
        // (build_appimage.sh кладёт их рядом с jar в AppDir).
        String path = ConnectRunner.class.getProtectionDomain().getCodeSource().getLocation().getPath();
        return new File(path).getParentFile();
    }

    private static File cacheDir() {
        String xdgCacheHome = System.getenv("XDG_CACHE_HOME");
        String base = (xdgCacheHome != null && !xdgCacheHome.isEmpty())
                ? xdgCacheHome
                : System.getProperty("user.home") + "/.cache";
        return new File(base, "proxix/tools");
    }

    // Копирует runProxix.sh/tun2socks/proxix-askpass.sh (какие найдёт) в
    // стабильный, доступный root'у каталог, обновляя копию, если исходник
    // новее. Возвращает этот каталог.
    private static File ensureInstalled() {
        File srcDir = sourceDir();
        File dstDir = cacheDir();
        dstDir.mkdirs();
        for (String name : TOOL_NAMES) {
            File src = new File(srcDir, name);
            if (!src.isFile())
                continue;
            File dst = new File(dstDir, name);
            if (!dst.exists() || dst.lastModified() < src.lastModified()) {
                try {
                    Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    dst.setExecutable(true, false);
                } catch (IOException e) {
                    // Молча пропускаем - build() ниже сообщит об
                    // отсутствии скрипта, если копия не удалась.
                }
            }
        }
        return dstDir;
    }

    public void start(Proxy proxy) {
        if (isRunning())
            return;
        File toolsDir = ensureInstalled();
        File script = new File(toolsDir, SCRIPT_NAME);
        if (!script.isFile()) {
            onOutput.accept("!! Не найден " + SCRIPT_NAME + " (см. README.md - контракт скрипта подключения)");
            onFinished.accept(-1);
            return;
        }

        // Позиционные аргументы, как ожидает runProxix.sh:
        // <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port>
        // <local:0|1> <use_system:0|1>.
        List<String> scriptArgs = List.of(
                proxy.tool, proxy.iface, proxy.proxyType, proxy.host, proxy.port,
                proxy.localProxy ? "1" : "0",
                proxy.useSystemTool() ? "1" : "0"
        );

        String program;
        List<String> args = new ArrayList<>();
        QProcessEnvironment env = QProcessEnvironment.systemEnvironment();

        if ("sudo".equals(proxy.elevate)) {
            // -A: пароль через SUDO_ASKPASS - без этого sudo, запущенный
            // как дочерний процесс GUI без терминала, сразу падает с
            // "требуется терминал".
            File askpass = new File(toolsDir, ASKPASS_NAME);
            env.insert("SUDO_ASKPASS", askpass.getPath());
            program = "sudo";
            args.add("-A");
            args.add(script.getPath());
            args.addAll(scriptArgs);
        } else if ("doas".equals(proxy.elevate)) {
            // У doas нет аналога -A/askpass - см. README.md.
            program = "doas";
            args.add(script.getPath());
            args.addAll(scriptArgs);
        } else {
            program = script.getPath();
            args.addAll(scriptArgs);
        }

        process = new QProcess();
        process.setProcessEnvironment(env);
        process.setProcessChannelMode(QProcess.ProcessChannelMode.MergedChannels);
        process.readyReadStandardOutput.connect(this::onReadyRead);
        process.finished.connect(this::onProcessFinished);
        process.errorOccurred.connect(this::onProcessError);
        onOutput.accept("$ " + program + " " + String.join(" ", args));
        process.start(program, args);
    }

    public void stop() {
        if (isRunning())
            process.terminate();
    }

    private void onReadyRead() {
        String data = new String(process.readAllStandardOutput().toArray());
        if (data.endsWith("\n"))
            data = data.substring(0, data.length() - 1);
        if (!data.isEmpty())
            onOutput.accept(data);
    }

    private void onProcessFinished(int exitCode, QProcess.ExitStatus exitStatus) {
        onFinished.accept(exitCode);
    }

    private void onProcessError(QProcess.ProcessError error) {
        if (error == QProcess.ProcessError.FailedToStart) {
            onOutput.accept("!! Не удалось запустить процесс: " + process.program());
            onFinished.accept(-1);
        }
    }
}
