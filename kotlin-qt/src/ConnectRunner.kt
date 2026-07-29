import io.qt.core.QProcess
import io.qt.core.QProcessEnvironment
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// Запускает/останавливает runProxix.sh - см. README.md за полным
// контрактом (портировано с java-qt/ConnectRunner.java). QProcess
// (реальный, из QtJambi) - long-running процесс, который сам
// runProxix.sh держит в foreground, пока соединение активно; повторное
// нажатие кнопки подключения посылает SIGTERM (terminate()).
//
// **Важно про AppImage**: файлы примонтированы через FUSE в
// /tmp/.mount_XXXXXX/ - точка монтирования принадлежит текущему
// пользователю, и root (через sudo/doas) физически не может выполнить
// файлы внутри неё, даже с +x. Поэтому перед первым подключением
// runProxix.sh/tun2socks/tun2proxy-bin/proxix-askpass.sh копируются в
// стабильный каталог на обычной ФС (~/.cache/proxix/tools/) - см.
// ensureInstalled().
class ConnectRunner {
    companion object {
        private const val SCRIPT_NAME = "runProxix.sh"
        private const val ASKPASS_NAME = "proxix-askpass.sh"
        private val TOOL_NAMES = listOf(SCRIPT_NAME, "tun2socks", "tun2proxy-bin", ASKPASS_NAME)

        private fun sourceDir(): File {
            // Рядом с proxix.jar - и в режиме разработки (build.sh
            // копирует runProxix.sh/proxix-askpass.sh туда же), и внутри
            // AppImage (build_appimage.sh кладёт их рядом с jar).
            val path = ConnectRunner::class.java.protectionDomain.codeSource.location.path
            return File(path).parentFile
        }

        private fun cacheDir(): File {
            val xdgCacheHome = System.getenv("XDG_CACHE_HOME")
            val base = if (!xdgCacheHome.isNullOrEmpty()) xdgCacheHome
                        else System.getProperty("user.home") + "/.cache"
            return File(base, "proxix/tools")
        }

        // Копирует runProxix.sh/tun2socks/tun2proxy-bin/proxix-askpass.sh
        // (какие найдёт) в стабильный, доступный root'у каталог, обновляя
        // копию, если исходник новее. Возвращает этот каталог.
        private fun ensureInstalled(): File {
            val srcDir = sourceDir()
            val dstDir = cacheDir()
            dstDir.mkdirs()
            for (name in TOOL_NAMES) {
                val src = File(srcDir, name)
                if (!src.isFile) continue
                val dst = File(dstDir, name)
                if (!dst.exists() || dst.lastModified() < src.lastModified()) {
                    try {
                        Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        dst.setExecutable(true, false)
                    } catch (e: IOException) {
                        // Молча пропускаем - build() ниже сообщит об
                        // отсутствии скрипта, если копия не удалась.
                    }
                }
            }
            return dstDir
        }
    }

    private var process: QProcess? = null
    var onOutput: (String) -> Unit = {}
    var onFinished: (Int) -> Unit = {}

    fun isRunning(): Boolean = process?.state() != QProcess.ProcessState.NotRunning && process != null

    fun start(proxy: Proxy) {
        if (isRunning()) return
        val toolsDir = ensureInstalled()
        val script = File(toolsDir, SCRIPT_NAME)
        if (!script.isFile) {
            onOutput("!! Не найден $SCRIPT_NAME (см. README.md - контракт скрипта подключения)")
            onFinished(-1)
            return
        }

        // Позиционные аргументы, как ожидает runProxix.sh:
        // <tun2socks|tun2proxy> <tun|tap> <socks5|http> <ip> <port>
        // <local:0|1> <use_system:0|1>.
        val scriptArgs = listOf(
            proxy.tool, proxy.iface, proxy.proxyType, proxy.host, proxy.port,
            if (proxy.localProxy) "1" else "0",
            if (proxy.useSystemTool()) "1" else "0",
        )

        val env = QProcessEnvironment.systemEnvironment()
        val args = mutableListOf<String>()
        val program: String

        when (proxy.elevate) {
            "sudo" -> {
                // -A: пароль через SUDO_ASKPASS - без этого sudo,
                // запущенный как дочерний процесс GUI без терминала,
                // сразу падает с "требуется терминал".
                val askpass = File(toolsDir, ASKPASS_NAME)
                env.insert("SUDO_ASKPASS", askpass.path)
                program = "sudo"
                args.add("-A")
                args.add(script.path)
                args.addAll(scriptArgs)
            }
            "doas" -> {
                // У doas нет аналога -A/askpass - см. README.md.
                program = "doas"
                args.add(script.path)
                args.addAll(scriptArgs)
            }
            else -> {
                program = script.path
                args.addAll(scriptArgs)
            }
        }

        val p = QProcess()
        process = p
        p.setProcessEnvironment(env)
        p.setProcessChannelMode(QProcess.ProcessChannelMode.MergedChannels)
        p.readyReadStandardOutput.connect(this::onReadyRead)
        p.finished.connect(this::onProcessFinished)
        p.errorOccurred.connect(this::onProcessError)
        onOutput("$ $program " + args.joinToString(" "))
        p.start(program, args)
    }

    fun stop() {
        if (isRunning()) process?.terminate()
    }

    private fun onReadyRead() {
        val p = process ?: return
        var data = String(p.readAllStandardOutput().toArray())
        if (data.endsWith("\n")) data = data.substring(0, data.length - 1)
        if (data.isNotEmpty()) onOutput(data)
    }

    private fun onProcessFinished(exitCode: Int, exitStatus: QProcess.ExitStatus) {
        onFinished(exitCode)
    }

    private fun onProcessError(error: QProcess.ProcessError) {
        if (error == QProcess.ProcessError.FailedToStart) {
            onOutput("!! Не удалось запустить процесс: ${process?.program()}")
            onFinished(-1)
        }
    }
}
