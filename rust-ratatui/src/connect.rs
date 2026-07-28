//! Запуск/остановка runProxix.sh - фоновый ОС-поток + std::sync::mpsc,
//! тот же общий подход, что и rust-iced/src/connect.rs (там - через
//! iced_runtime::task::blocking, тут - напрямую, т.к. у ratatui нет
//! своего понятия "асинхронной задачи": главный цикл сам опрашивает и
//! клавиатуру, и этот канал каждый тик).

use proxix_common::{build_invocation, ensure_installed, Proxy};
use std::io::{BufRead, BufReader};
use std::process::{Command, Stdio};
use std::sync::mpsc::{Receiver, Sender};
use std::sync::{Arc, Mutex};

pub type PidHolder = Arc<Mutex<Option<u32>>>;

#[derive(Debug, Clone)]
pub enum ConnectEvent {
    Line(String),
    Finished(i32),
    FailedToStart(String),
}

pub fn start(proxy: Proxy, pid_holder: PidHolder) -> Receiver<ConnectEvent> {
    let (tx, rx) = std::sync::mpsc::channel();
    std::thread::spawn(move || run(proxy, pid_holder, tx));
    rx
}

fn run(proxy: Proxy, pid_holder: PidHolder, tx: Sender<ConnectEvent>) {
    let tools_dir = ensure_installed();
    let Some(inv) = build_invocation(&proxy, &tools_dir) else {
        let _ = tx.send(ConnectEvent::FailedToStart("не найден runProxix.sh (см. README.md)".to_string()));
        return;
    };

    let mut cmd = Command::new(&inv.program);
    cmd.args(&inv.args);
    for (k, v) in &inv.extra_env {
        cmd.env(k, v);
    }
    cmd.stdout(Stdio::piped());
    cmd.stderr(Stdio::piped());

    let mut child = match cmd.spawn() {
        Ok(c) => c,
        Err(e) => {
            let _ = tx.send(ConnectEvent::FailedToStart(e.to_string()));
            return;
        }
    };

    *pid_holder.lock().unwrap() = Some(child.id());

    let stdout = child.stdout.take();
    let stderr = child.stderr.take();

    let err_thread = stderr.map(|stderr| {
        let tx_err = tx.clone();
        std::thread::spawn(move || {
            for line in BufReader::new(stderr).lines().map_while(Result::ok) {
                let _ = tx_err.send(ConnectEvent::Line(line));
            }
        })
    });

    if let Some(stdout) = stdout {
        for line in BufReader::new(stdout).lines().map_while(Result::ok) {
            let _ = tx.send(ConnectEvent::Line(line));
        }
    }
    if let Some(handle) = err_thread {
        let _ = handle.join();
    }

    let exit_code = child.wait().ok().and_then(|s| s.code()).unwrap_or(-1);
    *pid_holder.lock().unwrap() = None;
    let _ = tx.send(ConnectEvent::Finished(exit_code));
}

/// SIGTERM - тот же сигнал, что и все остальные реализации; runProxix.sh
/// ловит его через trap и подчищает интерфейс перед выходом.
pub fn stop(pid_holder: &PidHolder) {
    if let Some(pid) = *pid_holder.lock().unwrap() {
        unsafe {
            libc::kill(pid as libc::pid_t, libc::SIGTERM);
        }
    }
}
