package id.velx.rdp.input

import android.view.KeyEvent

data class RdpKeySpec(
    val scancode: Int,
    val extended: Boolean = false
)

enum class ExtraKey(
    val label: String,
    val scancode: Int,
    val extended: Boolean = false,
    val isModifier: Boolean = false
) {
    ESC("ESC", 0x01, false, false),
    TAB("TAB", 0x0F, false, false),
    CTRL("CTRL", 0x1D, false, true),
    ALT("ALT", 0x38, false, true),
    WIN("WIN", 0x5B, true, true),
    SHIFT("SHIFT", 0x2A, false, true),
    UP("↑", 0x48, true, false),
    DOWN("↓", 0x50, true, false),
    LEFT("←", 0x4B, true, false),
    RIGHT("→", 0x4D, true, false)
}

object RdpKeyMap {

    /**
     * Maps Android KeyEvent keyCode to standard IBM XT / RDP scancode + extended flag.
     */
    fun fromAndroidKeyCode(keyCode: Int): RdpKeySpec? = when (keyCode) {
        KeyEvent.KEYCODE_ESCAPE -> RdpKeySpec(0x01)
        KeyEvent.KEYCODE_1 -> RdpKeySpec(0x02)
        KeyEvent.KEYCODE_2 -> RdpKeySpec(0x03)
        KeyEvent.KEYCODE_3 -> RdpKeySpec(0x04)
        KeyEvent.KEYCODE_4 -> RdpKeySpec(0x05)
        KeyEvent.KEYCODE_5 -> RdpKeySpec(0x06)
        KeyEvent.KEYCODE_6 -> RdpKeySpec(0x07)
        KeyEvent.KEYCODE_7 -> RdpKeySpec(0x08)
        KeyEvent.KEYCODE_8 -> RdpKeySpec(0x09)
        KeyEvent.KEYCODE_9 -> RdpKeySpec(0x0A)
        KeyEvent.KEYCODE_0 -> RdpKeySpec(0x0B)
        KeyEvent.KEYCODE_MINUS -> RdpKeySpec(0x0C)
        KeyEvent.KEYCODE_EQUALS -> RdpKeySpec(0x0D)
        KeyEvent.KEYCODE_DEL -> RdpKeySpec(0x0E) // Backspace
        KeyEvent.KEYCODE_TAB -> RdpKeySpec(0x0F)

        KeyEvent.KEYCODE_Q -> RdpKeySpec(0x10)
        KeyEvent.KEYCODE_W -> RdpKeySpec(0x11)
        KeyEvent.KEYCODE_E -> RdpKeySpec(0x12)
        KeyEvent.KEYCODE_R -> RdpKeySpec(0x13)
        KeyEvent.KEYCODE_T -> RdpKeySpec(0x14)
        KeyEvent.KEYCODE_Y -> RdpKeySpec(0x15)
        KeyEvent.KEYCODE_U -> RdpKeySpec(0x16)
        KeyEvent.KEYCODE_I -> RdpKeySpec(0x17)
        KeyEvent.KEYCODE_O -> RdpKeySpec(0x18)
        KeyEvent.KEYCODE_P -> RdpKeySpec(0x19)
        KeyEvent.KEYCODE_LEFT_BRACKET -> RdpKeySpec(0x1A)
        KeyEvent.KEYCODE_RIGHT_BRACKET -> RdpKeySpec(0x1B)
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> RdpKeySpec(0x1C)
        KeyEvent.KEYCODE_CTRL_LEFT -> RdpKeySpec(0x1D)
        KeyEvent.KEYCODE_CTRL_RIGHT -> RdpKeySpec(0x1D, extended = true)

        KeyEvent.KEYCODE_A -> RdpKeySpec(0x1E)
        KeyEvent.KEYCODE_S -> RdpKeySpec(0x1F)
        KeyEvent.KEYCODE_D -> RdpKeySpec(0x20)
        KeyEvent.KEYCODE_F -> RdpKeySpec(0x21)
        KeyEvent.KEYCODE_G -> RdpKeySpec(0x22)
        KeyEvent.KEYCODE_H -> RdpKeySpec(0x23)
        KeyEvent.KEYCODE_J -> RdpKeySpec(0x24)
        KeyEvent.KEYCODE_K -> RdpKeySpec(0x25)
        KeyEvent.KEYCODE_L -> RdpKeySpec(0x26)
        KeyEvent.KEYCODE_SEMICOLON -> RdpKeySpec(0x27)
        KeyEvent.KEYCODE_APOSTROPHE -> RdpKeySpec(0x28)
        KeyEvent.KEYCODE_GRAVE -> RdpKeySpec(0x29)
        KeyEvent.KEYCODE_SHIFT_LEFT -> RdpKeySpec(0x2A)
        KeyEvent.KEYCODE_BACKSLASH -> RdpKeySpec(0x2B)

        KeyEvent.KEYCODE_Z -> RdpKeySpec(0x2C)
        KeyEvent.KEYCODE_X -> RdpKeySpec(0x2D)
        KeyEvent.KEYCODE_C -> RdpKeySpec(0x2E)
        KeyEvent.KEYCODE_V -> RdpKeySpec(0x2F)
        KeyEvent.KEYCODE_B -> RdpKeySpec(0x30)
        KeyEvent.KEYCODE_N -> RdpKeySpec(0x31)
        KeyEvent.KEYCODE_M -> RdpKeySpec(0x32)
        KeyEvent.KEYCODE_COMMA -> RdpKeySpec(0x33)
        KeyEvent.KEYCODE_PERIOD -> RdpKeySpec(0x34)
        KeyEvent.KEYCODE_SLASH -> RdpKeySpec(0x35)
        KeyEvent.KEYCODE_SHIFT_RIGHT -> RdpKeySpec(0x36)
        KeyEvent.KEYCODE_ALT_LEFT -> RdpKeySpec(0x38)
        KeyEvent.KEYCODE_ALT_RIGHT -> RdpKeySpec(0x38, extended = true)
        KeyEvent.KEYCODE_SPACE -> RdpKeySpec(0x39)
        KeyEvent.KEYCODE_CAPS_LOCK -> RdpKeySpec(0x3A)

        KeyEvent.KEYCODE_F1 -> RdpKeySpec(0x3B)
        KeyEvent.KEYCODE_F2 -> RdpKeySpec(0x3C)
        KeyEvent.KEYCODE_F3 -> RdpKeySpec(0x3D)
        KeyEvent.KEYCODE_F4 -> RdpKeySpec(0x3E)
        KeyEvent.KEYCODE_F5 -> RdpKeySpec(0x3F)
        KeyEvent.KEYCODE_F6 -> RdpKeySpec(0x40)
        KeyEvent.KEYCODE_F7 -> RdpKeySpec(0x41)
        KeyEvent.KEYCODE_F8 -> RdpKeySpec(0x42)
        KeyEvent.KEYCODE_F9 -> RdpKeySpec(0x43)
        KeyEvent.KEYCODE_F10 -> RdpKeySpec(0x44)
        KeyEvent.KEYCODE_F11 -> RdpKeySpec(0x57)
        KeyEvent.KEYCODE_F12 -> RdpKeySpec(0x58)

        KeyEvent.KEYCODE_MOVE_HOME -> RdpKeySpec(0x47, extended = true)
        KeyEvent.KEYCODE_DPAD_UP -> RdpKeySpec(0x48, extended = true)
        KeyEvent.KEYCODE_PAGE_UP -> RdpKeySpec(0x49, extended = true)
        KeyEvent.KEYCODE_DPAD_LEFT -> RdpKeySpec(0x4B, extended = true)
        KeyEvent.KEYCODE_DPAD_RIGHT -> RdpKeySpec(0x4D, extended = true)
        KeyEvent.KEYCODE_MOVE_END -> RdpKeySpec(0x4F, extended = true)
        KeyEvent.KEYCODE_DPAD_DOWN -> RdpKeySpec(0x50, extended = true)
        KeyEvent.KEYCODE_PAGE_DOWN -> RdpKeySpec(0x51, extended = true)
        KeyEvent.KEYCODE_INSERT -> RdpKeySpec(0x52, extended = true)
        KeyEvent.KEYCODE_FORWARD_DEL -> RdpKeySpec(0x53, extended = true)
        KeyEvent.KEYCODE_META_LEFT -> RdpKeySpec(0x5B, extended = true)
        KeyEvent.KEYCODE_META_RIGHT -> RdpKeySpec(0x5C, extended = true)
        else -> null
    }

