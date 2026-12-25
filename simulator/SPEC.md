# Event reference and limitations

## Event reference

Commands are lowercase, one per line. CLI ignores blank lines and comments beginning with `#`. Send one event via POST `/event` with header `X-Twin: 1`. Invalid commands fail the script or return HTTP 400. The clock is frozen by default.

| Event | Contract |
| --- | --- |
| `state`, `shot NAME` | Read state, or capture the exact player PNG in the CLI. NAME is 1–64 ASCII letters, digits, underscores or hyphens. |
| `wheel N` | Signed nonzero movement up to 999 steps. Ignore in playback, including when paused. Mouse hover around the ring and pointer drag use a 30° step, an assumed sensitivity. Crossing the center or leaving the ring resets hover. Buttons still require a press. |
| `prev`, `next`, `center`, `play`, `menu`, `hold` | Semantic presses. Hold means the Home Menu threshold has been reached. No power or launcher actions. |
| `key CODE [SCAN]` | One logical key. 19/20 and 126/127 are wheel steps. Left/right (21/22) browse like Previous/Next unless scans 103/108 indicate a backward/forward wheel step. Playback ignores all six directional keys. 87/88 are Next/Previous, 85 Play/Pause, 23/66 Center and 4/82 Back. No hardware key stream is captured. |
| `tick N` | Advance 0–999999 ms, processing dwell, end-of-clip, track and installer deadlines. Use 500 ms dwell, 1 s titles, 2 s warnings and 30 s tracks. Browser Run clock is a convenience, with no catch-up for blocked or background tabs. |
| `end`, `error` | Deliver success or failure for the currently playing clip or track. Ignored while silent. |
| `route auto/wired/bt/speaker/mixed`, `noisy` | Set the music route independently of plug and pairing events, or inject a disconnect warning. Auto prefers connected Bluetooth, then wired. Mixed includes the speaker. Inspect `output` for the verified destination. |
| `jack on/off` | Change the live jack reading without a plug broadcast to exercise missed insertions. |
| `wired on/off`, `bt on/off` | Inject routes. Loss pauses active audio even when the alternate route is available. Reconnection alone never plays. Bluetooth menu actions use one synthetic headset with immediate callbacks. |
| `battery N`, `charging on/off` | Set battery percentage 0–100 or charge state. The production policy decides what happens at a track boundary. |
| `profile direct`, `profile tracks` | Save, switch to direct album playback or track-list mode, load that profile and return Home. Route and battery inputs persist. |
| `restart`, `reset` | Save and relaunch, or restore fresh demo defaults including wired on, Bluetooth off, battery 100%, time zero and matching v8 metadata. |
| `replay legacy/current/picker` | Restart and open Settings with the silent legacy behavior, the linked source behavior, or the linked source with visible location choices. Selection persists for this session until another replay or reset. |
| `candidate new/same/wrong` | Supply matching newer, same-version or other-profile metadata to the next check or revalidation. |
| `validation N` | Set the next selection wait in ms (0–99999). At zero send `tick 0` to dispatch it. |

The slash-separated choices above denote alternatives. State includes zero-based home, shelf and track indices, title, positionMs, audio, volume, routes, warning, saved properties, updateAvailable, phase, remainingMs, staged, code and message. Screen describes the underlying app. Phase identifies any system overlay. Browser responses add frame.

Accepted browsing presses clear the reported battery warning, even on a shelf where the warning is not drawn. Ignored wheel motion leaves it alone. In Settings and Bluetooth, Play selects the focused choice just like Center.

The simulator reports each 15 seconds of recording progress to the player, even during a single long tick. Announcements and pauses add no recording time. For example, after two Center presses and `tick 21000`, the one-second title leaves `positionMs` at 20000 and the saved listening place at 15000. Pausing, restarting or switching profiles saves the exact current position.

Use `after N end` or `after N error` during playback to schedule a decoder callback for the current token in 0 to 999999 ms. Equal deadlines run in input order before natural completion. Restart and profile changes clear the queue. `decoderCallbacks` counts deliveries including stale ones.

## USB replay

The [update adapter](java/app/mixtape/y1/Updates.java) compiles SettingsUpdates and runs its real check and center flow. The synthetic scanner delivers candidateFound when the known marker is present. At the scheduled deadline the actual updater performs verification with a SettingsUpdates.Callback. Its duplicate discovery notification is suppressed and its final status reaches the controller. The host handles movement and cancellation. The v9 screen displays “Checking update…” and “Preparing update…” during the two waits and its result advises choosing Phone. The legacy scenario suppresses this feedback and preserves the earlier result wording. It uses the linked app's other policies.

The following timeline describes the legacy scenario.

| Phase | Timing and screen | Origin |
| --- | --- | --- |
| checking | Settings opens without progress. At 20 s a matching update becomes eligible. Keep Done focused if it was selected. | Reported approximate wait, modeled as exactly 20 s |
| validating | Selection leaves the same frame visible. Movement cancels. Recheck metadata after the delay. | Second silent delay observed, 10 s assumed |
| dialog | Blank “Installed to” destination, OK. Menu injects cancellation. | Blank label and OK observed, layout and cancellation mapping modeled |
| progress | Center starts a simulated Android progress screen. | Progress observed, 3 s assumed |
| failed | Inject the integer −19 via the result intent. Show the current app's message and require stage removal. | Reported result, injected deliberately |

[Installer](java/app/mixtape/y1/Installer.java) creates a marker under `usb/Update/` and synthetic version 7 and 8 package records. It schedules the real updater check and start at the virtual deadlines. API 17 staging copies the marker to the session's internal folder. The host verifies a byte-identical handoff and result tracking. Synthetic PackageManager and Activity objects take the place of Android. No real archive, package parsing, install or privileged operation occurs. Waiting before dispatch does not simulate CPU or IO contention, or interruption during hashing. The blank field does not establish why installation failed.

## Fidelity

| Useful evidence from this twin | Needs a separate Android or physical check |
| --- | --- |
| Selected item, logical keys, navigation and approximate app pixels | Actual keycodes, detents, debounce, holds, focus, display latency, RGB565, Android fonts, animations and sleep |
| Bookmark properties, scanner order, route-loss policy, virtual clip sequencing | Decoder and seek timing, power loss durability, USB remounts, real media, audible transitions and gain |
| Battery policy, simulated headset menu, connection glyph | Broadcast ordering, stale route masks, pairing, reconnection, loudness and battery drain |
| App eligibility against fake package records, staged bytes and injected result handling | APK identity, OS permissions, installer UI, underlying −19 cause, successful upgrade and reboot |

### Optional visible picker

The firmware analysis describes two choices when multiple volumes are mounted. Storage card starts selected. Focus begins on OK in this simulation, an assumption. Only Center on a row changes the selected radio mark. Storage card plus OK simulates the invalid install location branch for an update to a system app. Phone plus OK releases the stage with a synthetic cancellation for cleanup and reports an unverified outcome. It does not predict a successful install. The actual blank dialog, its focus, inputs and the precise branch on the reported player are unconfirmed. Never translate the simulated detents into a blind device procedure.

Hardware tests are outside the scope of this workspace. No player access, system images, emulator changes or publishing are part of this slice.
