# Event reference and limitations

## Event reference

Commands are lowercase, one per line. The CLI ignores blank lines and comments beginning with `#` except for the session fingerprint below. Send one event via POST `/event` with header `X-Twin: 1`. Invalid commands fail the script or return HTTP 400. The clock is frozen by default.

POST `/session` with the same header to download the server's command history as CLI text. The first line is `# source-sha256 HEX`, the launcher's fingerprint of itself and the Java build inputs. A different fingerprint stops replay. Use the same Java runtime and fonts for pixel comparisons. Each accepted event since reset, excluding `state`, has a preceding `# elapsed-ms N` comment giving the virtual clock after that event. Only `tick` advances time. A drag records wheel steps, without pointer coordinates or wall time.

| Event | Contract |
| --- | --- |
| `state`, `shot NAME` | Read state, or capture the exact player PNG in the CLI. NAME is 1–64 ASCII letters, digits, underscores or hyphens. |
| `wheel N` | Signed nonzero movement up to 999 steps. Ignore in playback, including when paused, unless the output selector is open. Mouse hover around the ring and pointer drag use a 30° step, an assumed sensitivity. Crossing the center or leaving the ring resets hover. Buttons still require a press. |
| `prev`, `next`, `center`, `play`, `menu`, `hold`, `holdplay` | Semantic presses. Holdplay means the 1.5-second Play threshold has been reached. `hold` represents a three-second Menu press. On Home it opens Settings. While adjusting Volume limit it pauses playback and opens Sound check. No power or launcher actions. |
| `key CODE [SCAN]` | One logical key. 19/20 and 126/127 are wheel steps. Left/right (21/22) browse like Previous/Next unless scans 103/108 indicate a backward/forward wheel step. Playback ignores all six directional keys unless the output selector is open. 87/88 are Next/Previous, 85 Play/Pause, 23/66 Center and 4/82 Back. No hardware key stream is captured. |
| `tick N` | Advance 0–999999 ms, processing dwell, end-of-clip, track and installer deadlines. Use 500 ms dwell, 1 s titles, 2 s warnings and 30 s tracks. Browser Run clock is a convenience, with no catch-up for blocked or background tabs. |
| `end`, `error` | Deliver success or failure for the currently playing clip or track. Ignored while silent. |
| `route auto/wired/bt/speaker/mixed`, `noisy` | Set the music route independently of plug and pairing events, or inject a disconnect warning. Auto prefers connected Bluetooth, then wired. Mixed includes the speaker. Inspect `output` for the verified destination. |
| `mixer ROUTE LEVEL` | Set a synthetic system stream step for `wired`, `bt` or `speaker`. Use `unknown` or an index and maximum such as `0/15`. Index runs from zero to the maximum, which must be 1–999. The browser offers a 15-step example. |
| `jack on/off` | Change the live jack reading without a plug broadcast to exercise missed insertions. |
| `wired on/off`, `bt on/off` | Inject routes. Loss pauses active audio even when the alternate route is available. Only automatic return of the same Bluetooth route within five seconds can resume an interrupted recording. Menu or a manual choice cancels this retry. Bluetooth menu actions use one synthetic headset with immediate callbacks by default. |
| `wake` | Refresh routes and return to Now Playing if a recording is playing. |
| `battery N`, `charging on/off` | Set battery percentage 0–100 or charge state. Charging adds a bolt inside the battery while keeping its level visible. The production policy decides what happens at a track boundary. |
| `profile direct`, `profile tracks` | Save, switch to direct album playback or track-list mode, load that profile and return Home. Route and battery inputs persist. |
| `restart`, `reset` | Save and relaunch, or restore fresh demo defaults including wired on, Bluetooth off, battery 100%, time zero and matching v8 metadata. |
| `replay legacy/current/picker` | Restart and open Settings with the silent legacy behavior, the linked source behavior, or the linked source with visible location choices. Selection persists for this session until another replay or reset. |
| `candidate new/same/wrong` | Supply matching newer, same-version or other-profile metadata to the next check or revalidation. |
| `validation N` | Set the next selection wait in ms (0–99999). At zero send `tick 0` to dispatch it. |

The slash-separated choices above denote alternatives. State includes zero-based home, shelf and track indices, title, positionMs, audio, volume, routes, warning, saved properties, updateAvailable, phase, remainingMs, staged, code and message. Screen describes the underlying app. Phase identifies any system overlay. Browser responses add frame.

