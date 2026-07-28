//! Proxix - GUI на cxx-qt (официальный биндинг KDAB) + QML. В отличие от
//! остальных реализаций форма переписана в QML (Main.qml/EditDialog.qml),
//! а не загружается из proxis_*.ui в рантайме - см. README.md за
//! объяснением выбора.
pub mod cxxqt_object;
mod connect;

use cxx_qt::casting::Upcast;
use cxx_qt_lib::{QGuiApplication, QQmlApplicationEngine, QQmlEngine, QUrl};
use std::pin::Pin;

fn main() {
    let mut app = QGuiApplication::new();
    let mut engine = QQmlApplicationEngine::new();

    if let Some(engine) = engine.as_mut() {
        engine.load(&QUrl::from("qrc:/qt/qml/com/proxix/qt/qml/Main.qml"));
    }

    if let Some(engine) = engine.as_mut() {
        let engine: Pin<&mut QQmlEngine> = engine.upcast_pin();
        engine
            .on_quit(|_| {
                println!("Proxix: выход");
            })
            .release();
    }

    if let Some(app) = app.as_mut() {
        app.exec();
    }
}
