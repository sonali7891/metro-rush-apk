"""
Metro Rush - Procedural Upbeat Audio Generator (16-bit PCM WAV)
Generates catchy 132 BPM seamless music loop + 13 crisp SFX.
Run:
  python tools/generate_audio.py
"""
import os
import wave
import numpy as np

OUT_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "audio"))
os.makedirs(OUT_DIR, exist_ok=True)

SR = 22050  # Crisp, tiny APK footprint (~2MB total for full stereo-free upbeat loop + all SFX!)


def save_wav(name, sig, peak=0.88):
    sig = np.asarray(sig, dtype=np.float32)
    m = np.max(np.abs(sig))
    if m > 1e-6:
        sig = sig * (peak / m)
    pcm = np.clip(sig * 32767.0, -32768, 32767).astype(np.int16)
    path = os.path.join(OUT_DIR, name)
    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(pcm.tobytes())
    print(f"[SFX] {name}: {len(sig)/SR:.2f}s ({os.path.getsize(path)/1024:.1f} KB)")


def env_ad(n, attack=0.005, decay_pow=3.5):
    t = np.linspace(0, 1, n, endpoint=False)
    a_n = max(1, int(attack * n))
    e = np.ones(n, dtype=np.float32)
    e[:a_n] = np.linspace(0, 1, a_n)
    e[a_n:] = (1.0 - np.linspace(0, 1, n - a_n)) ** decay_pow
    return e


def freq_to_phase(f_arr):
    return 2.0 * np.pi * np.cumsum(f_arr) / SR


def noise_lp(n, rng, alpha=0.2):
    x = rng.uniform(-1, 1, n).astype(np.float32)
    out = np.zeros_like(x)
    s = 0.0
    for i in range(n):
        s += alpha * (x[i] - s)
        out[i] = s
    return out


