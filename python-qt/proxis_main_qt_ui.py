# -*- coding: utf-8 -*-

################################################################################
## Form generated from reading UI file 'proxis_main_qt.ui'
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
from PySide6.QtWidgets import (QApplication, QDialog, QFrame, QGridLayout,
    QHBoxLayout, QListView, QPushButton, QSizePolicy,
    QTextEdit, QToolButton, QWidget)

class Ui_MainDialog(object):
    def setupUi(self, Dialog):
        if not Dialog.objectName():
            Dialog.setObjectName(u"Dialog")
        Dialog.resize(414, 458)
        self.gridLayout = QGridLayout(Dialog)
        self.gridLayout.setObjectName(u"gridLayout")
        self.pushButton_quit = QPushButton(Dialog)
        self.pushButton_quit.setObjectName(u"pushButton_quit")

        self.gridLayout.addWidget(self.pushButton_quit, 2, 1, 1, 1)

        self.frame = QFrame(Dialog)
        self.frame.setObjectName(u"frame")
        self.frame.setFrameShape(QFrame.Shape.Box)
        self.frame.setFrameShadow(QFrame.Shadow.Raised)
        self.horizontalLayout = QHBoxLayout(self.frame)
        self.horizontalLayout.setObjectName(u"horizontalLayout")
        self.pushButton_addProxy = QPushButton(self.frame)
        self.pushButton_addProxy.setObjectName(u"pushButton_addProxy")

        self.horizontalLayout.addWidget(self.pushButton_addProxy)

        self.toolButton_editProxy = QToolButton(self.frame)
        self.toolButton_editProxy.setObjectName(u"toolButton_editProxy")

        self.horizontalLayout.addWidget(self.toolButton_editProxy)

        self.pushButton_delProxy = QPushButton(self.frame)
        self.pushButton_delProxy.setObjectName(u"pushButton_delProxy")

        self.horizontalLayout.addWidget(self.pushButton_delProxy)


        self.gridLayout.addWidget(self.frame, 2, 0, 1, 1)

        self.textEdi_output = QTextEdit(Dialog)
        self.textEdi_output.setObjectName(u"textEdi_output")

        self.gridLayout.addWidget(self.textEdi_output, 3, 0, 1, 2)

        self.listView_listProxyes = QListView(Dialog)
        self.listView_listProxyes.setObjectName(u"listView_listProxyes")

        self.gridLayout.addWidget(self.listView_listProxyes, 0, 0, 1, 1)

        self.toolButton_connect = QToolButton(Dialog)
        self.toolButton_connect.setObjectName(u"toolButton_connect")
        sizePolicy = QSizePolicy(QSizePolicy.Policy.Expanding, QSizePolicy.Policy.Expanding)
        sizePolicy.setHorizontalStretch(0)
        sizePolicy.setVerticalStretch(0)
        sizePolicy.setHeightForWidth(self.toolButton_connect.sizePolicy().hasHeightForWidth())
        self.toolButton_connect.setSizePolicy(sizePolicy)

        self.gridLayout.addWidget(self.toolButton_connect, 0, 1, 1, 1)


        self.retranslateUi(Dialog)

        QMetaObject.connectSlotsByName(Dialog)
    # setupUi

    def retranslateUi(self, Dialog):
        Dialog.setWindowTitle(QCoreApplication.translate("Dialog", u"Dialog", None))
        self.pushButton_quit.setText(QCoreApplication.translate("Dialog", u"\u0412\u044b\u0445\u043e\u0434", None))
        self.pushButton_addProxy.setText(QCoreApplication.translate("Dialog", u"\u0414\u043e\u0431\u0430\u0432\u0438\u0442\u044c", None))
        self.toolButton_editProxy.setText(QCoreApplication.translate("Dialog", u"\u0420\u0435\u0434\u0430\u043a\u0442\u0438\u0440\u043e\u0432\u0430\u0442\u044c", None))
        self.pushButton_delProxy.setText(QCoreApplication.translate("Dialog", u"\u0423\u0434\u0430\u043b\u0438\u0442\u044c", None))
        self.toolButton_connect.setText(QCoreApplication.translate("Dialog", u"...", None))
    # retranslateUi

