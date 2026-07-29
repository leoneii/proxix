import io.qt.core.QDir
import io.qt.core.QFile
import io.qt.core.QIODeviceBase
import io.qt.core.QJsonArray
import io.qt.core.QJsonDocument
import io.qt.core.QJsonObject
import java.io.File

// Читает/пишет ~/.config/proxix/proxies.json (XDG Base Directory) - тот
// же формат, что и во всех остальных реализациях Proxix - см.
// README.md. JSON - через io.qt.core.QJsonDocument (сам QtJambi), как и
// java-qt/ProxyStore.java и ix_Projects/kotlin-qt/ProjectStore.kt, без
// стороннего JSON-пакета.
class ProxyStore(private val jsonPath: String = configPath()) {
    val proxies = mutableListOf<Proxy>()

    init {
        load()
    }

    companion object {
        fun configPath(): String {
            val xdgConfigHome = System.getenv("XDG_CONFIG_HOME")
            val base = if (!xdgConfigHome.isNullOrEmpty()) xdgConfigHome
                        else System.getProperty("user.home") + "/.config"
            return QDir.cleanPath("$base/proxix/proxies.json")
        }
    }

    fun load() {
        proxies.clear()
        val f = QFile(jsonPath)
        if (!f.open(QIODeviceBase.OpenModeFlag.ReadOnly)) return
        val doc = QJsonDocument.fromJson(f.readAll()).document
        f.close()
        val arr = doc.`object`().value("proxies").toArray()
        for (i in 0 until arr.size()) {
            val obj = arr.at(i).toObject()
            proxies.add(
                Proxy(
                    name = obj.value("name").toString(""),
                    elevate = obj.value("elevate").toString("sudo"),
                    iface = obj.value("iface").toString("tun"),
                    proxyType = obj.value("proxy_type").toString("socks5"),
                    host = obj.value("host").toString(""),
                    port = obj.value("port").toString(""),
                    tool = obj.value("tool").toString("tun2socks"),
                    localProxy = obj.value("local_proxy").toBoolean(false),
                    sysTun2socks = obj.value("sys_tun2socks").toBoolean(true),
                    sysTun2proxy = obj.value("sys_tun2proxy").toBoolean(true),
                )
            )
        }
    }

    fun save() {
        val arr = QJsonArray()
        for (p in proxies) {
            val obj = QJsonObject()
            obj.insert("name", p.name)
            obj.insert("elevate", p.elevate)
            obj.insert("iface", p.iface)
            obj.insert("proxy_type", p.proxyType)
            obj.insert("host", p.host)
            obj.insert("port", p.port)
            obj.insert("tool", p.tool)
            obj.insert("local_proxy", p.localProxy)
            obj.insert("sys_tun2socks", p.sysTun2socks)
            obj.insert("sys_tun2proxy", p.sysTun2proxy)
            arr.append(obj)
        }
        val root = QJsonObject()
        root.insert("proxies", arr)

        val parent = QDir(File(jsonPath).parent)
        if (!parent.exists()) parent.mkpath(".")

        val f = QFile(jsonPath)
        if (f.open(QIODeviceBase.OpenModeFlag.WriteOnly, QIODeviceBase.OpenModeFlag.Truncate)) {
            f.write(QJsonDocument(root).toJson(QJsonDocument.JsonFormat.Indented))
            f.write("\n".toByteArray())
            f.close()
        }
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
