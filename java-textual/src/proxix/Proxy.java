package proxix;

// Одна запись подключения - все параметры хранятся именно в записи (не
// общие на весь список), чтобы один и тот же адрес можно было сохранить
// несколькими записями, отличающимися elevate/tool - см. README.md.
// Идентична java-qt/src/proxix/Proxy.java - схема proxies.json общая
// для всех реализаций.
public class Proxy {
    public String name;
    public String elevate;   // doas | sudo | root
    public String iface;     // tun | tap
    public String proxyType; // socks5 | http
    public String host;
    public String port;
    public String tool;      // tun2socks | tun2proxy
    public boolean localProxy;
    public boolean sysTun2socks = true; // true - системный tun2socks, false - своя сборка
    public boolean sysTun2proxy = true; // true - системный tun2proxy, false - своя сборка

    public Proxy(String name, String elevate, String iface, String proxyType, String host, String port,
                  String tool, boolean localProxy, boolean sysTun2socks, boolean sysTun2proxy) {
        this.name = name;
        this.elevate = elevate;
        this.iface = iface;
        this.proxyType = proxyType;
        this.host = host;
        this.port = port;
        this.tool = tool;
        this.localProxy = localProxy;
        this.sysTun2socks = sysTun2socks;
        this.sysTun2proxy = sysTun2proxy;
    }

    public boolean useSystemTool() {
        return "tun2proxy".equals(tool) ? sysTun2proxy : sysTun2socks;
    }

    // Строка для списка подключений - включает elevate/tool, т.к. один и
    // тот же прокси может быть сохранён несколькими записями,
    // отличающимися только способом повышения прав и/или утилитой. sys/
    // self перед именем утилиты показывает, системная копия используется
    // или собственная сборка (см. useSystemTool()).
    public String displayName() {
        String typeLabel = "http".equals(proxyType) ? "HTTP/S" : "SOCKS5";
        String kind = useSystemTool() ? "sys" : "self";
        return typeLabel + "://" + host + ":" + port + " [" + elevate + "/" + kind + " " + tool + "]";
    }
}
