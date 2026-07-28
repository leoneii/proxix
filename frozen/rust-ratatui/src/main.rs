//! Proxix - TUI на ratatui. Общая модель данных и построение команды
//! подключения - в rust-common/ (используется и rust-iced/), само
//! выполнение runProxix.sh - в connect.rs (фоновый поток + channel,
//! т.к. у ratatui нет своего async - главный цикл сам опрашивает и
//! клавиатуру, и вывод процесса каждый тик).

mod connect;

use std::io;
use std::sync::mpsc::Receiver;
use std::time::Duration;

use crossterm::event::{self, Event, KeyCode, KeyEventKind};
use ratatui::layout::{Constraint, Direction, Layout};
use ratatui::style::{Color, Modifier, Style};
use ratatui::text::{Line, Span};
use ratatui::widgets::{Block, Borders, List, ListItem, ListState, Paragraph};
use ratatui::Frame;

use connect::ConnectEvent;
use proxix_common::{display_name, Proxy, ProxyStore};

#[derive(Clone, Copy, PartialEq, Eq)]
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
    fn label(self) -> &'static str {
        match self {
            Elevate::Doas => "doas",
            Elevate::Sudo => "sudo",
            Elevate::Root => "i'm root )",
        }
    }
    fn next(self) -> Self {
        match self {
            Elevate::Doas => Elevate::Sudo,
            Elevate::Sudo => Elevate::Root,
            Elevate::Root => Elevate::Doas,
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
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
    fn next(self) -> Self {
        match self {
            Iface::Tun => Iface::Tap,
            Iface::Tap => Iface::Tun,
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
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
    fn next(self) -> Self {
        match self {
            ProxyType::Socks5 => ProxyType::Http,
            ProxyType::Http => ProxyType::Socks5,
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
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
    fn next(self) -> Self {
        match self {
            Tool::Tun2socks => Tool::Tun2proxy,
            Tool::Tun2proxy => Tool::Tun2socks,
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum EditField {
    Elevate,
    Iface,
    ProxyType,
    Tool,
    SysTun2socks,
    SysTun2proxy,
    LocalProxy,
    Host,
    Port,
}
impl EditField {
    fn next(self) -> Self {
        match self {
            EditField::Elevate => EditField::Iface,
            EditField::Iface => EditField::ProxyType,
            EditField::ProxyType => EditField::Tool,
            EditField::Tool => EditField::SysTun2socks,
            EditField::SysTun2socks => EditField::SysTun2proxy,
            EditField::SysTun2proxy => EditField::LocalProxy,
            EditField::LocalProxy => EditField::Host,
            EditField::Host => EditField::Port,
            EditField::Port => EditField::Elevate,
        }
    }
}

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
    field: EditField,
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
            field: EditField::Elevate,
        }
    }
}

enum Screen {
    Main,
    Edit,
    ConfirmDelete,
}

struct App {
    store: ProxyStore,
    screen: Screen,
    list_state: ListState,
    log: Vec<String>,
    connecting: bool,
    pid_holder: connect::PidHolder,
    rx: Option<Receiver<ConnectEvent>>,
    form: EditForm,
    should_quit: bool,
}

impl App {
    fn new() -> Self {
        let mut list_state = ListState::default();
        list_state.select(Some(0));
        App {
            store: ProxyStore::new(),
            screen: Screen::Main,
            list_state,
            log: Vec::new(),
            connecting: false,
            pid_holder: std::sync::Arc::new(std::sync::Mutex::new(None)),
            rx: None,
            form: EditForm::default(),
            should_quit: false,
        }
    }

    fn selected_index(&self) -> Option<usize> {
        self.list_state.selected().filter(|&i| i < self.store.proxies.len())
    }

    fn append_log(&mut self, text: impl Into<String>) {
        self.log.push(text.into());
    }

    fn poll_connect_events(&mut self) {
        if let Some(rx) = &self.rx {
            while let Ok(event) = rx.try_recv() {
                match event {
                    ConnectEvent::Line(line) => self.log.push(line),
                    ConnectEvent::Finished(code) => {
                        self.connecting = false;
                        self.log.push(format!("--- Соединение завершено (код {code}) ---"));
                    }
                    ConnectEvent::FailedToStart(msg) => {
                        self.connecting = false;
                        self.log.push(format!("!! Не удалось запустить процесс: {msg}"));
                    }
                }
            }
        }
    }

    fn toggle_connect(&mut self) {
        if self.connecting {
            connect::stop(&self.pid_holder);
            return;
        }
        let Some(i) = self.selected_index() else {
            self.append_log("Выберите прокси в списке.");
            return;
        };
        let proxy = self.store.proxies[i].clone();
        self.append_log(format!(
            "--- Подключение: {} ({}) ---",
            display_name(&proxy),
            proxy.iface.to_uppercase(),
        ));
        self.connecting = true;
        self.rx = Some(connect::start(proxy, self.pid_holder.clone()));
    }

    fn save_form(&mut self) {
        let f = &self.form;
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
            self.store.proxies[i] = proxy;
            self.store.save();
        } else {
            self.store.add(proxy);
        }
        self.screen = Screen::Main;
    }

    fn handle_key_main(&mut self, code: KeyCode) {
        match code {
            KeyCode::Char('q') => self.should_quit = true,
            KeyCode::Up => {
                let i = self.list_state.selected().unwrap_or(0);
                if i > 0 {
                    self.list_state.select(Some(i - 1));
                }
            }
            KeyCode::Down => {
                let i = self.list_state.selected().unwrap_or(0);
                if i + 1 < self.store.proxies.len() {
                    self.list_state.select(Some(i + 1));
                }
            }
            KeyCode::Char('a') => {
                self.form = EditForm::default();
                self.screen = Screen::Edit;
            }
            KeyCode::Char('e') => {
                if let Some(i) = self.selected_index() {
                    let p = &self.store.proxies[i];
                    self.form = EditForm {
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
                        field: EditField::Elevate,
                    };
                    self.screen = Screen::Edit;
                }
            }
            KeyCode::Char('d') => {
                if self.selected_index().is_some() {
                    self.screen = Screen::ConfirmDelete;
                }
            }
            KeyCode::Char('c') | KeyCode::Enter => self.toggle_connect(),
            _ => {}
        }
    }

    fn handle_key_edit(&mut self, code: KeyCode) {
        match code {
            KeyCode::Esc => self.screen = Screen::Main,
            KeyCode::Tab | KeyCode::Down => self.form.field = self.form.field.next(),
            KeyCode::Enter => self.save_form(),
            KeyCode::Left | KeyCode::Right | KeyCode::Char(' ') => match self.form.field {
                EditField::Elevate => self.form.elevate = self.form.elevate.next(),
                EditField::Iface => self.form.iface = self.form.iface.next(),
                EditField::ProxyType => self.form.proxy_type = self.form.proxy_type.next(),
                EditField::Tool => self.form.tool = self.form.tool.next(),
                EditField::SysTun2socks => self.form.sys_tun2socks = !self.form.sys_tun2socks,
                EditField::SysTun2proxy => self.form.sys_tun2proxy = !self.form.sys_tun2proxy,
                EditField::LocalProxy => self.form.local_proxy = !self.form.local_proxy,
                _ => {}
            },
            KeyCode::Backspace => match self.form.field {
                EditField::Host => {
                    self.form.host.pop();
                }
                EditField::Port => {
                    self.form.port.pop();
                }
                _ => {}
            },
            KeyCode::Char(c) => match self.form.field {
                EditField::Host => self.form.host.push(c),
                EditField::Port => self.form.port.push(c),
                _ => {}
            },
            _ => {}
        }
    }

    fn handle_key_confirm_delete(&mut self, code: KeyCode) {
        match code {
            KeyCode::Char('y') | KeyCode::Char('Y') => {
                if let Some(i) = self.selected_index() {
                    self.store.remove(i);
                    self.list_state.select(Some(0));
                }
                self.screen = Screen::Main;
            }
            KeyCode::Char('n') | KeyCode::Char('N') | KeyCode::Esc => {
                self.screen = Screen::Main;
            }
            _ => {}
        }
    }
}

fn field_style(active: bool) -> Style {
    if active {
        Style::default().add_modifier(Modifier::REVERSED)
    } else {
        Style::default()
    }
}

fn draw(frame: &mut Frame, app: &App) {
    match app.screen {
        Screen::Main => draw_main(frame, app),
        Screen::Edit => draw_edit(frame, app),
        Screen::ConfirmDelete => draw_confirm_delete(frame, app),
    }
}

fn draw_main(frame: &mut Frame, app: &App) {
    let outer = Layout::default()
        .direction(Direction::Vertical)
        .constraints([Constraint::Percentage(60), Constraint::Percentage(40)])
        .split(frame.area());

    let top = Layout::default()
        .direction(Direction::Horizontal)
        .constraints([Constraint::Percentage(70), Constraint::Percentage(30)])
        .split(outer[0]);

    let items: Vec<ListItem> = app.store.proxies.iter().map(|p| ListItem::new(display_name(p))).collect();
    let list = List::new(items)
        .block(Block::default().borders(Borders::ALL).title("Прокси"))
        .highlight_style(Style::default().add_modifier(Modifier::REVERSED));
    frame.render_stateful_widget(list, top[0], &mut app.list_state.clone());

    let connect_label = if app.connecting { "Отключить" } else { "Подключить" };
    // Приглушённые (не яркие) зелёный/красный - те же тона, что и в
    // rust-iced (connect_button_style), для единообразия между
    // реализациями.
    let connect_color = if app.connecting { Color::Rgb(92, 140, 92) } else { Color::Rgb(161, 89, 89) };
    let help = Paragraph::new(vec![
        Line::from(Span::styled(
            connect_label,
            Style::default().fg(Color::White).bg(connect_color).add_modifier(Modifier::BOLD),
        )),
        Line::from("c/Enter - подключить/отключить"),
        Line::from("a - добавить"),
        Line::from("e - изменить"),
        Line::from("d - удалить"),
        Line::from("q - выход"),
    ])
    .block(Block::default().borders(Borders::ALL).title("Действия"));
    frame.render_widget(help, top[1]);

    let log_text: Vec<Line> = app.log.iter().rev().take(200).rev().map(|l| Line::from(l.as_str())).collect();
    let log = Paragraph::new(log_text).block(Block::default().borders(Borders::ALL).title("Логи и вывод скриптов"));
    frame.render_widget(log, outer[1]);
}

fn draw_edit(frame: &mut Frame, app: &App) {
    let area = Layout::default()
        .direction(Direction::Vertical)
        .constraints([Constraint::Length(3); 10])
        .split(frame.area());

    let f = &app.form;
    let title = if f.editing_index.is_some() { "Изменить прокси" } else { "Добавить прокси" };

    let block = |t: &str, active: bool| Block::default().borders(Borders::ALL).title(t.to_string()).style(field_style(active));
    let yes_no = |v: bool| if v { "да" } else { "нет" };

    frame.render_widget(Paragraph::new(title), area[0]);
    frame.render_widget(
        Paragraph::new(f.elevate.label()).block(block("Инструмент повышения прав (←/→)", f.field == EditField::Elevate)),
        area[1],
    );
    frame.render_widget(
        Paragraph::new(f.iface.as_str().to_uppercase()).block(block("Интерфейс (←/→)", f.field == EditField::Iface)),
        area[2],
    );
    frame.render_widget(
        Paragraph::new(f.proxy_type.label()).block(block("Тип прокси (←/→)", f.field == EditField::ProxyType)),
        area[3],
    );
    frame.render_widget(
        Paragraph::new(f.tool.as_str()).block(block("Утилита туннелирования (←/→)", f.field == EditField::Tool)),
        area[4],
    );
    frame.render_widget(
        Paragraph::new(yes_no(f.sys_tun2socks))
            .block(block("Системный tun2socks (space)", f.field == EditField::SysTun2socks)),
        area[5],
    );
    frame.render_widget(
        Paragraph::new(yes_no(f.sys_tun2proxy))
            .block(block("Системный tun2proxy (space)", f.field == EditField::SysTun2proxy)),
        area[6],
    );
    frame.render_widget(
        Paragraph::new(yes_no(f.local_proxy)).block(block("Локальный прокси (space)", f.field == EditField::LocalProxy)),
        area[7],
    );
    frame.render_widget(
        Paragraph::new(f.host.as_str()).block(block("IP адрес прокси", f.field == EditField::Host)),
        area[8],
    );
    frame.render_widget(
        Paragraph::new(f.port.as_str()).block(block("Порт (Enter - сохранить, Esc - отмена)", f.field == EditField::Port)),
        area[9],
    );
}

fn draw_confirm_delete(frame: &mut Frame, app: &App) {
    let name = app
        .selected_index()
        .and_then(|i| app.store.proxies.get(i))
        .map(|p| p.name.clone())
        .unwrap_or_default();
    let text = format!("Удалить «{name}»? (y/n)");
    frame.render_widget(
        Paragraph::new(text).block(Block::default().borders(Borders::ALL).title("Подтверждение")),
        frame.area(),
    );
}

fn main() -> io::Result<()> {
    let mut terminal = ratatui::init();
    let mut app = App::new();

    loop {
        app.poll_connect_events();
        terminal.draw(|frame| draw(frame, &app))?;

        if app.should_quit {
            break;
        }

        if event::poll(Duration::from_millis(50))? {
            if let Event::Key(key) = event::read()? {
                if key.kind == KeyEventKind::Press {
                    match app.screen {
                        Screen::Main => app.handle_key_main(key.code),
                        Screen::Edit => app.handle_key_edit(key.code),
                        Screen::ConfirmDelete => app.handle_key_confirm_delete(key.code),
                    }
                }
            }
        }
    }

    ratatui::restore();
    Ok(())
}
