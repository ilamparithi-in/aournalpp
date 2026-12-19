package dev.ilamparithi.aournalpp.ui.settings

enum class SettingsSubpage {
    MAIN,
    TOOLBAR,
    TOOLBAR_POSITION_EDITOR,
    KEYBOARD,
    INPUT,
    LENOVO_PEN,
    DISPLAY,
    SAFE_AREA_EDITOR,
    LOG_MANAGER,
    ENVIRONMENT_INFO;

    val isFullPage: Boolean
        get() = when (this) {
            LOG_MANAGER, LENOVO_PEN, ENVIRONMENT_INFO -> true
            else -> false
        }
}
