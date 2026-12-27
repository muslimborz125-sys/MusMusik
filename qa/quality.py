"""Objective QA triage of real emulator evidence. No aesthetic scores or release gates.

Live: capture_metrics(api, "theme-p01-player"), after the relevant action.
For a bounded rendering sample, call capture_metrics(api, label, reset=True)
before the action, then capture_metrics(api, label) afterwards.
Offline: analyze_artifacts(out, baseline=None); it never modifies raw evidence.
"""
from __future__ import annotations

import array
import itertools
import json
import math
import re
import statistics
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "com.musmusik.app"
SEVERITY_ORDER = {"critical": 0, "serious": 1, "ordinary": 2, "cosmetic": 3}
CHECKLIST = [
    "Inspect each theme's composition, artistic coherence, cover sizing and use of space.",
    "Inspect text contrast, typography, clipping, labels over busy textures and disabled states.",
    "Compare theme selection artwork with the live player, accounting for cropping and intentional differences.",
    "Inspect material/shape/detail transitions, texture, glows, shadows, transparency and visual artifacts.",
    "Review sampled frames and source video for transition smoothness, cover changes, button feedback and pauses.",
    "Review visualizer regions against actual audio, including known silence, bass, midrange and treble.",
    "Check gestures, menus, focus and control responses with the separate interaction evidence.",
    "Flag objective defects separately from subjective preference; confirm candidates in full-resolution evidence.",
]


