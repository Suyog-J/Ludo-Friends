"""Generate original synthesized WAV sound effects and background music for Ludo Friends Online.

Uses only Python's standard library (wave, math, struct, random) so there are zero copyright issues.
Outputs into android/app/src/main/res/raw/.
"""

from __future__ import annotations

import math
import random
import struct
import wave
from pathlib import Path

SAMPLE_RATE = 22050
OUT_DIR = Path(__file__).resolve().parent.parent / "android" / "app" / "src" / "main" / "res" / "raw"


def write_wav(name: str, samples: list[float]) -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / f"{name}.wav"
    with wave.open(str(path), "w") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for s in samples:
            clamped = max(-0.98, min(0.98, s))
            frames.extend(struct.pack("<h", int(clamped * 32767)))
        wf.writeframes(bytes(frames))
    print(f"Generated {path.name} ({len(samples) / SAMPLE_RATE:.2f}s)")


def tone(freq: float, dur: float, vol: float = 0.5, wave_type: str = "sine", decay: float = 4.0) -> list[float]:
    n = int(SAMPLE_RATE * dur)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-decay * t / max(dur, 1e-4))
        phase = 2 * math.pi * freq * t
        if wave_type == "sine":
            val = math.sin(phase)
        elif wave_type == "triangle":
            val = (2 / math.pi) * math.asin(math.sin(phase))
        elif wave_type == "square":
            val = 0.5 if math.sin(phase) >= 0 else -0.5
        else:
            val = math.sin(phase)
        attack = min(1.0, i / max(1, int(SAMPLE_RATE * 0.005)))
        out.append(val * env * attack * vol)
    return out


def mix(tracks: list[tuple[float, list[float]]], total_dur: float) -> list[float]:
    buf = [0.0] * int(SAMPLE_RATE * total_dur)
    for start_s, samples in tracks:
        offset = int(start_s * SAMPLE_RATE)
        for i, s in enumerate(samples):
            idx = offset + i
            if 0 <= idx < len(buf):
                buf[idx] += s
    return buf


