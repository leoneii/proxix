//! Запуск/остановка runProxix.sh через iced's Task::blocking (обычный
//! ОС-поток + канал, без tokio) - см. README.md за полным контрактом
//! и объяснением, почему запуск идёт из ~/.cache/proxix/tools/, а не
//! напрямую из места, где лежит сам бинарник (см. rust-common).

use iced::Task;
use proxix_common::{build_invocation, ensure_installed, Proxy};
use std::io::{BufRead, BufReader};
use std::process::{Command, Stdio};
use std::sync::{Arc, Mutex};

// iced::task не реэкспортирует свободную функцию blocking() (хотя она
// есть в iced_runtime) - берём её напрямую оттуда, см. Cargo.toml.
use iced_runtime::task::blocking;

pub type PidHolder = Arc<Mutex<Option<u32>>>;

pub fn new_pid_holder() -> PidHolder {
    Arc::new(Mutex::new(None))
}

#[derive(Debug, Clone)]
pub enum ConnectEvent {
    Line(String),
    Finished(i32),
    FailedToStart(String),
}

pub fn start(proxy: Proxy, pid_holder: PidHolder) -> Task<ConnectEvent> {
    blocking(move |mut sender| {
        let tools_dir = ensure_installed();
        let Some(inv) = build_invocation(&proxy, &tools_dir) else {
            let _ = sender.try_send(ConnectEvent::FailedToStart(
                "не найден runProxix.sh (см. README.md)".to_string(),
            ));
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
                let _ = sender.try_send(ConnectEvent::FailedToStart(e.to_string()));
                return;
            }
        };

        *pid_holder.lock().unwrap() = Some(child.id());

        let stdout = child.stdout.take();
        let stderr = child.stderr.take();

        let err_thread = stderr.map(|stderr| {
            let mut err_sender = sender.clone();
            std::thread::spawn(move || {
                for line in BufReader::new(stderr).lines().map_while(Result::ok) {
                    let _ = err_sender.try_send(ConnectEvent::Line(line));
                }
            })
        });

        if let Some(stdout) = stdout {
            for line in BufReader::new(stdout).lines().map_while(Result::ok) {
                let _ = sender.try_send(ConnectEvent::Line(line));
            }
        }
        if let Some(handle) = err_thread {
            let _ = handle.join();
        }

        let exit_code = child.wait().ok().and_then(|s| s.code()).unwrap_or(-1);
        *pid_holder.lock().unwrap() = None;
        let _ = sender.try_send(ConnectEvent::Finished(exit_code));
    })
}

/// Посылает SIGTERM - тот же сигнал, что и все остальные реализации
/// (Python QProcess::terminate()/asyncio send_signal) - runProxix.sh
/// ловит его через trap и подчищает интерфейс перед выходом.
pub fn stop(pid_holder: &PidHolder) {
    if let Some(pid) = *pid_holder.lock().unwrap() {
        unsafe {
            libc::kill(pid as libc::pid_t, libc::SIGTERM);
        }
    }
}
