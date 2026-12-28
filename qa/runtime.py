"""Black-box checks against the installed APK, never the application's source."""
import array, json, math, os, re, subprocess as sp, sys, time, wave
from pathlib import Path
import xml.etree.ElementTree as ET
from plan import catalog, select

PKG = "com.musmusik.app"
WIDTH=int(os.environ.get("QA_WIDTH",720))
HEIGHT=int(os.environ.get("QA_HEIGHT",1280))
DENSITY=int(os.environ.get("QA_DENSITY",240))
OUT = Path(os.environ.get("QA_OUT", "qa-results"))
OUT.mkdir(parents=True, exist_ok=True)
REPORT = {"checks": {}, "themes": [], "errors": []}
REQ = json.loads(Path("qa/request.json").read_text())
REPORT.update({k: REQ[k] for k in ("build_run_id", "target_sha", "target_branch", "scope")})
REPORT["device"]={"api_level":int(os.environ.get("QA_API",30)),"width":WIDTH,"height":HEIGHT,"density":DENSITY}
DEVICE = None

def cmd(*args, timeout=30, check=True, data=None):
    p = sp.run(args, input=data, capture_output=True, timeout=timeout)
    if check and p.returncode:
        raise RuntimeError(f"{args[0]} {args[1:3]}: {p.stderr.decode(errors='replace')[-500:]} {p.stdout.decode(errors='replace')[-300:]}")
    return p.stdout

def adb(*args, timeout=30, check=True, data=None):
    return cmd("adb", *args, timeout=timeout, check=check, data=data)

def shell(*args, **kw):
    return adb("shell", *args, **kw).decode(errors="replace").strip()

def wait_for(fn, label, timeout=35):
    deadline = time.monotonic() + timeout
    last = None
    while time.monotonic() < deadline:
        try:
            result = fn()
            if result: return result
        except (RuntimeError, sp.TimeoutExpired, ET.ParseError) as e:
            last = str(e)
        time.sleep(1)
    raise RuntimeError(f"Timeout: {label}; {last or 'condition not met'}")

def dump():
    # The adb CLI dump waits for idle and returns stale XML on animated screens.
    # UIAutomator2's idle timeout defaults to zero.
    global DEVICE
    import uiautomator2 as u2
    try:
        if DEVICE is None:
            DEVICE=u2.connect("emulator-5554")
            DEVICE.settings["wait_timeout"]=3.0
        xml=DEVICE.dump_hierarchy(compressed=False)
        (OUT/"last-ui.xml").write_text(xml)
        return ET.fromstring(xml)
    except Exception as e:
        raise RuntimeError(f"UIAutomator2 hierarchy failed: {e}") from e

