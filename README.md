# Mixtape

Mixtape is an offline audio player for the **Innioasis Y1**. Kids can turn the wheel, recognize a cover and press the center button to listen before they can read. The interface is drawn for the Y1’s 480 × 360 display. There are no button sounds, haptics, accounts or network requests.

| Short Stories | Music | Pick a track |
| --- | --- | --- |
| ![Microphone on the Short Stories screen](docs/stories.png) | ![First Flight album cover](docs/album.png) | ![Play all or select a song](docs/tracks.png) |
| **Nighttime Stories** | **Audiobooks** | **Speaker off** |
| ![Moon on the bedtime screen](docs/night.png) | ![Open book on the audiobook screen](docs/books.png) | ![Connect headphones or speakers](docs/headphones.png) |

**What you get** · Android app source, original interface art, a fictional sample catalog and tests. Audio stays on the player. The demo lets you browse immediately. To hear anything, [add your own recordings](#add-your-library).

## Try the simulator

Run `cd simulator && ./twin serve` with Python 3.9+ and JDK 17, then open [the player](http://127.0.0.1:4817/). The [simulator](simulator/README.md) runs the player and drawing code with silent tracks and fictional profiles. It also supports scripted controls, PNG captures and simulated installer errors.

## Using the wheel

| Control | Action |
| --- | --- |
| Turn | Browse covers or track lists. The wheel is inactive on Now Playing, even when paused. |
| Center | Choose an item. On an album, play all or pick a track. |
| Left / right | Press Left during playback to restart the recording. Press it again within three seconds to go to the previous track. Right skips ahead one track. |
| Play / pause | Pause, resume or return to the current recording |
| Hold Play / Pause on the Y1 for 1.5 seconds | Open Audio Output from any screen. Release without toggling playback. |
| Menu | Go back one level |
| Hold Menu for three seconds on Home | Open parent settings. Release before navigating. |

**Short Stories** remembers where you left off. **Nighttime Stories** shares the same bookmarks and stops after one episode. **Music** puts shuffled mixes and ordered albums on a single shelf. **Audiobooks** discovers books on storage at launch.

## Choose where to listen

Mixtape restores your last choice if it’s ready. Otherwise, turn the wheel to find the cable, paired device or permitted speaker and press Center. **Skip for now** lets you browse silently. When you try to play, choose an output and press Play again to start the requested recording.

The symbol beside the battery shows the selected output, even while paused. A plug means a wired connection, the Bluetooth symbol means wireless, and a speaker with waves means the built-in speaker. A speaker with a red X means no output is selected. Three animated dots mean a connection is in progress.

Choose **Audio Output** on Home or hold Play / Pause to switch. Opening the selector pauses the recording. Menu returns to the previous screen and can resume playback if the original output stayed available. After a switch, press Play to continue from the same place. A connection attempt can take up to ten seconds. Press Menu to go back or Center to retry a failed attempt.

Unplugging a cable during playback pauses the recording and opens the selector. If Bluetooth drops during playback, Mixtape can resume automatically only when the same device returns with a working audio route within five seconds. You can choose another output immediately. Cancelling the retry or switching requires a fresh Play press. Mixtape never falls back to the speaker automatically.

## Parent settings

On Home, hold **Menu** for three seconds, then release. Turn the wheel to move between rows and press the center to choose. Menu goes back one level.

- **My devices** opens Audio output, Volume, Saved devices and Sound check. In **Saved devices**, pick a paired accessory even when disconnected. Choose a preset name, illustration and connection (Bluetooth, AUX or Both). Both shows one device and asks how to connect when selected. Editing these choices leaves playback and pairing alone.
- **Volume** remembers each selected device separately for Bluetooth and cable. Unidentified cables share one AUX setting. New outputs start at 30%. If you upgrade from a version with one volume setting, new outputs keep any quieter setting, including mute. The parental limit always applies. The row shows the lower of your saved setting and Android's media level. Turn the wheel to adjust, then press Center or Menu to save. With a selected output, this also changes Android's media level for other apps on that output. Restoring an output leaves Android's level alone.
- **Parental controls → Volume limits** starts with a 75% default. Set a separate limit for each paired Bluetooth device, the Y1 speaker or the AUX jack. All cables share one limit because the jack cannot identify the accessory. Choose **Use default** to remove an override. Lowering the active limit clamps volume immediately. Raising it leaves the volume alone. The limit bounds the decoder gain for recordings, announcements and test sounds, even if the Android media level jumps before Mixtape receives a volume event. The two controls can attenuate sound together. The percentages describe settings and cannot predict loudness. A remote may change Android's level or an accessory's own amplifier. Mixtape cannot limit independent amplification or audio from another app.
- **Bluetooth** pauses playback and searches automatically. Put the accessory in pairing mode and choose it under **Nearby Devices**. Press Center on **Name**, **Picture** or **Also uses cable** to cycle through presets, then choose **Pair**. Mixtape requests an audio connection after pairing.
- **Bluetooth → My Devices** lists paired accessories. Choose one to connect, disconnect or forget it. A check marks the selected wireless output. Choose **Restart Bluetooth** to cycle the radio while keeping pairings. Mixtape tries to reconnect only the last selected output when that choice used Bluetooth.
- **Parental controls** also contains Built-in speaker, Spoken titles and Track selection. **Built-in speaker** starts off. Turning it on makes **Y1 speaker** available in Audio Output. Select it there to listen.
- **Spoken titles** play on the selected output, including the built-in speaker when selected.
- **Track selection** opens a list of songs or episodes when you choose an album or show. Choose **Play all** to start an album or **Play / Resume** to continue a show. Selecting an episode starts it from the beginning. Turn the setting off for one-press playback from the cover. Shuffled mixes and audiobooks always open directly.

The app saves these choices on the player. Choose **System** for Android settings, verified player updates and **Done** to return Home.

If the speaker is silent, unplug headphones and disconnect Bluetooth audio. Check that **Built-in speaker** is on, select **Y1 speaker** and press Play.

If playback time advances silently, look beside the cover. **Device muted** means Android reports zero media volume. **Volume 0%** or **Limit 0%** points to the corresponding Mixtape setting. Check the limit first, then turn **Volume** up gradually while the track plays. The output symbol alone cannot confirm audible sound.

Open **My devices → Sound check** to pause playback and see the selected output, current volume and Max marker. Bluetooth and AUX badges show detected connections independently. A question mark means a reading is unavailable. Press Center to test the selected output with up to one second of a bundled spoken title, even if announcements are off. The sample uses at most 20% decoder gain and respects lower settings. A build without that clip shows “Test sound unavailable”. Menu goes back. Playback stays paused until you start it.

## Build on macOS

Use JDK 17, Python 3.9+, macOS `sips`, Android SDK Platform 29, Build Tools 34.0.0 and an existing Android debug keystore at `~/.android/debug.keystore`. The build uses `ANDROID_HOME` or `~/Library/Android/sdk`. Set `MIXTAPE_JDK` to your JDK 17 home if auto-detection fails.

```sh
./tests/run.sh
./build.sh
```

The result is a development APK at `build/Mixtape.apk`. The build never installs anything. For a first run, use a disposable Android 10 emulator with hardware buttons, grant storage access and acknowledge any Android compatibility notice. Use the up/down arrows for the wheel, Enter for center and Back for Menu. The app targets older Android versions for the Y1.

Mixtape uses the Android application ID `app.mixtape.y1`. If you installed an earlier prototype with a different ID, Android keeps it separate. Its bookmarks and settings stay with that installation.

### Test a listening session

Run `./tests/run.sh` before building. [ListeningSessionTest](tests/ListeningSessionTest.java) exercises direct playback and the album track picker with a synthetic library. It checks for unwanted playback after a pause or disconnect, changes the volume while listening, restores bookmarks, follows a shuffled queue and opens a bedtime story again the next morning.

The same command replays four fixed sequences of 300 mixed actions in each mode. On failure it prints the seed, mode and recent actions. Rerun the command to reproduce the sequence.

[BluetoothMenuTest](tests/BluetoothMenuTest.java) sends connection events out of order and distinguishes identically named devices. [HeadphoneRouteTest](tests/HeadphoneRouteTest.java) simulates switching between wired and Bluetooth outputs during music and speech. The latter requires the Android 29 SDK. Check the output for skipped tests. These simulations cannot verify physical button signals, radio pairing or actual loudness.

### Add speech

Run `./build.sh --speech` with macOS `say`, FFmpeg and ffprobe available. This generates spoken titles, menu labels and personalized low-battery announcements locally. The build checks the audio and caches it under `local/voice-cache/`. Clear that cache if you change the system voice.

With speech bundled, a lightning bolt and battery announcement appear between tracks once at 20%, once at 10% and at each transition at 5% or below. The speaker setting applies to warnings too. The basic build omits these generated prompts and warnings.

## Add your library

Create a `local/` directory in the checkout. Its contents are ignored by Git. All inputs are optional.

| Path | Purpose |
| --- | --- |
| `local/profile.json` | The cassette and header default to **Mixtape**. Set a name with `{"name":"River","album_details":true}`. Omit or clear the name to restore the default. The `album_details` flag sets the initial **Track selection** preference for albums and shows. |
| `local/startup.png` | Optional startup illustration and launcher icon. The default is a [blank cassette](assets/ui/cassette.png) with a [name drawn on its label](docs/startup.png). Use the [illustration prompt and examples](docs/illustrations.md) to make your own. |
| `local/catalog.tsv` | Copy [the example](example/catalog.tsv) here, then replace the sample rows. |
| `local/covers/` | JPEG covers referenced by the catalog, resized at build time |

Use a short name of up to 16 characters beginning with a letter. Use ASCII letters, digits, hyphens or underscores. Rebuild after changing these inputs. **Personalized APKs contain the profile, artwork, catalog and any generated speech. Keep them private.**

### Music and short stories

The catalog uses UTF-8 with six tab-separated fields per line and no header. Keep the last field as a single dash. Declare each collection before its tracks.

| Row | 2 | 3 | 4 | 5 | 6 |
| --- | --- | --- | --- | --- | --- |
| `C` | Collection ID | Display title | Artwork, e.g. `covers/clouds.jpg` | `album`, `mix`, `story` or `night` | `-` |
| `T` | Collection ID | Track ID | Display title | Path, e.g. `Music/Clouds/01 Sky.mp3` | `-` |

Copy the MP3 or M4A files to the matching paths under `Music/` or `Audiobooks/` on the player. IDs use letters, digits, hyphens and underscores. Keep them stable for bookmarks. A `night` collection appears in both story shelves.

One file can serve several collections. Each track ID must always point to the same exact path. Different IDs may refer to the same file.

A `mix` without track rows shuffles all albums and includes each recording once. Only this automatic mix groups filenames that differ in case or Unicode normalization. The first album in the catalog supplies the track ID, title, spoken prompt and artwork. Albums keep their own tracks.

To build a custom mix, list its tracks explicitly. Your mix keeps those entries and titles. Reuse an album track ID and path to show the artwork from the first album with that ID.

### Audiobooks

Add books directly to storage, then relaunch the app. No catalog change or rebuild is needed. You can omit the series folder. Keep the paths stable for bookmarks.

```text
Audiobooks/Books/Series/Book Title/
  01-001 - Chapter One.mp3
  01-002 - Chapter Two.m4a
  cover.jpg
  title.mp3
  prompts/01-001 - Chapter One.mp3
```

The cover, book title recording and per-chapter prompts are optional. Chapter files sort numerically.

## Y1 system integration

`./build.sh --firmware --speech` produces `build/Mixtape-Y1.apk`, an **app for integration into a compatible system image**. This repository includes no firmware, flashing tools or signing keys. On a compatible Android 4.2.2 system with the necessary permissions, the app launches after boot and holding center for three seconds requests shutdown. A regular installation cannot grant those privileges.

The optional update row checks for `Update/<name>-Y1.apk` on storage. It checks the package ID, signing certificate, owner and a higher version code before requesting Android confirmation. On Android 4.2.2 the stock installer may be unable to read the media drive. Mixtape copies the verified APK into a randomly named internal directory and checks it again. Other apps cannot list that directory, though a process that knows the exact path can read the temporary APK. Mixtape removes the copy when the installer returns and checks for abandoned copies on startup. This handoff needs an end-to-end trial on the Y1. It only takes effect once a build containing the change is already installed.

## Rockbox credits and license

Thanks to the Rockbox community and the [Rockbox for Y1](https://github.com/rockbox-y1/rockbox) contributors. Mixtape began in that project’s source tree. Its [wheel key mapping](src/app/mixtape/y1/Y1Keys.java) adapts the [Y1 framebuffer controls](https://github.com/rockbox-y1/rockbox/blob/10e2eec550ecaed25cbbf35b78b234717c74a4f7/android/y1/src/org/rockbox/RockboxFramebuffer.java). Mixtape runs independently using Android’s media decoder. It has no official affiliation with Rockbox or Innioasis.

Released under [GPL version 2 or later](LICENSE).
