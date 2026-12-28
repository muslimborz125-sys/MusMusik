"""MediaStore exercise on a disposable Android 11 device. No external media."""
from pathlib import Path
import json
import time
import xml.etree.ElementTree as ET
import runtime as a
from interactions import Suite, bounds
from plan import catalog

ids = ["p04","p13","p15","p24","p42","p47"]
root = Path("Matrix")
requested = a.REQ.get("compact_covers", False)
count = len(ids) if requested else 600
log = {"frames": [], "errors": []}

def prepare():
    root.mkdir(exist_ok=True)
    # Use distinct illustrations shipped in the project as embedded JPEGs.
    # Vary aspect ratio, saturation and illumination. The original source is unchanged.
    for i, (sheet, crop) in enumerate([
        ("e", "300:480:6:10"), ("g","304:304:946:710"), ("a","490:280:515:350"),
        ("b","500:500:1028:280"), ("f","302:510:633:65"), ("c","510:370:0:270")
    ]):
        picture = f"cover-{i}.jpg"
        a.cmd("ffmpeg","-v","error","-y","-i",f"target-source/app/src/main/res/drawable-nodpi/scene_{sheet}.webp",
              "-vf","crop="+crop,"-frames:v","1",str(a.OUT/picture))
    for i in range(count):
        if i%100==0: print("Preparing",i,"of",count,flush=True)
        long = "Огни у последней станции · Across the Water — Extended Edition 🎧" if i%2==0 else "A Long Way Home — Ночной экспресс через весь город"
        artist = "Александра Лесная & Northern Ensemble" if i<6 else f"Ансамбль {i%37:02d}"
        tag = f"MMX{i:03d}"
        photo = ["-i",str(a.OUT/f"cover-{i}.jpg"),"-map","0:a","-map","1:v","-disposition:v","attached_pic"] if i<6 else []
        a.cmd("ffmpeg","-v","error","-y","-i","fixture/QA-Original-Test.mp3",*photo,
              "-t","60" if i < 6 else "32","-c","copy","-id3v2_version","3",
              "-metadata","title="+tag+" "+long,"-metadata","artist="+artist,
              "-metadata",f"album=Матрица {i%60:02d}",str(root/f"{tag}.mp3"))

def index():
    print("Indexing on Android", flush=True)
    a.shell("am","force-stop",a.PKG)
    path = "/storage/emulated/0/Music/Matrix"
    a.adb("push",str(root),"/storage/emulated/0/Music/",timeout=120)
    a.shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file://"+path,timeout=60)
    def scanned():
        rows = a.shell("content","query","--uri","content://media/external/audio/media",
                       "--projection","_display_name:title:is_music:duration",timeout=30)
        (a.OUT/"index.txt").write_text(rows)
        log["indexed"] = sum("MMX" in r and "is_music=1" in r for r in rows.splitlines())
        return log["indexed"] == count
    time.sleep(4)
    if not scanned():
        a.shell("for f in "+path+"/*.mp3; do content call --uri content://media --method scan_file --arg \"$f\" >/dev/null; done",timeout=300)
    a.wait_for(scanned,f"{count} local audio files",50)

def compact(suite, themes):
    for i, tid in enumerate(ids):
        if requested and tid not in a.REQ["theme_ids"]:
            continue
        print("Checking embedded artwork and labels", tid, flush=True)
        try:
            suite.restart_library()
            suite.tap(rid="navSearch")
            tag = f"MMX{i:03d}"
            suite.set_text(tag,rid="searchField")
            suite.hide_keyboard()
            hit = suite.expect(rid="text1",pattern=tag)
            a.capture("single-"+tid)
            suite.tap_node(hit)
            suite.play_state(True)
            suite.player()
            suite.expect(rid="trackName",pattern=tag)
            a.search_theme(tid,themes[tid])
            a.shell("wm","size","540x1080")
            for scale in ["1.0","1.3","1.5"]:
                a.shell("settings","put","system","font_scale",scale)
                time.sleep(2)
                suite.expect(rid="trackName",pattern=tag)
                assert a.active_theme() == tid
                name = f"compact-{tid}-{scale}"
                ui = a.dump()
                (a.OUT/(name+".xml")).write_bytes(ET.tostring(ui,encoding="utf-8"))
                frame = {"id":tid,"scale":scale,"file":a.capture(name),"boxes":{}}
                log["frames"].append(frame)
                for key in ["trackName","artistText","timeText","btnPrev","btnNext","btnPlay","btnShuffle","btnRepeat","btnStop","btnHeart","btnQueue"]:
                    hit = a.node(ui,rid=key)
                    rect = bounds(hit[0]) if hit else None
                    frame["boxes"][key] = rect
                    if not rect or (key.startswith("btn") and min(rect[2]-rect[0],rect[3]-rect[1])<72):
                        log["errors"].append([name,key,rect])
                if scale == "1.5":
                    suite.tap(rid="trackName")
                    a.capture(name+"-expanded")
                    suite.tap(rid="trackName")
        except Exception as e:
            a.capture("failure-"+tid)
            log["errors"].append([tid,str(e)])
        finally:
            a.shell("settings","put","system","font_scale","1.0")
            a.shell("wm","size","720x1280")
            time.sleep(1)
            (a.OUT/"matrix.json").write_text(json.dumps(log,ensure_ascii=False,indent=2))

def main():
    prepare()
    index()
    suite = Suite(a,False)
    suite.library()
    if requested:
        compact(suite, catalog("target-source"))
        assert len(log["frames"]) == 3 * len(a.REQ["theme_ids"]) and not log["errors"], log["errors"]
        return
    def first():
        return suite.expect(rid="text1").get("text")
    log["before"] = first()
    a.capture("long-list")
    for _ in range(4):
        suite.swipe(372,930,372,330,180)
    time.sleep(.8)
    log["after"] = first()
    assert log["before"] != log["after"]
    a.capture("long-scrolled")
    for tab in ["tabAlbums","tabArtists","tabTracks"]:
        suite.tap(rid=tab)
        time.sleep(1)
        a.capture("long-"+tab)
    suite.tap(rid="navSearch")
    suite.set_text("MMX599",rid="searchField")
    suite.hide_keyboard()
    suite.expect(rid="text1",pattern="MMX599")
    a.capture("long-search-last")
    suite.tap(rid="clearSearch")
    names = catalog("target-source")
    compact(suite, names)
    # Reuse the last embedded picture while changing just the frame.
    suite.player()
    for tid in ["p28","p30","p45","p38"]:
        a.search_theme(tid,names[tid])
        suite.expect(rid="trackName",pattern="MMX005")
    assert len(log["frames"]) == 18 and not log["errors"], log["errors"]

if __name__ == "__main__":
    try:
        main()
    finally:
        (a.OUT/"matrix.json").write_text(json.dumps(log,ensure_ascii=False,indent=2))