def node(root, *, text=None, rid=None, desc=None, klass=None):
    for n in root.iter("node"):
        if text is not None and n.get("text") != text: continue
        if rid is not None and n.get("resource-id") != f"{PKG}:id/{rid}": continue
        if desc is not None and n.get("content-desc") != desc: continue
        if klass is not None and n.get("class") != klass: continue
        b = list(map(int, re.findall(r"\d+", n.get("bounds", ""))))
        if len(b)==4 and b[2]>b[0] and b[3]>b[1]: return n, ((b[0]+b[2])//2,(b[1]+b[3])//2)
    return None

def click(*, scroll=False, **sel):
    def locate():
        hit = node(dump(), **sel)
        if not hit and scroll:
            shell("input","swipe",str(WIDTH//2),str(int(HEIGHT*.84)),str(WIDTH//2),str(int(HEIGHT*.28)),"260")
        return hit
    hit = wait_for(locate, f"UI {sel}", 45)
    shell("input", "tap", *map(str, hit[1]))
    time.sleep(.5)

def capture(name):
    p = OUT / f"{name}.png"
    data = adb("exec-out", "screencap", "-p", timeout=20)
    if not data.startswith(b"\x89PNG\r\n\x1a\n"): raise RuntimeError("Invalid screenshot")
    p.write_bytes(data)
    return p.name

def pref():
    raw = shell("run-as", PKG, "cat", "shared_prefs/musmusik.xml")
    return ET.fromstring(raw)

def active_theme():
    n = pref().find("./string[@name='theme_id']")
    return n.text if n is not None else None

def media_state():
    s = shell("dumpsys", "media_session")
    (OUT / "media-session.txt").write_text(s)
    # A debug emulator may also contain other system media sessions.
    for block in re.split(r"\n\s*Session #\d+:|\n\s*SessionRecord", s):
        if PKG in block and re.search(r"state\s*=\s*3(?:\D|$)", block):
            return True
    # Match the app package and playback state in the same nearby record.
    return bool(re.search(rf"{re.escape(PKG)}[\s\S]{{0,1500}}?state\s*=\s*3(?:\D|$)", s))

def playing_time():
    n = node(dump(), rid="timeText")
    if n:
        x = n[0].get("text", "")
        if re.fullmatch(r"\d+:\d+", x):
            m, s = map(int,x.split(":"))
            return 60*m+s
    return None

def search_theme(tid,name):
    click(desc="Темы и оформление")
    click(klass="android.widget.EditText",scroll=True)
    # Set exact query instead of typing into possibly retained text.
    DEVICE(className="android.widget.EditText").set_text(name)
    wait_for(lambda:node(dump(),text=name,klass="android.widget.EditText"),f"exact query {name}",10)
    ime=shell("dumpsys","input_method",timeout=10)
    if "mInputShown=true" in ime or "mIsInputViewShown=true" in ime:
        shell("input","keyevent","4")
    # Search filters the catalog to the matching card. Use small bounded swipes
    # rather than jumping past its label and endlessly scrolling into settings.
    hit=None
    for _ in range(6):
        hit=node(dump(),text=name,klass="android.widget.TextView")
        if hit: break
        shell("input","swipe",str(WIDTH//2),str(int(HEIGHT*.77)),str(WIDTH//2),str(int(HEIGHT*.44)),"320")
        time.sleep(.65)
    if not hit:
        capture(f"search-failure-{tid}")
        raise RuntimeError(f"Exact filtered theme card not visible: {name}")
    shell("input","tap",*map(str,hit[1]))
    wait_for(lambda:active_theme()==tid,f"theme {tid} persisted",15)
    capture(f"theme-{tid}-selected")
    shell("input","keyevent","4")
    wait_for(lambda:node(dump(),rid="trackName"),"player after selection")
    time.sleep(2.5)
    root=dump()
    (OUT/f"theme-{tid}-ui.xml").write_bytes(ET.tostring(root, encoding="utf-8"))
    return capture(f"theme-{tid}-player")

def theme_press_probe(tid):
    """Tap a real player control and restore its previous state; no direct preference writes."""
    n=int(tid[1:]) if re.fullmatch(r"p\d+",tid) else sum(map(ord,tid))
    rid=("btnShuffle","btnRepeat","btnHeart")[n%3]
    hit=node(dump(),rid=rid)
    if not hit: raise RuntimeError(f"Control not visible: {rid}")
    before=hit[0].get("content-desc")
    def sig():
        h=node(dump(),rid=rid)
        return h[0].get("content-desc") if h else None
    shell("input","tap",*map(str,hit[1]))
    changed=wait_for(lambda:(x if (x:=sig()) is not None and x!=before else None),f"{rid} changed",8)
    for _ in range(2 if rid=="btnRepeat" else 1):
        shell("input","tap",*map(str,hit[1])); time.sleep(.4)
    wait_for(lambda:sig()==before,f"{rid} restored",8)
    return {"control":rid,"before":before,"after":changed,"restored":before}
def tone_scores(path):
    try:
        with wave.open(str(path),"rb") as w:
            if w.getsampwidth()!=2: return {}
            n=w.getnchannels(); sr=w.getframerate()
            samples=array.array("h",w.readframes(w.getnframes()))
        mono=[sum(samples[i:i+n])/n for i in range(0,len(samples),n)]
        window=sr//5
        result={}
        for f in (85,4500):
            coef=2*math.cos(2*math.pi*f/sr); best=0.
            for start in range(0,len(mono)-window,window):
                seg=mono[start:start+window]; energy=sum(v*v for v in seg)
                if energy<window*100: continue
                q1=q2=0.
                for v in seg: q0=v+coef*q1-q2; q2=q1; q1=q0
                ratio=2*(q1*q1+q2*q2-coef*q1*q2)/(window*energy)
                best=max(best,ratio)
            result[str(f)]=round(best,3)
        return result
    except Exception: return {}

def live_wav_slice(source, start, end, dest):
    """QEMU WAV headers may remain unfinalized until exit; copy complete PCM frames."""
    import struct
    with source.open("rb") as f:
        header=f.read(4096)
        if header[:4]!=b"RIFF" or header[8:12]!=b"WAVE": return False
        fmt=header.find(b"fmt ",12)
        data=header.find(b"data",12)
        if fmt<0 or data<0: return False
        code, channels, rate, _bytes, align, bits=struct.unpack_from("<HHIIHH",header,fmt+8)
        if code!=1 or bits!=16 or not align: return False
        offset=data+8
        first=offset+max(0,(start-offset)//align)*align
        last=offset+max(0,(end-offset)//align)*align
        if last<=first: return False
        f.seek(first); raw=f.read(last-first)
    with wave.open(str(dest),"wb") as w:
        w.setparams((channels,bits//8,rate,0,"NONE","not compressed"))
        w.writeframes(raw)
    return True

def record(tid, seconds=8, action=None):
    label=tid if tid.startswith("interaction-") else f"theme-{tid}"
    video=OUT/f"{label}-video.mp4"
    raw=OUT/f"{label}-screen.mp4"
    audio=OUT/f"{label}-capture.wav"
    host=Path(os.environ.get("QA_WAV_CAPTURE","/tmp/qa-host-audio.wav"))
    start=host.stat().st_size if host.exists() else 0
    shell("rm","-f","/sdcard/qa-screen.mp4",check=False)
    args=["adb","shell","screenrecord","--size",f"{WIDTH}x{HEIGHT}","--bit-rate","1800000","--time-limit",str(seconds),"/sdcard/qa-screen.mp4"]
    action_error=None; action_elapsed=None
    if action is None:
        cmd(*args,timeout=seconds+35)
    else:
        proc=sp.Popen(args,stdout=sp.PIPE,stderr=sp.PIPE)
        time.sleep(.6)
        action_start=time.monotonic()
        try: action()
        except Exception as e: action_error=str(e)
        action_elapsed=round(time.monotonic()-action_start,2)
        try: _,err=proc.communicate(timeout=seconds+35)
        except sp.TimeoutExpired:
            proc.kill(); proc.communicate(); raise RuntimeError("Timed out recording interaction")
        if proc.returncode: raise RuntimeError(f"screenrecord failed: {err.decode(errors='replace')[-300:]}")
    end=host.stat().st_size if host.exists() else 0
    adb("pull","/sdcard/qa-screen.mp4",str(raw))
    if host.exists():
        live_wav_slice(host,start,end,audio)
    has_audio=False; mean_db=None; scores={}
    if audio.exists() and audio.stat().st_size>10000:
        p=sp.run(["ffmpeg","-hide_banner","-i",str(audio),"-af","volumedetect","-f","null","-"],capture_output=True,text=True,timeout=20)
        found=re.search(r"mean_volume:\s*(-?[\d.]+) dB",p.stderr)
        if found:
            mean_db=float(found.group(1))
            has_audio=mean_db > -55
        if has_audio:
            scores=tone_scores(audio)
            cmd("ffmpeg","-nostdin","-hide_banner","-loglevel","error","-y","-i",str(raw),"-i",str(audio),"-c:v","copy","-c:a","aac","-shortest",str(video),timeout=30)
    path=video if video.exists() else raw
    # Count distinct decoded frames; motion alone is not proof of FFT synchronization.
    frames=cmd("ffmpeg","-hide_banner","-loglevel","error","-i",str(path),"-an","-f","framemd5","-",timeout=30).decode()
    hashes=[l.split(",")[-1].strip() for l in frames.splitlines() if l and not l.startswith("#")]
    if len(hashes)<2: raise RuntimeError("Video has fewer than two decoded frames")
    if video.exists(): raw.unlink()
    if audio.exists() and has_audio: audio.unlink()
    return {"video":path.name,"decoded_frames":len(hashes),"distinct_frames":len(set(hashes)),"captured_audio_non_silent":has_audio,"mean_audio_dBFS":mean_db,"fixture_tone_scores":scores,"qemu_pcm_bytes":end-start,"action_elapsed_seconds":action_elapsed,"action_error":action_error}

def compact_probe():
    """Exercise a second display size on the same KVM device without another boot."""
    import quality
    if WIDTH<=540: return {"status":"not_applicable","reason":"already compact"}
    original=active_theme()
    result={"device":"540x960","density":DENSITY}
    try:
        if not node(dump(),rid="trackName"):
            return {"status":"not_verified","reason":"fullscreen player not active"}
        shell("wm","size","540x960")
        wait_for(lambda:node(dump(),rid="trackName"),"compact player")
        root=dump()
        result["player_controls_present"]=bool(node(root,rid="btnPlay") and node(root,desc="Темы и оформление"))
        result["persisted_theme"]=active_theme()==original
        result["screenshot"]=capture("compact-player")
        quality.capture_metrics(sys.modules[__name__],"compact-player")
        result["status"]="passed" if result["player_controls_present"] and result["persisted_theme"] else "failed"
    except Exception as e:
        result.update(status="failed",error=str(e))
    finally:
        shell("wm","size",f"{WIDTH}x{HEIGHT}",check=False)
        time.sleep(2)
    return result

def main():
    themes=select(catalog("target-source"),REQ)
    # The fixture and APK are on a fresh isolated device, not a user's phone.
    apk=next(Path("apk").rglob("*.apk"))
    out=adb("install","-g",str(apk),timeout=120).decode()
    if "Success" not in out: raise RuntimeError(out)
    REPORT["checks"]["apk_install"]=True
    shell("pm","grant",PKG,"android.permission.READ_EXTERNAL_STORAGE", check=False)
    shell("pm","grant",PKG,"android.permission.RECORD_AUDIO", check=False)
    shell("pm","grant",PKG,"android.permission.READ_MEDIA_AUDIO",check=False)
    shell("pm","grant",PKG,"android.permission.POST_NOTIFICATIONS",check=False)
    shell("run-as",PKG,"mkdir","-p","shared_prefs")
    # Repeat-one + disable online metadata for reproducible isolated playback; themes still switched through UI.
    xml=b'<?xml version="1.0" encoding="utf-8"?><map><boolean name="auto_metadata" value="false"/><int name="repeat_mode" value="2"/></map>'
    adb("shell", f"run-as {PKG} sh -c 'cat > shared_prefs/musmusik.xml'", data=xml)
    shell("mkdir","-p","/storage/emulated/0/Music")
    tracks=["QA-Original-Test","QA-Tempo-Test"]
    for title in tracks:
        target=f"/storage/emulated/0/Music/{title}.mp3"
        adb("push",f"fixture/{title}.mp3",target,timeout=45)
        try:
            shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d",f"file://{target}",timeout=20)
        except sp.TimeoutExpired:
            pass
    REPORT["checks"]["audio_file_pushed"]=True
    def scanned_music():
        rows=shell("content","query","--uri","content://media/external/audio/media","--projection","_id:_display_name:title:is_music:duration:is_pending:_data",timeout=10)
        (OUT/"media-store.txt").write_text(rows)
        return all(re.search(rf"{re.escape(title)}[^\n]*is_music=1, duration=[1-9]\d*, is_pending=0",rows) for title in tracks)
    wait_for(scanned_music,"both fixtures indexed as non-pending music with duration",60)
    REPORT["checks"]["media_indexed"]=True
    shell("am","start","-W","-n",f"{PKG}/.LibraryActivity",timeout=45)
    wait_for(lambda:node(dump(), rid="navLibrary"),"library launched")
    REPORT["checks"]["app_launched"]=True
    capture("library-home")
    click(rid="navLibrary")
    try: click(rid="tabTracks")
    except RuntimeError: pass
    def track_row():
        return node(dump(),rid="text1",text="QA-Original-Test")
    hit=wait_for(track_row,"QA music row in library",30)
    shell("input","tap",*map(str,hit[1]))
    wait_for(media_state,"MusMusik media playback state=PLAYING",35)
    REPORT["checks"]["media_session_playing"]=True
    click(rid="nowPlayingText")
    capture("player-after-open")
    wait_for(lambda:node(dump(),rid="trackName"),"player opened")
    capture("player-standard")
    before=playing_time()
    time.sleep(3)
    after=playing_time()
    REPORT["checks"]["playback_position_advances"]=before is not None and after is not None and (after>before or (before>=55 and after<5))
    if not REPORT["checks"]["playback_position_advances"]:
        raise RuntimeError(f"Playback timer not advancing: {before}, {after}")
    (OUT/"audio-flinger.txt").write_text(shell("dumpsys","media.audio_flinger"))
    (OUT/"android-audio.txt").write_text(shell("dumpsys","audio"))
    for _ in range(5): shell("input","keyevent","24")
    time.sleep(2)
    consecutive_failures=0
    for tid, name in themes:
        print(f"Testing {tid}: {name}",flush=True)
        item={"id":tid,"name":name}
        REPORT["themes"].append(item)
        try:
            item["screenshot"]=search_theme(tid,name)
            item["selection_verified"]=active_theme()==tid
            if tid=="p01":
                (OUT/"audio-flinger-or-noir.txt").write_text(shell("dumpsys","media.audio_flinger"))
            item["media_session_playing"]=media_state()
            if not item["media_session_playing"]: raise RuntimeError("Playback stopped")
            import quality
            metrics=REQ.get("metrics",True) and (len(themes)<=4 or tid in {"p01","p06","p40","p49","lofi"})
            if REQ.get("benchmark"):
                import benchmark
                benchmark.measure(sys.modules[__name__],tid)
            if metrics: quality.capture_metrics(sys.modules[__name__],f"theme-{tid}-player",reset=True)
            action=None
            if REQ.get("theme_press",True) and tid!="p01":
                def action(): item["button_probe"]=theme_press_probe(tid)
            item.update(record(tid,seconds=20 if tid=="p01" else (8 if action else 6),action=action))
            if item.get("action_error"): raise RuntimeError(item["action_error"])
            if metrics: quality.capture_metrics(sys.modules[__name__],f"theme-{tid}-player")
            item["motion_observed"]=item["distinct_frames"]>1
            if not item["motion_observed"]: raise RuntimeError("No motion observed in decoded video")
            consecutive_failures=0
        except Exception as e:
            item["error"]=str(e)
            REPORT["errors"].append(f"{tid}: {e}")
            try: capture(f"failure-{tid}")
            except Exception: pass
            consecutive_failures+=1
            if len(themes)<=3 or consecutive_failures>=3:
                raise
            # For a full catalog, retain per-theme errors but recover a known player screen.
            shell("am","start","-W","-f","0x14000000","-n",f"{PKG}/.LibraryActivity",timeout=30)
            wait_for(lambda:node(dump(),rid="navLibrary"),"library recovery")
            click(rid="nowPlayingText")
            wait_for(lambda:node(dump(),rid="trackName"),"player recovery")
        finally:
            (OUT/"qa-summary.json").write_text(json.dumps(REPORT,ensure_ascii=False,indent=2))
    if REQ.get("pairs") or REQ.get("catalog_stills"):
        import stills
        stills.capture(sys.modules[__name__])
    mode=REQ.get("interaction_mode", "extended" if REQ["scope"]=="all" else "smoke")
    REPORT["checks"]["themes_verified"]=(len(REPORT["themes"])==len(themes) and all(t.get("selection_verified") and not t.get("error") for t in REPORT["themes"])) if themes else None
    REPORT["checks"]["captured_audio_non_silent"]=all(t.get("captured_audio_non_silent") for t in REPORT["themes"]) if themes else None
    if mode=="supplement":
        import supplement
        REPORT["interactions"]=supplement.run(sys.modules[__name__],timer=REQ.get("timer_expiry",True),only=REQ.get("supplement_checks"))
        (OUT/"interaction-results.json").write_text(json.dumps(REPORT["interactions"],ensure_ascii=False,indent=2))
    elif mode!="none":
        import interactions
        if mode=="targeted" and REQ.get("interaction_theme"):
            tid=REQ["interaction_theme"]
            search_theme(tid, catalog("target-source")[tid])
        REPORT["interactions"]=interactions.run(sys.modules[__name__],extended=mode in {"extended","targeted"},only=REQ["interaction_checks"] if mode=="targeted" else None)
        (OUT/"interaction-results.json").write_text(json.dumps(REPORT["interactions"],ensure_ascii=False,indent=2))
    if mode!="none":
        failed=[c.get("id","unknown") for c in REPORT["interactions"].get("checks",[]) if c.get("status") in {"fail","failed","error"}]
        REPORT["checks"]["interactive_failures_absent"]=not failed
        if failed: REPORT["errors"].append("Interaction failures: "+", ".join(failed))
    if mode=="extended" or REQ.get("compact_probe",False):
        REPORT["compact_probe"]=compact_probe()
        if REPORT["compact_probe"]["status"]=="failed":
            REPORT["errors"].append("Compact layout probe failed")
    if REPORT["errors"]:
        raise RuntimeError("One or more theme checks failed; see report")
    if themes and not REPORT["checks"]["captured_audio_non_silent"]:
        raise RuntimeError("No non-silent audio captured from emulator host; playback was observed but output unverified")

if __name__=="__main__":
    try: main()
    except Exception as e:
        REPORT["errors"].append(str(e))
        print(f"QA failed: {e}",file=sys.stderr)
        try: capture("failure-current")
        except Exception: pass
        raise
    finally:
        try: (OUT/"logcat.txt").write_text(shell("logcat","-d","-t","2000",timeout=30))
        except Exception: pass
        (OUT/"qa-summary.json").write_text(json.dumps(REPORT,ensure_ascii=False,indent=2))
        summary = ["# MusMusik runtime QA",f"Target: {REQ['target_branch']} @ {REQ['target_sha']}",f"Build: {REQ['build_run_id']}","## Checks"]
        summary.extend(f"- {k}: {v}" for k,v in REPORT["checks"].items())
        summary.extend(f"- {t['id']} {t['name']}: {t.get('error','verified')} – {t.get('video','no video')}" for t in REPORT["themes"])
        if "interactions" in REPORT:
            summary.append("## Interaction checks")
            summary.extend(f"- {c.get('id')}: {c.get('status')} – {c.get('detail','')}" for c in REPORT["interactions"].get("checks",[]))
        if "compact_probe" in REPORT: summary.append(f"- Compact probe: {REPORT['compact_probe']}")
        summary.extend(f"- Error: {e}" for e in REPORT["errors"])
        (OUT/"qa-summary.md").write_text("\n".join(summary)+"\n")
        # A compact visual index reduces repeated AI/image review cost.
        try:
            from PIL import Image, ImageDraw
            paths=sorted(OUT.glob("theme-*-player.png"))
            if paths:
                cols=min(6,len(paths)); rows=(len(paths)+cols-1)//cols
                sheet=Image.new("RGB",(cols*240,rows*450),(22,24,28)); d=ImageDraw.Draw(sheet)
                for i,path in enumerate(paths):
                    im=Image.open(path).convert("RGB"); im.thumbnail((232,420))
                    x=i%cols*240; y=i//cols*450
                    sheet.paste(im,(x+(240-im.width)//2,y))
                    d.text((x+5,y+430),path.stem.replace("theme-","").replace("-player",""),fill="white")
                sheet.save(OUT/"theme-contact-sheet.jpg",quality=90)
        except Exception as e: print(f"Contact sheet unavailable: {e}",file=sys.stderr)
        try:
            import quality
            baseline=Path("baseline") if Path("baseline").exists() else None
            quality.analyze_artifacts(OUT,baseline=baseline)
        except Exception as e:
            print(f"Quality analysis unavailable: {e}",file=sys.stderr)
            (OUT/"quality-analysis-error.txt").write_text(str(e))

        if os.environ.get("GITHUB_STEP_SUMMARY"):
            with open(os.environ["GITHUB_STEP_SUMMARY"],"a") as f: f.write("\n".join(summary)+"\n")
