"""Small targeted recording pass on an ephemeral KVM device."""
import json
import time
import runtime as a
from supplement import Additional
from plan import catalog
import library_matrix as media

s = Additional(a)
s.player()
s.play(False)
s.effect_settings(True,90)
names = catalog("target-source")
scores = {}
for tid in ("p02","p12","p49","p13"):
    a.search_theme(tid,names[tid])
    s.play_state(False)
    time.sleep(1)
    item = s.audio_video(tid,s.repeat_clicks,6)
    s.play_state(False)
    peak = item.get("max_rms_dbfs")
    print("UI output",tid,peak,flush=True)
    scores[tid] = peak
    (a.OUT/"clicks.json").write_text(json.dumps(scores))
    raw = a.OUT / item["video"]
    if raw.name.endswith("-screen.mp4") and item.get("qemu_pcm_bytes"):
        wav = a.OUT / raw.name.replace("-screen.mp4","-capture.wav")
        mixed = a.OUT / raw.name.replace("-screen.mp4","-video.mp4")
        a.cmd("ffmpeg","-v","error","-y","-i",str(raw),"-i",str(wav),"-map","0:v:0","-map","1:a:0",
              "-c:v","copy","-c:a","aac",str(mixed))
s.effect_settings(False,30)

# A middle entry makes the true reorder visible even if random returns sorted tail.
media.count = 6
media.prepare()
media.index()
s.library()
s.tap(rid="navSearch")
s.set_text("MMX00",rid="searchField")
s.hide_keyboard()
s.tap(rid="text1",pattern="MMX002")
s.play_state(True)
s.player()
s.expect(rid="trackName",pattern="MMX002")
s.tap(rid="btnQueue")
s.expect(rid="queueList")
def rows():
    return [n.get("text")[:6] for n in s.root().iter("node") if n.get("resource-id")==f"{a.PKG}:id/text1"]
order = rows()
print("Original",order,flush=True)
assert len(order)==6 and order[0]!="MMX002"
def toggle(shuffled):
    s.tap(rid="queueShuffle")
    s.check_pref("shuffle",shuffled,False)
    time.sleep(.65)
    s.play_state(True)
    order = rows()
    print("Shuffled" if shuffled else "Restored",order,flush=True)
    return order
def check():
    after = toggle(True)
    assert sorted(order)==sorted(after) and after[0]=="MMX002"
    assert toggle(False)==order
clip = a.record("interaction-queue",seconds=8,action=check)
assert not clip["action_error"],clip
after = toggle(True)
chosen = after[2]
s.tap(rid="text1",pattern=chosen,long=True)
s.tap(text="Убрать")
s.wait(lambda: chosen not in rows() and len(rows())==5,"remove selected occurrence")
assert toggle(False)==[k for k in order if k!=chosen]
s.tap(rid="queueBack")
s.expect(rid="trackName",pattern="MMX002")
s.play_state(True)
print("Shuffle, removal and restore passed",flush=True)
assert all(db is not None and db > -65 for db in scores.values()),scores
