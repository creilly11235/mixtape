# Mixtape

Mixtape is an offline audio player for the **Innioasis Y1**. Kids can turn the wheel, recognize a cover and press the center button to listen before they can read. The interface is drawn for the Y1’s 480 × 360 display. There are no button sounds, haptics, accounts or network requests.

| Short Stories | Music | Pick a track |
| --- | --- | --- |
| ![Microphone on the Short Stories screen](docs/stories.png) | ![First Flight album cover](docs/album.png) | ![Play all or select a song](docs/tracks.png) |
| **Nighttime Stories** | **Audiobooks** | **Speaker off** |
| ![Moon on the bedtime screen](docs/night.png) | ![Open book on the audiobook screen](docs/books.png) | ![Connect headphones or speakers](docs/headphones.png) |

**What you get** · Android app source, original interface art, a fictional sample catalog and tests. Audio stays on the player. The demo lets you browse immediately. To hear anything, [add your own recordings](#add-your-library).

## Using the wheel

| Control | Action |
| --- | --- |
| Turn | Browse covers or tracks. During playback, adjust volume. |
| Center | Choose an item. On an album, play all or pick a track. |
| Left / right | Previous or next track |
| Play / pause | Pause, resume or return to the current recording |
| Menu | Go back one level |
| Hold Menu for three seconds on Home | Open parent settings. Release before navigating. |

**Short Stories** remembers where you left off. **Nighttime Stories** shares the same bookmarks and stops after one episode. **Music** puts shuffled mixes and ordered albums on a single shelf. **Audiobooks** discovers books on storage at launch.

The built-in speaker starts off. Pair headphones in **Settings → Bluetooth** or plug in wired headphones. Disconnecting pauses playback. Reconnect and press Play to resume. Parents can enable the speaker, change spoken titles or adjust the default 75% app volume cap. Settings persist across launches. The cap controls app output, and actual loudness depends on the device and headphones.

## Build on macOS

Use JDK 17, Python 3.9+, macOS `sips`, Android SDK Platform 29, Build Tools 34.0.0 and an existing Android debug keystore at `~/.android/debug.keystore`. The build uses `ANDROID_HOME` or `~/Library/Android/sdk`. Set `MIXTAPE_JDK` to your JDK 17 home if auto-detection fails.

```sh
./tests/run.sh
./build.sh
```

The result is a development APK at `build/Mixtape.apk`. The build never installs anything. For a first run, use a disposable Android 10 emulator with hardware buttons, grant storage access and acknowledge any Android compatibility notice. Use the up/down arrows for the wheel, Enter for center and Back for Menu. The app targets older Android versions for the Y1.

Mixtape uses the Android application ID `app.mixtape.y1`. If you installed an earlier prototype with a different ID, Android keeps it separate. Its bookmarks and settings stay with that installation.

### Add speech

Run `./build.sh --speech` with macOS `say`, FFmpeg and ffprobe available. This generates spoken titles, menu labels and personalized low-battery announcements locally. The build checks the audio and caches it under `local/voice-cache/`. Clear that cache if you change the system voice.

Spoken titles require wired or Bluetooth audio. With speech bundled, a lightning bolt and battery announcement appear between tracks once at 20%, once at 10% and at each transition at 5% or below. The speaker setting applies to warnings too. The basic build omits these generated prompts and warnings.

## Add your library

Create a `local/` directory in the checkout. Its contents are ignored by Git. All inputs are optional.

| Path | Purpose |
| --- | --- |
| `local/profile.json` | For example, `{"name":"Scout","album_details":true}`. Set `album_details` to `false` for one-press album playback. |
| `local/startup.png` | Square startup illustration and launcher icon. Use the [illustration prompt and examples](docs/illustrations.md) to make your own. |
| `local/catalog.tsv` | Copy [the example](example/catalog.tsv) here, then replace the sample rows. |
| `local/covers/` | JPEG covers referenced by the catalog, resized at build time |

Use a short name of up to 16 characters beginning with a letter. Use ASCII letters, digits, hyphens or underscores. Rebuild after changing these inputs. **Personalized APKs contain the profile, artwork, catalog and any generated speech. Keep them private.**

### Music and short stories

The catalog uses UTF-8 with six tab-separated fields per line and no header. Keep the last field as a single dash. Declare each collection before its tracks.

| Row | 2 | 3 | 4 | 5 | 6 |
| --- | --- | --- | --- | --- | --- |
| `C` | Collection ID | Display title | Artwork, e.g. `covers/clouds.jpg` | `album`, `mix`, `story` or `night` | `-` |
| `T` | Collection ID | Track ID | Display title | Path, e.g. `Music/Clouds/01 Sky.mp3` | `-` |

Copy the MP3 or M4A files to the matching paths under `Music/` or `Audiobooks/` on the player. IDs use letters, digits, hyphens and underscores. Keep them stable for bookmarks. A `night` collection appears in both story shelves. A `mix` without track rows shuffles all albums. To build a smaller mix, reuse the track IDs and paths of the songs you want. One file can serve several collections.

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

The optional update row checks for `Update/<name>-Y1.apk` on storage. It checks the package ID, signing certificate, owner and a higher version code before requesting Android confirmation. Installer support varies by firmware. This flow still needs end-to-end verification on the Y1.

## Rockbox credits and license

Thanks to the Rockbox community and the [Rockbox for Y1](https://github.com/rockbox-y1/rockbox) contributors. Mixtape began in that project’s source tree. Its [wheel key mapping](src/app/mixtape/y1/Y1Keys.java) adapts the [Y1 framebuffer controls](https://github.com/rockbox-y1/rockbox/blob/10e2eec550ecaed25cbbf35b78b234717c74a4f7/android/y1/src/org/rockbox/RockboxFramebuffer.java). Mixtape runs independently using Android’s media decoder. It has no official affiliation with Rockbox or Innioasis.

Released under [GPL version 2 or later](LICENSE).