    /**
     * Maps ASCII letters/digits to scancode when sticky modifiers (CTRL/ALT/WIN) are active,
     * so e.g. sticky CTRL + typing 'c' on Android IME properly triggers Ctrl+C on Windows/Linux!
     */
    fun scancodeForAsciiWithModifier(ch: Char): RdpKeySpec? = when (ch.lowercaseChar()) {
        'a' -> RdpKeySpec(0x1E)
        'b' -> RdpKeySpec(0x30)
        'c' -> RdpKeySpec(0x2E)
        'd' -> RdpKeySpec(0x20)
        'e' -> RdpKeySpec(0x12)
        'f' -> RdpKeySpec(0x21)
        'g' -> RdpKeySpec(0x22)
        'h' -> RdpKeySpec(0x23)
        'i' -> RdpKeySpec(0x17)
        'j' -> RdpKeySpec(0x24)
        'k' -> RdpKeySpec(0x25)
        'l' -> RdpKeySpec(0x26)
        'm' -> RdpKeySpec(0x32)
        'n' -> RdpKeySpec(0x31)
        'o' -> RdpKeySpec(0x18)
        'p' -> RdpKeySpec(0x19)
        'q' -> RdpKeySpec(0x10)
        'r' -> RdpKeySpec(0x13)
        's' -> RdpKeySpec(0x1F)
        't' -> RdpKeySpec(0x14)
        'u' -> RdpKeySpec(0x16)
        'v' -> RdpKeySpec(0x2F)
        'w' -> RdpKeySpec(0x11)
        'x' -> RdpKeySpec(0x2D)
        'y' -> RdpKeySpec(0x15)
        'z' -> RdpKeySpec(0x2C)
        '1' -> RdpKeySpec(0x02)
        '2' -> RdpKeySpec(0x03)
        '3' -> RdpKeySpec(0x04)
        '4' -> RdpKeySpec(0x05)
        '5' -> RdpKeySpec(0x06)
        '6' -> RdpKeySpec(0x07)
        '7' -> RdpKeySpec(0x08)
        '8' -> RdpKeySpec(0x09)
        '9' -> RdpKeySpec(0x0A)
        '0' -> RdpKeySpec(0x0B)
        ' ' -> RdpKeySpec(0x39)
        else -> null
    }
}