def generate_all() -> None:
    rng = random.Random(42)

    # 1. Button click
    write_wav("sfx_click", tone(780, 0.055, 0.45, "triangle", 5.0))

    # 2. Dice rolling (woody rattle)
    rattle = []
    for k in range(7):
        click_t = k * 0.055 + rng.uniform(-0.008, 0.008)
        f = rng.uniform(280, 620)
        rattle.append((click_t, tone(f, 0.04, 0.45, "triangle", 6.0)))
        rattle.append((click_t + 0.01, tone(f * 1.9, 0.025, 0.2, "sine", 7.0)))
    write_wav("sfx_dice_roll", mix(rattle, 0.45))

    # 3. Dice land
    write_wav("sfx_dice_land", mix([(0.0, tone(220, 0.12, 0.6, "triangle", 6.0)), (0.01, tone(540, 0.07, 0.35, "sine", 7.0))], 0.15))

    # 4. Token leave base (cheerful pop)
    pop = []
    for i, f in enumerate([392.0, 523.25, 659.25]):
        pop.append((i * 0.055, tone(f, 0.12, 0.45, "triangle", 4.0)))
    write_wav("sfx_leave_base", mix(pop, 0.30))

    # 5. Token step movement (soft wooden tap)
    write_wav("sfx_step", mix([(0.0, tone(520, 0.06, 0.42, "triangle", 6.0)), (0.0, tone(260, 0.06, 0.25, "sine", 6.0))], 0.08))

    # 6. Token capture (punchy descending zing)
    cap = [
        (0.0, tone(660, 0.12, 0.5, "square", 5.0)),
        (0.06, tone(440, 0.14, 0.5, "triangle", 4.5)),
        (0.14, tone(293.66, 0.22, 0.55, "triangle", 3.5)),
        (0.0, tone(180, 0.2, 0.4, "sine", 5.0)),
    ]
    write_wav("sfx_capture", mix(cap, 0.40))

    # 7. Safe square landing (gentle chime)
    write_wav("sfx_safe", mix([(0.0, tone(587.33, 0.18, 0.35, "sine", 3.5)), (0.08, tone(880.0, 0.26, 0.32, "sine", 3.5))], 0.36))

    # 8. Home lane entry (warm ascending shimmer)
    hl = [(i * 0.065, tone(f, 0.18, 0.38, "sine", 3.5)) for i, f in enumerate([523.25, 659.25, 783.99])]
    write_wav("sfx_home_lane", mix(hl, 0.38))

    # 9. Token finished (sparkling fanfare)
    fin = [(i * 0.07, tone(f, 0.25, 0.4, "triangle", 3.0)) for i, f in enumerate([523.25, 659.25, 783.99, 1046.5])]
    write_wav("sfx_token_finish", mix(fin, 0.55))

    # 10. Victory fanfare
    vic = [
        (0.0, tone(523.25, 0.20, 0.45, "triangle", 2.5)),
        (0.14, tone(659.25, 0.20, 0.45, "triangle", 2.5)),
        (0.28, tone(783.99, 0.20, 0.45, "triangle", 2.5)),
        (0.42, tone(1046.5, 0.55, 0.50, "triangle", 2.0)),
        (0.42, tone(523.25, 0.55, 0.30, "sine", 2.0)),
        (0.42, tone(659.25, 0.55, 0.28, "sine", 2.0)),
        (0.42, tone(783.99, 0.55, 0.28, "sine", 2.0)),
    ]
    write_wav("sfx_victory", mix(vic, 1.05))

    # 11. Defeat sting
    dfd = [
        (0.0, tone(392.0, 0.24, 0.4, "triangle", 2.8)),
        (0.22, tone(349.23, 0.24, 0.4, "triangle", 2.8)),
        (0.44, tone(311.13, 0.45, 0.42, "sine", 2.2)),
    ]
    write_wav("sfx_defeat", mix(dfd, 0.95))

    # 12. Player joined
    write_wav("sfx_player_join", mix([(0.0, tone(523.25, 0.14, 0.35, "sine", 4.0)), (0.09, tone(783.99, 0.20, 0.38, "sine", 3.5))], 0.32))

    # 13. Player disconnected
    write_wav("sfx_player_leave", mix([(0.0, tone(440.0, 0.14, 0.32, "sine", 4.0)), (0.10, tone(293.66, 0.22, 0.32, "sine", 3.5))], 0.34))

    # 14. Notification
    write_wav("sfx_notify", mix([(0.0, tone(880.0, 0.12, 0.3, "sine", 4.5)), (0.08, tone(1174.66, 0.18, 0.25, "sine", 4.0))], 0.28))

    # 15. Error buzz
    write_wav("sfx_error", mix([(0.0, tone(210.0, 0.14, 0.38, "square", 5.0)), (0.11, tone(165.0, 0.18, 0.38, "square", 4.5))], 0.32))

    # Background music: gentle 8-second marimba-style loop (C major / A minor)
    bpm = 112.0
    beat = 60.0 / bpm
    melody = [
        261.63, 329.63, 392.00, 329.63, 440.00, 392.00, 329.63, 293.66,
        261.63, 329.63, 392.00, 523.25, 440.00, 392.00, 349.23, 293.66,
    ]
    bass = [130.81, 164.81, 110.00, 146.83]
    tracks: list[tuple[float, list[float]]] = []
    for i, f in enumerate(melody):
        t = i * beat
        tracks.append((t, tone(f, beat * 0.85, 0.16, "sine", 3.5)))
        tracks.append((t, tone(f * 2, beat * 0.4, 0.05, "triangle", 5.0)))
    for i, f in enumerate(bass):
        t = i * beat * 4
        tracks.append((t, tone(f, beat * 3.8, 0.14, "sine", 2.0)))
    write_wav("bgm_ludo_loop", mix(tracks, len(melody) * beat))


if __name__ == "__main__":
    generate_all()
