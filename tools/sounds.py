"""Sons de navigation de Nova (WAV 16 bits mono 44,1 kHz).
Usage : python sounds.py <dossier> [style]   -> snd_focus / snd_select / snd_back
        python sounds.py <dossier> demo      -> une démo par style (déplacements puis sélection)"""
import math, random, struct, sys, wave, os

RATE = 44100

def tone(dur, parts, f0, f1, tau, amp, attack=0.003, noise=0.0, lp=0.0):
    n = int(RATE * dur); ph = [0.0] * len(parts); out = []; y = 0.0
    rnd = random.Random(7)
    for i in range(n):
        t = i / RATE
        f = f0 * (f1 / f0) ** min(1.0, t / dur)          # glissement exponentiel
        env = (1 - math.exp(-t / attack)) * math.exp(-t / tau)
        s = 0.0
        for k, (m, g, dk) in enumerate(parts):            # dk : amortissement propre du partiel
            ph[k] += 2 * math.pi * f * m / RATE
            s += g * math.sin(ph[k]) * math.exp(-t / (tau * dk))
        if noise:
            x = rnd.uniform(-1, 1) * noise
            y += (x - y) * lp                              # bruit filtré passe-bas (souffle doux)
            s += y
        fade = min(1.0, (n - i) / (RATE * 0.006))
        out.append(s * env * fade * amp)
    return out

def click(hi, tau_hi, body, tau_body, amp):
    """Clic tactile façon Apple TV : transitoire aigu très court + petit « corps » grave."""
    a = tone(0.03, [(1, 1.0, 1)], hi, hi * 0.97, tau_hi, amp, 0.0003)
    b = tone(0.03, [(1, 1.0, 1)], body, body * 0.9, tau_body, amp * 0.8, 0.0008)
    return [x + y for x, y in zip(a, b)]

STYLES = {
    # Choisi à l'écoute : clic net et très bref, même son pour tout, plus franc à la sélection
    "clic": dict(
        focus=lambda: click(3200, 0.0012, 300, 0.004, 0.16),
        select=lambda: click(3200, 0.0012, 300, 0.004, 0.26),
        back=lambda: click(2600, 0.0012, 260, 0.004, 0.20)),
}

def write(path, samples):
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(struct.pack("<%dh" % len(samples), *(int(max(-1, min(1, s)) * 32767) for s in samples)))

def silence(sec): return [0.0] * int(RATE * sec)

if __name__ == "__main__":
    d = sys.argv[1]; style = sys.argv[2] if len(sys.argv) > 2 else "clic"
    if style == "demo":
        for name, st in STYLES.items():
            seq = silence(0.3)
            for _ in range(4): seq += st["focus"]() + silence(0.22)       # 4 déplacements
            seq += silence(0.2) + st["select"]() + silence(0.6) + st["back"]() + silence(0.4)
            write(os.path.join(d, "demo_" + name + ".wav"), seq)
    else:
        st = STYLES[style]
        for k in ("focus", "select", "back"): write(os.path.join(d, "snd_" + k + ".wav"), st[k]())
