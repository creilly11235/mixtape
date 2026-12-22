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

- Press **Center** twice. Press **+10 s**. A one-second title and nine seconds of the story have elapsed. Turn the wheel, then click Next. Only Next skips. **Run clock** advances in 250 ms increments while visible. **Freeze** stops it.
- Uncheck **Wired** during playback. Check **Bluetooth**. The cover returns paused. Press Play, then **Restart**, and open the same show to check the bookmark in **Inspect state**. Restart saves the current profile. **Reset demo** clears both demo profiles and returns to time zero. Closing the server drops the whole session.
- Choose **Show track list** to switch to the second profile. On Home turn one step to Music, select it, turn one step past All songs and open Neon Radio. Choose a track. Menu returns to it.
- Choose **v7 → v8 · silent** and press **Start replay** to restart into Settings. Press **+10 s** twice, turn down five rows to **Update player**, press Center, then **+10 s**. The blank destination is intentional. Press Center for OK, then **+10 s** to see the injected −19 result. The local replay never installs an app.
- Compare **current** to see the linked app's feedback. **Visible picker** shows the two firmware choices. Turn to focus a row, press Center to change the selection, and confirm on OK. The Phone branch stops at “Installation unverified.” These are simulator controls only.

| Interaction | Keyboard | Pointer |
| --- | --- | --- |
| Turn wheel | ↑ / ↓ | Move the mouse around the ring without clicking, drag, scroll or use Wheel buttons |
| Previous / next | ← / → | Side buttons |
| Select / pause | Enter | Center |
| Play / pause | Space | Bottom button |
| Back | Esc | MENU |
| Settings from Home | M | Hold MENU three seconds or click Hold Menu |

### Automate

```sh
python3 test.py
./twin run < scenarios/listen.txt
./twin run < scenarios/usb-19.txt
./twin run < scenarios/current.txt
./twin run < scenarios/picker.txt
printf 'center\ncenter\ntick 4500\nshot example\n' | ./twin
```

Each input line returns a JSON state line. See [event reference](SPEC.md#event-reference). The CLI writes named captures under `shots/`, replacing the same name when rerun. **Save PNG** uses the browser's normal download destination. The [browser test](browser-test.cjs) is optional and drives a disposable server.

For an already running instance, the following local command advances the selection. Each response includes a base64 PNG in `frame` and the same state fields as the CLI.

```sh
curl --silent --show-error --fail -H 'X-Twin: 1' --data 'wheel 1' http://127.0.0.1:4817/event |
  python3 -c 'import json,sys; s=json.load(sys.stdin); print(s["screen"],s["home"])'
```
