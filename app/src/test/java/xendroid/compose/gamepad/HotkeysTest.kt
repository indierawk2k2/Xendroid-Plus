package xendroid.compose.gamepad

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xendroid.compose.gamepad.Hotkeys.Key

class HotkeysTest {
    private val select = KeyEvent.KEYCODE_BUTTON_SELECT
    private val a = KeyEvent.KEYCODE_BUTTON_A
    private val r2 = KeyEvent.KEYCODE_BUTTON_R2
    private val pad = 7

    private val selectCombos = HotkeyBindings(
        modifier = select,
        actions = mapOf(
            HotkeyAction.EXIT_GAME to a,
            HotkeyAction.IN_GAME_MENU to KeyEvent.KEYCODE_BUTTON_Y,
            HotkeyAction.SAVE_STATE to KeyEvent.KEYCODE_BUTTON_R1,
            HotkeyAction.LOAD_STATE to KeyEvent.KEYCODE_BUTTON_L1,
            HotkeyAction.PERFORMANCE_HUD to r2,
        ),
    )

    @Test fun noModifierMeansOff() {
        val keys = Hotkeys(selectCombos.copy(modifier = 0))
        assertFalse(keys.bindings.enabled)
        assertEquals(Key.Pass, keys.keyDown(pad, select, 0, active = true))
        assertEquals(Key.Pass, keys.keyDown(pad, a, 0, active = true))
        assertFalse(keys.keyUp(pad, a))
        assertEquals(Hotkeys.Trigger(null, masked = false), keys.trigger(pad, r2, 1f, active = true))
    }

    @Test fun modifierAlonePlaysAndActionButtonsPlayWithoutIt() {
        val keys = Hotkeys(selectCombos)
        assertEquals(Key.Pass, keys.keyDown(pad, a, 0, active = true))
        assertFalse(keys.keyUp(pad, a))
        assertEquals(Key.Pass, keys.keyDown(pad, select, 0, active = true))
        assertFalse(keys.keyUp(pad, select))
    }

    @Test fun modifierPlusButtonFiresOnceAndSwallowsTheButton() {
        val keys = Hotkeys(selectCombos)
        assertEquals(Key.Pass, keys.keyDown(pad, select, 0, active = true))
        assertEquals(Key.Fire(HotkeyAction.EXIT_GAME), keys.keyDown(pad, a, 0, active = true))
        assertEquals(Key.Consume, keys.keyDown(pad, a, 1, active = true))          // key repeat
        assertFalse(keys.keyUp(pad, select))                                     // modifier let go first
        assertTrue(keys.keyUp(pad, a))                                           // release still swallowed
        assertFalse(keys.keyUp(pad, a))
        // Next press of A without the modifier plays.
        assertEquals(Key.Pass, keys.keyDown(pad, a, 0, active = true))
    }

    @Test fun buttonHeldBeforeTheModifierStaysTheGames() {
        val keys = Hotkeys(selectCombos)
        assertEquals(Key.Pass, keys.keyDown(pad, a, 0, active = true))
        assertEquals(Key.Pass, keys.keyDown(pad, select, 0, active = true))
        assertEquals(Key.Pass, keys.keyDown(pad, a, 3, active = true))
        assertFalse(keys.keyUp(pad, a))
    }

    @Test fun nothingFiresWhileTheAppOwnsThePad() {
        val keys = Hotkeys(selectCombos)
        keys.keyDown(pad, select, 0, active = false)
        assertEquals(Key.Pass, keys.keyDown(pad, a, 0, active = false))
        assertFalse(keys.keyUp(pad, a))
        // The modifier was tracked: back in the game the combo works.
        assertEquals(Key.Fire(HotkeyAction.EXIT_GAME), keys.keyDown(pad, a, 0, active = true))
    }

    @Test fun eachPadHoldsItsOwnModifier() {
        val keys = Hotkeys(selectCombos)
        keys.keyDown(pad, select, 0, active = true)
        assertEquals(Key.Pass, keys.keyDown(pad + 1, a, 0, active = true))
        assertEquals(Key.Fire(HotkeyAction.EXIT_GAME), keys.keyDown(pad, a, 0, active = true))
    }

