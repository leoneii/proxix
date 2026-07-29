import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.URISyntaxException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import kotlin.concurrent.thread

// Запускает/останавливает runProxix.sh (см. README.md за полным
// контрактом) - портировано с java-textual/ConnectRunner.java.
// ProcessBuilder + отдельный поток на чтение stdout - под рукой нет
// event loop'а вроде Qt/asyncio (TUI сам по себе блокирующий), поэтому
// чтение вывода процесса не должно блокировать поток отрисовки
// интерфейса. Колбэки onOutput/onFinished вызываются ИЗ ЭТОГО
// фонового потока - вызывающая сторона (TuiApp) сама заворачивает их в
// gui.guiThread.invokeLater(...), т.к. обновлять Lanterna-компоненты
// можно только из потока GUI.
//
// **Важно про AppImage**: если приложение запущено как AppImage, его
// файлы примонтированы через FUSE в /tmp/.mount_XXXXXX/ - точка
// монтирования принадлежит текущему пользователю, и root (через sudo/
// doas) физически не может выполнить файлы внутри неё, даже с +x (без
// общесистемной опции allow_other). Поэтому перед первым подключением
// runProxix.sh/tun2socks/tun2proxy-bin/proxix-askpass.sh копируются в
// стабильный каталог на обычной ФС (~/.cache/proxix/tools/) - см.
// ensureInstalled() (тот же приём, что и в java-textual/).
class ConnectRunner {
    companion object {
        private const val SCRIPT_NAME = "runProxix.sh"
        private const val ASKPASS_NAME = "proxix-askpass.sh"
        private val TOOL_NAMES = listOf(SCRIPT_NAME, "tun2socks", "tun2proxy-bin", ASKPASS_NAME)

        private fun sourceDir(): Path {
            return try {
                val jarFile = File(ConnectRunner::class.java.protectionDomain.codeSource.location.toURI())
                (if (jarFile.isFile) jarFile.parentFile else jarFile).toPath()
            } catch (e: URISyntaxException) {
                Paths.get(".")
            }
        }

        private fun cacheDir(): Path {
            val xdgCacheHome = System.getenv("XDG_CACHE_HOME")
            val base = if (!xdgCacheHome.isNullOrEmpty()) xdgCacheHome
                        else System.getProperty("user.home") + "/.cache"
            return Paths.get(base, "proxix", "tools")
        }

        private fun ensureInstalled(): Path {
            val srcDir = sourceDir()
            val dstDir = cacheDir()
            Files.createDirectories(dstDir)
            for (name in TOOL_NAMES) {
                val src = srcDir.resolve(name)
                if (!Files.isRegularFile(src)) continue
                val dst = dstDir.resolve(name)
                if (!Files.exists(dst) || Files.getLastModifiedTime(dst) < Files.getLastModifiedTime(src)) {
                    Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING)
                    dst.toFile().setExecutable(true)
                }
            }
            return dstDir
        }
    }

    var onOutput: (String) -> Unit = {}
    var onFinished: (Int) -> Unit = {}

    @Volatile
    private var process: Process? = null

    fun isRunning(): Boolean = process?.isAlive == true

    fun start(proxy: Proxy) {
        if (isRunning()) return
        val toolsDir = try {
            ensureInstalled()
        } catch (e: IOException) {
            onOutput("!! Не удалось подготовить каталог инструментов: ${e.message}")
            onFinished(-1)
            return
        }
        val script = toolsDir.resolve(SCRIPT_NAME)
        if (!Files.isRegularFile(script)) {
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

        val command = mutableListOf<String>()
        when (proxy.elevate) {
            "sudo" -> {
                command.add("sudo")
                command.add("-A")
            }
            "doas" -> command.add("doas")
        }
        command.add(script.toString())
        command.addAll(scriptArgs)

        val pb = ProcessBuilder(command)
        pb.redirectErrorStream(true)
        if (proxy.elevate == "sudo") {
            // -A: пароль через SUDO_ASKPASS (см. proxix-askpass.sh) -
            // без этого sudo, запущенный как дочерний процесс без
            // терминала, сразу падает с "требуется терминал".
            pb.environment()["SUDO_ASKPASS"] = toolsDir.resolve(ASKPASS_NAME).toString()
        }
        // При elevate=doas пароль doas может спросить только у
        // реального терминала - работает, только если сам TUI запущен
        // из терминала (унаследует его tty), либо настроен `permit
        // nopass` в doas.conf - см. README.md.

        onOutput("$ " + command.joinToString(" "))
        val proc = try {
            pb.start()
        } catch (e: IOException) {
            onOutput("!! Не удалось запустить процесс: ${command[0]}")
            onFinished(-1)
            return
        }
        process = proc

        thread(isDaemon = true, name = "proxix-connect-pump") { pumpOutput(proc) }
    }

    private fun pumpOutput(p: Process) {
        try {
            BufferedReader(InputStreamReader(p.inputStream, StandardCharsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    onOutput(line!!)
                }
            }
        } catch (ignored: IOException) {
            // Поток закрылся вместе с процессом - штатная ситуация.
        }
        val exitCode = try {
            p.waitFor()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            -1
        }
        onFinished(exitCode)
    }

    fun stop() {
        process?.let { if (it.isAlive) it.destroy() }
    }
}