def _save_json(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def _safe_label(label):
    return re.sub(r"[^a-zA-Z0-9._-]+", "-", str(label)).strip(".-") or "sample"


def capture_metrics(api, label, reset=False):
    """Collect live Android metrics, without changing app preferences or state.

    reset=True resets gfxinfo counters ONLY, to delimit subsequent actions.
    Failures of optional diagnostics are returned, never counted as app failures.
    """
    folder = Path(api.OUT) / "quality-metrics"
    folder.mkdir(parents=True, exist_ok=True)
    label = _safe_label(label)
    pkg = getattr(api, "PKG", PKG)
    if reset:
        try:
            api.shell("dumpsys", "gfxinfo", pkg, "reset", timeout=10)
            return {"label": label, "gfxinfo_reset": True}
        except Exception as exc:
            return {"label": label, "gfxinfo_reset": False, "error": str(exc)}
    result = {"label": label, "files": {}, "unavailable": {}}
    queries = {
        "gfxinfo": ("dumpsys", "gfxinfo", pkg, "framestats"),
        "meminfo": ("dumpsys", "meminfo", pkg),
        "cpuinfo": ("dumpsys", "cpuinfo"),
        "size": ("wm", "size"),
        "density": ("wm", "density"),
    }
    for key, args in queries.items():
        try:
            value = api.shell(*args, timeout=15)
            path = folder / f"{label}-{key}.txt"
            # cpuinfo can include other emulator daemons; retain only our process.
            if key == "cpuinfo":
                value = "\n".join(line for line in value.splitlines() if pkg in line)
            path.write_text(value + "\n")
            result["files"][key] = str(path.relative_to(api.OUT))
        except Exception as exc:
            result["unavailable"][key] = str(exc)
    try:
        root = api.dump()
        path = folder / f"{label}-ui.xml"
        path.write_text(ET.tostring(root, encoding="unicode"))
        result["files"]["ui"] = str(path.relative_to(api.OUT))
    except Exception as exc:
        result["unavailable"]["ui"] = str(exc)
    _save_json(folder / f"{label}-manifest.json", result)
    return result


def _bounds(node):
    values = list(map(int, re.findall(r"-?\d+", node.get("bounds", ""))))
    return tuple(values) if len(values) == 4 else None


def _area(b):
    return max(0, b[2] - b[0]) * max(0, b[3] - b[1])


def _overlap(a, b):
    return _area((max(a[0], b[0]), max(a[1], b[1]), min(a[2], b[2]), min(a[3], b[3])))


def _node_name(n):
    return n.get("resource-id") or n.get("content-desc") or n.get("text") or n.get("class") or "unknown"


def inspect_layout(root, size, density=None):
    """Detect bounds candidates; XML bounds cannot prove glyph clipping/contrast."""
    findings = []
    app = [n for n in root.iter("node") if n.get("package") == PKG]
    parents = {child: parent for parent in root.iter() for child in parent}
    width, height = size
    candidates = []
    for n in app:
        # Only visible actionable/text controls; ignore decorative containers.
        if n.get("visible-to-user") == "false":
            continue
        b = _bounds(n)
        if b is None:
            continue
        clickable = n.get("clickable") == "true" and n.get("enabled") != "false"
        text = bool(n.get("text"))
        if not (clickable or text):
            continue
        name = _node_name(n)
        if _area(b) == 0:
            findings.append({"kind": "zero_area", "severity": "serious", "node": name, "bounds": b})
            continue
        if b[0] < 0 or b[1] < 0 or b[2] > width or b[3] > height:
            findings.append({"kind": "outside_screen_bounds", "severity": "serious", "node": name, "bounds": b})
        if clickable and density and min(b[2] - b[0], b[3] - b[1]) * 160 / density < 48:
            # Touch delegates can enlarge targets outside reported bounds.
            findings.append({"kind": "small_touch_bounds_candidate", "severity": "ordinary", "node": name,
                             "bounds": b, "min_dp": round(min(b[2]-b[0], b[3]-b[1])*160/density, 1)})
        if text and (n.get("text").endswith("…") or n.get("text").endswith("...")):
            findings.append({"kind": "literal_ellipsis_review", "severity": "cosmetic", "node": name,
                             "text": n.get("text")})
        candidates.append((n, b, clickable, text))

    def ancestors(n):
        while n in parents:
            n = parents[n]
            yield n
    ancestry = {n: set(ancestors(n)) for n, *_ in candidates}
    for (a, ab, ac, at), (b, bb, bc, bt) in itertools.combinations(candidates, 2):
        if a in ancestry[b] or b in ancestry[a]:
            continue  # Intentional containment, e.g. icon/label in a button.
        inter = _overlap(ab, bb)
        if not inter:
            continue
        ratio = inter / min(_area(ab), _area(bb))
        if ratio > .2:
            findings.append({"kind": "bounds_overlap_candidate", "severity": "serious" if ac and bc else "ordinary",
                             "nodes": [_node_name(a), _node_name(b)], "intersection_ratio": round(ratio, 3),
                             "bounds": [ab, bb]})
    # Candidate region above seekbar / below track labels. Not an asserted visualizer.
    artist = next((_bounds(n) for n in app if n.get("resource-id", "").endswith(":id/artistText")), None)
    seek = next((_bounds(n) for n in app if n.get("resource-id", "").endswith(":id/seekBar")), None)
    roi = None
    if artist and seek and seek[1] - artist[3] >= height * .025:
        roi = (int(width*.04), artist[3], int(width*.96), seek[1])
    return {"size": list(size), "density_dpi": density, "visible_action_or_text_nodes": len(candidates),
            "candidate_findings": findings, "candidate_effect_roi": roi,
            "limits": "Hierarchy may clamp bounds; exact text clipping, overlap and touch delegates require visual/gesture confirmation."}


def _first_match(pattern, text, conv=float):
    m = re.search(pattern, text, flags=re.MULTILINE)
    return conv(m.group(1).replace(",", "")) if m else None


def parse_metrics(gfx="", mem="", cpu=""):
    total = _first_match(r"^\s*Total frames rendered:\s*([\d,]+)", gfx, int)
    janky = _first_match(r"^\s*Janky frames:\s*([\d,]+)", gfx, int)
    pct = _first_match(r"^\s*Janky frames:\s*[\d,]+\s*\(([\d.]+)%\)", gfx)
    result = {"total_rendered": total, "janky_frames": janky, "janky_pct": pct}
    for p in (50, 90, 95, 99):
        result[f"p{p}_ms"] = _first_match(rf"^\s*{p}th percentile:\s*([\d.]+)ms", gfx)
    # gfxinfo framestats summary is the platform's aggregate; if absent derive
    # a bounded sample of frame-completed - intended-vsync from profile rows.
    durations = []
    header = None
    for line in gfx.splitlines():
        if line.startswith("Flags,IntendedVsync,"):
            header = line.strip().split(",")
            continue
        if header is not None and line.startswith("---PROFILEDATA---"):
            header = None
        if not header:
            continue
        bits = line.strip().split(",")
        try:
            if len(bits) >= len(header) and int(bits[header.index("Flags")]) == 0:
                dt = (int(bits[header.index("FrameCompleted")]) - int(bits[header.index("IntendedVsync")])) / 1e6
                if 0 < dt < 10000:
                    durations.append(dt)
        except (ValueError, IndexError):
            pass
    if durations:
        d=sorted(durations)
        result["framestats_sample_size"]=len(d)
        result["framestats_p95_ms"]=round(d[math.ceil(.95*len(d))-1],2)
    result["total_pss_kib"] = _first_match(r"^\s*TOTAL PSS:\s*([\d,]+)", mem, int)
    if result["total_pss_kib"] is None:
        result["total_pss_kib"] = _first_match(r"^\s*TOTAL\s+([\d,]+)", mem, int)
    result["total_rss_kib"] = _first_match(r"TOTAL RSS:\s*([\d,]+)", mem, int)
    # cpuinfo is a recent system sampling window, not a profiler or battery measure.
    cpu_lines = [l.strip() for l in cpu.splitlines() if PKG in l]
    result["cpuinfo_app_lines"] = cpu_lines
    result["cpu_pct_recent_sample"] = _first_match(r"^\s*([\d.]+)%\s+\d+/" + re.escape(PKG) + r"(?=[:\s]|$)", cpu)
    return result


def _run(*args, timeout=60):
    return subprocess.run(args, capture_output=True, timeout=timeout, check=True).stdout


def _pearson(a, b):
    n = min(len(a), len(b))
    if n < 8:
        return None
    a, b = a[:n], b[:n]
    am, bm = statistics.mean(a), statistics.mean(b)
    da, db = [x-am for x in a], [x-bm for x in b]
    aa, bb = sum(x*x for x in da), sum(x*x for x in db)
    return round(sum(x*y for x,y in zip(da,db))/math.sqrt(aa*bb), 3) if aa and bb else None


def _video_probe(path):
    raw = _run("ffprobe", "-v", "error", "-show_entries",
               "format=duration:stream=codec_type,width,height,avg_frame_rate",
               "-of", "json", str(path), timeout=15)
    return json.loads(raw)


def _gray_frames(path, width=108, height=192, fps=4):
    # Low-resolution raw luma for cheap motion sampling, not visual inspection.
    raw = _run("ffmpeg", "-nostdin", "-v", "error", "-i", str(path), "-an",
               "-vf", f"fps={fps},scale={width}:{height},format=gray", "-f", "rawvideo", "-", timeout=60)
    block=width*height
    return [raw[i:i+block] for i in range(0,len(raw)-block+1,block)]


def _region_indices(width,height,region):
    x0,y0,x1,y1=region
    return [y*width+x for y in range(max(0,int(y0*height)),min(height,math.ceil(y1*height)))
            for x in range(max(0,int(x0*width)),min(width,math.ceil(x1*width)))]


def _audio_rms(path,fps=4,sr=16000):
    raw = _run("ffmpeg","-nostdin","-v","error","-i",str(path),"-vn","-ac","1","-ar",str(sr),"-f","s16le","-",timeout=30)
    samples=array.array("h",raw)
    window=sr//fps
    return [math.sqrt(sum(v*v for v in samples[i:i+window])/window)/32768
            for i in range(0,len(samples)-window+1,window)]


def analyze_video(path, roi=None):
    info=_video_probe(path)
    streams=info.get("streams",[])
    vid=next((x for x in streams if x.get("codec_type")=="video"),{})
    audio=any(x.get("codec_type")=="audio" for x in streams)
    width,height=vid.get("width",720),vid.get("height",1280)
    # Sampling excludes status bar and controls; does not isolate a known visualizer.
    region=(.03,.15,.97,.74)
    roi_source="central_content_candidate"
    if roi and width and height:
        region=tuple(v/d for v,d in zip(roi,(width,height,width,height)))
        roi_source="between_artist_and_seekbar_candidate"
    frames=_gray_frames(path)
    indexes=_region_indices(108,192,region)
    motion=[sum(abs(a[k]-b[k]) for k in indexes)/len(indexes)/255 for a,b in zip(frames,frames[1:])] if indexes else []
    report={"file":path.name,"duration_seconds":float(info.get("format",{}).get("duration",0) or 0),
            "audio_stream_present":audio,"sampling_fps":4,"sample_count":len(frames),
            "region":list(region),"region_source":roi_source,"mean_luma_motion":round(statistics.mean(motion),5) if motion else None,
            "max_luma_motion":round(max(motion),5) if motion else None,
            "motion_intervals_over_0_005":sum(x>.005 for x in motion)}
    if audio and motion:
        rms=_audio_rms(path)
        # Match motion between adjacent video frames to the following audio window.
        n=min(len(motion),len(rms)-1)
        vals=rms[1:n+1]
        m=motion[:n]
        report["audio_rms_windows"]=len(rms)
        report["peak_window_rms_dbfs"]=round(20*math.log10(max(rms)+1e-12),2) if rms else None
        report["same_window_rms_motion_pearson"]=_pearson(m,vals)
        quiet=[x for x,r in zip(m,vals) if r < .001]
        loud=[x for x,r in zip(m,vals) if r >= .01]
        report["quiet_window_count"]=len(quiet)
        report["audible_window_count"]=len(loud)
        report["quiet_motion_mean"]=round(statistics.mean(quiet),5) if quiet else None
        report["audible_motion_mean"]=round(statistics.mean(loud),5) if loud else None
    report["interpretation"]="Sampled visual motion and decoded recorded audio are observable; timing may be offset, motion may be independent, and this does not prove FFT response or a specific visualizer. Inspect video and controlled pause/seek/tone transitions."
    return report


def _frame_sheet(path, output, duration, count=3):
    from PIL import Image,ImageDraw
    # Preserve real frames at known timestamps; not generated previews.
    timestamps=[duration*f for f in (.1,.5,.9)][:count]
    sheet=Image.new("RGB",(count*240,450),(20,22,25))
    draw=ImageDraw.Draw(sheet)
    for i, t in enumerate(timestamps):
        png=_run("ffmpeg","-nostdin","-v","error","-ss",f"{t:.3f}","-i",str(path),"-frames:v","1","-vf","scale=232:420:force_original_aspect_ratio=decrease","-f","image2pipe","-vcodec","png","-",timeout=20)
        import io
        im=Image.open(io.BytesIO(png)).convert("RGB")
        sheet.paste(im,(i*240+(240-im.width)//2,0))
        draw.text((i*240+8,430),f"{t:.2f} s",fill="white")
    sheet.save(output,quality=86)


def _baseline_diff(current, reference):
    from PIL import Image, ImageChops, ImageStat
    a,b=Image.open(current).convert("RGB"),Image.open(reference).convert("RGB")
    if a.size!=b.size:
        return {"comparable":False,"reason":"different screenshot sizes"}
    w,h=a.size
    # Exclude clock/status bar. Time/cover/animation may still vary.
    box=(0,int(h*.035),w,h)
    a=a.crop(box).resize((108,180))
    b=b.crop(box).resize((108,180))
    diff=ImageChops.difference(a,b)
    mean=sum(ImageStat.Stat(diff).mean)/3/255
    return {"comparable":True,"normalized_rgb_mean_abs_difference":round(mean,4),
            "review_candidate":mean>.025,
            "limits":"Different animation/time/track may cause difference; not a regression assertion."}


def inspect_logcat(text):
    findings=[]
    lines=text.splitlines()
    for i,line in enumerate(lines):
        if "FATAL EXCEPTION" in line:
            context="\n".join(lines[i:i+10])
            if re.search(r"Process:\s*"+re.escape(PKG)+r"(?:[, :]|$)",context):
                findings.append({"kind":"app_fatal_exception","severity":"critical","evidence":context[:1800]})
        if ("ANR in "+PKG in line or "am_anr" in line and PKG in line):
            findings.append({"kind":"app_anr","severity":"critical","evidence":line[:1200]})
    return findings[:20]


def analyze_artifacts(out, baseline=None):
    """Offline evidence triage. Optional baseline directory with same-named screenshots."""
    out=Path(out)
    baseline=Path(baseline) if baseline else None
    from PIL import Image
    report={"schema":1,"objective_findings":[],"diagnostics":[],"layouts":[],"rendering":[],"videos":[],
            "baseline_comparisons":[],"subjective_review":{"status":"not_automatically_scored","checklist":CHECKLIST},
            "limitations":["Emulator results do not establish phone battery life, thermal behavior, physical haptics, or actual phone frame rates.",
                           "Layout, video and baseline findings are review candidates unless a functional failure is explicitly confirmed.",
                           "No OCR or automated artwork quality/contrast score: inspect real images at full size."]}
    metrics=out/"quality-metrics"
    for manifest in sorted(metrics.glob("*-manifest.json")):
        try:
            m=json.loads(manifest.read_text())
            f=m.get("files",{})
            read=lambda key: (out/f[key]).read_text() if key in f else ""
            perf=parse_metrics(read("gfxinfo"),read("meminfo"),read("cpuinfo"))
            perf["label"]=m["label"]
            report["rendering"].append(perf)
            if "ui" in f:
                density=_first_match(r"(?:Override|Physical) density:\s*(\d+)",read("density"),int)
                # Prefer actual override if configured.
                density=_first_match(r"Override density:\s*(\d+)",read("density"),int) or density
                shot=out/(m["label"]+".png")
                if shot.exists():
                    with Image.open(shot) as im: size=im.size
                else:
                    ms=re.findall(r"(?:Physical|Override) size:\s*(\d+)x(\d+)",read("size"))
                    size=tuple(map(int,ms[-1])) if ms else (720,1280)
                layout=inspect_layout(ET.parse(out/f["ui"]).getroot(),size,density)
                layout["label"]=m["label"]
                layout["source_xml"]=f["ui"]
                layout["density_source"]="adb_wm_density" if density else "unavailable"
                report["layouts"].append(layout)
            if m.get("unavailable"):
                report["diagnostics"].append({"label":m["label"],"unavailable":m["unavailable"]})
        except Exception as e:
            report["diagnostics"].append({"file":manifest.name,"error":str(e)})
    # The full-catalog runner stores paired raw UI and player PNG directly.
    # Avoid analyzing a label twice when a representative metrics manifest exists.
    seen_labels={layout["label"] for layout in report["layouts"]}
    for raw_ui in sorted(out.glob("theme-*-ui.xml")):
        label=raw_ui.stem.removesuffix("-ui")+"-player"
        if label in seen_labels:
            continue
        shot=out/(label+".png")
        if not shot.exists():
            report["diagnostics"].append({"file":raw_ui.name,"reason":"paired player PNG unavailable"})
            continue
        try:
            with Image.open(shot) as im: size=im.size
            # Current QA emulator has 720x1280 / 240dpi; without wm density this
            # is an assumption and must not be used for other configurations.
            density=240 if tuple(size)==(720,1280) else None
            layout=inspect_layout(ET.parse(raw_ui).getroot(),size,density)
            layout.update(label=label,source_xml=raw_ui.name,source_screenshot=shot.name,
                          density_source="assumed_qa_emulator_240dpi" if density else "unavailable")
            report["layouts"].append(layout)
            seen_labels.add(label)
        except Exception as e:
            report["diagnostics"].append({"file":raw_ui.name,"error":str(e)})
    # Backward-compatible evidence from older runs: last-ui only, association unknown.
    if not report["layouts"] and (out/"last-ui.xml").exists():
        try:
            shots=list(out.glob("theme-*-player.png"))
            size=(720,1280)
            if shots:
                with Image.open(shots[0]) as im: size=im.size
            layout=inspect_layout(ET.parse(out/"last-ui.xml").getroot(),size)
            layout.update(label="last-ui-unpaired",source_xml="last-ui.xml",density_source="unavailable")
            report["layouts"].append(layout)
        except Exception as e:
            report["diagnostics"].append({"file":"last-ui.xml","error":str(e)})
    for layout in report["layouts"]:
        for finding in layout["candidate_findings"]:
            report["objective_findings"].append({"evidence_label":layout["label"],"source_xml":layout.get("source_xml"),
                                                  "confirmation":"review_candidate",**finding})
    log=out/"logcat.txt"
    if log.exists():
        report["objective_findings"].extend({"confirmation":"app_attributed_log",**f} for f in inspect_logcat(log.read_text(errors="replace")))
    roi_by_label={x["label"]:x["candidate_effect_roi"] for x in report["layouts"]}
    # A single older run with exactly one theme can use the unpaired hierarchy
    # cautiously; mark the assumption rather than claiming exact pairing.
    vids=sorted(out.glob("theme-*-video.mp4"))+sorted(out.glob("theme-*-screen.mp4"))
    vids+=sorted(out.glob("interaction-*.mp4"))
    keyframes=out/"quality-keyframes"
    keyframes.mkdir(exist_ok=True)
    for video in vids:
        if video.name.endswith("-screen.mp4") and video.with_name(video.name.replace("-screen.mp4","-video.mp4")).exists():
            continue
        label=video.stem.removesuffix("-video").removesuffix("-screen")+"-player"
        roi=roi_by_label.get(label)
        try:
            v=analyze_video(video,roi)
            # One concise three-frame sheet per source recording.
            sheet=keyframes/(video.stem+".jpg")
            _frame_sheet(video,sheet,v["duration_seconds"])
            v["sampled_frames_sheet"]=str(sheet.relative_to(out))
            report["videos"].append(v)
        except Exception as e:
            report["diagnostics"].append({"file":video.name,"error":str(e)})
    if baseline:
        for shot in sorted(out.glob("theme-*-player.png")):
            reference=baseline/shot.name
            if reference.exists():
                try: report["baseline_comparisons"].append({"file":shot.name,**_baseline_diff(shot,reference)})
                except Exception as e: report["diagnostics"].append({"file":shot.name,"error":str(e)})
    report["objective_findings"].sort(key=lambda f:SEVERITY_ORDER.get(f.get("severity"),9))
    report["severity_counts"]={severity:sum(x.get("severity")==severity for x in report["objective_findings"])
                               for severity in SEVERITY_ORDER}
    report["confirmed_app_log_count"]=sum(x.get("confirmation")=="app_attributed_log" for x in report["objective_findings"])
    report["layout_review_candidates"]=sum(x.get("confirmation")=="review_candidate" for x in report["objective_findings"])
    _save_json(out/"quality-review.json",report)
    return report


if __name__=="__main__":
    import argparse
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out")
    parser.add_argument("--baseline")
    a=parser.parse_args()
    r=analyze_artifacts(a.out,a.baseline)
    print(json.dumps({k:len(r[k]) for k in ("objective_findings","diagnostics","layouts","rendering","videos","baseline_comparisons")}))
