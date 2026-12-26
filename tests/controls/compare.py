"""Replay equivalent presses through Android and the simulator."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

os.chdir(Path(__file__).resolve().parents[2] / "simulator")


def replay(driver, commands):
    result = subprocess.run(driver, input="\n".join(commands) + "\n", text=True,
                            stdout=subprocess.PIPE, check=True, timeout=15)
    return [json.loads(line) for line in result.stdout.splitlines()]


def compare(keys, events):
    media = tempfile.mkdtemp(prefix="controls-", dir=sys.argv[2])
    android = replay(["java", "-cp", sys.argv[1], "app.mixtape.y1.AndroidHost", media], keys)
    # Cancellation belongs to Android. Its release must leave the same state as no press.
    logical = ["state" if key.startswith("cancel ") else key for key in keys]
    # Only Android exposes raw repeats. Compare those with one multi-step event.
    sequences = [events] if any(key.startswith("repeat ") for key in keys) else [logical, events]
    for commands in sequences:
        twin = replay(["./twin", "run"], commands)
        if len(commands) != len(twin) or len(commands) != len(android):
            raise AssertionError("Expected one observation per command")
        for event, actual, expected in zip(commands, twin, android):
            for field, value in expected.items():
                if actual[field] != value:
                    raise AssertionError(f"{commands} after {event} {field}: {actual[field]} != Android {value}")
    return android


states = compare(["key 23", "tick 499", "tick 1"], ["center", "tick 499", "tick 1"])
assert [s["audio"] for s in states] == ["silent", "silent", "clip"]

# Changing the selection halfway through cancels the old announcement.
states = compare(["key 23", "tick 250", "key 20", "tick 250", "tick 249", "tick 1"],
                 ["center", "tick 250", "wheel 1", "tick 250", "tick 249", "tick 1"])
assert states[-1]["selected"] == 1
assert [s["audio"] for s in states[-3:]] == ["silent", "silent", "clip"]

for code, event in (("key 20", "wheel 1"), ("key 87", "next")):
    compare(["key 23", "key 66", "tick 1500", "battery 19", "key 4", "tick 29500", code],
            ["center", "center", "tick 1500", "battery 19", "menu", "tick 29500", event])
# Plain Right follows Next when browsing. Returning to the advancing track and
# backing out during its announcement exposes any difference in playback state.
compare(["key 23", "key 66", "tick 1500", "battery 19", "key 82", "tick 29500",
         "key 22", "key 85", "key 4"],
        ["center", "center", "tick 1500", "battery 19", "menu", "tick 29500",
         "next", "play", "menu"])
states = compare(["cancel 23", "key 22 103", "key 21 108", "key 66", "cancel 82", "key 23",
                  "tick 6100", "key 88", "key 87", "key 82", "key 4"],
                 ["state", "wheel -1", "wheel 1", "center", "state", "center",
                  "tick 6100", "prev", "next", "menu", "menu"])
assert [s["home"] for s in states[:3]] == [0, 4, 0]
assert [s["screen"] for s in states[3:6]] == ["shelf", "shelf", "playback"]
assert states[7]["positionMs"] == 0 and states[8]["track"] == 1
assert [s["screen"] for s in states[-2:]] == ["shelf", "home"]

states = compare(["hold", "key 85", "key 87", "key 85", "key 82", "key 82",
                  "key 87", "key 85", "key 85", "key 20", "key 4", "key 82"],
                 ["hold", "center", "next", "center", "menu", "menu",
                  "next", "center", "center", "wheel 1", "menu", "menu"])
assert states[3]["adjusting"] and not states[4]["adjusting"]
assert states[8]["bluetoothStatus"] == "Bluetooth on" and states[9]["bluetoothSelected"] == 1
assert [s["screen"] for s in states[-2:]] == ["settings", "home"]

# Pause before the boundary. The pending warning must still play at the next
# boundary, and further wheel input must leave the active warning alone.
states = compare(["key 23", "key 23", "tick 1500", "battery 19", "key 85", "key 22",
                  "key 85", "tick 29500", "key 21 108", "key 127", "key 87"],
                 ["center", "center", "tick 1500", "battery 19", "play", "wheel 1",
                  "play", "tick 29500", "wheel 1", "wheel 1", "next"])
assert states[5]["paused"] and states[5]["saved"]["bookmark.story.position"] == "500"
assert [s["warning"] for s in states[-4:]] == [20, 20, 20, 0]
assert states[-1]["track"] == 2

states = compare(["key 23", "key 23", "after 50 end", "wired off", "key 82", "key 20", "tick 50"],
                 ["center", "center", "after 50 end", "wired off", "menu", "wheel 1", "tick 50"])
assert states[-1]["decoderCallbacks"] == 1 and states[-1]["paused"] and states[-1]["audio"] == "silent"

# The profile and exclusive mixer route change when the headphones connect.
# A delayed car disconnect must not block them. A real or unidentified loss must.
for events in (["connected test", "lost car"], ["lost car", "connected test"]):
    media = tempfile.mkdtemp(prefix="handoff-", dir=sys.argv[2])
    handoff = replay(["java", "-cp", sys.argv[1], "app.mixtape.y1.AndroidHost", media],
                     ["route wired", "connected car", *events, "lost test", "connected test", "lost"])
    assert [s["detectedOutput"] for s in handoff[-4:]] == ["bt:test", "", "bt:test", ""]

media = tempfile.mkdtemp(prefix="late-noisy-", dir=sys.argv[2])
confirmed = replay(["java", "-cp", sys.argv[1], "app.mixtape.y1.AndroidHost", media],
                   ["bt on", "noisy", "tick 2000", "holdplay", "key 20", "lateNoisy", "key 23"])
assert confirmed[-2]["outputChoice"] == "bt:test"
assert confirmed[-1]["selectedOutput"] == "bt:test" and not confirmed[-1]["outputChoice"]

media = tempfile.mkdtemp(prefix="hold-", dir=sys.argv[2])
held = replay(["java", "-cp", sys.argv[1], "app.mixtape.y1.AndroidHost", media],
              ["key 23", "key 23", "tick 1500", "down", "tick 1499", "tick 1",
               "down", "tick 1500", "up", "key 4"])
assert held[4]["audio"] == "media" and not held[4]["outputChoice"]
assert all(s["paused"] and s["outputChoice"] == "aux" for s in held[5:9])
assert held[9]["audio"] == "media" and held[9]["positionMs"] == 2000

# A Play press that began during a switch cannot turn into a fresh Play on release.
media = tempfile.mkdtemp(prefix="switch-", dir=sys.argv[2])
switch = replay(["java", "-cp", sys.argv[1], "app.mixtape.y1.AndroidHost", media],
                ["key 23", "key 23", "tick 1500", "wired off", "key 23",
                 "down", "wired on", "up", "key 85"])
assert switch[4]["pendingOutput"] == "aux"
assert switch[7]["selectedOutput"] == "aux" and switch[7]["paused"]
assert switch[8]["audio"] == "media" and switch[8]["positionMs"] == 500

offer = compare(["route wired", "key 23", "key 23", "tick 1500", "bt on", "key 20", "key 85"],
                ["route wired", "center", "center", "tick 1500", "bt on", "wheel 1", "play"])
assert offer[-1]["paused"] and not offer[-1]["outputChoice"] and offer[-1]["selectedOutput"] == "aux"

# A route confirmed during Center handling consumes that press.
media = tempfile.mkdtemp(prefix="confirm-", dir=sys.argv[2])
pending = replay(["java", "-cp", sys.argv[1], "app.mixtape.y1.AndroidHost", media],
                 ["route wired", "key 23", "key 23", "tick 1500", "bt on", "key 20", "key 23",
                  "lateNoisy", "key 23"])
assert pending[-2]["pendingOutput"] == "bt:test"
assert pending[-1]["selectedOutput"] == "bt:test" and pending[-1]["paused"]

# Controls accepts the press in both hosts. Keep dispatch local because Android
# refreshes device volume on each key-down and routes through SettingsUpdates.
# The simulator receives a signed step count and legacy replay has no controller.
# One down plus a repeat on Android should match two simulator steps.
states = compare(["repeat 20"], ["wheel 2"])
assert states[-1]["home"] == 2

states = compare(["hold", "key 20", "key 20", "key 23", "key 23", "key 23", "repeat 19",
                  "key 23", "key 4", "key 4", "key 19", "key 23", "key 23", "repeat 20", "holdplay", "key 19"],
                 ["hold", "wheel 1", "wheel 1", "center", "center", "center", "wheel -2",
                  "center", "menu", "menu", "wheel -1", "center", "center", "wheel 2", "holdplay", "wheel -1"])
assert states[6]["adjusting"] and states[6]["maxVolume"] == 73
assert states[13]["screen"] == "bluetooth" and states[13]["bluetoothLabel"] == "Studio headphones"
assert states[-1]["outputChoice"] == "skip" and states[-1]["bluetoothLabel"] == "Studio headphones"

states = compare(["key 23", "key 23", "tick 1500", "battery 19", "tick 29500", "repeat 20"],
                 ["center", "center", "tick 1500", "battery 19", "tick 29500", "wheel 2"])
assert states[-1]["warning"] == 20 and states[-1]["audio"] == "clip"
print("Android and simulator controls agree")
