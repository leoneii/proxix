//! Общая логика для rust-iced/ (GUI) и rust-ratatui/ (TUI) - модель
//! данных (Proxy/ProxyStore, свой ~/.config/proxix/proxies.json, как и
//! у Python-реализаций - см. README.md) и построение команды запуска
//! runProxix.sh (программа/аргументы/переменные окружения), но БЕЗ
//! общего асинхронного рантайма - iced и ratatui управляют своими
//! event loop'ами по-разному, каждый фронтенд сам решает, как крутить
//! дочерний процесс (см. README.md, раздел про rust-iced/rust-ratatui).

use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};

fn default_tool() -> String {
    "tun2socks".to_string()
}

fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Proxy {
    pub name: String,
    pub elevate: String,    // doas | sudo | root
    pub iface: String,      // tun | tap
    pub proxy_type: String, // socks5 | http
    pub host: String,
    pub port: String,
    // #[serde(default)] - у записей, сохранённых до появления этих
    // полей, их не будет в JSON; tool по умолчанию tun2socks (было
    // единственным вариантом раньше), local_proxy - false, sys_* - true
    // (раньше runProxix.sh всегда искал утилиту только на PATH, т.е.
    // фактически всегда "системную" - см. README.md).
    #[serde(default = "default_tool")]
    pub tool: String, // tun2socks | tun2proxy
    #[serde(default)]
    pub local_proxy: bool,
    #[serde(default = "default_true")]
    pub sys_tun2socks: bool,
    #[serde(default = "default_true")]
    pub sys_tun2proxy: bool,
}

impl Proxy {
    /// Использовать ли системную копию УЖЕ ВЫБРАННОГО (`tool`) инструмента
    /// - у tun2socks/tun2proxy своя независимая галочка в форме, но
    /// реально в дело идёт только та, что относится к активному `tool`.
    pub fn use_system_tool(&self) -> bool {
        if self.tool == "tun2proxy" {
            self.sys_tun2proxy
        } else {
            self.sys_tun2socks
        }
    }
}

/// Строка для списка подключений - включает способ повышения прав и
/// sys/self-происхождение утилиты, т.к. один и тот же прокси может быть
/// сохранён несколькими записями с разными elevate/tool/sys (см. README.md).
pub fn display_name(proxy: &Proxy) -> String {
    let type_label = match proxy.proxy_type.as_str() {
        "http" => "HTTP/S",
        _ => "SOCKS5",
    };
    let kind = if proxy.use_system_tool() { "sys" } else { "self" };
    format!(
        "{}://{}:{} [{}/{} {}]",
        type_label, proxy.host, proxy.port, proxy.elevate, kind, proxy.tool
    )
}

#[derive(Debug, Default, Serialize, Deserialize)]
struct ProxiesFile {
    #[serde(default)]
    proxies: Vec<Proxy>,
}

pub struct ProxyStore {
    path: PathBuf,
    pub proxies: Vec<Proxy>,
}

pub fn config_path() -> PathBuf {
    dirs::config_dir()
        .unwrap_or_else(|| PathBuf::from("."))
        .join("proxix")
        .join("proxies.json")
}

impl ProxyStore {
    pub fn new() -> Self {
        Self::with_path(config_path())
    }

    pub fn with_path(path: PathBuf) -> Self {
        let mut store = ProxyStore { path, proxies: Vec::new() };
        store.load();
        store
    }

    pub fn load(&mut self) {
        self.proxies = fs::read_to_string(&self.path)
            .ok()
            .and_then(|text| serde_json::from_str::<ProxiesFile>(&text).ok())
            .map(|f| f.proxies)
            .unwrap_or_default();
    }

    pub fn save(&self) {
        if let Some(parent) = self.path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        let data = ProxiesFile { proxies: self.proxies.clone() };
        if let Ok(text) = serde_json::to_string_pretty(&data) {
            let _ = fs::write(&self.path, format!("{text}\n"));
        }
    }

    pub fn add(&mut self, proxy: Proxy) {
        self.proxies.push(proxy);
        self.save();
    }

    pub fn remove(&mut self, index: usize) {
        if index < self.proxies.len() {
            self.proxies.remove(index);
            self.save();
        }
    }
}

impl Default for ProxyStore {
    fn default() -> Self {
        Self::new()
    }
}

const TOOL_NAMES: [&str; 4] = ["runProxix.sh", "tun2socks", "tun2proxy-bin", "proxix-askpass.sh"];