def make_sfx():
    rng = np.random.default_rng(123)

    # 1. Coin pickup (sparkly dual-harmonic bell chime)
    n = int(0.18 * SR)
    t = np.arange(n) / SR
    f = np.where(t < 0.055, 1174.66, 1567.98)  # D6 -> G6 bright coin sparkle
    ph = freq_to_phase(f)
    sig = (np.sin(ph) * 0.72 + np.sin(ph * 2.0) * 0.25 + np.sin(ph * 3.0) * 0.08) * env_ad(n, 0.01, 2.8)
    save_wav("coin.wav", sig, 0.80)

    # 2. Swipe whoosh
    n = int(0.11 * SR)
    t = np.linspace(0, 1, n)
    w = rng.uniform(-1, 1, n).astype(np.float32)
    out = np.zeros_like(w)
    prev = 0.0
    for i in range(n):
        a = 0.10 + 0.35 * np.sin(t[i] * np.pi)
        prev += a * (w[i] - prev)
        out[i] = w[i] - prev * 0.65
    sig = out * np.sin(t * np.pi) ** 1.4
    save_wav("swipe.wav", sig, 0.65)

    # 3. Jump springy pop
    n = int(0.22 * SR)
    t = np.linspace(0, 1, n)
    f = 220.0 * (2.6 ** t)
    ph = freq_to_phase(f)
    sig = (np.sin(ph) + 0.25 * np.sin(ph * 2.0)) * env_ad(n, 0.02, 2.1)
    save_wav("jump.wav", sig, 0.78)

    # 4. Roll duck slide
    n = int(0.20 * SR)
    t = np.linspace(0, 1, n)
    f = 260.0 * (0.38 ** t)
    ph = freq_to_phase(f)
    sig = (0.55 * np.sin(ph) + 0.45 * noise_lp(n, rng, 0.18)) * env_ad(n, 0.02, 2.2)
    save_wav("roll.wav", sig, 0.72)

    # 5. Soft land thud
    n = int(0.12 * SR)
    t = np.linspace(0, 1, n)
    f = 135.0 * (0.45 ** t)
    ph = freq_to_phase(f)
    sig = (0.8 * np.sin(ph) + 0.3 * noise_lp(n, rng, 0.25)) * env_ad(n, 0.01, 3.8)
    save_wav("land.wav", sig, 0.70)

    # 6. Stumble + Inspector whistle chirp
    n = int(0.42 * SR)
    t = np.arange(n) / SR
    thud_f = 120.0 * np.exp(-t * 14.0) + 45.0
    thud = np.sin(freq_to_phase(thud_f)) * np.exp(-t * 16.0)
    w_mask = np.where((t > 0.06) & (t < 0.36), 1.0, 0.0)
    trill = 2600.0 + 360.0 * np.sin(2 * np.pi * 24.0 * t)
    whistle = np.sin(freq_to_phase(trill)) * w_mask * np.exp(-(np.maximum(0, t - 0.06)) * 5.0) * 0.45
    save_wav("stumble.wav", thud * 0.8 + whistle, 0.85)

    # 7. Crash crunch
    n = int(0.48 * SR)
    t = np.linspace(0, 1, n)
    boom = np.sin(freq_to_phase(130.0 * (0.25 ** t))) * np.exp(-t * 6.5)
    crunch = rng.uniform(-1, 1, n).astype(np.float32) * np.exp(-t * 9.0) * 0.85
    clang = np.sin(freq_to_phase(np.full(n, 380.0))) * np.exp(-t * 8.0) * 0.30
    save_wav("crash.wav", boom + crunch + clang, 0.92)

    # 8. Power-up sparkling arpeggio fanfare
    notes = [523.25, 659.25, 783.99, 1046.50]  # C5 E5 G5 C6
    part = int(0.085 * SR)
    sig = np.zeros(part * len(notes) + int(0.22 * SR), dtype=np.float32)
    for idx, nf in enumerate(notes):
        seg_n = part + int(0.18 * SR)
        t = np.arange(seg_n) / SR
        tone = (np.sin(2 * np.pi * nf * t) * 0.65 + np.sin(4 * np.pi * nf * t) * 0.25) * np.exp(-t * 7.5)
        sig[idx * part: idx * part + seg_n] += tone
    save_wav("powerup.wav", sig, 0.85)

    # 9. Hoverboard activate sweep
    n = int(0.32 * SR)
    t = np.linspace(0, 1, n)
    f = 280.0 + 950.0 * (t ** 1.3)
    ph = freq_to_phase(f)
    sig = (0.6 * np.sin(ph) + 0.3 * np.sign(np.sin(ph * 0.5)) * 0.35) * np.sin(t * np.pi)
    save_wav("board_on.wav", sig, 0.78)

    # 10. Hoverboard shatter save!
    n = int(0.38 * SR)
    t = np.linspace(0, 1, n)
    shatter = rng.uniform(-1, 1, n).astype(np.float32) * np.exp(-t * 7.0) * 0.65
    sweep = np.sin(freq_to_phase(1400.0 * (0.22 ** t))) * np.exp(-t * 5.0) * 0.75
    save_wav("board_break.wav", shatter + sweep, 0.88)

    # 11. Distant dual-tone express train horn
    n = int(0.65 * SR)
    t = np.linspace(0, 1, n)
    env = np.minimum(1.0, t / 0.08) * np.minimum(1.0, (1.0 - t) / 0.18)
    s1 = np.sin(2 * np.pi * 277.18 * (t * 0.65))  # C#4
    s2 = np.sin(2 * np.pi * 349.23 * (t * 0.65))  # F4
    s3 = np.sin(2 * np.pi * 554.37 * (t * 0.65)) * 0.3
    horn = np.tanh((s1 + s2 + s3) * 1.15) * env
    save_wav("train_horn.wav", horn, 0.72)

    # 12. UI click pop
    n = int(0.065 * SR)
    t = np.linspace(0, 1, n)
    f = 720.0 + 380.0 * (1.0 - t)
    sig = np.sin(freq_to_phase(f)) * env_ad(n, 0.08, 3.0)
    save_wav("ui_click.wav", sig, 0.68)

    # 13. New Best celebratory chord
    notes = [523.25, 659.25, 783.99, 1046.50, 1318.51]
    seg = int(0.11 * SR)
    sig = np.zeros(seg * 4 + int(0.45 * SR), dtype=np.float32)
    for idx, nf in enumerate(notes):
        ln = int(0.42 * SR)
        t = np.arange(ln) / SR
        st = min(idx * seg, len(sig) - ln)
        tone = (np.sin(2 * np.pi * nf * t) * 0.6 + np.sin(4 * np.pi * nf * t) * 0.25) * np.exp(-t * 4.5)
        sig[st:st + ln] += tone
    save_wav("new_best.wav", sig, 0.85)


