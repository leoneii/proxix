// Одна запись подключения - все параметры хранятся именно в записи (не
// общие на весь список), чтобы один и тот же адрес можно было сохранить
// несколькими записями, отличающимися elevate/tool - см. README.md.
// Та же схема, что и в java-textual/src/proxix/Proxy.java, но как
// data class - equals/hashCode/toString/copy() достаются бесплатно, и
// именованные/дефолтные параметры заменяют перегрузки конструктора.
data class Proxy(
    var name: String,
    var elevate: String,   // doas | sudo | root
    var iface: String,     // tun | tap
    var proxyType: String, // socks5 | http
    var host: String,
    var port: String,
    var tool: String = "tun2socks",    // tun2socks | tun2proxy
    var localProxy: Boolean = false,
    var sysTun2socks: Boolean = true,  // true - системный tun2socks, false - своя сборка
    var sysTun2proxy: Boolean = true,  // true - системный tun2proxy, false - своя сборка
) {
    fun useSystemTool(): Boolean = if (tool == "tun2proxy") sysTun2proxy else sysTun2socks

    // Строка для списка подключений - включает elevate/tool, т.к. один и
    // тот же прокси может быть сохранён несколькими записями,
    // отличающимися только способом повышения прав и/или утилитой. sys/
    // self перед именем утилиты показывает, системная копия используется
    // или собственная сборка (см. useSystemTool()).
    fun displayName(): String {
        val typeLabel = if (proxyType == "http") "HTTP/S" else "SOCKS5"
        val kind = if (useSystemTool()) "sys" else "self"
        return "$typeLabel://$host:$port [$elevate/$kind $tool]"
    }
}
