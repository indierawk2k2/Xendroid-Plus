package xendroid.compose.gamepad

/** What a controller hotkey does; [cvar] is its `[HID]` key in the config file. */
enum class HotkeyAction(val cvar: String) {
    EXIT_GAME("hotkey_exit_game"),
    IN_GAME_MENU("hotkey_menu"),
    SAVE_STATE("hotkey_save_state"),
    LOAD_STATE("hotkey_load_state"),
    PERFORMANCE_HUD("hotkey_performance_hud"),
}

/**
 * Which buttons the hotkeys use, as Android key codes (0 = none). Off while [modifier] is 0, so a
 * config without hotkeys plays exactly as before. L2 and R2 (104, 105) also match the analog
 * trigger axis, for pads that send their triggers only as an axis.
 */
data class HotkeyBindings(val modifier: Int = 0, val actions: Map<HotkeyAction, Int> = emptyMap()) {
    val enabled: Boolean get() = modifier != 0 && actions.values.any { it != 0 }

    /** The action [keyCode] runs while the modifier is held; null for the modifier itself and for unbound keys. */
    fun actionFor(keyCode: Int): HotkeyAction? =
        if (keyCode == 0 || keyCode == modifier) null
        else HotkeyAction.entries.firstOrNull { actions[it] == keyCode }

    companion object {
        const val SECTION = "HID"
        const val MODIFIER_CVAR = "hotkey_modifier"

        /** From the config's `[HID]` values ([value] gives the raw text of a key, null when unset). */
        fun read(value: (name: String) -> String?): HotkeyBindings {
            fun code(name: String): Int = value(name)?.trim()?.trim('"', '\'')?.toDoubleOrNull()?.toInt()
                ?.takeIf { it > 0 } ?: 0
            return HotkeyBindings(code(MODIFIER_CVAR), HotkeyAction.entries.associateWith { code(it.cvar) })
        }
    }
}

/**
 * Controller hotkeys: an action button pressed while the modifier is held runs an app action
 * (leave the game, open the menu, a quick save state...) instead of pressing that button in the
 * game, and its release never reaches the game either. The modifier alone still plays. Each pad
 * holds its own modifier. Pure (key codes and trigger values in, actions out), so the JVM tests
 * hold it.
 */
class Hotkeys(bindings: HotkeyBindings = HotkeyBindings()) {
    var bindings: HotkeyBindings = bindings
        set(value) { field = value; reset() }

    /** What a key press means here. */
    sealed interface Key {
        /** Not a hotkey: the key goes on as usual. */
        data object Pass : Key
        /** Part of a hotkey already handled: swallow it. */
        data object Consume : Key
        /** Run [action] and swallow the key. */
        data class Fire(val action: HotkeyAction) : Key
    }

    private val modifierHeld = HashSet<Int>()
    /** (device, key code) of action buttons held as hotkeys, by key and by trigger axis. */
    private val heldKeys = HashSet<Long>()
    private val heldAxes = HashSet<Long>()
    /** Trigger axes pressed for the game (no modifier), until they are let go. */
    private val playedAxes = HashSet<Long>()

    /**
     * A key went down on [deviceId]. [active] is false while the app's own screens own the pad
     * (menu, panels, prompts): the modifier is still tracked, but nothing fires.
     */
    fun keyDown(deviceId: Int, keyCode: Int, repeatCount: Int, active: Boolean): Key {
        val b = bindings
        if (!b.enabled) return Key.Pass
        val id = identity(deviceId, keyCode)
        if (keyCode == b.modifier) {
            modifierHeld.add(deviceId)
            return Key.Pass
        }
        if (id in heldKeys) return Key.Consume
        val action = b.actionFor(keyCode) ?: return Key.Pass
        if (!active || deviceId !in modifierHeld || repeatCount > 0) return Key.Pass
        val fresh = id !in heldAxes
        heldKeys.add(id)
        return if (fresh) Key.Fire(action) else Key.Consume
    }

    /** A key went up; true when it belonged to a hotkey and must not reach the game. */
    fun keyUp(deviceId: Int, keyCode: Int): Boolean {
        if (keyCode != 0 && keyCode == bindings.modifier) {
            modifierHeld.remove(deviceId)
            return false
        }
        return heldKeys.remove(identity(deviceId, keyCode))
    }

    /** What an analog trigger did: [fire] runs now; while [masked] the game sees the trigger released. */
    data class Trigger(val fire: HotkeyAction?, val masked: Boolean)

    /**
     * The analog trigger bound to [keyCode] (KEYCODE_BUTTON_L2 / R2) is at [value] (0..1) on [deviceId].
     * It presses past [AnalogTriggers.BUTTON_THRESHOLD] and lets go under half of it.
     */
    fun trigger(deviceId: Int, keyCode: Int, value: Float, active: Boolean): Trigger {
        val b = bindings
        val id = identity(deviceId, keyCode)
        if (!b.enabled) return NOT_HOTKEY
        val action = b.actionFor(keyCode) ?: return NOT_HOTKEY
        val released = value < AnalogTriggers.BUTTON_THRESHOLD / 2
        if (id in heldAxes) {
            if (released) heldAxes.remove(id)
            return Trigger(null, masked = true)
        }
        if (id in playedAxes) {
            // Pressed for the game before the modifier: it stays the game's until let go.
            if (released) playedAxes.remove(id)
            return Trigger(null, masked = id in heldKeys)
        }
        if (value < AnalogTriggers.BUTTON_THRESHOLD) return Trigger(null, masked = id in heldKeys)
        if (id in heldKeys) {
            // The same press already ran the action through the trigger's key.
            heldAxes.add(id)
            return Trigger(null, masked = true)
        }
        if (!active || deviceId !in modifierHeld) {
            playedAxes.add(id)
            return Trigger(null, masked = false)
        }
        heldAxes.add(id)
        return Trigger(action, masked = true)
    }

    /** Forget every held button (a new binding set, or the window lost the pad). */
    fun reset() {
        modifierHeld.clear()
        heldKeys.clear()
        heldAxes.clear()
        playedAxes.clear()
    }

    private fun identity(deviceId: Int, keyCode: Int): Long =
        (deviceId.toLong() shl 32) or (keyCode.toLong() and 0xffffffffL)

    companion object {
        private val NOT_HOTKEY = Trigger(null, masked = false)
    }
}
