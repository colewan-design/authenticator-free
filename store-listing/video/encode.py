"""
Mux the rendered frames and the soundtrack into the YouTube upload, store-listing/video/promo.mp4.

Follows YouTube's recommended upload settings: H.264 High, progressive, closed GOP of half the
frame rate, 2 B-frames, CABAC, BT.709, yuv420p; AAC-LC 384 kb/s 48 kHz stereo; moov atom first.
The soundtrack is normalised in two passes (linear, so its dynamics are untouched) to -14 LUFS
integrated, -1.5 dBTP, which is where YouTube plays it back.

  python store-listing/video/encode.py [--crf 16] [--out store-listing/video/promo.mp4]
"""
import argparse
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
FRAMES = 990
FPS = 30
TARGET = {"I": -14.0, "TP": -1.5, "LRA": 11.0}


def run(cmd):
    p = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if p.returncode:
        sys.exit(f"failed: {' '.join(cmd)}\n{p.stderr[-3000:]}")
    return p


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--frames", default=os.path.join(HERE, "frames"))
    ap.add_argument("--audio", default=os.path.join(HERE, "soundtrack.wav"))
    ap.add_argument("--out", default=os.path.join(HERE, "promo.mp4"))
    ap.add_argument("--crf", default="16")
    a = ap.parse_args()

    missing = [i for i in range(1, FRAMES + 1)
               if not os.path.isfile(os.path.join(a.frames, f"frame_{i:04d}.png"))]
    if missing:
        sys.exit(f"{len(missing)} frames missing in {a.frames} (first: {missing[0]}); "
                 "finish the render (promo_video.py -- --resume) first")
    small = [i for i in range(1, FRAMES + 1)
             if os.path.getsize(os.path.join(a.frames, f"frame_{i:04d}.png")) < 10_000]
    if small:   # --resume writes empty placeholders for frames still being rendered elsewhere
        sys.exit(f"{len(small)} frames look like placeholders (first: {small[0]})")
    if not os.path.isfile(a.audio):
        sys.exit(f"no soundtrack at {a.audio}: run soundtrack.py first")

    t = TARGET
    p = run(["ffmpeg", "-hide_banner", "-nostats", "-i", a.audio, "-af",
             f"loudnorm=I={t['I']}:TP={t['TP']}:LRA={t['LRA']}:print_format=json",
             "-f", "null", "-"])
    m = json.loads(re.findall(r"\{[^{}]*\}", p.stderr)[-1])
    print(f"soundtrack: {m['input_i']} LUFS, {m['input_tp']} dBTP -> {t['I']} LUFS")
    loudnorm = (f"loudnorm=I={t['I']}:TP={t['TP']}:LRA={t['LRA']}:linear=true"
                f":measured_I={m['input_i']}:measured_TP={m['input_tp']}"
                f":measured_LRA={m['input_lra']}:measured_thresh={m['input_thresh']}"
                f":offset={m['target_offset']}")

    run(["ffmpeg", "-hide_banner", "-y",
         "-framerate", str(FPS), "-start_number", "1",
         "-i", os.path.join(a.frames, "frame_%04d.png"),
         "-i", a.audio,
         "-map", "0:v", "-map", "1:a",
         "-vf", "scale=out_color_matrix=bt709:out_range=tv:flags=accurate_rnd+full_chroma_int,"
                "format=yuv420p",
         "-c:v", "libx264", "-preset", "slow", "-crf", a.crf, "-profile:v", "high",
         "-level:v", "4.2", "-g", str(FPS // 2), "-bf", "2", "-coder", "1",
         "-x264-params", "aq-mode=3:aq-strength=0.8:open-gop=0",
         "-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709",
         "-color_range", "tv",
         "-af", loudnorm + ",aresample=48000", "-c:a", "aac", "-b:a", "384k", "-ac", "2",
         "-shortest", "-movflags", "+faststart", a.out])

    info = json.loads(run(["ffprobe", "-v", "error", "-show_streams", "-show_format", "-count_frames",
                           "-of", "json", a.out]).stdout)
    v = next(s for s in info["streams"] if s["codec_type"] == "video")
    au = next(s for s in info["streams"] if s["codec_type"] == "audio")
    print(f"wrote {a.out}: {float(info['format']['duration']):.3f} s, "
          f"{int(info['format']['size']) / 1e6:.1f} MB, {int(info['format']['bit_rate']) / 1e6:.1f} Mb/s")
    print(f"  video {v['codec_name']} {v['profile']} {v['width']}x{v['height']} {v['pix_fmt']} "
          f"{v['r_frame_rate']} fps, {v['nb_read_frames']} frames, {v.get('color_space')}")
    print(f"  audio {au['codec_name']} {au['sample_rate']} Hz {au['channels']} ch")
    if int(v["nb_read_frames"]) != FRAMES:
        sys.exit(f"expected {FRAMES} frames")


if __name__ == "__main__":
    main()
