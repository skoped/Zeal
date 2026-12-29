# Floating side control bar

While a guest instance is running, `VMDisplayScreen` shows a floating side control bar
over the guest display (`ui/components/SideControlBar.kt`). It is modelled on the
Andarium / Kernarium Side Keys bar.

## Behaviour

- A small rounded tab sits on the left or right screen edge. Drag it up or down to
  move it. The position is stored as a fraction (`0` = top, `1` = bottom) and is
  clamped.
- Tap the tab to open the bar. The button panel slides out of that edge and fades in
  with a spring animation (`Animatable.animateTo` with
  `spring(DampingRatioMediumBouncy, StiffnessMediumLow)`), not a linear tween.
- Tap the tab again to collapse it. The panel hides and the tab stays as the only
  touch target. The full-screen overlay around the tab and panel has no pointer
  handler, so guest taps pass through to the display.
- The open panel has buttons: Power, Volume up, Volume down, Back, Home, Recents,
  Zeal settings (opens the Zeal Settings screen; the guest keeps running) and Edge
  (moves the tab and panel to the other screen edge).
- Expanded/collapsed state, tab position and edge are saved in DataStore
  (`AppPreferences.sideBar`, key `side_control_bar`) as one string
  `expanded:position:edge` (for example `1:0.2500:left`). Old two-part values
  (`expanded:position`) still load and stay on the right edge. `SideBarState.encode()`
  and `SideBarState.decode()` are pure functions covered by
  `app/src/test/java/com/zeal/app/domain/SideBarStateTest.kt`.

## Key injection path

The bar calls the existing engine input channel in `VineVMManager.pressKey`:

- Power, Volume up, Volume down: `pressKey(instanceId, KEYCODE_POWER / KEYCODE_VOLUME_UP / KEYCODE_VOLUME_DOWN)`.
- Back, Home, Recents: `pressKey` with `KEYCODE_BACK`, `KEYCODE_HOME`,
  `KEYCODE_APP_SWITCH`, called from the bar buttons through
  `VMDisplayViewModel.pressSideBarKey`.
- `pressKey` first pings the guest agent over the engine (`engine.request("agent", id, "1500", "ping")`).
  If the agent answers, it sends `agent_send <id> "key <code> 1"` and
  `agent_send <id> "key <code> 0"` to the rootless helper; the helper writes the
  line to the `vine_wl` input socket and `VineAgent` injects the `KeyEvent`.
- If the agent does not answer, `pressKey` falls back to
  `engine.request("exec", id, "5000", "input", "keyevent", <code>)`.
  `KEYCODE_APP_SWITCH` (187) has no evdev code and goes through this guest
  `input keyevent` path.
- `pressKey` now returns `true` when a channel accepted the key and `false` when both
  failed. On `false`, the bar shows the plain message `not wired yet` instead of
  doing nothing. A later successful key press clears the message.

Native tests in `app/src/main/cpp/tests/native/test_rootless.py` and
`test_wayland.cpp` cover the helper key line parsing and the `agent_send "key 4 1"`
plus `input keyevent 187` paths. See `docs/rootless.md`.

## Wired buttons

All seven guest buttons are wired to the guest through the existing key channel:
Power, Volume up, Volume down, Back, Home, Recents. No button is left intentionally
unwired. The Zeal settings button is a host navigation action and does not send a
guest key. The Edge button is a host layout action and does not send a guest key.

The bar was not exercised on a physical phone in this environment; host compilation
and the JVM unit tests are the checks that ran.
