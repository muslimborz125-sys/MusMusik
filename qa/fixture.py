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

# Distinct second track: silence, midrange, bass pulses, stepped tempo/gain,
# sharp transitions, treble and a second original motif.
out = array.array("h")
rng = random.Random(773)
motif = [67, 74, 69, 72, 76, 71, 79, 74, 66, 70, 73, 68]
for i in range(sr * 24):
    t = i / sr
    if t < 2 or 22 <= t:
        y = 0.
    elif t < 5:
        y = .32*math.sin(2*math.pi*700*t)
    elif t < 9:
        phase=(t-5)%.75
        y=.5*math.sin(2*math.pi*55*phase)*math.exp(-phase*7)
    elif t < 18:
        period=.55 if t < 13 else .36
        phase=(t-9)%period
        note=int((t-9)/period)
        gain=.45 if t < 13 else .85
        lead=math.sin(2*math.pi*hz(motif[note%len(motif)])*t)*math.exp(-phase*4)
        bass=math.sin(2*math.pi*hz(chords[note//4%4][0]-12)*t)*math.exp(-phase*5)
        kick=math.sin(2*math.pi*60*phase)*math.exp(-phase*24)
        y=gain*(.17*lead+.20*bass+.30*kick+.04*rng.uniform(-1,1)*math.exp(-phase*18))
    else:
        f=4500 if int(t*2)%2==0 else 9000
        y=.18*math.sin(2*math.pi*f*t)
    out.append(int(max(-1,min(1,y))*32767))
with wave.open(str(dest / "source-alt.wav"),"wb") as w:
    w.setparams((1,2,sr,0,"NONE","not compressed"))
    w.writeframes(out.tobytes())
