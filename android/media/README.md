# Kilim Media example

An independent Android sample with an original interface. The controls are Kilim widgets;
Android's document picker and `MediaPlayer` open a user-selected audio or video file.
There are no bundled media files, external services, playlists, or network permissions.

From `android/`, with the SDK, NDK and İyi configured as in the host README:

```sh
./gradlew :media:assembleDebug -Piyi.compiler=/path/to/iyi
python3 media/smoke.py --serial emulator-5554
# Optional: a generated silent H.264 video (requires ffmpeg)
python3 media/smoke.py --serial emulator-5554 --video
```

The smoke test creates a two-minute silent WAV in a temporary directory and copies it to
the emulator's Downloads folder. It checks the picker, playback, position, volume and
pause using the accessibility tree, then counts the frames the view renders: about 25 a
second while the meter moves, and none while playback is paused. Last, it sets the system's
animation scale to 0 and starts again: the bars stand still then, and the setting goes back
to what it was. This sample does not
provide background playback, media notifications, persistent playback state, streaming,
playlists or DRM. Supported audio and video formats depend on the Android device. It is
experimental and is not a replacement for a production media player.

## Animation

A row of bars (`ui/level_meter.iyi`) moves while a file plays and rests when nothing
does. It is a plain `Widget` that follows the clock, the way `kilim/spinner` does: it asks
for its next frame in `draw`, so a meter out of sight keeps no timer and a resting one
wakes nobody. The host reports whether something plays with every state message. Where
the system asks for less motion the bars stand, each at its own height: the sample takes
that from the view's mode, which comes when the view starts and when it changes shape, so
a setting changed while the app is open is seen after that. They do not follow the sound:
the sample reads nothing about what it plays.