/// Каталог, где реально лежат runProxix.sh/tun2socks/tun2proxy-bin/
/// proxix-askpass.sh для ЭТОГО запуска: в релизе (AppImage) - рядом с
/// самим бинарником;
/// в режиме разработки (`cargo run`) - CARGO_MANIFEST_DIR запечён на
/// этапе компиляции rust-common (сам лежит прямо в proxix/), так что
/// `.parent()` от него - корень proxix/, где и лежит runProxix.sh.
pub fn source_dir() -> PathBuf {
    if let Ok(exe) = std::env::current_exe() {
        if let Some(parent) = exe.parent() {
            if parent.join("runProxix.sh").is_file() {
                return parent.to_path_buf();
            }
        }
    }
    PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .parent()
        .map(|p| p.to_path_buf())
        .unwrap_or_else(|| PathBuf::from("."))
}

/// Копирует runProxix.sh/tun2socks/tun2proxy-bin/proxix-askpass.sh в
/// стабильный каталог на обычной ФС (~/.cache/proxix/tools/) - см. README.md,
/// раздел "Повышение прав", за объяснением, почему нельзя запускать их
/// прямо из точки монтирования AppImage (sudo/doas не может получить
/// туда доступ).
pub fn ensure_installed() -> PathBuf {
    let src_dir = source_dir();
    let dst_dir = dirs::cache_dir()
        .unwrap_or_else(|| PathBuf::from("."))
        .join("proxix")
        .join("tools");
    let _ = fs::create_dir_all(&dst_dir);

    for name in TOOL_NAMES {
        let src = src_dir.join(name);
        if !src.is_file() {
            continue;
        }
        let dst = dst_dir.join(name);
        let src_mtime = fs::metadata(&src).and_then(|m| m.modified()).ok();
        let dst_mtime = fs::metadata(&dst).and_then(|m| m.modified()).ok();
        let should_copy = match (src_mtime, dst_mtime) {
            (Some(s), Some(d)) => s > d,
            _ => !dst.exists(),
        };
        if should_copy {
            let _ = fs::copy(&src, &dst);
            set_executable(&dst);
        }
    }
    dst_dir
}

fn set_executable(path: &Path) {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        if let Ok(meta) = fs::metadata(path) {
            let mut perm = meta.permissions();
            perm.set_mode(0o755);
            let _ = fs::set_permissions(path, perm);
        }
    }
    #[cfg(not(unix))]
    {
        let _ = path;
    }
}

/// Как реально запустить runProxix.sh для данного Proxy - программа,
/// аргументы и (для sudo) переменная окружения SUDO_ASKPASS. Позиционные
/// аргументы скрипта: <tun2socks|tun2proxy> <tun|tap> <socks5|http>
/// <ip> <port> <local:0|1> <use_system:0|1> - см. README.md.
pub struct Invocation {
    pub program: String,
    pub args: Vec<String>,
    pub extra_env: Vec<(String, String)>,
}

