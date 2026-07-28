#!/bin/bash
# Перегенерирует *_ui.py из ../proxis_main_qt.ui и ../proxis_qt.ui.
# Оба .ui определяют класс Dialog - pyside6-uic сгенерировал бы
# одинаковый Ui_Dialog в обоих файлах, что конфликтует при импорте
# как двух модулей сразу, поэтому класс переименовывается сразу после
# генерации: Ui_MainDialog (главное окно) и Ui_AddEditDialog (диалог
# добавления/редактирования прокси).
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

pyside6-uic ../proxis_main_qt.ui -o proxis_main_qt_ui.py
pyside6-uic ../proxis_qt.ui -o proxis_qt_ui.py
sed -i 's/^class Ui_Dialog(object):/class Ui_MainDialog(object):/' proxis_main_qt_ui.py
sed -i 's/^class Ui_Dialog(object):/class Ui_AddEditDialog(object):/' proxis_qt_ui.py

echo "Готово: proxis_main_qt_ui.py, proxis_qt_ui.py"