def make_music_loop():
    """Energetic, bright, funky 132 BPM 8-bar seamless electronic runner loop."""
    bpm = 132.0
    beat = 60.0 / bpm
    step = beat / 4.0  # 16th notes
    total_steps = 128  # 8 bars * 16 steps
    total_n = int(total_steps * step * SR)
    mix = np.zeros(total_n, dtype=np.float32)
    rng = np.random.default_rng(77)

    # Drum samples
    kick_n = int(0.19 * SR)
    kt = np.arange(kick_n) / SR
    kick = np.sin(freq_to_phase(165.0 * np.exp(-kt * 22.0) + 46.0)) * np.exp(-kt * 13.0)

    snare_n = int(0.14 * SR)
    st = np.arange(snare_n) / SR
    snare = (rng.uniform(-1, 1, snare_n).astype(np.float32) * 0.72 +
             np.sin(2 * np.pi * 210.0 * st) * 0.35) * np.exp(-st * 18.0)

    hat_n = int(0.055 * SR)
    ht = np.arange(hat_n) / SR
    hat = np.diff(np.concatenate([[0.0], rng.uniform(-1, 1, hat_n).astype(np.float32)])) * np.exp(-ht * 42.0) * 0.45

    def add_at(dst, src, pos):
        if pos >= len(dst):
            return
        ln = min(len(src), len(dst) - pos)
        dst[pos:pos + ln] += src[:ln]

    # Punchy funky beat across 8 bars
    for s in range(total_steps):
        p = int(s * step * SR)
        m = s % 16
        if m in (0, 4, 8, 12) or (s % 32 == 26):
            add_at(mix, kick * 0.90, p)
        if m in (4, 12):
            add_at(mix, snare * 0.56, p)
        if m % 2 == 1:
            add_at(mix, hat * (0.42 if m % 4 == 2 else 0.30), p)
        elif m in (0, 8):
            add_at(mix, hat * 0.16, p)

    # Chord progression in A minor / C major energetic street groove:
    # Bar 1-2: Am, Bar 3-4: F, Bar 5-6: C, Bar 7-8: G
    bass_roots = [110.0, 110.0, 87.31, 87.31, 130.81, 130.81, 98.0, 98.0]
    bass_pattern = [(0, 1.0), (3, 1.0), (6, 1.5), (8, 1.0), (10, 1.0), (12, 1.0), (14, 1.25)]
    for bar in range(8):
        root = bass_roots[bar]
        for stp, mult in bass_pattern:
            s = bar * 16 + stp
            pos = int(s * step * SR)
            ln = int(step * 1.65 * SR)
            t = np.arange(ln) / SR
            bf = root * mult
            # Warm punchy synth bass
            w = (np.sin(2 * np.pi * bf * t) * 0.72 +
                 np.sin(4 * np.pi * bf * t) * 0.25 +
                 np.tanh(2.2 * np.sin(2 * np.pi * bf * t)) * 0.18)
            env = np.minimum(1.0, t / 0.008) * np.exp(-t * 9.5)
            add_at(mix, w * env * 0.42, pos)

    # Bright catchy pluck melody hook (bars 1-8)
    # Frequencies for A minor pentatonic / C major
    N = {
        "A4": 440.0, "C5": 523.25, "D5": 587.33, "E5": 659.25, "G5": 783.99, "A5": 880.0,
        "F4": 349.23, "G4": 392.00, "B4": 493.88,
    }
    melody = [
        (0, "E5"), (2, "A5"), (4, "G5"), (6, "E5"), (8, "D5"), (10, "C5"), (12, "D5"), (14, "E5"),
        (16, "E5"), (18, "G5"), (20, "A5"), (24, "G5"), (26, "E5"), (28, "C5"), (30, "D5"),
        (32, "C5"), (34, "F4"), (36, "A4"), (38, "C5"), (40, "D5"), (42, "C5"), (44, "A4"), (46, "C5"),
        (48, "F4"), (50, "A4"), (52, "C5"), (56, "E5"), (58, "D5"), (60, "C5"), (62, "A4"),
        (64, "E5"), (66, "G5"), (68, "E5"), (70, "C5"), (72, "G5"), (74, "A5"), (76, "G5"), (78, "E5"),
        (80, "C5"), (82, "E5"), (84, "G5"), (88, "A5"), (90, "G5"), (92, "E5"), (94, "D5"),
        (96, "D5"), (98, "G5"), (100, "D5"), (102, "B4"), (104, "G4"), (106, "B4"), (108, "D5"), (110, "G5"),
        (112, "E5"), (114, "D5"), (116, "B4"), (120, "G5"), (122, "E5"), (124, "D5"), (126, "E5"),
    ]
    for s, note in melody:
        nf = N[note]
        pos = int(s * step * SR)
        ln = int(step * 1.9 * SR)
        t = np.arange(ln) / SR
        saw = (2.0 * ((t * nf) % 1.0) - 1.0)
        sq = np.sign(np.sin(2 * np.pi * nf * t))
        pluck = (0.55 * np.sin(2 * np.pi * nf * t) + 0.25 * saw + 0.15 * sq)
        env = np.minimum(1.0, t / 0.006) * np.exp(-t * 10.0)
        add_at(mix, pluck * env * 0.20, pos)

    # Gentle soft limiter
    mix = np.tanh(mix * 1.15)
    save_wav("music_loop.wav", mix, 0.76)


if __name__ == "__main__":
    make_sfx()
    make_music_loop()
    print("ALL AUDIO GENERATED ->", OUT_DIR)
