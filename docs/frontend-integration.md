# Launching XenDroid from emulation frontends (ES-DE, Daijishō, ...)

XenDroid's emulator activity is exported and boots a game directly from a launch
intent, the same way Dolphin/PPSSPP standalone integrations work. No XenDroid UI
is involved; when the game exits, the emulator process ends and control returns
to the frontend.

## Intent surface

- **Component**: `xendroid.compose/xendroid.compose.EmulatorHostActivity`
- **Action**: `xendroid.intent.action.xendroid` (or `android.intent.action.VIEW`)
- **Game selection**, first match wins:
  1. string extra `game_uri` — absolute path, `file://`, or `content://`
  2. string extra `AutoStartFile` — same formats (the Dolphin convention,
     so Dolphin-style frontend templates can be copied verbatim)
  3. the intent **data URI** (`file://`, `content://`, or a bare path)

`content://` URIs are resolved to a real path where possible
(documents-provider IDs, provider-embedded paths, MediaStore lookup) with an
open-fd passthrough as last resort. **Prefer sending a plain absolute path** —
XenDroid runs in All Files Access real-path mode, so raw paths are the native
format and work for ISO/ZAR/XEX alike.

Command-line test:

```sh
adb shell am start -n xendroid.compose/.EmulatorHostActivity \
  -a xendroid.intent.action.xendroid \
  --es game_uri '/storage/emulated/0/ROMs/xbox360/Game.iso'
```

## ES-DE

ES-DE has no built-in Xbox 360 system on Android, so add a custom system.
Files live in `ES-DE/custom_systems/` on the device.

`es_find_rules.xml`:

```xml
<?xml version="1.0"?>
<ruleList>
  <emulator name="XENDROID">
    <rule type="androidpackage">
      <entry>xendroid.compose/xendroid.compose.EmulatorHostActivity</entry>
    </rule>
  </emulator>
</ruleList>
```

`es_systems.xml`:

```xml
<?xml version="1.0"?>
<systemList>
  <system>
    <name>xbox360</name>
    <fullname>Microsoft Xbox 360</fullname>
    <path>%ROMPATH%/xbox360</path>
    <extension>.iso .ISO .zar .ZAR .xex .XEX</extension>
    <command label="XenDroid (Standalone)">%EMULATOR_XENDROID% %ACTIVITY_CLEAR_TASK% %ACTION%=xendroid.intent.action.xendroid %EXTRA_game_uri%=%ROMRAW%</command>
    <platform>xbox360</platform>
    <theme>xbox360</theme>
  </system>
</systemList>
```

`%ROMRAW%` passes the unescaped absolute path (XenDroid's native format). A
SAF-style variant also works thanks to the content resolver:
`%EXTRA_AutoStartFile%=%ROMSAF%`.

## Daijishō / Beacon

Create a custom player with:

- Package: `xendroid.compose`
- Class/Component: `xendroid.compose.EmulatorHostActivity`
- Action: `xendroid.intent.action.xendroid`
- Extra (string): `game_uri` = `{file.path}` (Daijishō) / the raw path variable
  of the frontend

## Notes for frontend maintainers

- The activity is `singleTask` in its own `:emu` process; the process exits
  when the game closes, so back-to-back launches always cold-boot cleanly.
- One game per process; sending a second launch intent while a game is running
  routes to the existing session (it does not switch games).
- Supported formats: `.iso` (XGD), `.zar`, `.xex`, and STFS containers.

## Controller hotkeys

Handhelds without a Guide button (or a setup tool that wants the same combos in
every emulator) can bind hotkeys: hold a **hotkey button** and press an action
button. The action runs instead of the button reaching the game; the hotkey
button alone still reaches the game. Hotkeys are off until a hotkey button is
set, and they only fire over the game (not over the in-game menu, the save
states panel, the editors or a game's prompt).

They live in Settings > Hotkeys (Advanced level), stored as `[HID]` keys of the
global config, which the app keeps in its external files folder, so a frontend
or setup tool can pre-seed them over `adb` like any other setting:

`/sdcard/Android/data/<package>/files/compose/xenia-canary.config.toml`

Values are Android key codes, `0` = none. The game screen reads them when a game
starts (global file only: per-game config files do not change hotkeys).

| Key | Action (same path as the in-game menu) |
|---|---|
| `hotkey_modifier` | the hotkey button; `0` turns every hotkey off |
| `hotkey_exit_game` | leave the game (Quit, without the confirmation) |
| `hotkey_menu` | open the in-game menu (as Guide) |
| `hotkey_save_state` | save a state to the Save states panel's Quick slot |
| `hotkey_load_state` | load the Quick slot |
| `hotkey_performance_hud` | show or hide the performance HUD |

Common key codes: A 96, B 97, X 99, Y 100, LB/L1 102, RB/R1 103, LT/L2 104,
RT/R2 105, L3 106, R3 107, Start 108, Back/Select 109, D-pad up/down/left/right
19/20/21/22. LT/L2 (104) and RT/R2 (105) also match the analog trigger axis
(`AXIS_LTRIGGER`/`AXIS_BRAKE`, `AXIS_RTRIGGER`/`AXIS_GAS`): a pad that sends its
triggers only as an axis fires the hotkey when the trigger passes half travel,
and a pad that sends key and axis fires it once. While held for a hotkey, the
trigger reads as released to the game.

Example, the RetroArch-style Select combos (Select+A leaves the game, Select+Y
opens the menu, Select+R1 / Select+L1 quick save / quick load, Select+X the
performance HUD; Select+R2 is left free, since the app has no fast-forward):

```toml
[HID]
hotkey_modifier = 109          # Back / Select
hotkey_exit_game = 96          # A
hotkey_menu = 100              # Y
hotkey_save_state = 103        # RB / R1
hotkey_load_state = 102        # LB / L1
hotkey_performance_hud = 99    # X
```

Binding an action to R2 instead would be `hotkey_performance_hud = 105`, which
also covers an analog-only right trigger. Edit the file with the app closed and
keep the rest of it: add the keys to the existing `[HID]` table (TOML allows one
table per name) rather than appending a second `[HID]` header. Save states need
the native 1x resolution scale; at other scales the save hotkey shows the same
message as the panel.
