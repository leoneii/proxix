package proxix;

import io.qt.core.QDir;
import io.qt.core.QFile;
import io.qt.core.QIODeviceBase;
import io.qt.core.QJsonArray;
import io.qt.core.QJsonDocument;
import io.qt.core.QJsonObject;

import java.util.ArrayList;
import java.util.List;

// Читает/пишет ~/.config/proxix/proxies.json (XDG Base Directory) - в
// отличие от ix_Projects, у каждой языковой реализации Proxix свой
// конфиг, не общий - см. README.md. JSON - через io.qt.core.QJsonDocument
// (сам QtJambi), как и ix_Projects/java-qt/ProjectStore.java, без
// стороннего JSON-пакета.
public class ProxyStore {
    public final List<Proxy> proxies = new ArrayList<>();
    private final String jsonPath;

    public ProxyStore() {
        this(configPath());
    }

    public ProxyStore(String jsonPath) {
        this.jsonPath = jsonPath;
        load();
    }

    public static String configPath() {
        String xdgConfigHome = System.getenv("XDG_CONFIG_HOME");
        String base = (xdgConfigHome != null && !xdgConfigHome.isEmpty())
                ? xdgConfigHome
                : System.getProperty("user.home") + "/.config";
        return QDir.cleanPath(base + "/proxix/proxies.json");
    }

    public void load() {
        proxies.clear();
        QFile f = new QFile(jsonPath);
        if (!f.open(QIODeviceBase.OpenModeFlag.ReadOnly))
            return;
        QJsonDocument doc = QJsonDocument.fromJson(f.readAll()).document;
        f.close();
        QJsonArray arr = doc.object().value("proxies").toArray();
        for (int i = 0; i < arr.size(); ++i) {
            QJsonObject obj = arr.at(i).toObject();
            proxies.add(new Proxy(
                    obj.value("name").toString(""),
                    obj.value("elevate").toString("sudo"),
                    obj.value("iface").toString("tun"),
                    obj.value("proxy_type").toString("socks5"),
                    obj.value("host").toString(""),
                    obj.value("port").toString(""),
                    obj.value("tool").toString("tun2socks"),
                    obj.value("local_proxy").toBoolean(false),
                    obj.value("sys_tun2socks").toBoolean(true),
                    obj.value("sys_tun2proxy").toBoolean(true)
            ));
        }
    }

    public void save() {
        QJsonArray arr = new QJsonArray();
        for (Proxy p : proxies) {
            QJsonObject obj = new QJsonObject();
            obj.insert("name", p.name);
            obj.insert("elevate", p.elevate);
            obj.insert("iface", p.iface);
            obj.insert("proxy_type", p.proxyType);
            obj.insert("host", p.host);
            obj.insert("port", p.port);
            obj.insert("tool", p.tool);
            obj.insert("local_proxy", p.localProxy);
            obj.insert("sys_tun2socks", p.sysTun2socks);
            obj.insert("sys_tun2proxy", p.sysTun2proxy);
            arr.append(obj);
        }
        QJsonObject root = new QJsonObject();
        root.insert("proxies", arr);

        QDir parent = new QDir(new java.io.File(jsonPath).getParent());
        if (!parent.exists())
            parent.mkpath(".");

        QFile f = new QFile(jsonPath);
        if (f.open(new QIODeviceBase.OpenModeFlag[]{QIODeviceBase.OpenModeFlag.WriteOnly,
                QIODeviceBase.OpenModeFlag.Truncate})) {
            f.write(new QJsonDocument(root).toJson(QJsonDocument.JsonFormat.Indented));
            f.write("\n".getBytes());
            f.close();
        }
    }

    public void add(Proxy proxy) {
        proxies.add(proxy);
        save();
    }

    public void update(int index, Proxy proxy) {
        proxies.set(index, proxy);
        save();
    }

    public void remove(int index) {
        proxies.remove(index);
        save();
    }
}