The `mixer` entries belong to the simulated system. They survive profile changes and restart. Reset clears all three. Only an explicit Volume edit on a ready output can write a known scale, rounding up to the next representable step. A known positive step always reads at least 1%. An unknown scale leaves the player preference in effect. The fixture assumes accepted writes and does not model fixed-volume hardware, decoder gain or acoustic loudness.

Compare `volume` (player setting), `listeningVolume` (player meter), `muteReason` (warning for a ready output) and `systemLevel` (Sound check readback). The `audio` field describes decoder activity. Media time can advance at system step zero.

The output indicator follows `selectedOutput`. An empty string means no selected route. Compare `detectedOutput` for the available route, `outputChoice` for the highlighted device, `pendingOutput` for a requested connection and `reconnecting` for an automatic retry. The selector takes wheel input ahead of the underlying screen.

Accepted browsing presses clear the reported battery warning, even on a shelf where the warning is not drawn. Ignored wheel motion leaves it alone. In Settings and Bluetooth, Play selects the focused choice just like Center.

The simulator reports each 15 seconds of recording progress to the player, even during a single long tick. Announcements and pauses add no recording time. For example, after two Center presses and `tick 21000`, the one-second title leaves `positionMs` at 20000 and the saved listening place at 15000. Pausing, restarting or switching profiles saves the exact current position.

## Failure scenarios

Use these commands in `./twin run`. The browser event endpoint also accepts `after`. Delays use the virtual clock, in milliseconds from 0 through 999999. Zero is immediate. Equal deadlines run in input order before natural decoder completion. Restart and profile switches clear pending callbacks and restore immediate radio responses.

| Command | Effect |
| --- | --- |
| `radio N` | Delay future Bluetooth menu connections and disconnections, output selector requests and automatic reconnections. At zero, menu callbacks are immediate, while selector and automatic requests take 1 ms. Earlier requests keep their deadlines unless canceled. A manual selector request can power on Bluetooth. Automatic requests require power, and connections require pairing. A late menu disconnect still signals route loss. |
| `after N end`, `after N error` | Capture the playing clip or track's token and send a completion later, even after pause or skip. Requires an active decoder. Natural playback continues in the meantime. `decoderCallbacks` counts these deliveries since launch, including stale ones. |
| `fixture remove ID`, `fixture restore ID` | Move a session recording out of the way or put it back. Use `story1`–`story3`, `album1`–`album3` or `night1`–`night3`. Paths are rejected. The next file lookup sees the change. Reset restores all tracks. |
| `stage fail`, `stage normal` | Block the internal staging directory with a regular file during preparation, or return to normal staging. Reset clears the fault. Read the updater response in `message` after failure. |
| `interrupt` | During validation with normal staging, run the worker through successful verification and staging. Hold the posted handoff, press Menu to leave Settings, then deliver the pending callback. |

For example, run `printf 'center\ncenter\ntick 2000\nafter 40 end\nplay\ntick 40\n' | ./twin run`. The current player advances the listening place on a paused completion. The safety requirement is that audio stays silent until Play.

For update failures, `sourceIntact` compares the USB marker to its original content. `stagePresent` reports any stage left in the private directory, while `staged` reports a file handed to the installer. The [CLI tests](test.py) compare these observations to the expected cleanup and playback policies. These scenarios do not measure real radio timing or hardware failures.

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

### Installer diagnostics

Run [installer-diagnostics.txt](scenarios/installer-diagnostics.txt) with `./twin run`. Each CLI replay opens Settings with the linked app's feedback. These inputs describe independent synthetic cases. The browser rejects them.

| Command | What to inspect |
| --- | --- |
| `replay mounts-1`, `replay mounts-2` | `mounted` carries the assumed volume count. Stop at `handoff` after staging. Count alone leaves the installer UI, selection and result unknown. Other replays leave `mounted` null. |
| `replay unknown-focus` | The blank dialog has no focus highlight. `focus` stays null even after wheel or Center input. No target can be inferred from those inputs. |
| `replay missing-result` | Assume OK focus on the blank dialog. Three seconds after confirmation, enter `missing-result` without delivering an activity result. The stage remains present, `code` stays null and the message stays empty as time advances. |

In these stopped states Menu injects an explicit cancellation and releases the stage. Restart, reset and session teardown also release it for cleanup. A cancellation callback and a missing callback both lack an error code. Use `phase` and `staged` to distinguish them.

The [picker](scenarios/picker.txt) reports the checked radio mark in `location`. A blank destination always reports null, including in the [legacy replay](scenarios/usb-19.txt) that injects −19. The simulator numbers focus from 0 for Phone through 1 for Storage card to 2 for OK. Compare `focused` and `checked` at focus 0 to see Center change the mark.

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
