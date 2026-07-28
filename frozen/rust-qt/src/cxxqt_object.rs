//! Мост cxx-qt: единственный QObject (`ProxixApp`), который QML видит
//! как `backend`. В отличие от rust-iced/rust-ratatui (Elm-архитектура/
//! immediate-mode рендеринг), здесь состояние живёт в обычном Rust-
//! структуре (`ProxixAppRust`), а Qt дёргает qinvokable-методы и читает
//! qproperty при каждом обращении из QML - как в python-qt/main.py, но
//! без отдельного класса-диалога: одна `ProxixApp` обслуживает и список,
//! и (через get_*/add/edit) диалог редактирования в Main.qml/
//! EditDialog.qml.
#[cxx_qt::bridge]
pub mod qobject {
    unsafe extern "C++" {
        include!("cxx-qt-lib/qstring.h");
        type QString = cxx_qt_lib::QString;

        include!("cxx-qt-lib/qstringlist.h");
        type QStringList = cxx_qt_lib::QStringList;
    }

    // Позволяет получать CxxQtThread из фонового потока (connect.rs) и
    // безопасно обновлять QObject оттуда - см. README.md.
    impl cxx_qt::Threading for ProxixApp {}

    extern "RustQt" {
        #[qobject]
        #[qml_element]
        #[qproperty(QStringList, proxy_names)]
        #[qproperty(bool, connecting)]
        #[qproperty(QString, log_text)]
        #[qproperty(i32, selected_index)]
        type ProxixApp = super::ProxixAppRust;

        #[qinvokable]
        #[cxx_name = "addProxy"]
        fn add_proxy(
            self: Pin<&mut Self>,
            elevate: &QString,
            iface: &QString,
            proxy_type: &QString,
            tool: &QString,
            local_proxy: bool,
            sys_tun2socks: bool,
            sys_tun2proxy: bool,
            host: &QString,
            port: &QString,
        );

        #[qinvokable]
        #[cxx_name = "editProxy"]
        fn edit_proxy(
            self: Pin<&mut Self>,
            index: i32,
            elevate: &QString,
            iface: &QString,
            proxy_type: &QString,
            tool: &QString,
            local_proxy: bool,
            sys_tun2socks: bool,
            sys_tun2proxy: bool,
            host: &QString,
            port: &QString,
        );

        #[qinvokable]
        #[cxx_name = "deleteProxy"]
        fn delete_proxy(self: Pin<&mut Self>, index: i32);

        #[qinvokable]
        #[cxx_name = "getElevate"]
        fn get_elevate(self: Pin<&mut Self>, index: i32) -> QString;

        #[qinvokable]
        #[cxx_name = "getIface"]
        fn get_iface(self: Pin<&mut Self>, index: i32) -> QString;

        #[qinvokable]
        #[cxx_name = "getProxyType"]
        fn get_proxy_type(self: Pin<&mut Self>, index: i32) -> QString;

        #[qinvokable]
        #[cxx_name = "getTool"]
        fn get_tool(self: Pin<&mut Self>, index: i32) -> QString;

        #[qinvokable]
        #[cxx_name = "getLocalProxy"]
        fn get_local_proxy(self: Pin<&mut Self>, index: i32) -> bool;

        #[qinvokable]
        #[cxx_name = "getSysTun2socks"]
        fn get_sys_tun2socks(self: Pin<&mut Self>, index: i32) -> bool;

        #[qinvokable]
        #[cxx_name = "getSysTun2proxy"]
        fn get_sys_tun2proxy(self: Pin<&mut Self>, index: i32) -> bool;

        #[qinvokable]
        #[cxx_name = "getHost"]
        fn get_host(self: Pin<&mut Self>, index: i32) -> QString;

        #[qinvokable]
        #[cxx_name = "getPort"]
        fn get_port(self: Pin<&mut Self>, index: i32) -> QString;

        #[qinvokable]
        #[cxx_name = "toggleConnect"]
        fn toggle_connect(self: Pin<&mut Self>);
    }
}

use crate::connect;
use core::pin::Pin;
use cxx_qt::{CxxQtType, Threading};
use cxx_qt_lib::{QString, QStringList};
use proxix_common::{display_name, Proxy, ProxyStore};

pub struct ProxixAppRust {
    proxy_names: QStringList,
    connecting: bool,
    log_text: QString,
    selected_index: i32,
    store: ProxyStore,
    pid_holder: connect::PidHolder,
}

impl Default for ProxixAppRust {
    fn default() -> Self {
        let store = ProxyStore::new();
        let proxy_names = names_from_store(&store);
        ProxixAppRust {
            proxy_names,
            connecting: false,
            log_text: QString::default(),
            selected_index: -1,
            store,
            pid_holder: connect::new_pid_holder(),
        }
    }
}

fn names_from_store(store: &ProxyStore) -> QStringList {
    store.proxies.iter().map(|p| QString::from(&display_name(p))).collect()
}

#[allow(clippy::too_many_arguments)]
fn build_proxy(
    elevate: &QString,
    iface: &QString,
    proxy_type: &QString,
    tool: &QString,
    local_proxy: bool,
    sys_tun2socks: bool,
    sys_tun2proxy: bool,
    host: &QString,
    port: &QString,
) -> Proxy {
    let host = host.to_string();
    let port = port.to_string();
    let proxy_type = proxy_type.to_string();
    // В proxis_qt.ui нет отдельного поля "название" - собираем его из
    // типа/адреса/порта, как и в остальных реализациях (см. display_name()
    // за тем, как список показывает elevate/tool/sys-self отдельно).
    let type_label = if proxy_type == "http" { "HTTP/S" } else { "SOCKS5" };
    Proxy {
        name: format!("{type_label}://{host}:{port}"),
        elevate: elevate.to_string(),
        iface: iface.to_string(),
        proxy_type,
        host,
        port,
        tool: tool.to_string(),
        local_proxy,
        sys_tun2socks,
        sys_tun2proxy,
    }
}

