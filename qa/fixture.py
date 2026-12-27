"""Generate original, deterministic QA audio; no external music or API."""
import array, math, random, wave, sys
from pathlib import Path

dest = Path(sys.argv[1])
dest.mkdir(parents=True, exist_ok=True)
sr = 44100
rng = random.Random(158)
out = array.array("h")
chords = [(48, 55, 62, 64), (45, 52, 59, 60), (53, 60, 64, 69), (43, 50, 57, 59)]
melody = [76, 79, 77, 74, 72, 76, 71, 74, 69, 72, 76, 77, 74, 71, 69, 67]
def hz(n): return 440 * 2 ** ((n - 69) / 12)
ch = [[hz(n) for n in group] for group in chords]
m = [hz(n) for n in melody]
for i in range(sr * 20):
    t = i / sr
    phase = t % .5
    note = int(t * 2)
    if t < 2 or 18 <= t:
        y = 0
    elif t < 5:
        y = .4 * math.sin(2 * math.pi * 85 * t)
    elif t < 8:
        y = .3 * math.sin(2 * math.pi * 4500 * t)
    else:
        env = math.exp(-phase * 9)
        bass = math.sin(2 * math.pi * ch[(note // 4) % 4][0] / 2 * t)
        harmony = sum(math.sin(2 * math.pi * f * t) for f in ch[(note // 4) % 4]) * .04
        lead = math.sin(2 * math.pi * m[note % len(m)] * t) * .10 * env
        kick = math.sin(2 * math.pi * 65 * phase) * .2 * math.exp(-phase * 25)
        y = harmony + .12 * bass * env + lead + kick + .03 * rng.uniform(-1, 1) * env
    out.append(int(max(-1, min(1, y)) * 32767))
with wave.open(str(dest / "source.wav"), "wb") as w:
    w.setparams((1, 2, sr, 0, "NONE", "not compressed"))
    w.writeframes(out.tobytes())
