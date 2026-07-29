#!/bin/sh
# SUDO_ASKPASS-хелпер: sudo вызывает эту программу вместо чтения пароля
# из терминала (`sudo -A ...`), когда его нет - обычная ситуация для
# GUI/TUI-приложения, запускающего sudo как дочерний процесс. Показывает
# нативный диалог ввода пароля через zenity/kdialog (что доступно) и
# печатает пароль в stdout - именно этого протокола ждёт `sudo -A`.
#
# У doas нет эквивалента -A/askpass - см. README.md, раздел про
# повышение прав, за объяснением, почему для doas нужен `permit nopass`
# в doas.conf либо запуск из настоящего терминала.
set -eu

if command -v zenity >/dev/null 2>&1; then
    exec zenity --password --title="Proxix: пароль sudo"
elif command -v kdialog >/dev/null 2>&1; then
    exec kdialog --password "Proxix: введите пароль sudo"
else
    echo "!! Не найден zenity/kdialog для запроса пароля sudo" >&2
    exit 1
fi
