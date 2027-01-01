#!/usr/bin/env python3
"""Black-box checks against the same commands used by the web desk."""
from pathlib import Path
import json
import os
import shutil
import struct
import subprocess
import tempfile
import unittest

os.chdir(Path(__file__).resolve().parent)


def setUpModule():
    runs = Path(".runs")
    if runs.is_symlink():
        raise RuntimeError("Linked run directory")
    runs.mkdir(exist_ok=True)
    TwinSession.shots = Path(tempfile.mkdtemp(prefix="captures-", dir=runs))
    print(f"Test captures: {TwinSession.shots}", flush=True)


class TwinSession(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.proc = subprocess.Popen(["./twin", "run", cls.shots], text=True,
                                    stdin=subprocess.PIPE, stdout=subprocess.PIPE)

    @classmethod
    def tearDownClass(cls):
        cls.proc.stdin.close()
        cls.proc.stdout.close()
        if cls.proc.wait(timeout=10):
            raise RuntimeError("Driver failed")

    def setUp(self):
        self.go("reset")

    def go(self, *commands, **expected):
        for command in commands:
            print(command, file=self.proc.stdin, flush=True)
            state = json.loads(self.proc.stdout.readline())
        for key, value in expected.items():
            self.assertEqual(state[key], value,
                             f"After {commands}, expected {key}={value!r}. Observed {state}")
        return state

    def compare_ticks(self, start, elapsed, uneven, **expected):
        full = self.go("reset", *start, f"tick {elapsed}", **expected)
        count, remainder = divmod(elapsed, 250)
        short = [250] * count
        if remainder:
            short.append(remainder)
        for steps in (short, uneven):
            split = self.go("reset", *start, *(f"tick {ms}" for ms in steps))
            self.assertEqual(split, full)
        return full


class TwinTest(TwinSession):
    def test_shelf_press_dismisses_background_warning(self):
        for press in ("key 20", "key 87", "wheel 1", "next"):
            with self.subTest(press=press):
                before = self.go("reset", "center", "center", "tick 1500", "battery 19",
                                 "menu", "tick 29500", screen="shelf", selected=0, warning=20)
                self.go(press, screen="shelf", selected=1, warning=0, audio="clip",
                        saved=before["saved"])

    def test_foreign_session_stops_before_first_command(self):
        session = "# source-sha256 " + "0" * 64 + "\n# elapsed-ms 0\ncenter\n"
        replay = subprocess.run(["./twin", "run"], input=session, capture_output=True, text=True)
        self.assertNotEqual(replay.returncode, 0)
        self.assertIn("source mismatch", replay.stderr)
        self.assertEqual(replay.stdout, "")

    def test_skip_for_now_preserves_listening_place(self):
        silent = self.go("center", "center", "tick 3500", "holdplay", "wheel -1", "center",
                         selectedOutput="", paused=True, positionMs=2500)
        for press in ("next", "prev"):
            self.go(press, track=0, positionMs=2500, saved=silent["saved"], audio="silent")

    def test_open_audio_output(self):
        self.go("wheel -1", "center", outputChoice="aux", home=4)
        self.go("menu", outputChoice="", home=4)
        self.go("wheel 1", "center", "center", "tick 2500", "holdplay",
                outputChoice="aux", paused=True, positionMs=1500)
        self.go("menu", outputChoice="", audio="media", positionMs=1500)

    def test_rotary_vs_transport(self):
        self.go("key 22 103", home=4)
        self.go("key 21 108", home=0)
        self.go("key 23", "key 66", "tick 6000", track=0, positionMs=5000)
        for paused in (False, True):
            for code in (19, 20, 21, 22, 126, 127):
                for scan in (0, 103, 108):
                    self.go(f"key {code} {scan}", track=0, positionMs=5000, paused=paused)
            self.go("key 85", paused=not paused)
        self.go("key 87", track=1, positionMs=0)
        self.go("key 88", track=0)

    def test_restart_track(self):
        for keys in (("center", "center"), ("wheel 1", "center", "wheel 1", "center"),
                     ("wheel 1", "center", "center")):
            with self.subTest(keys=keys):
                first = self.go("reset", *keys, "tick 6100", positionMs=5100)
                self.go("key 88 165", positionMs=0, title=first["title"], audio="media", paused=False)
                second = self.go("next", "tick 9400", positionMs=8400)
                self.go("prev", positionMs=0, title=second["title"], audio="media")
                self.go("tick 400", "prev", title=first["title"])
                self.go("next", title=second["title"])
                self.go("tick 1500", "prev", title=second["title"], positionMs=0)
                self.go("tick 3000", "prev", title=second["title"], positionMs=0)
                self.go("tick 100", "wired off", "prev", paused=True, audio="silent",
                        headphonesRequired=True, positionMs=100, title=second["title"])
                # The most recently played cover is now first on its shelf.
                shelf = ("wheel 1",) if first["home"] == 1 else ()
                self.go("wired on", "restart", *shelf, "center", "center", active=first["active"],
                        title=second["title"], positionMs=100)

    def test_first_checkpoint_counts_only_media(self):
        for elapsed, live, saved in ((15999, 14999, "0"), (16000, 15000, "15000"),
                                     (16001, 15001, "15000")):
            with self.subTest(elapsed=elapsed):
                full = self.compare_ticks(("center", "center"), elapsed, (999, elapsed - 999),
                                          positionMs=live, audio="media")
                self.assertEqual(full["saved"]["bookmark.story.position"], saved)
        state = self.compare_ticks(("center", "center"), 21000, (16000, 5000),
                                   positionMs=20000, audio="media")
        self.assertEqual(state["saved"]["bookmark.story.position"], "15000")

    def test_checkpoint_and_shared_night(self):
        s = self.compare_ticks(("wheel 2", "center", "center"), 18000,
                               (15999, 2, 1999), positionMs=17000)
        self.assertEqual(s["saved"]["bookmark.night.position"], "15000")
        paused = self.go("tick 432", "play", paused=True, positionMs=17432)
        self.assertEqual(paused["saved"]["bookmark.night.position"], "17432")
        self.go("restart", screen="home", audio="clip")
        self.go("center", "center", active="Sleepy Stars", positionMs=17432)
        self.go("restart", "wheel 2", "center", "center", "tick 20000",
                paused=True, audio="silent", track=1, positionMs=0)

    def test_muted_speaker_replay(self):
        commands = Path("scenarios/muted-speaker.txt").read_text().splitlines()
        shots = {}
        for command in commands:
            if command.startswith("#"):
                continue
            state = self.go(command)
            if command.startswith("shot "):
                shots[command.split()[1]] = state
        self.assertEqual(set(shots), {"muted", "muted-check", "testing"})
        playing = shots["muted"]
        self.assertEqual((playing["selectedOutput"], playing["audio"], playing["positionMs"]),
                         ("speaker", "media", 3000))
        self.assertEqual((playing["volume"], playing["listeningVolume"], playing["muteReason"]),
                         (30, 0, "Device muted"))
        check = shots["muted-check"]
        self.assertEqual((check["systemLevel"], check["audio"], check["muteReason"]),
                         ("0/15", "silent", "Device muted"))
        test = shots["testing"]
        self.assertEqual((test["volume"], test["systemLevel"], test["audio"]), (1, "1/15", "clip"))
        self.assertIsNone(test["muteReason"])
        self.assertEqual(state["audio"], "silent")
        self.assertEqual(state["mixer"], {"wired": "11/15", "bt": "9/15", "speaker": "1/15"})
        self.go("restart", selectedOutput="speaker", volume=1, listeningVolume=1,
                mixer=state["mixer"])

    def test_mixer_route_isolation(self):
        self.go("mixer wired 0/10", "mixer bt 1/250", "mixer speaker 4/10",
                listeningVolume=0, muteReason="Device muted")
        self.go("bt on", "holdplay", "wheel 1", "center", selectedOutput="bt:test",
                listeningVolume=1, muteReason=None)
        self.go("hold", "center", "wheel 1", "center", "wheel 10", volume=11,
                mixer={"wired": "0/10", "bt": "28/250", "speaker": "4/10"})
        self.go("mixer bt unknown", listeningVolume=11, muteReason=None)
        self.go("route mixed", "wheel 1", detectedOutput="",
                mixer={"wired": "0/10", "bt": "Unknown", "speaker": "4/10"})
        self.go("profile tracks", "bt off", "route auto", outputChoice="aux", selectedOutput="")
        self.go("center", selectedOutput="aux", listeningVolume=0)
        self.go("reset", listeningVolume=30,
                mixer={"wired": "Unknown", "bt": "Unknown", "speaker": "Unknown"})

    def test_mixer_limit_and_external_mute(self):
        levels = {"wired": "9/15", "bt": "Unknown", "speaker": "Unknown"}
        self.go("mixer wired 9/15", "hold", "wheel 2", "center", "center", "center",
                "wheel -75", muteReason="Limit 0%", mixer=levels)
        self.go("wheel 40", maxVolume=40, volume=0, muteReason="Volume 0%", mixer=levels)
        self.go("center", "menu", "menu", "wheel -2", "center", "wheel 1", "center",
                "wheel 90", listeningVolume=40, mixer={**levels, "wired": "6/15"})
        self.go("mixer wired 0/15", muteReason="Device muted", volume=40)
        self.go("mixer wired 15/15", muteReason=None, listeningVolume=40, maxVolume=40)

    def test_sound_check(self):
        self.go("center", "center", "tick 2500", "menu", "menu", "hold",
                "center", "wheel 3", "center", "shot diagnostics",
                diagnostics=True, systemLevel="Unknown", paused=True, positionMs=1500)
        self.go("center", audio="clip")
        self.go("tick 1000", audio="silent", paused=True, positionMs=1500)
        self.go("wired off", "center", audio="silent", diagnostics=True, selectedOutput="")
        self.go("menu", diagnostics=False, screen="settings", adjusting=False)

    def test_settings(self):
        self.go("reset", maxVolume=75)
        self.go("hold", "center", "next", "center", "wheel 46", "menu", "menu",
                "wheel 2", "center", "center", "play", "wheel -5",
                maxVolume=70, volume=70)
        self.go("menu", "restart", maxVolume=70, volume=70)

    def test_settings_icons_while_scrolling(self):
        frames = []
        for profile in ("direct", "tracks"):
            self.go("profile " + profile, "hold", "tick 20000", settingLabel="My devices")
            for label in ("My devices", "Bluetooth", "Parental controls", "System"):
                name = f"settings-{len(frames)}"
                self.go("shot " + name, settingLabel=label)
                frames.append(self.shots / f"{name}.png")
                self.go("next")
            self.go("prev", "center", "wheel 9", settingLabel="Track selection")
            self.go("menu", settingLabel="Parental controls")
        subprocess.run(["java", "SettingsIcons.java", *frames], check=True)

    def test_books(self):
        self.go("wheel -2", "center", shelf=["Imaginary Book"])
        self.go("center", tracks=2, title="2 - Forest")
        self.go("next", title="10 - Home")

    def test_profile_switch(self):
        self.go("center","center","tick 7123","profile tracks",screen="home")
        s = self.go("wheel 1","center","wheel 1","center",screen="detail")
        self.assertNotIn("bookmark.story.position", s["saved"])
        self.go("shot detail","wheel 2","center",track=1,title="Daybreak")
        self.go("menu",screen="detail",detailSelected=2)
        self.go("restart","hold","tick 20000",phase="ready")
        self.go("profile direct","center","center",positionMs=6123)

    def test_profile_resume_and_pause_between_checkpoints(self):
        resume = ("center", "center", "tick 7123", "profile tracks", "profile direct",
                  "center", "center")
        playing = self.compare_ticks(resume, 21000, (15999, 1, 5000), positionMs=26123)
        self.assertEqual(playing["saved"]["bookmark.story.position"], "21123")
        paused = self.compare_ticks((*resume, "tick 21000", "play"), 20000, (5001, 14999),
                                    positionMs=26123, paused=True, audio="silent")
        self.assertEqual(paused["saved"]["bookmark.story.position"], "26123")

    def test_track_selection(self):
        for profile, default in (("tracks", True), ("direct", False)):
            self.go("profile " + profile, "hold", "wheel 2", "center", "wheel 3", trackSelection=default)
            self.go("center", "shot selection-" + profile, screen="settings", setting=3,
                    trackSelection=not default, spoken=True)
            self.go("restart", "center", "center", screen="playback" if default else "detail")
            self.go("restart", "wheel 1", "center", "wheel 1", "center",
                    screen="playback" if default else "detail")
            self.go("restart", "hold", "wheel 2", "center", "wheel 3", "center", "restart", trackSelection=default)
            self.go("wheel 1", "center", "center", screen="playback", active="All songs")

    def test_episode_picker(self):
        self.go("profile tracks", "center", "center", screen="detail", audio="silent")
        self.go("wheel 2", "center", "tick 4321", title="The River", positionMs=3321)
        self.go("menu", screen="detail", detailSelected=2)
        self.go("restart", "center", "center", screen="detail", detailSelected=0)
        self.go("center", title="The River", positionMs=3321)
        self.go("restart", "wheel 2", "center", "center", screen="detail")
        self.go("wheel 2", "center", "tick 31000", paused=True, track=2)
        self.go("restart", "center", "center", "center", title="Sunrise")
        self.go("profile direct", "center", "center", screen="playback", title="Paper Boat")
        self.go("restart", "wheel 2", "center", "center", screen="playback", title="Orbit")

    def test_new_episode_after_output_selection_saves_its_own_place(self):
        self.go("profile tracks", "center", "center", "center", "tick 3500", "play",
                "menu", "tick 2000", "holdplay", "wheel -1", "center", "wheel 1",
                "center", "center", paused=True)
        state = self.go("play", "tick 3000", "play", title="The River", paused=True, positionMs=2000)
        self.assertEqual(state["saved"]["bookmark.story.track"], "story2")
        self.assertEqual(state["saved"]["bookmark.story.position"], "2000")

    def test_shuffle(self):
        first = self.go("wheel 1", "center", "center", active="All songs")
        second = self.go("next")
        self.assertNotEqual(first["title"], second["title"])
        self.go("prev", title=first["title"])

    def test_wired_recovery_precedes_later_decoder_callback(self):
        start = ("center", "center", "tick 1500", "after 3000 end", "noisy")
        state = self.compare_ticks(start, 3000, (1999, 1, 1000),
                                   output="wired", track=1, audio="silent", paused=True,
                                   outputChoice="aux", selectedOutput="")
        self.assertEqual(state["saved"]["bookmark.story.track"], "story2")

    def test_clock_boundaries(self):
        start = ("center", "center")
        self.compare_ticks(start, 65500, (30999, 2, 30998, 2, 3499), track=2, positionMs=2500)
        third = self.compare_ticks(start, 82500, (31001, 30999, 16000, 4500),
                                   track=2, positionMs=19500, audio="media")
        self.assertEqual(third["saved"]["bookmark.story.track"], "story3")
        self.assertEqual(third["saved"]["bookmark.story.position"], "15000")

    def test_wake_keeps_recording(self):
        self.go("center", "center", "tick 2500", "menu", "wake",
                screen="playback", positionMs=1500, audio="media", selectedOutput="aux")

    def test_short_play_during_recovery(self):
        self.go("center", "center", "tick 1500", "wired off", "bt on", "wheel 1", "center", "play",
                selectedOutput="bt:test", audio="media")
        self.go("radio 2000", "bt off", "tick 1000", "play", reconnecting=True, pendingOutput="")
        self.go("tick 1000", selectedOutput="bt:test", audio="media")

    def test_manual_confirmation_during_recovery_stays_paused(self):
        self.go("center", "center", "tick 1500", "wired off", "bt on", "wheel 1", "center", "play",
                selectedOutput="bt:test", audio="media")
        self.go("noisy", "tick 2000", reconnecting=True, output="none")
        self.go("center", selectedOutput="bt:test", outputChoice="", paused=True)

    def test_cancelled_recovery_keeps_cover_until_output_choice(self):
        frames = []
        # Both covers share the Stories background and the same headset.
        for index, name in enumerate(("A Little Adventure", "Sleepy Stars")):
            self.go("reset", "center", *(["wheel 1"] if index else []), "center", "tick 1500",
                    "wired off", "bt on", "wheel 1", "center", "play", active=name,
                    selectedOutput="bt:test", audio="media")
            self.go("bt off", reconnecting=True, paused=True)
            self.go("menu", "bt on", "tick 500", f"shot cancelled-{index}",
                    screen="playback", audio="silent", paused=True, headphonesRequired=True,
                    detectedOutput="bt:test", selectedOutput="", outputChoice="", reconnecting=False)
            frames.append((self.shots / f"cancelled-{index}.png").read_bytes())
            self.go("center", paused=True, audio="silent", selectedOutput="", outputChoice="bt:test")
        self.assertTrue(frames[0] != frames[1], "The prompt should show the current cover")

    def test_disconnects(self):
        self.go("center", "center", "tick 1500", "wired off", paused=True, headphonesRequired=True)
        self.go("bt on", "tick 3000", paused=True, audio="silent", selectedOutput="", outputChoice="aux")
        self.go("wheel 1", "center", selectedOutput="bt:test", paused=True)
        self.go("play", "tick 3400", "wired on", "bt off", paused=True, outputChoice="aux")
        self.go("center", "play", "tick 1100", "wired off", paused=True, headphonesRequired=True)
        self.go("wired on", paused=True, selectedOutput="")
        self.go("center", paused=True, selectedOutput="aux")

    def test_unplug_after_missed_broadcast(self):
        self.go("wired off", "jack on", "center", "center", "center", "play", "tick 1500",
                audio="media", output="wired", paused=False)
        self.go("bt on", "wired off", output="bluetooth", paused=True, audio="silent")
        self.go("tick 3000", paused=True, audio="silent")
        self.go("wheel 1", "center", "play", audio="media", paused=False)

    def test_route_order(self):
        self.go("restart", output="wired")
        self.go("wired off", "route speaker", "wired on", "center", "center",
                output="none", outputChoice="aux", audio="silent")
        self.go("route wired", "center", output="wired", headphonesRequired=False, paused=True)
        self.go("play", "tick 1500", paused=False, audio="media")
        self.go("noisy", "tick 1999", headphonesRequired=True, output="none")
        self.go("wired on", output="wired", paused=True, audio="silent")
        self.go("noisy", "tick 2000", output="wired", paused=True)
        self.go("center", "play", "bt on", output="wired", paused=False)
        self.go("route bt", output="bluetooth", paused=True)
        self.go("wheel 1", "center", "play", "noisy", "tick 2500", output="none", paused=True)
        self.go("play", output="bluetooth", paused=False)
        self.go("route mixed", output="none", paused=True)
        self.go("route wired", output="wired", paused=True)
        self.go("wired off", "play", audio="silent", headphonesRequired=True)

    def test_spoken_preference(self):
        for profile in ("direct", "tracks"):
            start = ["center"] * (3 if profile == "tracks" else 2)
            self.go("profile " + profile, "hold", "wheel 2", "center", "wheel 2", "center", spoken=False)
            self.go("menu", "restart", *start, spoken=False, audio="media")
            self.go("restart", "hold", "wheel 2", "center", "wheel 2", "center", spoken=True)
            self.go("menu", "restart", *start, spoken=True, audio="clip")
            self.go("restart", "wired off", "hold", "wheel 2", "center", "wheel 1", "center", "menu", "menu",
                    *start, speakerEnabled=True, audio="silent", selectedOutput="")
            self.go("wheel 1", "center", "play", audio="clip", selectedOutput="speaker")
            self.go("wired on")

    def test_pair_with_presets(self):
        self.go("hold", "wheel 1", "center", "center", "wheel 2", "center",
                "wheel 1", "center", bluetoothLabel="Name", bluetoothDetail="My headphones")
        self.go("wheel 1", "center", bluetoothLabel="Picture", bluetoothDetail="Earbuds")
        self.go("wheel 1", "center", bluetoothLabel="Also uses cable", bluetoothDetail="Yes")
        paired = self.go("wheel 1", "center", bt=True)
        self.assertEqual(paired["saved"]["output.name.test"], "My headphones")
        self.assertEqual(paired["saved"]["output.art.test"], "earbuds")
        self.assertEqual(paired["saved"]["output.connection.test"], "Both")
        self.go("restart", "hold", "wheel 1", "center", "wheel 2",
                bluetoothLabel="My headphones")

        self.go("wheel -2", "center", "wheel 1", "center", "menu", "menu",
                "restart", "holdplay", "wheel 1", outputChoice="bt:test")
        forgotten = self.go("menu", "hold", "wheel 1", "center", "center", "wheel 2",
                            "center", "wheel -1", "center", "wheel 1", "center",
                            bluetoothLabel="Studio headphones")
        for field in ("name", "art", "connection", "device"):
            self.assertNotIn("output." + field + ".test", forgotten["saved"])

    def test_cancel_forget_from_profile(self):
        for cancel in ("menu", "center"):
            self.go("reset", "bt on", "hold", "center", "wheel 2", "center", "center",
                    "wheel 3", "center", bluetoothLabel="Cancel")
            self.go(cancel, screen="settings", settingsPage="Studio headphones",
                    settingLabel="Forget device", bt=True)
            self.go("menu", settingsPage="Saved devices", settingLabel="Studio headphones")

    def test_saved_device_offline(self):
        self.go("bt on", "bt off", "hold", "center", "wheel 2", "center", "center",
                settingLabel="Name", settingValue="Studio headphones")
        self.go("center", "wheel 7", "shot names", "center", settingValue="Speaker")
        self.go("next", "center", "wheel 3", "center", settingValue="Speaker")
        self.go("next", "center", "wheel 2", "center", settingValue="Both", selectedOutput="")
        self.go("menu", settingLabel="Speaker", settingValue="Both")
        self.go("restart", "hold", "center", "wheel 2", "center",
                settingLabel="Speaker", settingValue="Both")
        self.go("menu", "wheel -2", "center", "next", "center", outputChoice="bt:test")
        self.go("next", outputChoice="aux:test")

    def test_parent_active_output(self):
        self.go("bt on", "holdplay", "wheel 1", "center", "hold", "wheel 1",
                "center", "wheel 2", bluetoothDetail="✓ Connected", selectedOutput="bt:test")
        self.go("center", "radio 90", "center", bluetoothDetail="Disconnecting…")
        self.go("tick 90", bluetoothDetail="Not connected")
        self.go("center", bluetoothDetail="Connecting…")
        self.go("tick 90", bluetoothDetail="Connected", selectedOutput="")

    def test_restart_bluetooth(self):
        self.go("bt on", "hold", "wheel 1", "center", "wheel 1",
                bluetoothLabel="Restart Bluetooth")
        self.go("center", "wheel 2", bt=False, bluetoothLabel="Studio headphones",
                bluetoothDetail="Not connected")

    def test_radio(self):
        self.go("hold","wheel 1","center","center","wheel 2","center","play",
                screen="bluetooth", bt=True, bluetoothStatus="Connected")
        self.go("shot bluetooth", "center", bt=False, bluetoothStatus="Disconnected")
        self.go("menu", "menu", screen="settings", setting=1, settingLabel="Bluetooth", phase="checking")

    def test_battery(self):
        self.go("center","center","tick 1500","battery 19",warning=0)
        self.go("next","tick 1999",warning=20,audio="clip")
        self.go("tick 1","tick 1000",warning=0,audio="media")
        self.go("next",warning=0)
        self.go("charging on","battery 5","prev",warning=0)
        self.go("charging off","next",warning=5)

    def test_done_during_update_replay(self):
        for replay in ("current", "legacy"):
            self.go("replay " + replay, "wheel 3", "center", "wheel 1", "tick 19999",
                    setting=1, settingLabel="Done", updateAvailable=False)
            self.go("tick 1", setting=2, settingLabel="Done", updateAvailable=True)
            self.go("center", screen="home", phase="idle", staged=False)

    def test_eligibility_and_cancel(self):
        for kind in ("wrong","same"):
            self.go("reset", f"candidate {kind}", "hold", "wheel 3", "center", "wheel 1", "tick 20000",
                    setting=1, settingLabel="Done", updateAvailable=False, phase="unavailable")
        self.go("reset","hold","wheel 3", "center", "wheel 1","tick 20000",setting=2,updateAvailable=True)
        self.go("prev", "play", "wheel -1", "tick 10000", settingLabel="Android settings",
                phase="ready", staged=False)
        self.go("next","center","candidate wrong","tick 10000",phase="unavailable",staged=False)
        self.go("menu","menu","candidate new","hold","tick 10000","menu","tick 10000",phase="idle")
        self.go("hold","tick 20000","wheel 3", "center", "wheel 1","validation 37","center","tick 37",staged=True)
        self.go("menu",phase="canceled",staged=False,code=None)
        self.go("center","tick 37",phase="dialog",staged=True)
        self.go("restart",phase="idle",staged=False)

    def test_zero_tick_dispatches_due_installer_event(self):
        self.go("hold", "tick 20000", "wheel 3", "center", "wheel 1", "validation 0", "center",
                phase="validating", remainingMs=0)
        self.go("tick 0", now=20000, phase="dialog", staged=True)

    def test_current_feedback(self):
        first = self.go("replay current", "shot current-check")
        modern = first["api"] == "v9"
        self.assertEqual(first["updateStatus"], "Checking update…" if modern else "")
        self.go("tick 20000", "wheel 3", "center", "wheel 1", "shot current-ready", updateStatus="")
        self.go("center", "tick 2000", "center", "shot current-preparing", remainingMs=8000,
                updateStatus="Preparing update…" if modern else "")
        frames = [(self.shots / f"current-{name}.png").read_bytes()
                  for name in ["ready", "preparing"]]
        self.assertEqual(frames[0] != frames[1], modern)
        self.go("wheel -1", updateStatus="", staged=False)
        s = self.go("next", "center", "tick 10000", "center", "tick 3000", "shot current-result",
                    phase="failed",code=-19,staged=False,updateStatus="")
        self.assertEqual("Phone" in s["message"], modern)

    def test_installer_diagnostics_replay(self):
        commands = Path("scenarios/installer-diagnostics.txt").read_text().splitlines()

        def replay():
            return [self.go(line) for line in commands if line and not line.startswith("#")]

        states = replay()
        self.assertEqual(states, replay())
        self.assertEqual([(s["replay"], s["phase"]) for s in states if s["staged"]], [
            ("mounts-1", "handoff"), ("mounts-2", "handoff"),
            ("unknown-focus", "dialog"), ("missing-result", "dialog"),
            ("missing-result", "progress"), ("missing-result", "missing-result"),
        ])

    def focus_update_row(self, replay):
        self.go(f"replay {replay}", "tick 20000", "wheel 3", "center", "wheel 1", setting=1)

    def test_mounted_count_does_not_predict_installer_ui_or_result(self):
        for count in (1, 2):
            self.focus_update_row(f"mounts-{count}")
            self.go("center", "tick 10000", phase="handoff", mounted=count, staged=True,
                    focus=None, location=None, code=None, message="")
            self.go("wheel -2", "center", "tick 60000", phase="handoff", staged=True,
                    focus=None, location=None, code=None, message="")
            self.go("menu", phase="canceled", stagePresent=False)
        self.go("replay current", mounted=None)

    def test_unknown_focus_prevents_blind_confirmation(self):
        self.focus_update_row("unknown-focus")
        self.go("center", "tick 10000", "shot unknown", phase="dialog",
                focus=None, mounted=None, location=None, staged=True)
        self.go("center", "wheel -2", "center", "tick 60000", phase="dialog",
                focus=None, location=None, code=None, staged=True)
        self.go("menu", phase="canceled", stagePresent=False)
        self.focus_update_row("legacy")
        self.go("center", "tick 10000",
                "shot assumed", phase="dialog", focus=2, location=None)
        self.assertNotEqual((self.shots / "unknown.png").read_bytes(), (self.shots / "assumed.png").read_bytes())

    def test_missing_callback_keeps_handoff_until_explicit_cleanup(self):
        for cleanup in ("menu", "reset"):
            self.focus_update_row("missing-result")
            self.go("center", "tick 10000", phase="dialog", focus=2, location=None)
            self.go("center", "tick 2999", phase="progress", remainingMs=1)
            self.go("tick 1", phase="missing-result", code=None, message="", staged=True)
            self.go("tick 60000", "center", phase="missing-result", code=None, message="",
                    sourceIntact=True, staged=True, stagePresent=True)
            if cleanup == "menu":
                self.go("menu", phase="canceled", code=None, message="Update canceled",
                        staged=False, stagePresent=False)
            else:
                self.go("reset", phase="idle", replay="current", code=None, message="",
                        staged=False, stagePresent=False)
        self.go("hold", "tick 20000", "wheel 3", "center", "wheel 1", "center", "tick 10000",
                "center", "tick 3000", phase="failed", code=-19, staged=False)

    def test_picker(self):
        self.focus_update_row("picker")
        self.go("center", "tick 10000",
                "shot picker", location="Storage card",focus=2)
        self.go("wheel -2", "shot focused", location="Storage card", focus=0)
        self.go("center", "shot checked", location="Phone", focus=0)
        self.assertNotEqual((self.shots / "focused.png").read_bytes(), (self.shots / "checked.png").read_bytes())
        self.go("wheel 2", "shot phone", location="Phone", focus=2)
        self.go("center", "tick 3000", phase="unverified", code=None, staged=False)
        self.go("center", "tick 10000", "center", "tick 3000", phase="failed", code=-19)

    def test_replay(self):
        frames = {}
        for line in Path("scenarios/usb-19.txt").read_text().splitlines():
            if line.startswith("#"): continue
            s = self.go(line)
            if not line.startswith("shot "): continue
            name = line.split()[1]
            frames[name] = (self.shots / f"{name}.png").read_bytes()
            self.assertEqual(struct.unpack(">II",frames[name][16:24]),(480,360))
            if name == "waiting":
                self.assertEqual((s["remainingMs"],s["updateAvailable"]), (1,False))
            if name == "validating":
                self.assertEqual((s["remainingMs"],s["staged"]), (1,False))
            if name in ("dialog","progress"):
                self.assertTrue(s["staged"])
                self.assertIsNone(s["location"])
        self.assertEqual(frames["check"],frames["waiting"])
        self.assertEqual(frames["ready"],frames["validating"])
        self.assertEqual(len(set(frames.values())),5)
        self.assertEqual((s["phase"],s["code"],s["staged"]),("failed",-19,False))
        self.assertIn("-19",s["message"])

    def test_illustrations(self):
        # Walk the real menus. Check the ends so additions need a new review tile.
        homes = 5
        frames = []

        def capture(**expected):
            name = f"art{len(frames)}"
            self.go("shot " + name, **expected)
            frames.append(self.shots / (name + ".png"))

        for i in range(homes):
            capture(home=i)
            self.go("wheel 1")
        self.go("hold", "wheel 2", "center", "wheel 1", "center", "menu", "menu",
                "holdplay", home=0, speakerEnabled=True)
        for choice in ("aux", "speaker", "skip"):
            capture(outputChoice=choice)
            self.go("wheel 1")
        self.go("tick 1", outputChoice="aux")

        for index, name in enumerate(("Headphones", "Earbuds", "Car", "Speaker")):
            self.go("reset", "bt on", "bt off", "hold", "center", "wheel 2", "center",
                    "center", "next", "center", settingsPage="Illustration")
            if index:
                self.go(f"wheel {index}", settingLabel=name)
            if name == "Speaker":
                self.go("wheel 1", settingLabel=name)
            self.go("center", settingValue=name)
            self.go("menu", "menu", "menu", "menu", "holdplay", "wheel 1")
            capture(outputChoice="bt:test")
        self.go("reset", "bt on", "bt off", "hold", "center", "wheel 2", "center",
                "center", "wheel 2", "center", "wheel 1", "center", "shot wiredEditor",
                settingValue="AUX")
        self.go("menu", "shot wiredRow", "menu", "menu", "menu", "holdplay", "wheel 1")
        capture(outputChoice="aux:test")
        self.go("menu", "hold", "center", "wheel 2", "center", "center", "wheel 2",
                "center", "wheel 1", "center", settingValue="Both")
        self.go("menu", "menu", "menu", "menu", "holdplay", "wheel 1", "center",
                outputChoice="bt:test")
        capture(outputChoice="bt:test")
        self.go("next")
        capture(outputChoice="aux:test")
        frames.append(self.shots / "wiredRow.png")
        subprocess.run(["java", "-Djava.awt.headless=true", "Illustrations.java",
                        str(homes), *frames],
                       check=True)

    def test_output_pictures(self):
        self.go("shot start", "holdplay", "shot cable", "wheel -1", "shot silent",
                "menu", "shot returned")
        start, cable, silent, returned = [(self.shots / f"{n}.png").read_bytes()
                                          for n in ("start", "cable", "silent", "returned")]
        self.assertEqual(len({start, cable, silent}), 3)
        self.assertEqual(start, returned)

    def test_confirm_bluetooth_after_late_noisy_on_home(self):
        self.go("bt on", "noisy", "tick 2000", "holdplay", "wheel 1", outputChoice="bt:test")
        self.go("center", selectedOutput="bt:test", outputChoice="", screen="home")

    def test_track_ends_during_arrival_prompt(self):
        self.go("route wired", "center", "center", "tick 30000", "bt on", outputChoice="aux")
        self.go("tick 1000", track=1, outputChoice="", selectedOutput="aux")
        self.go("tick 1500", audio="media", positionMs=500)

    def test_wake_dismisses_arrival_prompt(self):
        self.go("route wired", "center", "center", "tick 3000", "bt on", outputChoice="aux")
        self.go("wake", "bt on", screen="playback", outputChoice="", selectedOutput="aux",
                positionMs=2000, audio="media")

    def test_short_play_pauses_during_arrival_prompt(self):
        for steps in (0, 1):
            self.go("reset", "route wired", "center", "center", "tick 3000", "bt on",
                    outputChoice="aux", audio="media")
            if steps:
                self.go("wheel 1", outputChoice="bt:test")
            self.go("play", paused=True, audio="silent", outputChoice="", pendingOutput="",
                    selectedOutput="aux", positionMs=2000)
            self.go("play", audio="media", outputChoice="", selectedOutput="aux")

    def test_arrival_prompt(self):
        self.go("route wired", "center", "center", "tick 3000", "bt on", "shot arrival",
                audio="media", outputChoice="aux")
        self.go("tick 7000", "bt on", "wheel 1", "shot switch", outputChoice="bt:test")
        self.go("tick 1000", outputChoice="", audio="media")
        self.go("bt on", outputChoice="")
        self.go("bt off", "bt on", "menu", outputChoice="", audio="media")
        self.go("bt off", "bt on", "bt off", outputChoice="", audio="media")
        self.go("bt off", "bt on", "wheel 1", "center", pendingOutput="bt:test", paused=True)
        self.go("route bt", selectedOutput="bt:test", paused=True, outputChoice="")

    def test_charging_indicator(self):
        frames = []
        for screen, commands in (("home", []), ("night", ["wheel 2"]), ("settings", ["hold"])):
            self.go("reset", *commands)
            for level in (0, 50, 100):
                name = f"charge-{level}-{screen}"
                self.go(f"battery {level}", f"shot {name}-off", "charging on", f"shot {name}-on",
                        charging=True, battery=level)
                self.go("charging off", f"shot {name}-restored", charging=False, battery=level)
                off, on, restored = [self.shots / f"{name}-{state}.png"
                                     for state in ("off", "on", "restored")]
                self.assertEqual(off.read_bytes(), restored.read_bytes())
                frames.extend([off, on])
        subprocess.run(["java", "-Djava.awt.headless=true", "BatteryIndicator.java", *frames], check=True)

    def test_speech_indicator(self):
        self.go("hold", "wheel 2", "center", "wheel 1", "center", "menu", "menu",
                "wired off", "holdplay", "wheel 1", "center", "restart",
                "center", "center", "shot speech-title", audio="clip", selectedOutput="speaker")
        self.go("tick 1500", "shot speech-media", audio="media", selectedOutput="speaker")
        self.go("battery 19", "next", "shot speech-warning", warning=20, selectedOutput="speaker")
        self.go("restart", "wheel 2", "center", "center", "shot speech-night",
                audio="clip", selectedOutput="speaker")
        frames = [self.shots / f"speech-{name}.png" for name in ("title", "media", "warning", "night")]
        subprocess.run(["java", "-Djava.awt.headless=true", "SpeechIndicator.java", *frames], check=True)

    def test_indicator(self):
        self.go("shot jack", "bt on", "shot none", selectedOutput="", detectedOutput="bt:test")
        self.go("holdplay", "wheel 1", "center", "shot radio", selectedOutput="bt:test")
        self.go("route wired", "holdplay", "wheel -1", "center", "shot restored",
                selectedOutput="aux")
        jack, radio, restored, none = [(self.shots / f"{n}.png").read_bytes()
                                       for n in ("jack", "radio", "restored", "none")]
        self.assertEqual(len({jack, radio, none}), 3)
        self.assertEqual(jack, restored)


class CallbackTest(TwinSession):
    def test_first_callback_at_checkpoint_retires_night_decoder(self):
        start = ("wheel 2", "center", "center", "tick 1000")
        for first, second, track, position in (("end", "error", 1, 0), ("error", "end", 0, 15000)):
            with self.subTest(first=first):
                state = self.compare_ticks(
                    (*start, f"after 15000 {first}", f"after 15000 {second}"),
                    21000, (14999, 1, 6000), paused=True, audio="silent",
                    decoderCallbacks=2, track=track, positionMs=position)
                self.assertEqual(state["saved"]["bookmark.night.position"], str(position))

    def test_route_deadlines(self):
        start = ("bt on", "holdplay", "wheel 1", "center", "tick 1500",
                 "center", "center", "tick 3000")
        for delay in (5000, 6000):
            timely = delay == 5000
            self.compare_ticks((*start, f"radio {delay}", "bt off"), delay, (delay - 500, 500),
                               paused=not timely, selectedOutput="bt:test" if timely else "",
                               detectedOutput="bt:test" if timely else "aux")
        for delay in (10000, 11000):
            timely = delay == 10000
            self.compare_ticks(("bt on", "bt off", "holdplay", "wheel 1", f"radio {delay}", "center"),
                               delay, (delay - 500, 500), selectedOutput="bt:test" if timely else "",
                               detectedOutput="bt:test" if timely else "aux")

    def test_delayed_radio_success(self):
        self.go("wired off", "hold", "wheel 1", "center", "center", "wheel 2", "center",
                "radio 80", "play", "tick 79", bluetoothStatus="Connecting…", bt=False)
        self.go("tick 1", bluetoothStatus="Connected", bt=True, output="bluetooth")

    def test_old_disconnect_arrives_after_new_connection(self):
        self.go("bt on", "hold", "wheel 1", "center", "wheel 2", "center",
                "radio 1800", "center", bluetoothStatus="Disconnecting…", bt=True)
        self.go("bt off", "radio 100", "center", "tick 100", bluetoothStatus="Connected", bt=True)
        self.go("menu", "menu", "menu", "holdplay", "wheel 1", "center",
                "center", "center", "tick 1699", audio="media")
        self.go("tick 1", bt=False, output="wired", audio="silent", paused=True)
        self.go("menu", "route mixed", "bt on", output="none", paused=True, audio="silent")
        self.go("route auto", "tick 2000", output="bluetooth", paused=True, audio="silent")

    def test_late_completion_saves_next_track_without_playing(self):
        self.go("center", "center", "tick 2000", "after 40 end", "play", "tick 39",
                paused=True, audio="silent", track=0)
        self.go("tick 1", paused=True, audio="silent", track=1, positionMs=0)
        self.go("tick 3000", paused=True, audio="silent", track=1)

    def test_retired_decoder_cannot_finish_a_new_track(self):
        self.go("center", "center", "tick 2000", "after 1200 error", "next", "tick 1200",
                track=1, audio="media", positionMs=200, error=None, decoderCallbacks=1)
        self.go("after 80 end", "next", "play", "tick 100",
                track=2, paused=True, audio="silent", decoderCallbacks=2)
        self.go("play", "after 500 error", "restart", "center", "center", "tick 500",
                audio="clip", decoderCallbacks=0)

    def test_delayed_success_after_power_off(self):
        self.go("hold", "wheel 1", "center", "center", "wheel 2", "center",
                "radio 50", "play", "menu", "wheel -2", "center", "wheel 1", "center",
                bluetoothStatus="Bluetooth off")
        self.go("tick 50", bt=False, output="wired")

    def test_missing_track_during_title_and_restoration(self):
        self.go("center", "center", "fixture remove story1", "tick 2000",
                audio="media", title="The River")
        self.go("fixture restore story1", "prev", "tick 1000", audio="media", title="Paper Boat")
        self.go("fixture remove story2", "restart", "center", "center", "next", title="Land Ahoy")
        self.go("reset", "center", "center", "next", title="The River")

    def test_stage_failure_preserves_source_for_retry(self):
        self.go("hold", "tick 20000", "wheel 3", "center", "wheel 1", "stage fail", "center", "tick 10000",
                phase="unavailable", staged=False, stagePresent=False, sourceIntact=True,
                message="Could not prepare update", updateAvailable=False)
        self.go("stage normal", "menu", "menu", "hold", "tick 20000", "wheel 3", "center", "wheel 1", "center", "tick 10000",
                phase="dialog", staged=True, sourceIntact=True)
        self.go("menu", "tick 20000", phase="canceled", staged=False, sourceIntact=True)

    def test_interrupted_handoff_discards_pending_work(self):
        self.go("hold", "tick 20000", "wheel 3", "center", "wheel 1", "center", "tick 9999", phase="validating")
        self.go("interrupt", screen="home", phase="idle", staged=False, stagePresent=False,
                updateStatus="", sourceIntact=True)
        self.go("tick 30000", screen="home", phase="idle", staged=False, stagePresent=False)
        self.go("hold", "tick 20000", "wheel 3", "center", "wheel 1", "center", "tick 10000",
                phase="dialog", staged=True, stagePresent=True)
        self.go("menu", "tick 30000", phase="canceled", staged=False, stagePresent=False)

    def test_delayed_connection_does_not_resume_audio_after_ambiguous_route(self):
        self.go("center", "center", "tick 1500", "menu", "menu", "hold", "wheel 1", "center",
                "center", "wheel 2", "center", "radio 50", "play", "route mixed",
                audio="silent", paused=True, output="none")
        self.go("tick 50", bt=True, output="none", paused=True, audio="silent")
        self.go("route auto", "tick 5000", output="bluetooth", paused=True, audio="silent")

    def test_reject_paths_unknown_ids_and_unavailable_callbacks(self):
        for command in ("fixture remove ../story1", "fixture restore /tmp/story1",
                        "fixture remove story4", "after 5 end", "interrupt", "mixer speaker 2/1", "mixer aux 0/10",
                        "mixer bt 0/0", "mixer wired -1/2", "mixer speaker 1/1000"):
            with self.subTest(command=command):
                result = subprocess.run(["./twin", "run"], text=True, input="tick 1000\n" + command + "\n",
                                        capture_output=True, timeout=10)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("IllegalArgumentException", result.stderr)


if __name__ == "__main__":
    result = unittest.main(verbosity=2, exit=False).result
    if not result.wasSuccessful():
        raise SystemExit(1)
    if hasattr(TwinSession, "shots"):
        shutil.rmtree(TwinSession.shots)
