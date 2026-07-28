//! Запуск/остановка runProxix.sh - фоновый ОС-поток, тот же общий
//! подход, что и в rust-iced/src/connect.rs и rust-ratatui/src/connect.rs,
//! но обновление QObject идёт не через канал/Task, а через встроенный в
//! cxx-qt механизм `CxxQtThread::queue()` - closure выполняется на
//! Qt-потоке с блокировкой над Rust-структурой, так что обновлять
//! qproperty из фонового потока безопасно напрямую (см. README.md).

use crate::cxxqt_object::qobject::ProxixApp;
use cxx_qt::CxxQtThread;
use proxix_common::{build_invocation, ensure_installed, Proxy};
use std::io::{BufRead, BufReader};
use std::process::{Command, Stdio};
use std::sync::{Arc, Mutex};

pub type PidHolder = Arc<Mutex<Option<u32>>>;

pub fn new_pid_holder() -> PidHolder {
    Arc::new(Mutex::new(None))
}

pub fn start(proxy: Proxy, pid_holder: PidHolder, qt_thread: CxxQtThread<ProxixApp>) {
    std::thread::spawn(move || run(proxy, pid_holder, qt_thread));
}

fn queue_log(qt_thread: &CxxQtThread<ProxixApp>, line: String) {
    let _ = qt_thread.queue(move |qobject| {
        qobject.append_log(&line);
    });
}

fn queue_finished(qt_thread: &CxxQtThread<ProxixApp>, exit_code: i32) {
    let _ = qt_thread.queue(move |qobject| {
        qobject.connection_finished(exit_code);
    });
}

fn run(proxy: Proxy, pid_holder: PidHolder, qt_thread: CxxQtThread<ProxixApp>) {
    let tools_dir = ensure_installed();
    let Some(inv) = build_invocation(&proxy, &tools_dir) else {
        queue_log(&qt_thread, "!! не найден runProxix.sh (см. README.md)".to_string());
        queue_finished(&qt_thread, -1);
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
            queue_log(&qt_thread, format!("!! Не удалось запустить процесс: {e}"));
            queue_finished(&qt_thread, -1);
            return;
        }
    };

    *pid_holder.lock().unwrap() = Some(child.id());

    let stdout = child.stdout.take();
    let stderr = child.stderr.take();

    let err_thread = stderr.map(|stderr| {
        let qt_thread_err = qt_thread.clone();
        std::thread::spawn(move || {
            for line in BufReader::new(stderr).lines().map_while(Result::ok) {
                queue_log(&qt_thread_err, line);
            }
        })
    });

    if let Some(stdout) = stdout {
        for line in BufReader::new(stdout).lines().map_while(Result::ok) {
            queue_log(&qt_thread, line);
        }
    }
    if let Some(handle) = err_thread {
        let _ = handle.join();
    }

    let exit_code = child.wait().ok().and_then(|s| s.code()).unwrap_or(-1);
    *pid_holder.lock().unwrap() = None;
    queue_finished(&qt_thread, exit_code);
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
