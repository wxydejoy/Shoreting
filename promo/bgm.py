#!/usr/bin/env python3
"""原创 BGM「星海钢琴」——致敬守岸人花房钢琴意象，纯合成无版权负担。
柔板 ~66bpm，Ab 大调梦境和声：Abmaj7 → Dbmaj7 → Fm7 → Eb，钢琴琶音 + 氛围 pad + 星尘铃。"""
import math, wave, struct, random

SR = 44100
DUR = 74.0
N = int(SR * DUR)
random.seed(20260227)  # 守岸人生日

def midi_hz(m):
    return 440.0 * 2 ** ((m - 69) / 12)

L = [0.0] * N
R = [0.0] * N

def add_tone(start, freq, dur, vol, pan=0.0, bright=1.0):
    """钢琴质感：多分音指数衰减"""
    i0 = int(start * SR)
    n = int(dur * SR)
    parts = [(1, 1.0, 1.3), (2, 0.5 * bright, 0.75), (3, 0.24 * bright, 0.5), (4, 0.11 * bright, 0.35)]
    for k in range(n):
        idx = i0 + k
        if idx >= N:
            break
        t = k / SR
        env = min(1.0, t / 0.008) * math.exp(-t * (1.1 + freq / 800))
        s = 0.0
        for mult, amp, _dec in parts:
            s += amp * math.sin(2 * math.pi * freq * mult * t)
        s *= env * vol
        gl = math.cos((pan + 1) * math.pi / 4)
        gr = math.sin((pan + 1) * math.pi / 4)
        L[idx] += s * gl
        R[idx] += s * gr

def add_pad(start, midis, dur, vol):
    """氛围 pad：微失谐正弦，慢起慢收"""
    i0 = int(start * SR)
    n = int(dur * SR)
    for k in range(n):
        idx = i0 + k
        if idx >= N:
            break
        t = k / SR
        env = min(1.0, t / 2.2) * min(1.0, (dur - t) / 2.0)
        s = 0.0
        for m in midis:
            f = midi_hz(m)
            s += math.sin(2 * math.pi * f * 0.999 * t) + math.sin(2 * math.pi * f * 1.001 * t)
        s *= env * vol / len(midis)
        L[idx] += s * 0.72
        R[idx] += s * 0.78

def add_bell(start, freq, vol, pan):
    i0 = int(start * SR)
    n = int(1.6 * SR)
    for k in range(n):
        idx = i0 + k
        if idx >= N:
            break
        t = k / SR
        env = math.exp(-t * 3.2) * min(1.0, t / 0.004)
        s = (math.sin(2 * math.pi * freq * t) + 0.4 * math.sin(2 * math.pi * freq * 2.76 * t)) * env * vol
        L[idx] += s * math.cos((pan + 1) * math.pi / 4)
        R[idx] += s * math.sin((pan + 1) * math.pi / 4)

CHORDS = [
    [44, 56, 60, 63, 67],   # Ab: bass Ab2 + Abmaj7
    [37, 61, 65, 68, 72],   # Db: bass Db2 + Dbmaj7
    [41, 53, 56, 60, 63],   # Fm
    [39, 51, 55, 58, 62],   # Eb
]
EIGHTH = 60.0 / 66 / 2          # 0.4545s
BAR = EIGHTH * 8
arp_pat = [0, 2, 3, 4, 3, 2, 1, 2]  # 琶音在琶音域音里的顺序

t = 0.0
ci = 0
cycle = 0
while t < DUR - 3.0:
    ch = CHORDS[ci % 4]
    bass = ch[0]
    tones = ch[1:] + [ch[1] + 12, ch[2] + 12]  # 琶音域
    add_pad(t, ch[1:], BAR + 0.6, 0.055)
    add_tone(t, midi_hz(bass), BAR, 0.16, pan=-0.12, bright=0.7)
    for e in range(8):
        note = tones[arp_pat[e] % len(tones)]
        vol = 0.17 if e % 4 == 0 else 0.13
        pan = -0.35 + 0.7 * (e / 7)
        add_tone(t + e * EIGHTH, midi_hz(note + (12 if e == 7 else 0)), 1.9, vol, pan)
    # 星尘铃：每小节一次，高音域五声
    pent = [80, 82, 84, 87, 89, 92]
    if cycle % 2 == 0:
        add_bell(t + random.uniform(0.4, 2.8), midi_hz(random.choice(pent)), 0.05, random.uniform(-0.6, 0.6))
    t += BAR
    ci += 1
    if ci % 4 == 0:
        cycle += 1

# 简易混响：指数衰减噪声 IR 的 FFT 卷积
try:
    import numpy as np
    ir_n = int(1.4 * SR)
    rng = np.random.RandomState(7)
    ir = rng.randn(ir_n) * np.exp(-np.arange(ir_n) / (SR * 0.45))
    ir /= np.sqrt((ir ** 2).sum())
    def conv(x):
        n = 1
        while n < len(x) + len(ir):
            n <<= 1
        X = np.fft.rfft(np.pad(x, (0, n - len(x))))
        H = np.fft.rfft(np.pad(ir, (0, n - len(ir))))
        y = np.fft.irfft(X * H)[: len(x)]
        return y
    nl = conv(np.array(L))
    nr = conv(np.array(R))
    WET = 0.34
    Lw = [L[i] + WET * nl[i] for i in range(N)]
    Rw = [R[i] + WET * nr[i] for i in range(N)]
except ImportError:
    Lw, Rw = L, R

# 归一化 + 淡入淡出
peak = max(max(abs(v) for v in Lw), max(abs(v) for v in Rw))
g = 0.85 / peak
fade_in = int(1.2 * SR)
fade_out = int(2.8 * SR)
with wave.open("audio/bgm74.wav", "wb") as w:
    w.setnchannels(2)
    w.setsampwidth(2)
    w.setframerate(SR)
    frames = bytearray()
    for i in range(N):
        fi = min(1.0, i / fade_in) * min(1.0, (N - i) / fade_out)
        l = int(max(-1, min(1, Lw[i] * g * fi)) * 32767)
        r = int(max(-1, min(1, Rw[i] * g * fi)) * 32767)
        frames += struct.pack("<hh", l, r)
    w.writeframes(bytes(frames))
print("bgm.wav written:", DUR, "s")
