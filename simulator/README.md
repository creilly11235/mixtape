# Y1 simulator

Drive the public Mixtape player and drawing code with Python 3.9+ and JDK 17. It uses two fictional profiles and silent audio files. The browser displays a 480 × 360 PNG. The simulator runs locally without the Android SDK.

The installer demo scripts the waits, blank destination dialog and error code. It cannot validate firmware behavior, a real installation, hardware timing, battery use, radio pairing or sound.

## Run

From the repository root, run

```sh
cd simulator
./twin serve
```

Open [http://127.0.0.1:4817/](http://127.0.0.1:4817/). Use Ctrl-C in the launching terminal to stop it. For an independent session use `./twin serve 4818` and change the port in the URL. Each server owns a single player shared by all its tabs. Use one controller at a time. Stop and relaunch after Java edits. The launcher recompiles changed sources. Refresh after web edits.

### Try it

- For the parent sound check, run `hold`, `center`, `wheel 3`, then `center` from Home. Press Center and advance one second to finish the silent sample. The simulated system level starts unknown.
- To reproduce silent playback, open **Simulated mixer** in a fresh demo and set **Wired** to **0/15**. Press Center twice and advance ten seconds. Check that the position advances with **Device muted** visible. The [speaker replay](scenarios/muted-speaker.txt) also exercises restart, Sound check and recovery with one explicit Volume step. It uses an illustrative 15-step scale.
- Press **Center** twice. Press **+10 s**. A one-second title and nine seconds of the story have elapsed. Turn the wheel, then click Next. Only Next skips. **Run clock** advances in 250 ms increments while visible. **Freeze** stops it.
- Uncheck **Wired** during playback. Check **Bluetooth**. Turn to **Studio headphones** and press Center. The cover returns paused. Press Play, then **Restart**, and open the same show to check the bookmark in **Inspect state**. Restart saves the current profile. **Reset demo** clears both demo profiles and returns to time zero. Closing the server drops the whole session.
- Choose **Show track list** to switch to the second profile. On Home turn one step to Music, select it, turn one step past All songs and open Neon Radio. Choose a track. Menu returns to it.
- Choose **v7 → v8 · silent** and press **Start replay** to restart into Settings. Press **+10 s** twice, open **System**, move to **Update player**, press Center, then **+10 s**. The blank destination is intentional. Press Center for OK, then **+10 s** to see the injected −19 result. The local replay never installs an app.
- Compare **current** to see the linked app's feedback. **Visible picker** shows the two firmware choices. Turn to focus a row, press Center to change the selection, and confirm on OK. The Phone branch stops at “Installation unverified.” These are simulator controls only.

| Interaction | Keyboard | Pointer |
| --- | --- | --- |
| Turn wheel | ↑ / ↓ | Move the mouse around the ring without clicking, drag, scroll or use Wheel buttons |
| Previous / next | ← / → | Side buttons |
| Select / pause | Enter | Center |
| Play / pause | Space | Bottom button |
| Audio Output | Select it on Home | Hold the bottom button for 1.5 seconds or click Hold Play |
| Back | Esc | MENU |
| Settings from Home | M | Hold MENU three seconds or click Hold Menu |

### Try a Bluetooth interruption

The demo starts with AUX already selected. In the simulator directory, run

```sh
printf 'bt on\nholdplay\nwheel 1\ncenter\ntick 1500\ncenter\ncenter\ntick 3000\nradio 4000\nbt off\ntick 4000\n' | ./twin run
```

The recording pauses when Bluetooth drops. The dots beside the battery indicate a retry. The same headset returns within five seconds and playback resumes. Change both occurrences of `4000` to `6000` to see the retry expire. The simulator cancels the pending connection. Send `bt on` to simulate the headset returning late, then compare `detectedOutput` with `selectedOutput`. Select the headset with Center and press Play to resume.

### Replay a browser session

**Export session** freezes the clock and downloads `session.txt`. The local server keeps the command history in memory across reloads and restarts of the simulated player. **Reset demo** starts a new history. Export before resetting or closing the server.

From the simulator directory, run `./twin run < session.txt` with the same JDK and simulator sources. To compare with **Save PNG**, append a capture while replaying the download.

```sh
(cat session.txt && echo 'shot replay') | ./twin run
```

Compare the last JSON line with **Inspect state** and `shots/replay.png` with the downloaded image. A source mismatch stops the CLI. The recording contains simulator commands, virtual times and a build fingerprint. It omits screenshots, saved properties, file paths and package records.

### Automate

```sh
python3 test.py
./twin run < scenarios/listen.txt
./twin run < scenarios/muted-speaker.txt
./twin run < scenarios/usb-19.txt
./twin run < scenarios/current.txt
./twin run < scenarios/picker.txt
./twin run < scenarios/installer-diagnostics.txt
printf 'center\ncenter\ntick 4500\nshot example\n' | ./twin
```

Each command returns a JSON state line. See [event reference](SPEC.md#event-reference). The CLI writes named captures under `shots/`, replacing the same name when rerun. Use `./twin run DIRECTORY` to choose a different capture directory. The Python suite uses a fresh folder under `.runs/` and keeps its captures only on failure. **Save PNG** uses the browser's normal download destination.

The [installer diagnostics](SPEC.md#installer-diagnostics) exercise one and two mounted volumes, unknown focus and an absent result callback. Compare `shots/focused.png` and `shots/checked.png` from the picker replay to see a radio mark change while focus stays on Phone.

To run the optional [browser test](browser-test.cjs) with Chrome and Playwright installed, start a fresh `./twin serve 49187` and run `node browser-test.cjs` from a second terminal in this directory. Use the same JDK for both. The test drives the disposable server and compares a browser export with a new CLI process. Stop the server after the test.

For an already running instance, the following local command advances the selection. Each response includes a base64 PNG in `frame` and the same state fields as the CLI.

```sh
curl --silent --show-error --fail -H 'X-Twin: 1' --data 'wheel 1' http://127.0.0.1:4817/event |
  python3 -c 'import json,sys; s=json.load(sys.stdin); print(s["screen"],s["home"])'
```