impl qobject::ProxixApp {
    #[allow(clippy::too_many_arguments)]
    pub fn add_proxy(
        mut self: Pin<&mut Self>,
        elevate: &QString,
        iface: &QString,
        proxy_type: &QString,
        tool: &QString,
        local_proxy: bool,
        sys_tun2socks: bool,
        sys_tun2proxy: bool,
        host: &QString,
        port: &QString,
    ) {
        let proxy = build_proxy(
            elevate, iface, proxy_type, tool, local_proxy, sys_tun2socks, sys_tun2proxy, host, port,
        );
        self.as_mut().rust_mut().store.add(proxy);
        self.as_mut().refresh_names();
    }

    #[allow(clippy::too_many_arguments)]
    pub fn edit_proxy(
        mut self: Pin<&mut Self>,
        index: i32,
        elevate: &QString,
        iface: &QString,
        proxy_type: &QString,
        tool: &QString,
        local_proxy: bool,
        sys_tun2socks: bool,
        sys_tun2proxy: bool,
        host: &QString,
        port: &QString,
    ) {
        if index < 0 {
            return;
        }
        let idx = index as usize;
        let proxy = build_proxy(
            elevate, iface, proxy_type, tool, local_proxy, sys_tun2socks, sys_tun2proxy, host, port,
        );
        if idx < self.rust().store.proxies.len() {
            let mut rust_mut = self.as_mut().rust_mut();
            rust_mut.store.proxies[idx] = proxy;
            rust_mut.store.save();
        }
        self.as_mut().refresh_names();
    }

    pub fn delete_proxy(mut self: Pin<&mut Self>, index: i32) {
        if index < 0 {
            return;
        }
        let idx = index as usize;
        if idx < self.rust().store.proxies.len() {
            self.as_mut().rust_mut().store.remove(idx);
        }
        self.as_mut().set_selected_index(-1);
        self.as_mut().refresh_names();
    }

    pub fn get_elevate(self: Pin<&mut Self>, index: i32) -> QString {
        self.proxy_at(index).map(|p| QString::from(&p.elevate)).unwrap_or_default()
    }

    pub fn get_iface(self: Pin<&mut Self>, index: i32) -> QString {
        self.proxy_at(index).map(|p| QString::from(&p.iface)).unwrap_or_default()
    }

    pub fn get_proxy_type(self: Pin<&mut Self>, index: i32) -> QString {
        self.proxy_at(index).map(|p| QString::from(&p.proxy_type)).unwrap_or_default()
    }

    pub fn get_tool(self: Pin<&mut Self>, index: i32) -> QString {
        self.proxy_at(index).map(|p| QString::from(&p.tool)).unwrap_or_default()
    }

    pub fn get_local_proxy(self: Pin<&mut Self>, index: i32) -> bool {
        self.proxy_at(index).map(|p| p.local_proxy).unwrap_or(false)
    }

    pub fn get_sys_tun2socks(self: Pin<&mut Self>, index: i32) -> bool {
        self.proxy_at(index).map(|p| p.sys_tun2socks).unwrap_or(true)
    }

    pub fn get_sys_tun2proxy(self: Pin<&mut Self>, index: i32) -> bool {
        self.proxy_at(index).map(|p| p.sys_tun2proxy).unwrap_or(true)
    }

    pub fn get_host(self: Pin<&mut Self>, index: i32) -> QString {
        self.proxy_at(index).map(|p| QString::from(&p.host)).unwrap_or_default()
    }

    pub fn get_port(self: Pin<&mut Self>, index: i32) -> QString {
        self.proxy_at(index).map(|p| QString::from(&p.port)).unwrap_or_default()
    }

    pub fn toggle_connect(mut self: Pin<&mut Self>) {
        if *self.connecting() {
            connect::stop(&self.rust().pid_holder);
            return;
        }
        let index = *self.selected_index();
        let Some(proxy) = self.proxy_at(index).cloned() else {
            self.as_mut().append_log("Выберите прокси в списке.");
            return;
        };
        self.as_mut().append_log(&format!(
            "--- Подключение: {} ({}) ---",
            display_name(&proxy),
            proxy.iface.to_uppercase(),
        ));
        self.as_mut().set_connecting(true);
        let qt_thread = self.qt_thread();
        let pid_holder = self.rust().pid_holder.clone();
        connect::start(proxy, pid_holder, qt_thread);
    }

    /// Вызывается из фонового потока (connect.rs) через CxxQtThread -
    /// поэтому не qinvokable, а обычный метод.
    pub fn append_log(mut self: Pin<&mut Self>, line: &str) {
        let mut text = self.log_text().to_string();
        if !text.is_empty() {
            text.push('\n');
        }
        text.push_str(line);
        self.as_mut().set_log_text(QString::from(&text));
    }

    /// Тоже вызывается только из connect.rs (конец процесса).
    pub fn connection_finished(mut self: Pin<&mut Self>, exit_code: i32) {
        self.as_mut().append_log(&format!("--- Соединение завершено (код {exit_code}) ---"));
        self.as_mut().set_connecting(false);
    }

    fn refresh_names(mut self: Pin<&mut Self>) {
        let names = names_from_store(&self.rust().store);
        self.as_mut().set_proxy_names(names);
    }

    fn proxy_at(&self, index: i32) -> Option<&Proxy> {
        if index < 0 {
            return None;
        }
        self.rust().store.proxies.get(index as usize)
    }
}
