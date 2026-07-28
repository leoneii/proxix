package proxix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Читает/пишет ~/.config/proxix/proxies.json (XDG Base Directory) - в
// отличие от ix_Projects, у каждой языковой реализации Proxix свой
// конфиг, не общий - см. README.md. JSON - через самописный Json.java
// (без стороннего JSON-пакета и без QtJambi - в отличие от java-qt/,
// эта реализация вообще не тянет за собой Qt).
public class ProxyStore {
    public final List<Proxy> proxies = new ArrayList<>();
    private final Path path;

    public ProxyStore() {
        this(configPath());
    }

    public ProxyStore(Path path) {
        this.path = path;
        load();
    }

    public static Path configPath() {
        String xdgConfigHome = System.getenv("XDG_CONFIG_HOME");
        String base = (xdgConfigHome != null && !xdgConfigHome.isEmpty())
                ? xdgConfigHome
                : System.getProperty("user.home") + "/.config";
        return Paths.get(base, "proxix", "proxies.json");
    }

    @SuppressWarnings("unchecked")
    public void load() {
        proxies.clear();
        if (!Files.isRegularFile(path))
            return;
        String text;
        try {
            text = Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return;
        }
        Object parsed;
        try {
            parsed = Json.parse(text);
        } catch (RuntimeException e) {
            return;
        }
        if (!(parsed instanceof Map))
            return;
        Object list = ((Map<String, Object>) parsed).get("proxies");
        if (!(list instanceof List))
            return;
        for (Object item : (List<Object>) list) {
            if (!(item instanceof Map))
                continue;
            Map<String, Object> obj = (Map<String, Object>) item;
            proxies.add(new Proxy(
                    str(obj, "name", ""),
                    str(obj, "elevate", "sudo"),
                    str(obj, "iface", "tun"),
                    str(obj, "proxy_type", "socks5"),
                    str(obj, "host", ""),
                    str(obj, "port", ""),
                    str(obj, "tool", "tun2socks"),
                    bool(obj, "local_proxy", false),
                    bool(obj, "sys_tun2socks", true),
                    bool(obj, "sys_tun2proxy", true)
            ));
        }
    }

    private static String str(Map<String, Object> obj, String key, String def) {
        Object v = obj.get(key);
        return v instanceof String ? (String) v : def;
    }

    private static boolean bool(Map<String, Object> obj, String key, boolean def) {
        Object v = obj.get(key);
        return v instanceof Boolean ? (Boolean) v : def;
    }

    public void save() {
        List<Object> arr = new ArrayList<>();
        for (Proxy p : proxies) {
            Map<String, Object> obj = new LinkedHashMap<>();
            obj.put("name", p.name);
            obj.put("elevate", p.elevate);
            obj.put("iface", p.iface);
            obj.put("proxy_type", p.proxyType);
            obj.put("host", p.host);
            obj.put("port", p.port);
            obj.put("tool", p.tool);
            obj.put("local_proxy", p.localProxy);
            obj.put("sys_tun2socks", p.sysTun2socks);
            obj.put("sys_tun2proxy", p.sysTun2proxy);
            arr.add(obj);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("proxies", arr);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, Json.write(root) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException("Не удалось сохранить " + path, e);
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
