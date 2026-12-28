"""
Soundtrack for the promo video (store-listing/blender/promo_video.py): an original score and
sound effects synthesised from scratch with numpy, so there is nothing to license.
33.0 s (990 frames at 30 fps), 48 kHz stereo, 32-bit float WAV.

Music: D major at 85.7 BPM, so a beat is 0.7 s and each 5.6 s set of the video is exactly
two bars. Every set after the intro starts on a downbeat, and the whip-pan whoosh rises into
it. Effects sit on the video's own keyframes (frame numbers below come from promo_video.py;
change them together).

  python store-listing/video/soundtrack.py [--out store-listing/video/soundtrack.wav]
"""
import argparse
import os

import numpy as np
from scipy import signal
from scipy.io import wavfile

SR = 48000
FPS = 30
FRAMES = 990
DUR = FRAMES / FPS                    # 33.0 s
N = int(round(DUR * SR))
BEAT = 0.7                            # 85.714 BPM
BAR = 4 * BEAT
T0 = (138 - 1) / FPS - BAR            # bar 0 = intro title; bar 1 starts on the codes set
rng = np.random.default_rng(7)


def ft(frame):
    """Video frame (1-based, as in Blender) to seconds."""
    return (frame - 1) / FPS


def bt(bar, beat=0.0):
    return T0 + bar * BAR + beat * BEAT


