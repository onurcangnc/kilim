#!/usr/bin/env python3
"""Exercise the isolated media sample on a booted emulator with a generated silent WAV."""
import argparse
import re
import subprocess
import tempfile
import time
import wave
import xml.etree.ElementTree as ET
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("--serial", required=True)
parser.add_argument("--apk", default="media/build/outputs/apk/debug/media-debug.apk")
parser.add_argument("--video", action="store_true", help="test a generated silent video (requires ffmpeg)")
args = parser.parse_args()

PACKAGE = "org.kilim.media"

def adb(*argv):
    return subprocess.check_output(["adb", "-s", args.serial, *argv], text=True)

def frames(seconds):
    """How many frames the app rendered in the last `seconds`, counted from now."""
    adb("shell", "dumpsys", "gfxinfo", PACKAGE, "reset")
    time.sleep(seconds)
    found = re.search(r"Total frames rendered: (\d+)", adb("shell", "dumpsys", "gfxinfo", PACKAGE))
    return int(found.group(1)) if found else -1

def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/kilim-media-test.xml")
    root = ET.fromstring(adb("shell", "cat", "/sdcard/kilim-media-test.xml"))
    return list(root.iter("node"))

def find(label, attribute="content-desc", role=None, resource=None):
    for _ in range(12):
        node = next((n for n in nodes() if n.get(attribute) == label
                     and (role is None or n.get("class") == role)
                     and (resource is None or n.get("resource-id") == resource)), None)
        if node is not None:
            return node
        time.sleep(.5)
    raise AssertionError(f"missing {attribute}: {label}")

def tap(label, attribute="content-desc", fraction=.5, role=None, resource=None):
    bounds = find(label, attribute, role, resource).get("bounds")
    coords = [int(v) for pair in bounds.strip("[]").split("][") for v in pair.split(",")]
    x = int(coords[0] + (coords[2] - coords[0]) * fraction)
    y = (coords[1] + coords[3]) // 2
    adb("shell", "input", "tap", str(x), str(y))

def start_and_play(name):
    adb("shell", "am", "start", "-S", "-f", "0x10008000", "-n", "org.kilim.media/.MainActivity")
    find("Kilim Media")
    tap("Open file")
    tap("Show roots")
    tap("Downloads", "text", resource="android:id/title")
    tap(name, "text")
    find("Ready")
    tap("Play / Pause")
    find("Playing")

with tempfile.TemporaryDirectory(prefix="kilim-media-") as directory:
    name = "kilim-test.mp4" if args.video else "kilim-silence.wav"
    sample = Path(directory) / name
    if args.video:
        subprocess.check_call(["ffmpeg", "-v", "error", "-f", "lavfi", "-i",
                               "color=c=blue:s=160x90:r=2:d=120", "-c:v", "libx264",
                               "-pix_fmt", "yuv420p", str(sample)])
    else:
        with wave.open(str(sample), "wb") as audio:
            audio.setnchannels(1)
            audio.setsampwidth(2)
            audio.setframerate(8000)
            audio.writeframes(bytes(8000 * 2 * 120))
    adb("push", str(sample), "/sdcard/Download/" + name)
adb("install", "-r", args.apk)
start_and_play(name)
# The meter moves while the file plays: a frame every 40 ms, so about 25 a second.
moving = frames(1.0)
assert moving >= 12, f"the meter did not move while playing: {moving} frames"
tap("Playback position", fraction=.3)
tap("Volume", fraction=.5, role="android.widget.SeekBar")
tap("Play / Pause")
find("Paused")
# Nothing plays any more: the last frame lands, then the view rests.
time.sleep(1.0)
resting = frames(1.5)
assert resting <= 3, f"the view kept drawing while paused: {resting} frames"
# The system can ask for less motion. The view tells the sample as it starts, so the bars stand.
setting = "animator_duration_scale"
scale = adb("shell", "settings", "get", "global", setting).strip()
try:
    adb("shell", "settings", "put", "global", setting, "0")
    start_and_play(name)
    standing = frames(1.5)
    assert standing <= 3, f"the meter moved although the system asks for less motion: {standing} frames"
finally:
    if scale == "null":
        adb("shell", "settings", "delete", "global", setting)
    else:
        adb("shell", "settings", "put", "global", setting, scale)
print(f"Media demo: file picker, play, seek, volume and pause passed; "
      f"{moving} frames in a second while playing, {resting} in 1.5 s while paused, "
      f"{standing} in 1.5 s with less motion")
