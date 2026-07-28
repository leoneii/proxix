# -*- coding: utf-8 -*-

################################################################################
## Form generated from reading UI file 'proxis_qt.ui'
##
## Created by: Qt User Interface Compiler version 6.11.1
##
## WARNING! All changes made in this file will be lost when recompiling UI file!
################################################################################

from PySide6.QtCore import (QCoreApplication, QDate, QDateTime, QLocale,
    QMetaObject, QObject, QPoint, QRect,
    QSize, QTime, QUrl, Qt)
from PySide6.QtGui import (QBrush, QColor, QConicalGradient, QCursor,
    QFont, QFontDatabase, QGradient, QIcon,
    QImage, QKeySequence, QLinearGradient, QPainter,
    QPalette, QPixmap, QRadialGradient, QTransform)
from PySide6.QtWidgets import (QApplication, QCheckBox, QDialog, QFormLayout,
    QGridLayout, QGroupBox, QLabel, QLineEdit,
    QPushButton, QRadioButton, QSizePolicy, QVBoxLayout,
    QWidget)

class Ui_AddEditDialog(object):
    def setupUi(self, Dialog):
        if not Dialog.objectName():
            Dialog.setObjectName(u"Dialog")
        Dialog.resize(916, 172)
        self.gridLayout = QGridLayout(Dialog)
        self.gridLayout.setObjectName(u"gridLayout")
        self.groupBox_4 = QGroupBox(Dialog)
        self.groupBox_4.setObjectName(u"groupBox_4")
        self.verticalLayout_3 = QVBoxLayout(self.groupBox_4)
        self.verticalLayout_3.setObjectName(u"verticalLayout_3")
        self.radioButton = QRadioButton(self.groupBox_4)
        self.radioButton.setObjectName(u"radioButton")

        self.verticalLayout_3.addWidget(self.radioButton)

        self.radioButton_2 = QRadioButton(self.groupBox_4)
        self.radioButton_2.setObjectName(u"radioButton_2")

        self.verticalLayout_3.addWidget(self.radioButton_2)


        self.gridLayout.addWidget(self.groupBox_4, 0, 3, 1, 1)

        self.groupBox_3 = QGroupBox(Dialog)
        self.groupBox_3.setObjectName(u"groupBox_3")
        self.formLayout = QFormLayout(self.groupBox_3)
        self.formLayout.setObjectName(u"formLayout")
        self.label = QLabel(self.groupBox_3)
        self.label.setObjectName(u"label")

        self.formLayout.setWidget(0, QFormLayout.ItemRole.LabelRole, self.label)

        self.lineEdit_ipProxy = QLineEdit(self.groupBox_3)
        self.lineEdit_ipProxy.setObjectName(u"lineEdit_ipProxy")

        self.formLayout.setWidget(0, QFormLayout.ItemRole.FieldRole, self.lineEdit_ipProxy)

        self.label_2 = QLabel(self.groupBox_3)
        self.label_2.setObjectName(u"label_2")

        self.formLayout.setWidget(1, QFormLayout.ItemRole.LabelRole, self.label_2)

        self.lineEdit_portProxy = QLineEdit(self.groupBox_3)
        self.lineEdit_portProxy.setObjectName(u"lineEdit_portProxy")

        self.formLayout.setWidget(1, QFormLayout.ItemRole.FieldRole, self.lineEdit_portProxy)


        self.gridLayout.addWidget(self.groupBox_3, 0, 4, 1, 1)

        self.groupBox = QGroupBox(Dialog)
        self.groupBox.setObjectName(u"groupBox")
        self.verticalLayout = QVBoxLayout(self.groupBox)
        self.verticalLayout.setObjectName(u"verticalLayout")
        self.radioButton_doas = QRadioButton(self.groupBox)
        self.radioButton_doas.setObjectName(u"radioButton_doas")

        self.verticalLayout.addWidget(self.radioButton_doas)

        self.radioButton_sudo = QRadioButton(self.groupBox)
        self.radioButton_sudo.setObjectName(u"radioButton_sudo")

        self.verticalLayout.addWidget(self.radioButton_sudo)

        self.radioButton_root = QRadioButton(self.groupBox)
        self.radioButton_root.setObjectName(u"radioButton_root")

        self.verticalLayout.addWidget(self.radioButton_root)


        self.gridLayout.addWidget(self.groupBox, 0, 0, 1, 1)

        self.groupBox_2 = QGroupBox(Dialog)
        self.groupBox_2.setObjectName(u"groupBox_2")
        self.verticalLayout_2 = QVBoxLayout(self.groupBox_2)
        self.verticalLayout_2.setObjectName(u"verticalLayout_2")
        self.radioButton_tun = QRadioButton(self.groupBox_2)
        self.radioButton_tun.setObjectName(u"radioButton_tun")

        self.verticalLayout_2.addWidget(self.radioButton_tun)

        self.radioButton_tap = QRadioButton(self.groupBox_2)
        self.radioButton_tap.setObjectName(u"radioButton_tap")

        self.verticalLayout_2.addWidget(self.radioButton_tap)


        self.gridLayout.addWidget(self.groupBox_2, 0, 2, 1, 1)

        self.checkBox_localProxy = QCheckBox(Dialog)
        self.checkBox_localProxy.setObjectName(u"checkBox_localProxy")

        self.gridLayout.addWidget(self.checkBox_localProxy, 3, 0, 1, 1)

        self.pushButton_cancel = QPushButton(Dialog)
        self.pushButton_cancel.setObjectName(u"pushButton_cancel")

        self.gridLayout.addWidget(self.pushButton_cancel, 3, 3, 1, 1)

        self.groupBox_5 = QGroupBox(Dialog)
        self.groupBox_5.setObjectName(u"groupBox_5")
        self.gridLayout_2 = QGridLayout(self.groupBox_5)
        self.gridLayout_2.setObjectName(u"gridLayout_2")
        self.radioButton_tun2proxy = QRadioButton(self.groupBox_5)
        self.radioButton_tun2proxy.setObjectName(u"radioButton_tun2proxy")

        self.gridLayout_2.addWidget(self.radioButton_tun2proxy, 0, 0, 1, 1)

        self.checkBox_sysT2p = QCheckBox(self.groupBox_5)
        self.checkBox_sysT2p.setObjectName(u"checkBox_sysT2p")

        self.gridLayout_2.addWidget(self.checkBox_sysT2p, 0, 1, 1, 1)

        self.radioButton_tun2socks = QRadioButton(self.groupBox_5)
        self.radioButton_tun2socks.setObjectName(u"radioButton_tun2socks")

        self.gridLayout_2.addWidget(self.radioButton_tun2socks, 1, 0, 1, 1)

        self.checkBox_sysT2s = QCheckBox(self.groupBox_5)
        self.checkBox_sysT2s.setObjectName(u"checkBox_sysT2s")

        self.gridLayout_2.addWidget(self.checkBox_sysT2s, 1, 1, 1, 1)


        self.gridLayout.addWidget(self.groupBox_5, 0, 1, 1, 1)

        self.pushButton_save = QPushButton(Dialog)
        self.pushButton_save.setObjectName(u"pushButton_save")

        self.gridLayout.addWidget(self.pushButton_save, 3, 4, 1, 1)


        self.retranslateUi(Dialog)

        QMetaObject.connectSlotsByName(Dialog)
    # setupUi

    def retranslateUi(self, Dialog):
        Dialog.setWindowTitle(QCoreApplication.translate("Dialog", u"Dialog", None))
        self.groupBox_4.setTitle(QCoreApplication.translate("Dialog", u"\u0422\u0438\u043f \u043f\u0440\u043e\u043a\u0441\u0438", None))
        self.radioButton.setText(QCoreApplication.translate("Dialog", u"SOCKS 5", None))
        self.radioButton_2.setText(QCoreApplication.translate("Dialog", u"HTTP/S", None))
        self.groupBox_3.setTitle(QCoreApplication.translate("Dialog", u"\u0410\u0434\u0440\u0435\u0441 \u043f\u0440\u043e\u043a\u0441\u0438", None))
        self.label.setText(QCoreApplication.translate("Dialog", u"IP \u0430\u0434\u0440\u0435\u0441 \u043f\u0440\u043e\u043a\u0441\u0438", None))
        self.label_2.setText(QCoreApplication.translate("Dialog", u"\u041f\u043e\u0440\u0442", None))
        self.groupBox.setTitle(QCoreApplication.translate("Dialog", u"\u0418\u043d\u0441\u0442\u0440\u0443\u043c\u0435\u043d\u0442 \u043f\u043e\u0432\u044b\u0448\u0435\u043d\u0438\u044f \u043f\u0440\u0430\u0432", None))
        self.radioButton_doas.setText(QCoreApplication.translate("Dialog", u"doas", None))
        self.radioButton_sudo.setText(QCoreApplication.translate("Dialog", u"sudo", None))
        self.radioButton_root.setText(QCoreApplication.translate("Dialog", u"i'm root )", None))
        self.groupBox_2.setTitle(QCoreApplication.translate("Dialog", u"\u0418\u043d\u0442\u0435\u0440\u0444\u0435\u0439\u0441", None))
        self.radioButton_tun.setText(QCoreApplication.translate("Dialog", u"TUN", None))
        self.radioButton_tap.setText(QCoreApplication.translate("Dialog", u"TAP", None))
        self.checkBox_localProxy.setText(QCoreApplication.translate("Dialog", u"\u041b\u043e\u043a\u0430\u043b\u044c\u043d\u044b\u0439 \u043f\u0440\u043e\u043a\u0441\u0438", None))
        self.pushButton_cancel.setText(QCoreApplication.translate("Dialog", u"\u041e\u0442\u043c\u0435\u043d\u0430", None))
        self.groupBox_5.setTitle(QCoreApplication.translate("Dialog", u"\u0423\u0442\u0438\u043b\u0438\u0442\u0430 \u0442\u0443\u043d\u043d\u0435\u043b\u0438\u0440\u043e\u0432\u0430\u043d\u0438\u044f ", None))
        self.radioButton_tun2proxy.setText(QCoreApplication.translate("Dialog", u"tun2proxy", None))
        self.checkBox_sysT2p.setText(QCoreApplication.translate("Dialog", u"\u0421\u0438\u0441\u0442\u0435\u043c\u043d\u044b\u0439 t2p", None))
        self.radioButton_tun2socks.setText(QCoreApplication.translate("Dialog", u"tun2socks", None))
        self.checkBox_sysT2s.setText(QCoreApplication.translate("Dialog", u"\u0421\u0438\u0441\u0442\u0435\u043c\u043d\u044b\u0439 t2s", None))
        self.pushButton_save.setText(QCoreApplication.translate("Dialog", u"\u0421\u043e\u0445\u0440\u0430\u043d\u0438\u0442\u044c", None))
    # retranslateUi

