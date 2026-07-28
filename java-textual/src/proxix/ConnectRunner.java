package proxix;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

// Запускает/останавливает runProxix.sh (см. README.md за полным
// контрактом). В отличие от java-qt/ConnectRunner.java (QProcess +
// сигналы Qt) здесь обычный ProcessBuilder + отдельный поток на чтение
// stdout - под рукой нет event loop'а вроде Qt/asyncio (TUI сам по
// себе блокирующий), поэтому чтение вывода процесса не должно
// блокировать поток отрисовки интерфейса. Колбэки onOutput/onFinished
// вызываются ИЗ ЭТОГО фонового потока - вызывающая сторона (TuiApp)
// сама заворачивает их в gui.getGUIThread().invokeLater(...), т.к.
// обновлять Lanterna-компоненты можно только из потока GUI.
//
// **Важно про AppImage**: если приложение запущено как AppImage, его
// файлы примонтированы через FUSE в /tmp/.mount_XXXXXX/ - точка
// монтирования принадлежит текущему пользователю, и root (через sudo/
// doas) физически не может выполнить файлы внутри неё, даже с +x (без
// общесистемной опции allow_other). Поэтому перед первым подключением
// runProxix.sh/tun2socks/tun2proxy-bin/proxix-askpass.sh копируются в
// стабильный каталог на обычной ФС (~/.cache/proxix/tools/) - см.
// ensureInstalled() (тот же приём, что и в java-qt/).
public class ConnectRunner {
    private static final String SCRIPT_NAME = "runProxix.sh";
    private static final String ASKPASS_NAME = "proxix-askpass.sh";
    private static final String[] TOOL_NAMES = {SCRIPT_NAME, "tun2socks", "tun2proxy-bin", ASKPASS_NAME};

    private Consumer<String> onOutput = s -> {
    };
    private IntConsumer onFinished = code -> {
    };
    private volatile Process process;

    public void setOnOutput(Consumer<String> onOutput) {
        this.onOutput = onOutput;
    }

    public void setOnFinished(IntConsumer onFinished) {
        this.onFinished = onFinished;
    }

    public boolean isRunning() {
        Process p = process;
        return p != null && p.isAlive();
    }

    private static Path sourceDir() {
        try {
            File jarFile = new File(ConnectRunner.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return (jarFile.isFile() ? jarFile.getParentFile() : jarFile).toPath();
        } catch (URISyntaxException e) {
            return Paths.get(".");
        }
    }

    private static Path cacheDir() {
        String xdgCacheHome = System.getenv("XDG_CACHE_HOME");
        String base = (xdgCacheHome != null && !xdgCacheHome.isEmpty())
                ? xdgCacheHome
                : System.getProperty("user.home") + "/.cache";
        return Paths.get(base, "proxix", "tools");
    }

    private static Path ensureInstalled() throws IOException {
        Path srcDir = sourceDir();
        Path dstDir = cacheDir();
        Files.createDirectories(dstDir);
        for (String name : TOOL_NAMES) {
            Path src = srcDir.resolve(name);
            if (!Files.isRegularFile(src))
                continue;
            Path dst = dstDir.resolve(name);
            if (!Files.exists(dst) || Files.getLastModifiedTime(dst).compareTo(Files.getLastModifiedTime(src)) < 0) {
                Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
                dst.toFile().setExecutable(true);
            }
        }
        return dstDir;
    }

    public void start(Proxy proxy) {
        if (isRunning())
            return;
        Path toolsDir;
        try {
            toolsDir = ensureInstalled();
        } catch (IOException e) {
            onOutput.accept("!! Не удалось подготовить каталог инструментов: " + e.getMessage());
            onFinished.accept(-1);
            return;
        }
        Path script = toolsDir.resolve(SCRIPT_NAME);
        if (!Files.isRegularFile(script)) {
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

        List<String> command = new ArrayList<>();
        if ("sudo".equals(proxy.elevate)) {
            command.add("sudo");
            command.add("-A");
        } else if ("doas".equals(proxy.elevate)) {
            command.add("doas");
        }
        command.add(script.toString());
        command.addAll(scriptArgs);

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        if ("sudo".equals(proxy.elevate)) {
            // -A: пароль через SUDO_ASKPASS (см. proxix-askpass.sh) -
            // без этого sudo, запущенный как дочерний процесс без
            // терминала, сразу падает с "требуется терминал".
            pb.environment().put("SUDO_ASKPASS", toolsDir.resolve(ASKPASS_NAME).toString());
        }
        // При elevate=doas пароль doas может спросить только у
        // реального терминала - работает, только если сам TUI запущен
        // из терминала (унаследует его tty), либо настроен `permit
        // nopass` в doas.conf - см. README.md.

        onOutput.accept("$ " + String.join(" ", command));
        try {
            process = pb.start();
        } catch (IOException e) {
            onOutput.accept("!! Не удалось запустить процесс: " + command.get(0));
            onFinished.accept(-1);
            return;
        }

        Thread pump = new Thread(this::pumpOutput, "proxix-connect-pump");
        pump.setDaemon(true);
        pump.start();
    }

    private void pumpOutput() {
        Process p = process;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                onOutput.accept(line);
            }
        } catch (IOException ignored) {
            // Поток закрылся вместе с процессом - штатная ситуация.
        }
        int exitCode;
        try {
            exitCode = p.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            exitCode = -1;
        }
        onFinished.accept(exitCode);
    }

    public void stop() {
        Process p = process;
        if (p != null && p.isAlive())
            p.destroy();
    }
}
