// Собирает мост cxx-qt (src/cxxqt_object.rs) и встраивает QML-файлы
// (qml/Main.qml, qml/EditDialog.qml) в бинарник через ресурсную систему
// Qt - см. README.md, раздел про rust-qt/. В отличие от rust-iced/
// rust-ratatui, здесь сама форма переписана в QML (а не загружается из
// proxis_*.ui в рантайме) - см. README.md за объяснением, почему.
use cxx_qt_build::{CxxQtBuilder, QmlModule};

fn main() {
    CxxQtBuilder::new_qml_module(
        QmlModule::new("com.proxix.qt")
            .qml_file("qml/Main.qml")
            .qml_file("qml/EditDialog.qml"),
    )
    .file("src/cxxqt_object.rs")
    .build();
}
