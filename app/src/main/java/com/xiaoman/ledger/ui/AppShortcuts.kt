package com.xiaoman.ledger.ui

/** 桌面长按图标的静态快捷方式（定义见 res/xml/shortcuts.xml） */
object AppShortcuts {
    const val ACTION_NEW_EXPENSE = "com.xiaoman.ledger.action.NEW_EXPENSE"
    const val ACTION_TODAY_BRIEF = "com.xiaoman.ledger.action.TODAY_BRIEF"

    /** 只接受本应用自定义的快捷方式动作，其余返回 null */
    fun actionOf(action: String?): String? = when (action) {
        ACTION_NEW_EXPENSE, ACTION_TODAY_BRIEF -> action
        else -> null
    }
}
