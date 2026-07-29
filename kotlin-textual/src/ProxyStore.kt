import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

// Читает/пишет ~/.config/proxix/proxies.json (XDG Base Directory) - тот
// же формат, что и во всех остальных реализациях Proxix - см.
// README.md. JSON - через Json.kt (без сторонних зависимостей).
class ProxyStore(private val path: Path = configPath()) {
    val proxies: MutableList<Proxy> = mutableListOf()

    init {
        load()
    }

    companion object {
        fun configPath(): Path {
            val xdgConfigHome = System.getenv("XDG_CONFIG_HOME")
            val base = if (!xdgConfigHome.isNullOrEmpty()) xdgConfigHome
                        else System.getProperty("user.home") + "/.config"
            return Paths.get(base, "proxix", "proxies.json")
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun load() {
        proxies.clear()
        if (!Files.isRegularFile(path)) return
        val text = try {
            Files.readString(path, StandardCharsets.UTF_8)
        } catch (e: Exception) {
            return
        }
        val parsed = try {
            Json.parse(text)
        } catch (e: RuntimeException) {
            return
        }
        val list = (parsed as? Map<String, Any?>)?.get("proxies") as? List<Any?> ?: return
        for (item in list) {
            val obj = item as? Map<String, Any?> ?: continue
            proxies.add(
                Proxy(
                    name = str(obj, "name", ""),
                    elevate = str(obj, "elevate", "sudo"),
                    iface = str(obj, "iface", "tun"),
                    proxyType = str(obj, "proxy_type", "socks5"),
                    host = str(obj, "host", ""),
                    port = str(obj, "port", ""),
                    tool = str(obj, "tool", "tun2socks"),
                    localProxy = bool(obj, "local_proxy", false),
                    sysTun2socks = bool(obj, "sys_tun2socks", true),
                    sysTun2proxy = bool(obj, "sys_tun2proxy", true),
                )
            )
        }
    }

    private fun str(obj: Map<String, Any?>, key: String, default: String): String =
        obj[key] as? String ?: default

    private fun bool(obj: Map<String, Any?>, key: String, default: Boolean): Boolean =
        obj[key] as? Boolean ?: default

    fun save() {
        val arr = proxies.map { p ->
            linkedMapOf(
                "name" to p.name,
                "elevate" to p.elevate,
                "iface" to p.iface,
                "proxy_type" to p.proxyType,
                "host" to p.host,
                "port" to p.port,
                "tool" to p.tool,
                "local_proxy" to p.localProxy,
                "sys_tun2socks" to p.sysTun2socks,
                "sys_tun2proxy" to p.sysTun2proxy,
            )
        }
        val root = linkedMapOf<String, Any?>("proxies" to arr)
        Files.createDirectories(path.parent)
        Files.writeString(path, Json.write(root) + "\n", StandardCharsets.UTF_8)
    }

    fun add(proxy: Proxy) {
        proxies.add(proxy)
        save()
    }

    fun update(index: Int, proxy: Proxy) {
        proxies[index] = proxy
        save()
    }

    fun remove(index: Int) {
        proxies.removeAt(index)
        save()
    }
}
