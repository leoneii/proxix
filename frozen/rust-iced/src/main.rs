//! Proxix - GUI на iced (0.14, Elm-архитектура). Общая модель данных и
//! построение команды подключения - в rust-common/ (используется и
//! rust-ratatui/), само выполнение runProxix.sh - здесь, через
//! Task::blocking (обычный ОС-поток + канал, без tokio - см. connect.rs).

mod connect;

use iced::widget::{button, checkbox, column, container, radio, row, scrollable, text, text_input, Column};
use iced::{Background, Color, Element, Length, Task};
use proxix_common::{display_name, Proxy, ProxyStore};

use connect::ConnectEvent;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Elevate {
    Doas,
    Sudo,
    Root,
}
impl Elevate {
    fn as_str(self) -> &'static str {
        match self {
            Elevate::Doas => "doas",
            Elevate::Sudo => "sudo",
            Elevate::Root => "root",
        }
    }
    fn from_str(s: &str) -> Self {
        match s {
            "doas" => Elevate::Doas,
            "root" => Elevate::Root,
            _ => Elevate::Sudo,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Iface {
    Tun,
    Tap,
}
impl Iface {
    fn as_str(self) -> &'static str {
        match self {
            Iface::Tun => "tun",
            Iface::Tap => "tap",
        }
    }
    fn from_str(s: &str) -> Self {
        if s == "tap" { Iface::Tap } else { Iface::Tun }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ProxyType {
    Socks5,
    Http,
}
impl ProxyType {
    fn as_str(self) -> &'static str {
        match self {
            ProxyType::Socks5 => "socks5",
            ProxyType::Http => "http",
        }
    }
    fn from_str(s: &str) -> Self {
        if s == "http" { ProxyType::Http } else { ProxyType::Socks5 }
    }
    fn label(self) -> &'static str {
        match self {
            ProxyType::Socks5 => "SOCKS5",
            ProxyType::Http => "HTTP/S",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Tool {
    Tun2socks,
    Tun2proxy,
}
impl Tool {
    fn as_str(self) -> &'static str {
        match self {
            Tool::Tun2socks => "tun2socks",
            Tool::Tun2proxy => "tun2proxy",
        }
    }
    fn from_str(s: &str) -> Self {
        if s == "tun2proxy" { Tool::Tun2proxy } else { Tool::Tun2socks }
    }
}

#[derive(Debug, Clone)]
struct EditForm {
    editing_index: Option<usize>,
    elevate: Elevate,
    iface: Iface,
    proxy_type: ProxyType,
    tool: Tool,
    local_proxy: bool,
    sys_tun2socks: bool,
    sys_tun2proxy: bool,
    host: String,
    port: String,
}

impl Default for EditForm {
    fn default() -> Self {
        EditForm {
            editing_index: None,
            elevate: Elevate::Sudo,
            iface: Iface::Tun,
            proxy_type: ProxyType::Socks5,
            tool: Tool::Tun2socks,
            local_proxy: false,
            sys_tun2socks: true,
            sys_tun2proxy: true,
            host: String::new(),
            port: String::new(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
enum Screen {
    Main,
    Edit,
    ConfirmDelete,
}

struct State {
    store: ProxyStore,
    screen: Screen,
    selected: Option<usize>,
    form: EditForm,
    log: Vec<String>,
    connecting: bool,
    pid_holder: connect::PidHolder,
}

impl Default for State {
    fn default() -> Self {
        State {
            store: ProxyStore::new(),
            screen: Screen::Main,
            selected: None,
            form: EditForm::default(),
            log: Vec::new(),
            connecting: false,
            pid_holder: connect::new_pid_holder(),
        }
    }
}

#[derive(Debug, Clone)]
enum Message {
    SelectProxy(usize),
    OpenAdd,
    OpenEditSelected,
    DeletePressed,
    ConfirmDelete,
    CancelDelete,
    ConnectToggled,
    CancelDialog,
    SaveDialog,
    ElevateChanged(Elevate),
    IfaceChanged(Iface),
    ProxyTypeChanged(ProxyType),
    ToolChanged(Tool),
    LocalProxyToggled(bool),
    SysTun2socksToggled(bool),
    SysTun2proxyToggled(bool),
    HostChanged(String),
    PortChanged(String),
    ConnectEvent(ConnectEvent),
    Quit,
}

fn update(state: &mut State, message: Message) -> Task<Message> {
    match message {
        Message::SelectProxy(i) => {
            state.selected = Some(i);
            Task::none()
        }
        Message::OpenAdd => {
            state.form = EditForm::default();
            state.screen = Screen::Edit;
            Task::none()
        }
        Message::OpenEditSelected => {
            if let Some(i) = state.selected {
                let p = &state.store.proxies[i];
                state.form = EditForm {
                    editing_index: Some(i),
                    elevate: Elevate::from_str(&p.elevate),
                    iface: Iface::from_str(&p.iface),
                    proxy_type: ProxyType::from_str(&p.proxy_type),
                    tool: Tool::from_str(&p.tool),
                    local_proxy: p.local_proxy,
                    sys_tun2socks: p.sys_tun2socks,
                    sys_tun2proxy: p.sys_tun2proxy,
                    host: p.host.clone(),
                    port: p.port.clone(),
                };
                state.screen = Screen::Edit;
            }
            Task::none()
        }
        Message::DeletePressed => {
            if state.selected.is_some() {
                state.screen = Screen::ConfirmDelete;
            }
            Task::none()
        }
        Message::ConfirmDelete => {
            if let Some(i) = state.selected.take() {
                state.store.remove(i);
            }
            state.screen = Screen::Main;
            Task::none()
        }
        Message::CancelDelete => {
            state.screen = Screen::Main;
            Task::none()
        }
        Message::CancelDialog => {
            state.screen = Screen::Main;
            Task::none()
        }
        Message::SaveDialog => {
            let f = &state.form;
            // В proxis_qt.ui нет отдельного поля "название" - собираем
            // его из типа/адреса/порта, как и в Python-реализациях.
            let name = format!("{}://{}:{}", f.proxy_type.label(), f.host, f.port);
            let proxy = Proxy {
                name,
                elevate: f.elevate.as_str().to_string(),
                iface: f.iface.as_str().to_string(),
                proxy_type: f.proxy_type.as_str().to_string(),
                host: f.host.clone(),
                port: f.port.clone(),
                tool: f.tool.as_str().to_string(),
                local_proxy: f.local_proxy,
                sys_tun2socks: f.sys_tun2socks,
                sys_tun2proxy: f.sys_tun2proxy,
            };
            if let Some(i) = f.editing_index {
                state.store.proxies[i] = proxy;
                state.store.save();
            } else {
                state.store.add(proxy);
            }
            state.screen = Screen::Main;
            Task::none()
        }
        Message::ElevateChanged(v) => {
            state.form.elevate = v;
            Task::none()
        }
        Message::IfaceChanged(v) => {
            state.form.iface = v;
            Task::none()
        }
        Message::ProxyTypeChanged(v) => {
            state.form.proxy_type = v;
            Task::none()
        }
        Message::ToolChanged(v) => {
            state.form.tool = v;
            Task::none()
        }
        Message::LocalProxyToggled(v) => {
            state.form.local_proxy = v;
            Task::none()
        }
        Message::SysTun2socksToggled(v) => {
            state.form.sys_tun2socks = v;
            Task::none()
        }
        Message::SysTun2proxyToggled(v) => {
            state.form.sys_tun2proxy = v;
            Task::none()
        }
        Message::HostChanged(v) => {
            state.form.host = v;
            Task::none()
        }
        Message::PortChanged(v) => {
            state.form.port = v;
            Task::none()
        }
        Message::ConnectToggled => {
            if state.connecting {
                connect::stop(&state.pid_holder);
                Task::none()
            } else if let Some(i) = state.selected {
                let proxy = state.store.proxies[i].clone();
                state.log.push(format!(
                    "--- Подключение: {} ({}) ---",
                    display_name(&proxy),
                    proxy.iface.to_uppercase(),
                ));
                state.connecting = true;
                connect::start(proxy, state.pid_holder.clone()).map(Message::ConnectEvent)
            } else {
                state.log.push("Выберите прокси в списке.".to_string());
                Task::none()
            }
        }
        Message::ConnectEvent(ev) => {
            match ev {
                ConnectEvent::Line(line) => state.log.push(line),
                ConnectEvent::Finished(code) => {
                    state.connecting = false;
                    state.log.push(format!("--- Соединение завершено (код {code}) ---"));
                }
                ConnectEvent::FailedToStart(msg) => {
                    state.connecting = false;
                    state.log.push(format!("!! Не удалось запустить процесс: {msg}"));
                }
            }
            Task::none()
        }
        Message::Quit => iced::exit(),
    }
}

// Приглушённые (не яркие) зелёный/красный - состояние кнопки
// подключения видно сразу по цвету, не только по тексту.
fn connect_button_style(connecting: bool, status: button::Status) -> button::Style {
    let base = if connecting {
        Color::from_rgb(0.36, 0.55, 0.36)
    } else {
        Color::from_rgb(0.63, 0.35, 0.35)
    };
    let scale = match status {
        button::Status::Hovered => 1.1,
        button::Status::Pressed => 0.85,
        _ => 1.0,
    };
    let background = Color::from_rgb(
        (base.r * scale).min(1.0),
        (base.g * scale).min(1.0),
        (base.b * scale).min(1.0),
    );
    button::Style {
        background: Some(Background::Color(background)),
        text_color: Color::WHITE,
        ..button::Style::default()
    }
}

fn view(state: &State) -> Element<'_, Message> {
    match state.screen {
        Screen::Main => view_main(state),
        Screen::Edit => view_edit(state),
        Screen::ConfirmDelete => view_confirm_delete(state),
    }
}

fn view_main(state: &State) -> Element<'_, Message> {
    let mut list = Column::new().spacing(4);
    for (i, p) in state.store.proxies.iter().enumerate() {
        let selected = state.selected == Some(i);
        let label = if selected { format!("> {}", display_name(p)) } else { display_name(p) };
        list = list.push(
            button(text(label))
                .width(Length::Fill)
                .on_press(Message::SelectProxy(i)),
        );
    }
    let list_panel = container(scrollable(list))
        .width(Length::FillPortion(3))
        .height(Length::Fill)
        .padding(4);

    let connect_label = if state.connecting { "Отключить" } else { "Подключить" };
    let connecting = state.connecting;
    let controls = column![
        button(text(connect_label))
            .width(Length::Fill)
            .style(move |_theme, status| connect_button_style(connecting, status))
            .on_press(Message::ConnectToggled),
        button("Добавить").width(Length::Fill).on_press(Message::OpenAdd),
        button("Изменить").width(Length::Fill).on_press(Message::OpenEditSelected),
        button("Удалить").width(Length::Fill).on_press(Message::DeletePressed),
        button("Выход").width(Length::Fill).on_press(Message::Quit),
    ]
    .spacing(6)
    .width(Length::FillPortion(1));

    let mut log_col = Column::new().spacing(2);
    for line in &state.log {
        log_col = log_col.push(text(line.clone()).size(12));
    }
    let log_panel = container(scrollable(log_col))
        .width(Length::Fill)
        .height(Length::FillPortion(1))
        .padding(4);

    column![
        row![list_panel, controls].height(Length::FillPortion(2)).spacing(8),
        log_panel,
    ]
    .padding(8)
    .spacing(8)
    .into()
}

fn view_edit(state: &State) -> Element<'_, Message> {
    let f = &state.form;
    let title = if f.editing_index.is_some() { "Изменить прокси" } else { "Добавить прокси" };

    let elevate_group = column![
        text("Инструмент повышения прав"),
        radio("doas", Elevate::Doas, Some(f.elevate), Message::ElevateChanged),
        radio("sudo", Elevate::Sudo, Some(f.elevate), Message::ElevateChanged),
        radio("i'm root )", Elevate::Root, Some(f.elevate), Message::ElevateChanged),
    ]
    .spacing(4);

    let iface_group = column![
        text("Интерфейс"),
        radio("TUN", Iface::Tun, Some(f.iface), Message::IfaceChanged),
        radio("TAP", Iface::Tap, Some(f.iface), Message::IfaceChanged),
    ]
    .spacing(4);

    let type_group = column![
        text("Тип прокси"),
        radio("SOCKS 5", ProxyType::Socks5, Some(f.proxy_type), Message::ProxyTypeChanged),
        radio("HTTP/S", ProxyType::Http, Some(f.proxy_type), Message::ProxyTypeChanged),
    ]
    .spacing(4);

    let tool_group = column![
        text("Утилита туннелирования"),
        radio("tun2socks", Tool::Tun2socks, Some(f.tool), Message::ToolChanged),
        checkbox(f.sys_tun2socks).label("Системный t2s").on_toggle(Message::SysTun2socksToggled),
        radio("tun2proxy", Tool::Tun2proxy, Some(f.tool), Message::ToolChanged),
        checkbox(f.sys_tun2proxy).label("Системный t2p").on_toggle(Message::SysTun2proxyToggled),
    ]
    .spacing(4);

    let address_group = column![
        text("IP адрес прокси"),
        text_input("203.0.113.10", &f.host).on_input(Message::HostChanged),
        text("Порт"),
        text_input("1080", &f.port).on_input(Message::PortChanged),
        checkbox(f.local_proxy).label("Локальный прокси").on_toggle(Message::LocalProxyToggled),
    ]
    .spacing(4);

    column![
        text(title).size(20),
        row![elevate_group, iface_group, type_group, tool_group, address_group].spacing(16),
        row![
            button("Сохранить").on_press(Message::SaveDialog),
            button("Отмена").on_press(Message::CancelDialog),
        ]
        .spacing(8),
    ]
    .padding(12)
    .spacing(12)
    .into()
}

fn view_confirm_delete(state: &State) -> Element<'_, Message> {
    let name = state
        .selected
        .and_then(|i| state.store.proxies.get(i))
        .map(|p| p.name.clone())
        .unwrap_or_default();
    column![
        text(format!("Удалить «{name}»?")),
        row![
            button("Да").on_press(Message::ConfirmDelete),
            button("Нет").on_press(Message::CancelDelete),
        ]
        .spacing(8),
    ]
    .padding(12)
    .spacing(12)
    .into()
}

fn main() -> iced::Result {
    iced::application(State::default, update, view)
        .title("Proxix")
        .run()
}