pub fn build_invocation(proxy: &Proxy, tools_dir: &Path) -> Option<Invocation> {
    let script = tools_dir.join("runProxix.sh");
    if !script.is_file() {
        return None;
    }
    let script_path = script.to_string_lossy().into_owned();
    let script_args = vec![
        proxy.tool.clone(),
        proxy.iface.clone(),
        proxy.proxy_type.clone(),
        proxy.host.clone(),
        proxy.port.clone(),
        if proxy.local_proxy { "1".to_string() } else { "0".to_string() },
        if proxy.use_system_tool() { "1".to_string() } else { "0".to_string() },
    ];

    match proxy.elevate.as_str() {
        "sudo" => {
            // -A: пароль через SUDO_ASKPASS (proxix-askpass.sh) - без
            // этого sudo без терминала сразу падает.
            let askpass = tools_dir.join("proxix-askpass.sh");
            let mut args = vec!["-A".to_string(), script_path];
            args.extend(script_args);
            Some(Invocation {
                program: "sudo".to_string(),
                args,
                extra_env: vec![("SUDO_ASKPASS".to_string(), askpass.to_string_lossy().into_owned())],
            })
        }
        "doas" => {
            // У doas нет аналога -A - см. README.md.
            let mut args = vec![script_path];
            args.extend(script_args);
            Some(Invocation { program: "doas".to_string(), args, extra_env: vec![] })
        }
        _ => Some(Invocation { program: script_path, args: script_args, extra_env: vec![] }),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_proxy(elevate: &str) -> Proxy {
        Proxy {
            name: "test".into(),
            elevate: elevate.into(),
            iface: "tun".into(),
            proxy_type: "socks5".into(),
            host: "203.0.113.10".into(),
            port: "1080".into(),
            tool: "tun2socks".into(),
            local_proxy: false,
            sys_tun2socks: true,
            sys_tun2proxy: true,
        }
    }

    #[test]
    fn store_round_trips_through_json() {
        let dir = std::env::temp_dir().join(format!("proxix-test-{}", std::process::id()));
        let path = dir.join("proxies.json");
        let mut store = ProxyStore::with_path(path.clone());
        assert!(store.proxies.is_empty());

        store.add(sample_proxy("sudo"));
        assert_eq!(store.proxies.len(), 1);

        let mut reloaded = ProxyStore::with_path(path.clone());
        assert_eq!(reloaded.proxies.len(), 1);
        assert_eq!(reloaded.proxies[0].host, "203.0.113.10");

        reloaded.remove(0);
        assert!(reloaded.proxies.is_empty());

        let final_check = ProxyStore::with_path(path);
        assert!(final_check.proxies.is_empty());

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn build_invocation_wraps_sudo_with_askpass() {
        let tools_dir = std::env::temp_dir().join(format!("proxix-tools-test-{}", std::process::id()));
        std::fs::create_dir_all(&tools_dir).unwrap();
        std::fs::write(tools_dir.join("runProxix.sh"), "#!/bin/sh\n").unwrap();

        let inv = build_invocation(&sample_proxy("sudo"), &tools_dir).expect("script found");
        assert_eq!(inv.program, "sudo");
        assert_eq!(inv.args[0], "-A");
        assert!(inv.args[1].ends_with("runProxix.sh"));
        assert_eq!(&inv.args[2..], &["tun2socks", "tun", "socks5", "203.0.113.10", "1080", "0", "1"]);
        assert_eq!(inv.extra_env[0].0, "SUDO_ASKPASS");

        let inv_doas = build_invocation(&sample_proxy("doas"), &tools_dir).expect("script found");
        assert_eq!(inv_doas.program, "doas");
        assert!(inv_doas.extra_env.is_empty());

        let inv_root = build_invocation(&sample_proxy("root"), &tools_dir).expect("script found");
        assert!(inv_root.program.ends_with("runProxix.sh"));
        assert_eq!(inv_root.args, vec!["tun2socks", "tun", "socks5", "203.0.113.10", "1080", "0", "1"]);

        let mut local_proxy = sample_proxy("root");
        local_proxy.local_proxy = true;
        local_proxy.tool = "tun2proxy".to_string();
        local_proxy.sys_tun2proxy = false;
        let inv_local = build_invocation(&local_proxy, &tools_dir).expect("script found");
        assert_eq!(inv_local.args, vec!["tun2proxy", "tun", "socks5", "203.0.113.10", "1080", "1", "0"]);

        let _ = std::fs::remove_dir_all(&tools_dir);
    }

    #[test]
    fn build_invocation_none_when_script_missing() {
        let empty_dir = std::env::temp_dir().join(format!("proxix-empty-test-{}", std::process::id()));
        std::fs::create_dir_all(&empty_dir).unwrap();
        assert!(build_invocation(&sample_proxy("sudo"), &empty_dir).is_none());
        let _ = std::fs::remove_dir_all(&empty_dir);
    }

    #[test]
    fn display_name_shows_sys_or_self_for_the_active_tool() {
        let mut p = sample_proxy("sudo"); // tool = tun2socks, sys_tun2socks = true
        assert_eq!(display_name(&p), "SOCKS5://203.0.113.10:1080 [sudo/sys tun2socks]");

        p.sys_tun2socks = false;
        assert_eq!(display_name(&p), "SOCKS5://203.0.113.10:1080 [sudo/self tun2socks]");

        // sys_tun2proxy не влияет, пока активен tun2socks.
        p.sys_tun2proxy = false;
        assert_eq!(display_name(&p), "SOCKS5://203.0.113.10:1080 [sudo/self tun2socks]");

        p.tool = "tun2proxy".to_string();
        assert_eq!(display_name(&p), "SOCKS5://203.0.113.10:1080 [sudo/self tun2proxy]");

        p.sys_tun2proxy = true;
        assert_eq!(display_name(&p), "SOCKS5://203.0.113.10:1080 [sudo/sys tun2proxy]");
    }
}
