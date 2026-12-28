# Promo video

A 33-second YouTube promo for the Google Play listing (Play takes a YouTube link, not a file).
Everything is generated from scripts in this repository: the picture in Blender, the music and
sound effects in numpy. There is no stock footage or licensed music.

| | |
|---|---|
| Picture | 1920 × 1080, 30 fps, 990 frames, Cycles; `store-listing/blender/promo_video.py` |
| Sound | original score and effects, 48 kHz stereo; `store-listing/video/soundtrack.py` |
| Upload file | `store-listing/video/promo.mp4`: H.264 High, AAC 384 kb/s, −14 LUFS |

## Storyboard

| Frames | Time | Set | Sound |
|---|---|---|---|
| 1–120 | 0.0–4.0 s | Logo blades swirl together, keyhole pops, name and tagline | Pad swells, blade whooshes, bell on the keyhole, glint shimmer |
| 138–288 | 4.6–9.6 s | 2FA codes: countdown rings, Work email's code expires (red) and refreshes, tap to copy, toast | Drums and bass come in; blip on the refresh, click and pop on copy |
| 306–456 | 10.2–15.2 s | QR card is scanned and turns into a new account card with a green check | Scanner tone, pops, rising chime on the check |
| 474–624 | 15.8–20.8 s | Vault item cards; the generator cycles to a strong password | Ticks while it cycles, chime on "Very strong" |
| 642–792 | 21.4–26.4 s | "Your data stays on your phone": padlock snaps shut, feature list | Metal snap, bell on the pulse |
| 810–990 | 27.0–33.0 s | End card: logo, name, "Free. No ads. No account.", website | Drums stop; the chord resolves on the title with a low hit, fade out |

Between sets the camera whip-pans for 18 frames with motion blur, and a whoosh rises into the
next set. The music is D major at 85.7 BPM, so each set is exactly two bars and starts on a
downbeat. The frame numbers in `soundtrack.py` are copied from `promo_video.py`: if you
retime a beat, change both.

## Build

Run from the repository root. Blender 5.3 is at
`C:\Program Files\Blender Foundation\Blender 5.3\blender.exe`.

1. **Check a few frames** (about 15 s each on the GTX 1650 with OptiX):

   ```
   blender -b --factory-startup -P store-listing/blender/promo_video.py -- --still 75,230,420,600,770,985
   ```

   Stills are written to `store-listing/video/still-F.png`. `--preview` renders the whole
   animation at 480 × 270 with 16 samples, to check the motion.

2. **Render all frames** to `store-listing/video/frames/` (about 11.5 s a frame, roughly
   3 hours 10 minutes for 990 frames). `--resume` skips frames that already exist, so an
   interrupted render can be restarted with the same command. `--save` also writes
   `store-listing/video/promo.blend`.

   ```
   blender -b --factory-startup -P store-listing/blender/promo_video.py -- --resume --save
   ```

3. **Build the soundtrack** (about 20 s): writes `store-listing/video/soundtrack.wav`.

   ```
   python store-listing/video/soundtrack.py
   ```

4. **Encode** (needs ffmpeg and ffprobe on PATH): checks that all 990 frames are there,
   normalises the soundtrack to −14 LUFS in two linear passes, encodes with YouTube's
   recommended settings and verifies the frame count.

   ```
   python store-listing/video/encode.py
   ```

The frames (about 1.6 GB) and `soundtrack.wav` can be deleted once `promo.mp4` exists:
both scripts rebuild them exactly.

## Upload

Play's rules for the promo video field:

- Upload `promo.mp4` to YouTube as **Public** or **Unlisted**, not Private.
- Turn ads (monetisation) off, and don't age-restrict it.
- Paste the video's URL (`https://www.youtube.com/watch?v=…`) into Play Console →
  Grow users → Store presence → Main store listing → Video. Don't use a playlist or channel URL.

Suggested YouTube title and description:

> **Salidumay Authenticator — offline 2FA codes and an encrypted password vault**
>
> Two-factor codes and passwords that stay on your phone. No account, no ads, no internet
> permission. https://authenticator.salidumay.com