    @Test fun analogTriggerFiresOnItsRisingEdgeAndStaysMaskedUntilLetGo() {
        val keys = Hotkeys(selectCombos)
        keys.keyDown(pad, select, 0, active = true)
        assertEquals(Hotkeys.Trigger(null, masked = false), keys.trigger(pad, r2, 0.3f, active = true))
        assertEquals(Hotkeys.Trigger(HotkeyAction.PERFORMANCE_HUD, masked = true), keys.trigger(pad, r2, 0.8f, active = true))
        assertEquals(Hotkeys.Trigger(null, masked = true), keys.trigger(pad, r2, 1f, active = true))
        keys.keyUp(pad, select)
        assertEquals(Hotkeys.Trigger(null, masked = true), keys.trigger(pad, r2, 0.4f, active = true))   // hysteresis
        assertEquals(Hotkeys.Trigger(null, masked = true), keys.trigger(pad, r2, 0.1f, active = true))   // let go
        assertEquals(Hotkeys.Trigger(null, masked = false), keys.trigger(pad, r2, 0.9f, active = true))  // plays again
    }

    @Test fun triggerSentAsKeyAndAxisRunsTheActionOnce() {
        val keys = Hotkeys(selectCombos)
        keys.keyDown(pad, select, 0, active = true)
        assertEquals(Key.Fire(HotkeyAction.PERFORMANCE_HUD), keys.keyDown(pad, r2, 0, active = true))
        assertEquals(Hotkeys.Trigger(null, masked = true), keys.trigger(pad, r2, 1f, active = true))
        assertTrue(keys.keyUp(pad, r2))
        assertEquals(Hotkeys.Trigger(null, masked = true), keys.trigger(pad, r2, 0f, active = true))
        // Axis first, then the key of the same press.
        assertEquals(HotkeyAction.PERFORMANCE_HUD, keys.trigger(pad, r2, 1f, active = true).fire)
        assertEquals(Key.Consume, keys.keyDown(pad, r2, 0, active = true))
        assertTrue(keys.keyUp(pad, r2))
    }

    @Test fun triggerPressedBeforeTheModifierDoesNotFireMidPress() {
        val keys = Hotkeys(selectCombos)
        assertEquals(Hotkeys.Trigger(null, masked = false), keys.trigger(pad, r2, 1f, active = true))
        keys.keyDown(pad, select, 0, active = true)
        assertEquals(Hotkeys.Trigger(null, masked = false), keys.trigger(pad, r2, 1f, active = true))
        keys.trigger(pad, r2, 0f, active = true)
        assertEquals(HotkeyAction.PERFORMANCE_HUD, keys.trigger(pad, r2, 1f, active = true).fire)
    }

    @Test fun bindingsReadFromConfigValues() {
        val config = mapOf(
            "hotkey_modifier" to "109", "hotkey_exit_game" to "96", "hotkey_menu" to "100",
            "hotkey_save_state" to "103", "hotkey_load_state" to "102", "hotkey_performance_hud" to "99",
        )
        val b = HotkeyBindings.read { config[it] }
        assertEquals(select, b.modifier)
        assertEquals(HotkeyAction.EXIT_GAME, b.actionFor(96))
        assertEquals(HotkeyAction.IN_GAME_MENU, b.actionFor(100))
        assertEquals(HotkeyAction.SAVE_STATE, b.actionFor(103))
        assertEquals(HotkeyAction.LOAD_STATE, b.actionFor(102))
        assertEquals(HotkeyAction.PERFORMANCE_HUD, b.actionFor(99))
        assertNull(b.actionFor(109))
        assertNull(b.actionFor(0))
        assertTrue(b.enabled)
        // Unset, empty, junk and negative values read as none; a value round-tripped as a double still reads.
        val odd = HotkeyBindings.read { mapOf("hotkey_modifier" to "109.0", "hotkey_menu" to "x", "hotkey_exit_game" to "-4")[it] }
        assertEquals(109, odd.modifier)
        assertFalse(odd.enabled)
        assertEquals(HotkeyBindings(), HotkeyBindings.read { null }.copy(actions = emptyMap()))
    }
}