def hz(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def tvec(n):
    return np.arange(n) / SR


# ------------------------------------------------------------------ mixing
class Bus:
    def __init__(self, send=None):
        self.x = np.zeros((2, N))
        self.send = send

    def add(self, sig, t, gain=1.0, pan=0.0, send=0.0):
        """Mix a mono (n,) or stereo (2, n) signal in at t seconds; pan -1..1, constant power."""
        if sig.ndim == 1:
            a = (np.clip(pan, -1, 1) + 1) * np.pi / 4
            sig = np.vstack([sig * np.cos(a), sig * np.sin(a)])
        sig = sig * gain
        nf = min(sig.shape[1], int(0.005 * SR))      # no click where a one-shot is cut off
        sig[:, -nf:] *= np.cos(np.linspace(0, np.pi / 2, nf)) ** 2
        i = int(round(t * SR))
        if i < 0:
            sig, i = sig[:, -i:], 0
        n = min(sig.shape[1], N - i)
        if n <= 0:
            return
        self.x[:, i:i + n] += sig[:, :n]
        if send and self.send is not None:
            self.send.x[:, i:i + n] += sig[:, :n] * send


def env(n_total, n_on, attack, curve=2.0):
    """Attack over `attack` s, hold to n_on samples, then a cosine release to n_total."""
    e = np.ones(n_total)
    na = min(n_total, max(1, int(attack * SR)))
    e[:na] = np.sin(np.linspace(0, np.pi / 2, na)) ** curve
    nr = n_total - n_on
    if nr > 0:
        e[n_on:] *= np.cos(np.linspace(0, np.pi / 2, nr)) ** 2
    return e


def hp(x, f, order=4):
    return signal.sosfilt(signal.butter(order, f, "high", fs=SR, output="sos"), x, axis=-1)


def lp(x, f, order=2):
    return signal.sosfilt(signal.butter(order, f, "low", fs=SR, output="sos"), x, axis=-1)


def bp(x, f1, f2, order=2):
    return signal.sosfilt(signal.butter(order, [f1, f2], "band", fs=SR, output="sos"), x, axis=-1)


def noise(n):
    return rng.standard_normal(n)


# ------------------------------------------------------------------ instruments
TBL = 2048


def saw_table(nh):
    ph = np.arange(TBL) / TBL * 2 * np.pi
    k = np.arange(1, nh + 1)[:, None]
    return (np.sin(k * ph) / k).sum(0) * (2 / np.pi)


def osc(table, f, n, phase0=0.0):
    idx = ((phase0 + f * np.arange(n) / SR) % 1.0) * TBL
    i0 = idx.astype(np.int64)
    fr = idx - i0
    return table[i0] * (1 - fr) + table[(i0 + 1) % TBL] * fr


def pad_note(m, dur, attack=0.35, release=0.8, cutoff=2600):
    """Three detuned band-limited saws spread across the stereo field, low-passed."""
    f = hz(m)
    tb = saw_table(int(min(40, 7000 / f)))
    n = int((dur + release) * SR)
    out = np.zeros((2, n))
    for cents, pan in ((-8, -0.7), (0, 0.0), (8, 0.7)):
        s = osc(tb, f * 2 ** (cents / 1200), n, rng.random())
        a = (pan + 1) * np.pi / 4
        out[0] += s * np.cos(a)
        out[1] += s * np.sin(a)
    out = lp(out, cutoff)
    return out * env(n, int(dur * SR), attack) / 3


def pluck(m, dur=0.55, bright=0.86):
    """Additive pluck: upper partials decay faster."""
    f, n = hz(m), int(dur * SR)
    t = tvec(n)
    y = np.zeros(n)
    for k in range(1, 9):
        if k * f > 12000:
            break
        y += np.sin(2 * np.pi * k * f * t) * bright ** (k - 1) / k ** 1.3 * np.exp(-t * (4 + 3.5 * k))
    return y * (1 - np.exp(-t / 0.0015)) / 1.6


def bell(m, dur=1.4, decay=0.45):
    """Glassy bell: inharmonic partials, the higher ones dying first."""
    f, n = hz(m), int(dur * SR)
    t = tvec(n)
    y = (np.sin(2 * np.pi * f * t) * np.exp(-t / decay)
         + 0.45 * np.sin(2 * np.pi * 2.756 * f * t) * np.exp(-t / (decay * 0.45))
         + 0.2 * np.sin(2 * np.pi * 5.404 * f * t) * np.exp(-t / (decay * 0.2)))
    return y * (1 - np.exp(-t / 0.001)) / 1.4


def bass_note(m, dur):
    f, n = hz(m), int((dur + 0.06) * SR)
    t = tvec(n)
    ph = 2 * np.pi * f * t
    # strong 2nd/3rd harmonics so the line still reads on phone speakers
    y = np.sin(ph) + 0.45 * np.sin(2 * ph) + 0.18 * np.sin(3 * ph)
    e = (1 - np.exp(-t / 0.004)) * (0.55 + 0.45 * np.exp(-t / 0.18))
    return np.tanh(1.4 * y * e * env(n, int(dur * SR), 0.003, 1.0)) / np.tanh(1.4)


def kick():
    n = int(0.45 * SR)
    t = tvec(n)
    ph = 2 * np.pi * np.cumsum(48 + 110 * np.exp(-t / 0.035)) / SR
    body = np.sin(ph) * np.exp(-t / 0.2)
    click = bp(noise(n), 3000, 8000) * np.exp(-t / 0.003) * 0.12
    return np.tanh(1.6 * (body + click)) / np.tanh(1.6)


def hat(decay=0.035):
    n = int(0.2 * SR)
    t = tvec(n)
    return hp(noise(n), 7500) * np.exp(-t / decay) * 0.6


def clap():
    n = int(0.35 * SR)
    t = tvec(n)
    e = np.zeros(n)
    for d in (0.0, 0.011, 0.022):
        m = t >= d
        e[m] += np.exp(-(t[m] - d) / 0.004)
    m = t >= 0.03
    e[m] += 0.6 * np.exp(-(t[m] - 0.03) / 0.09)
    return bp(noise(n), 900, 2600) * e * 0.8


def shaker():
    n = int(0.12 * SR)
    t = tvec(n)
    return bp(noise(n), 5000, 11000) * (1 - np.exp(-t / 0.008)) * np.exp(-t / 0.03)


def pop(f0=380, f1=880, decay=0.035):
    n = int(0.16 * SR)
    t = tvec(n)
    ph = 2 * np.pi * np.cumsum(f0 + (f1 - f0) * (1 - np.exp(-t / 0.018))) / SR
    return np.sin(ph) * np.exp(-t / decay) * (1 - np.exp(-t / 0.0015))


def click(freq=2400):
    n = int(0.04 * SR)
    t = tvec(n)
    return (np.sin(2 * np.pi * freq * t) * np.exp(-t / 0.005)
            + 0.4 * hp(noise(n), 4000) * np.exp(-t / 0.0015))


def whoosh(dur, fc, amp, q=0.55):
    """Noise through a moving band: fc(u) in Hz and amp(u) over u = 0..1 of the sound."""
    n = int(dur * SR)
    f, tt, Z = signal.stft(noise(n), SR, nperseg=1024, noverlap=768)
    u = np.clip(tt / dur, 0, 1)
    c = fc(u)
    mask = np.exp(-0.5 * ((f[:, None] - c[None, :]) / (c[None, :] * q)) ** 2)
    _, y = signal.istft(Z * mask, SR, nperseg=1024, noverlap=768)
    y = np.resize(y, n) * amp(np.arange(n) / n)
    return y / (np.abs(y).max() + 1e-9)


def whip_whoosh():
    """Follows the camera's QUINT ease-in-out whip: loudest and brightest mid-pan."""
    pre, whip, tail = 0.05, 18 / FPS, 0.3
    dur = pre + whip + tail

    def speed(u):
        p = np.clip((u * dur - pre) / whip, 0, 1)
        return np.where(p < 0.5, 80 * p ** 4, 80 * (1 - p) ** 4) / 5.0

    def amp(u):
        s = u * dur
        a = speed(u) ** 0.55
        after = s > pre + whip * 0.5
        a = np.where(after, np.maximum(a, np.exp(-(s - pre - whip * 0.5) / 0.14)), a)
        return a * (1 - np.exp(-s / 0.01))

    y = whoosh(dur, lambda u: 260 + 3800 * speed(u), amp)
    # pans right to left with the picture (the camera travels right)
    pan = np.interp(np.arange(len(y)) / len(y), [0, 1], [0.7, -0.7])
    a = (pan + 1) * np.pi / 4
    return np.vstack([y * np.cos(a), y * np.sin(a)]), pre


def small_whoosh(dur=0.45, f_peak=2400):
    return whoosh(dur, lambda u: 400 + f_peak * np.sin(np.pi * np.clip(u * 1.2, 0, 1)),
                  lambda u: np.sin(np.pi * np.clip(u * 1.15, 0, 1)) ** 2)


def metal_snap():
    n = int(0.9 * SR)
    t = tvec(n)
    hit = hp(noise(n), 2500) * np.exp(-t / 0.006)
    ring = sum(a * np.sin(2 * np.pi * f * t + rng.random() * 6) * np.exp(-t / d)
               for f, a, d in ((1870, 0.5, 0.2), (3150, 0.35, 0.13), (4620, 0.25, 0.09),
                               (6900, 0.15, 0.06)))
    ph = 2 * np.pi * np.cumsum(70 + 90 * np.exp(-t / 0.02)) / SR
    thud = np.sin(ph) * np.exp(-t / 0.12)
    return 0.55 * hit + 0.3 * ring + 0.8 * thud


def boom():
    n = int(2.6 * SR)
    t = tvec(n)
    ph = 2 * np.pi * np.cumsum(38 + 30 * np.exp(-t / 0.08)) / SR
    body = np.sin(ph) * np.exp(-t / 0.85) * (1 - np.exp(-t / 0.004))
    air = lp(noise(n), 260) * np.exp(-t / 0.35) * 0.25
    return body + air


def scan_hum(dur):
    """Scanner tone that follows the scan line: down, then back up."""
    n = int(dur * SR)
    t = tvec(n)
    u = t / dur
    pos = np.where(u < 0.5, np.cos(np.pi * u * 2), np.cos(np.pi * (1 - u) * 2))   # 1..-1..1
    f = 760 + 160 * pos
    ph = 2 * np.pi * np.cumsum(f) / SR
    y = np.sin(ph) + 0.3 * np.sin(1.5 * ph)
    trem = 0.75 + 0.25 * np.sin(2 * np.pi * 14 * t)
    return y * trem * env(n, int(n * 0.9), 0.06) * 0.5


def reverb(x, rt60=1.8, length=2.4):
    n = int(length * SR)
    t = tvec(n)
    ir = rng.standard_normal((2, n)) * np.exp(-6.91 * t / rt60)
    ir = lp(ir, 5500)
    ir = np.concatenate([np.zeros((2, int(0.022 * SR))), ir], axis=1)
    ir /= np.sqrt((ir ** 2).sum(axis=1, keepdims=True))
    return np.vstack([signal.fftconvolve(x[c], ir[c])[:N] for c in range(2)])


# ------------------------------------------------------------------ score
CHORDS = {                            # pad voicings (MIDI) and bass root
    "Dadd9": ([50, 57, 64, 66], 38),
    "Dmaj9": ([50, 57, 61, 64, 66], 38),
    "Gmaj7": ([55, 59, 62, 66], 43),
    "A6": ([57, 61, 64, 66], 45),
    "A": ([57, 61, 64, 69], 45),
    "Asus4": ([57, 62, 64, 69], 45),
    "Bm7": ([54, 57, 59, 62], 35),
    "Em7": ([52, 55, 59, 62], 40),
}
SCHED = [
    (0.0, bt(1), "Dadd9"),                                     # logo + title
    (bt(1), bt(2), "Gmaj7"), (bt(2), bt(3), "A6"),             # 2FA codes
    (bt(3), bt(4), "Bm7"), (bt(4), bt(5), "Gmaj7"),            # add accounts
    (bt(5), bt(6), "Em7"), (bt(6), bt(6, 2), "Asus4"), (bt(6, 2), bt(7), "A"),   # vault
    (bt(7), bt(8), "Bm7"), (bt(8), bt(8, 2), "Gmaj7"), (bt(8, 2), bt(9, 2), "Asus4"),  # privacy
    (bt(9, 2), DUR + 1.0, "Dmaj9"),                            # end card resolves
]
DRUMS = (bt(1), bt(8, 3))             # drums drop out on the last beat before the end card


def chord_at(t):
    for a, b, name in SCHED:
        if a <= t < b:
            return name
    return SCHED[-1][2]


def build():
    send = Bus()
    music, duck, sfx = Bus(send), Bus(send), Bus(send)

    # pad: the first chord swells in under the logo
    for i, (a, b, name) in enumerate(SCHED):
        notes, _ = CHORDS[name]
        attack = 1.4 if i == 0 else (0.5 if name == "Dmaj9" else 0.25)
        release = 2.2 if name == "Dmaj9" else 0.6
        for m in notes:
            duck.add(pad_note(m, min(b, DUR) - a, attack, release), a, 0.2, send=0.2)

    # bass: driving eighths through the middle, one long D under the end card
    t = bt(1)
    while t < bt(9, 2) - 1e-6:
        duck.add(bass_note(CHORDS[chord_at(t)][1], BEAT / 2 * 0.92), t, 0.26)
        t += BEAT / 2
    duck.add(bass_note(38, DUR - bt(9, 2)) * np.exp(-tvec(int((DUR - bt(9, 2) + 0.06) * SR)) / 2.2),
             bt(9, 2), 0.28)

    # plucked arpeggio: eighths under the title, sixteenths once the drums come in
    pat = [0, 1, 2, 3, 4, 3, 2, 1]
    for step, a, b, vel in ((BEAT / 2, bt(0), bt(1), 0.7), (BEAT / 4, bt(1), bt(8, 3), 1.0)):
        t, i = a, 0
        while t < b - 1e-6:
            notes, _ = CHORDS[chord_at(t)]
            tones = sorted(m + 12 for m in notes) + [notes[0] + 24]
            m = tones[pat[i % len(pat)] % len(tones)]
            accent = 1.0 if i % 4 == 0 else 0.72
            music.add(pluck(m), t, 0.16 * vel * accent, pan=0.35 if i % 2 else -0.35, send=0.35)
            t += step
            i += 1

    # drums and the sidechain duck that lets the kick breathe
    duck_env = np.ones(N)
    beat_times = np.arange(DRUMS[0], DRUMS[1] - 1e-6, BEAT)
    for k, tb in enumerate(beat_times):
        music.add(kick(), tb, 0.45)
        i0 = int(tb * SR)
        n = min(int(BEAT * SR), N - i0)
        duck_env[i0:i0 + n] *= 1 - 0.45 * np.exp(-np.arange(n) / SR / 0.13)
        music.add(hat(), tb + BEAT / 2, 0.09, pan=0.25)
        if k % 4 in (1, 3):
            music.add(clap(), tb, 0.15, pan=-0.05, send=0.25)
        if tb >= bt(3):
            for s in (0.25, 0.75):
                music.add(shaker(), tb + s * BEAT, 0.05, pan=-0.3)

    # -------------------------------------------------- effects on the picture's keyframes
    # 1-120 logo: four blades swirl in, keyhole pops, a glint sweeps across, title
    for i, f in enumerate((8, 13, 18, 23)):
        sfx.add(small_whoosh(0.6, 2000), ft(f), 0.12, pan=(-0.5, 0.5, 0.4, -0.4)[i], send=0.3)
    sfx.add(pop(300, 760), ft(41), 0.2, send=0.2)
    sfx.add(bell(86, 1.6), ft(42), 0.12, send=0.5)                     # D6
    glint = sorted(rng.uniform(ft(57), ft(93), 9))
    for k, t in enumerate(glint):
        m = [86, 90, 93, 97, 100][rng.integers(0, 5)]
        sfx.add(bell(m, 0.9, 0.3), t, 0.05, pan=-0.8 + 1.6 * k / (len(glint) - 1), send=0.6)

    # whip-pans between the sets rise into the next downbeat
    for b in (120, 288, 456, 624, 792):
        w, pre = whip_whoosh()
        sfx.add(w, ft(b) - pre, 0.32, send=0.3)

    # 138-288 codes: cards fly in, Work email's code expires and refreshes, tap to copy
    for f in (146, 152, 158):
        sfx.add(small_whoosh(0.5, 1800), ft(f), 0.09, pan=0.5, send=0.2)
    sfx.add(bell(88, 0.8, 0.2), ft(240), 0.09, pan=0.35, send=0.4)      # E6 then A6
    sfx.add(bell(93, 1.0, 0.25), ft(240) + 0.07, 0.08, pan=0.35, send=0.4)
    sfx.add(click(2200), ft(250), 0.13, pan=0.3)
    sfx.add(pop(420, 700, 0.03), ft(256), 0.14, pan=0.35, send=0.2)

    # 306-456 add accounts: QR card pops, scan, collapses into a new card, green badge
    sfx.add(pop(260, 620), ft(312), 0.18, pan=0.35, send=0.2)
    sfx.add(scan_hum(ft(378) - ft(326)), ft(326), 0.05, pan=0.35, send=0.3)
    for f in (338, 343, 348):
        sfx.add(pop(600, 1100, 0.02), ft(f), 0.06, pan=-0.45)
    sfx.add(small_whoosh(0.35, 1500)[::-1].copy(), ft(380), 0.08, pan=0.35)
    sfx.add(pop(320, 820), ft(386), 0.18, pan=0.35, send=0.2)
    for k, m in enumerate((79, 83, 86)):                              # G5 B5 D6
        sfx.add(bell(m, 1.4, 0.4), ft(400) + 0.045 * k, 0.13, pan=0.4, send=0.5)

    # 474-624 vault: cards and the generator fly in, it cycles, then "Very strong"
    for f, pan in ((482, 0.6), (488, 0.6), (494, 0.3)):
        sfx.add(small_whoosh(0.5, 1800), ft(f), 0.09, pan=pan, send=0.2)
    for k in range(4):
        sfx.add(pop(600, 1100, 0.02), ft(504 + 4 * k), 0.05, pan=0.2)
    for k in range(13):
        sfx.add(click(3000 + 60 * k), ft(512 + 3 * k), 0.05 if k < 12 else 0.09,
                pan=0.25 + 0.1 * (k % 2))
    sfx.add(bell(81, 1.2, 0.35), ft(560), 0.13, pan=0.35, send=0.5)     # A5 then E6
    sfx.add(bell(88, 1.4, 0.4), ft(560) + 0.06, 0.13, pan=0.35, send=0.5)

    # 642-792 privacy: padlock pops, rows tick in, the shackle swings and snaps shut
    sfx.add(pop(200, 520, 0.05), ft(650), 0.2, pan=0.4, send=0.25)
    for k in range(4):
        sfx.add(pop(700, 1200, 0.018), ft(672 + 7 * k), 0.05, pan=-0.45)
    sfx.add(small_whoosh(0.5, 1400), ft(690), 0.08, pan=0.4, send=0.2)
    sfx.add(metal_snap(), ft(711), 0.32, pan=0.4, send=0.3)
    sfx.add(bell(83, 1.6, 0.5), ft(714), 0.07, pan=0.4, send=0.6)      # B5 + F#6
    sfx.add(bell(90, 1.6, 0.45), ft(714) + 0.03, 0.06, pan=0.4, send=0.6)

    # 810-990 end card: blades again, keyhole, then the resolving hit under the title
    for i, f in enumerate((814, 818, 822, 826)):
        sfx.add(small_whoosh(0.55, 2000), ft(f), 0.1, pan=(-0.5, 0.5, 0.4, -0.4)[i], send=0.3)
    sfx.add(pop(300, 760), ft(843), 0.18, send=0.2)
    sfx.add(boom(), bt(9, 2), 0.3, send=0.15)
    music.add(kick(), bt(9, 2), 0.35)
    for k, m in enumerate((62, 66, 69, 73, 76)):                      # D5 F#5 A5 C#6 E6
        sfx.add(bell(m, 2.6, 0.9), bt(9, 2) + 0.06 * k, 0.09,
                pan=-0.4 + 0.2 * k, send=0.55)
    sfx.add(pop(420, 760, 0.03), ft(870), 0.12, send=0.25)

    dry = duck.x * duck_env + music.x + sfx.x
    mix = dry + 0.28 * reverb(send.x)
    mix = hp(mix, 30, 2)
    mix /= np.abs(mix).max()
    mix = np.tanh(1.3 * mix) / np.tanh(1.3)          # gentle soft clip of the loudest peaks
    mix *= 10 ** (-1.0 / 20) / np.abs(mix).max()     # -1 dBFS peak; loudnorm runs at encode
    nf = int(0.02 * SR)
    mix[:, :nf] *= np.linspace(0, 1, nf)
    t_out = 31.0
    i_out = int(t_out * SR)
    mix[:, i_out:] *= np.cos(np.linspace(0, np.pi / 2, N - i_out)) ** 2
    return mix


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=os.path.join(here, "soundtrack.wav"))
    out = ap.parse_args().out
    mix = build()
    wavfile.write(out, SR, mix.T.astype(np.float32))
    rms = 20 * np.log10(np.sqrt((mix ** 2).mean()) + 1e-12)
    print(f"WROTE {out}  {mix.shape[1] / SR:.3f} s  peak {20 * np.log10(np.abs(mix).max()):.2f} dBFS"
          f"  rms {rms:.1f} dBFS  finite={np.isfinite(mix).all()}")


if __name__ == "__main__":
    main()
