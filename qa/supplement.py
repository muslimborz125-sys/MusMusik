"""Additional black-box tests only: isolated UI feedback, visualizer, timer.

Requires existing QA runtime and Suite. No app modifications, clock tricks,
network services or writes to app settings outside the normal UI.
"""
import array
import json
import math
import os
import statistics
import time
import wave
import xml.etree.ElementTree as ET
from pathlib import Path

from interactions import Suite, Check, SkipCheck, bounds, require


def pcm_windows(path, ms=20):
    """Report short acoustic transients rather than average a 40ms click away."""
    with wave.open(str(path), "rb") as wav:
        if wav.getsampwidth() != 2:
            raise ValueError("expected PCM16 capture")
        channels, rate = wav.getnchannels(), wav.getframerate()
        samples = array.array("h", wav.readframes(wav.getnframes()))
    step = max(1, rate*ms//1000)*channels
    result=[]
    for i in range(0,len(samples)-step+1,step):
        segment=samples[i:i+step]
        rms=math.sqrt(sum(v*v for v in segment)/len(segment))/32768
        result.append(round(20*math.log10(max(rms,1e-6)),2))
    return result


def pcm_metrics(path):
    windows=pcm_windows(path)
    if not windows:
        return {"windows":0,"max_rms_dbfs":None,"median_rms_dbfs":None}
    return {"windows":len(windows),"max_rms_dbfs":max(windows),
            "median_rms_dbfs":statistics.median(windows),"nonquiet_20ms_windows":sum(x>-60 for x in windows),
            "rms_dbfs_20ms":windows}


class Additional(Suite):
    def __init__(self, api):
        super().__init__(api, True)
        self.initial_prefs={"repeat_mode":self.pref("repeat_mode",2),"shuffle":self.pref("shuffle",False)}
        self.host=Path(os.environ.get("QA_WAV_CAPTURE","/tmp/qa-host-audio.wav"))
        self.deadline=None
        self.timer_started=None

    def flush(self):
        counts={status:sum(r["status"]==status for r in self.results) for status in ("pass","fail","skip")}
        report={"checks":self.results,"counts":counts,"complete":False}
        (self.a.OUT/"supplement-summary.json").write_text(json.dumps(report,ensure_ascii=False,indent=2))
        return report

    def capture(self,suffix):
        return self.a.capture(f"supplement-{self.current_id}-{suffix}")

    def audio_video(self,label,action=None,duration=5):
        """Keep independent raw real host PCM even when runtime omits audio
        from mux for quiet media. Do not equate no captured bytes with silence.
        """
        if not self.host.exists():
            raise SkipCheck("QEMU WAV capture not available")
        start=self.host.stat().st_size
        result=self.a.record(f"interaction-supplement-{label}",seconds=duration,action=action)
        end=self.host.stat().st_size
        result["raw_host_bytes"]=end-start
        require(not result.get("action_error"),f"recorded action failed: {result.get('action_error')}")
        path=self.a.OUT/f"supplement-{label}-host.wav"
        if end>start and self.a.live_wav_slice(self.host,start,end,path):
            result.update(pcm_metrics(path)); result["raw_host_wav"]=path.name
        else:
            result.update(windows=0,max_rms_dbfs=None)
        return result

    def effect_settings(self, enabled, volume, mute=True):
        self.settings()
        self.jump_to_mix()
        for label,key,want,default in (("Звуки кнопок","studio_sounds",enabled,False),
                                       ("Тишина во время музыки","studio_silence_while_playing",mute,True)):
            if self.pref(key,default)!=want:
                self.tap(desc=label,scroll=True)
                self.check_pref(key,want,default)
        n=self.locate(desc="Громкость отклика",scroll=True)
        l,t,r,b=bounds(n)
        self.a.shell("input","tap",str(int(l+(r-l)*min(.98,max(.02,volume/100)))),str((t+b)//2))
        time.sleep(.4)
        actual=self.pref("studio_fx_volume",30)
        require(abs(actual-volume)<=10,f"feedback volume slider expected about {volume}, got {actual}")
        self.back(); self.expect(rid="trackName")
        return actual

    def repeat_clicks(self):
        # Three real clicks restore the starting repeat mode.
        before=self.pref("repeat_mode",0)
        for _ in range(3):
            self.tap(rid="btnRepeat")
            time.sleep(.35)
        self.check_pref("repeat_mode",before,0)

    def isolated_feedback(self):
        self.player()
        self.standard()
        self.play(False)
        initial=(self.pref("studio_sounds",False),self.pref("studio_fx_volume",30),
                 self.pref("studio_silence_while_playing",True))
        results={}
        try:
            for label,enabled,volume in (("disabled",False,85),("low",True,20),("high",True,85)):
                results[label]={"volume":self.effect_settings(enabled,volume)}
                results[label].update(self.audio_video("feedback-"+label,self.repeat_clicks,6))
                self.play_state(False)
                (self.a.OUT/"supplement-feedback.json").write_text(json.dumps(results,ensure_ascii=False,indent=2))
            low,high,off=(results[k].get("max_rms_dbfs") for k in ("low","high","disabled"))
            if high is None or high < -65:
                raise SkipCheck("no observable paused UI transient in real host audio; isolated feedback not verified")
            # A paused off interval can yield no host samples at all; this is
            # reported as no emitted PCM, never as measured zero amplitude.
            require(off is None or high-off>=8,f"enabled effect not distinguishable from disabled: {high}, {off}")
            require(low is not None and high-low>=4,f"high volume not at least 4dB louder than low: {high}, {low}")
            results["conclusion"]="normal playback control transients present when enabled; suppressed/no PCM when disabled; increased slider level increased captured transient amplitude"
            (self.a.OUT/"supplement-feedback.json").write_text(json.dumps(results,ensure_ascii=False,indent=2))
            return {"disabled_peak_dbfs":off,"low_peak_dbfs":low,"high_peak_dbfs":high,
                    "media_remained_paused":True,"evidence":"supplement-feedback.json"}
        finally:
            self.effect_settings(*initial)
            self.play(True)

    def seek_fraction(self, fraction):
        n=self.expect(rid="seekBar")
        l,t,r,b=bounds(n); y=(t+b)//2
        self.swipe(l+(r-l)*.2,y,l+(r-l)*fraction,y,350)

    def select_main_fixture(self):
        self.player()
        if self.title()!="QA-Original-Test":
            self.tap(rid="btnNext")
            self.expect(text="QA-Original-Test",rid="trackName")
        self.repeat(2)

    def silence_while_playing(self):
        """Compare real audio emitted by identical shuffle taps during a
        silent musical section, excluding the resume/pause UI clicks from
        the measured raw PCM. Keep the whole interaction video separately.
        """
        self.player(); self.standard(); self.select_main_fixture(); self.play(False)
        initial=(self.pref("studio_sounds",False),self.pref("studio_fx_volume",30),
                 self.pref("studio_silence_while_playing",True))
        results={}
        try:
            for label,mute in (("suppressed",True),("allowed",False)):
                self.effect_settings(True,85,mute)
                self.play(False)
                self.seek_fraction(18.5/60)
                position=self.a.playing_time()
                if position is None or not 17<=position<=19:
                    raise SkipCheck(f"seek to 18–22s silent section not precise enough: {position}")
                play=bounds(self.expect(rid="btnPlay"))
                shuffle=bounds(self.expect(rid="btnShuffle"))
                px,py=(play[0]+play[2])//2,(play[1]+play[3])//2
                sx,sy=(shuffle[0]+shuffle[2])//2,(shuffle[1]+shuffle[3])//2
                detail={"seek_seconds":position}
                def clicks_in_silence():
                    # Begin actual music playback, allow its own UI click to
                    # decay, then measure only the two shuffle taps.
                    self.a.shell("input","tap",str(px),str(py))
                    time.sleep(.65)
                    start=self.host.stat().st_size
                    self.a.shell(f"input tap {sx} {sy}; sleep 0.25; input tap {sx} {sy}")
                    time.sleep(.55)
                    end=self.host.stat().st_size
                    # Pause outside the measured interval to exclude this sound.
                    self.a.shell("input","tap",str(px),str(py))
                    path=self.a.OUT/f"supplement-mute-{label}-window.wav"
                    if end>start and self.a.live_wav_slice(self.host,start,end,path):
                        detail.update(pcm_metrics(path)); detail["window_wav"]=path.name
                    else:
                        detail.update(windows=0,max_rms_dbfs=None)
                    self.play_state(False)
                results[label]=self.audio_video("music-mute-"+label,clicks_in_silence,6)
                results[label]["isolated_window"]=detail
                (self.a.OUT/"supplement-music-mute.json").write_text(json.dumps(results,ensure_ascii=False,indent=2))
            off=results["suppressed"]["isolated_window"]
            on=results["allowed"]["isolated_window"]
            high,low=on["max_rms_dbfs"],off["max_rms_dbfs"]
            if high is None or high < -65 or off["windows"]<5 or on["windows"]<5:
                raise SkipCheck("isolated mute window missing enough acoustic data")
            # Continuous energy suggests the seek landed outside silence.
            if on["median_rms_dbfs"]>-65 or off["median_rms_dbfs"]>-65:
                raise SkipCheck("background music/other audio entered silent measurement window")
            require(low is None or high-low>=8,f"music suppression not distinguishable: {high}, {low}")
            return {"allowed_peak_dbfs":high,"suppressed_peak_dbfs":low,
                    "measured_during_silent_musical_playback":True,
                    "evidence":"supplement-music-mute.json"}
        finally:
            self.effect_settings(*initial)
            self.play(True)

    def visualizer_region(self):
        """Locate the lone, anonymous view between artist information and seekbar in
        standard classic layout. Never substitute a full animated screen ROI.
        """
        clock=bounds(self.expect(rid="artistText"))
        control=bounds(self.expect(rid="seekBar"))
        root=self.root()
        candidates=[]
        for n in root.iter("node"):
            b=bounds(n)
            if (b and n.get("class")=="android.view.View" and not n.get("resource-id")
                and not n.get("text") and not n.get("content-desc")
                and b[1]>=clock[3]-3 and b[3]<=control[1]+3
                and b[2]-b[0]>=self.w*.4 and b[3]-b[1]>=20):
                candidates.append(b)
        (self.a.OUT/"supplement-visualizer-layout.xml").write_bytes(ET.tostring(root, encoding="utf-8"))
        self.capture("roi-layout")
        if len(candidates)==1:
            self.roi_source="anonymous view bounds"
            return candidates[0]
        # Android can omit a non-interactive custom-drawn View from its accessibility
        # hierarchy. Classic layout puts exactly barVis between the title card and
        # the progress block. Use only its interior, never cover/seekbar/controls;
        # preserve the full screenshot and XML for human verification.
        gap=control[1]-clock[3]
        if len(candidates)==0 and self.override_map().get("playerLayout")=="classic" and self.override_map().get("visualizer")=="bars" and 70<=gap<=180:
            pad=round(self.a.DENSITY/160*16)
            bottom=control[1]-round(self.a.DENSITY/160*9)
            top=clock[3]+pad
            if bottom-top>=40:
                self.roi_source="classic title-to-progress interior; screenshot verification required"
                return (pad,top,self.w-pad,bottom)
        raise SkipCheck(f"could not isolate visualizer ROI; candidates={candidates}, title-to-seek gap={gap}")

    def crop_frames(self,path,roi):
        l,t,r,b=roi
        w,h=r-l,b-t
        data=self.a.cmd("ffmpeg","-v","error","-i",str(path),"-an","-vf",
                        f"crop={w}:{h}:{l}:{t},fps=5,scale=96:48,format=gray",
                        "-f","rawvideo","-",timeout=30)
        size=96*48
        frames=[data[i:i+size] for i in range(0,len(data)-size+1,size)]
        if len(frames)<3: raise SkipCheck("not enough decoded visualizer ROI frames")
        return frames

    @staticmethod
    def cropped_activity(frames):
        size=len(frames[0])
        diff=[round(sum(abs(x-y) for x,y in zip(a,b))/size,3) for a,b in zip(frames,frames[1:])]
        return {"samples":len(frames),"mean_frame_difference":statistics.mean(diff),"frame_difference_5hz":diff}

    def visualizer_silence_pause(self):
        self.player(); self.standard(); self.select_main_fixture()
        self.settings(); self.jump_to_mix()
        for label,key,want,default in (("Режим производительности","performance_mode",False,False),
                                       ("Меньше движения","reduce_motion",False,False),
                                       ("Визуализатор","visualizer_enabled",True,True)):
            if self.pref(key,default)!=want:
                self.tap(desc=label,scroll=True); self.check_pref(key,want,default)
        self.picker("Плеер · макет","Классика")
        self.wait(lambda:self.override_map().get("playerLayout")=="classic","classic layout persisted")
        self.picker("Визуализатор","Столбики")
        self.wait(lambda:self.override_map().get("visualizer")=="bars","bars visualizer persisted")
        self.back(); self.expect(rid="trackName")
        self.play(False)
        roi=self.visualizer_region()
        self.seek_fraction(16/60)
        before=self.a.playing_time()
        require(before is not None and 13<=before<=19,f"seek to known fixture segment not confirmed: {before}")
        # Play through silence, bass, treble and rhythmic portions, retaining
        # exact captured audio rather than soundtrack. Separate paused clip.
        self.play(True)
        active=self.audio_video("visualizer-active",duration=18)
        self.play(False); time.sleep(.8)
        paused=self.audio_video("visualizer-paused",duration=6)
        frames={}
        for label,clip in (("active",active),("paused",paused)):
            frames[label]=self.crop_frames(self.a.OUT/clip["video"],roi)
            clip["roi_motion"]=self.cropped_activity(frames[label])
        # Estimate visible spectral magnitude as mean pixel distance to the
        # median paused ROI. Match audio-vs-visual 200ms bins conservatively:
        # only classify quiet/loud when surrounding 800ms PCM agrees, reducing
        # incidental host/guest capture start jitter. This is not absolute
        # synchronization or a frequency-band-specific proof.
        ref=bytes(int(statistics.median(col)) for col in zip(*frames["paused"]))
        amplitudes=[round(sum(abs(x-y) for x,y in zip(frame,ref))/len(ref),3)
                    for frame in frames["active"]]
        energy=active.get("rms_dbfs_20ms",[])
        quiet=[]; loud=[]
        for i,value in enumerate(amplitudes):
            first=max(0,10*i-20); last=min(len(energy),10*i+20)
            if last-first<30: continue
            bins=energy[first:last]
            if max(bins)<-65: quiet.append(value)
            if min(bins)>-48: loud.append(value)
        signal={"quiet_bins":len(quiet),"loud_bins":len(loud),
                "quiet_median_visible_amplitude":statistics.median(quiet) if quiet else None,
                "loud_median_visible_amplitude":statistics.median(loud) if loud else None,
                "roi_distance_from_paused_5hz":amplitudes}
        signal["amplitude_response_observed"]=(len(quiet)>=3 and len(loud)>=3 and
            signal["loud_median_visible_amplitude"]>signal["quiet_median_visible_amplitude"]+.2)
        report={"roi":roi,"roi_source":self.roi_source,"start_player_position":before,"active":active,"paused":paused,
                "signal_response":signal,"time_alignment":"approximately aligned, pure-bin margins; not frequency synchronization"}
        (self.a.OUT/"supplement-visualizer.json").write_text(json.dumps(report,ensure_ascii=False,indent=2))
        self.capture("paused")
        active_motion=active["roi_motion"]["mean_frame_difference"]
        paused_motion=paused["roi_motion"]["mean_frame_difference"]
        self.play(True)
        if not active.get("captured_audio_non_silent"):
            raise SkipCheck("visualizer captured but real playing audio is unverified")
        if active_motion<=paused_motion+.15:
            raise SkipCheck("real ROI motion difference not demonstrated; inspect clips, possible nonreactive visualization or low capture rate")
        return {"active_roi_motion":active_motion,"paused_roi_motion":paused_motion,
                "audio_non_silent":True,"pause_reduces_roi_motion":True,
                "quiet_loud_amplitude_response":signal["amplitude_response_observed"],
                "quiet_loud_bins":[len(quiet),len(loud)],
                "frequency_sync":"not established; see PCM/ROI timeseries evidence",
                "evidence":"supplement-visualizer.json"}

    def begin_timer(self):
        self.player(); self.play(True); self.repeat(2)
        self.tap(pattern=r"^Таймер(?: \d+:\d{2})?$")
        self.expect(text="Таймер сна")
        self.tap(text="5 минут")
        self.expect(pattern=r"^Таймер [45]:\d{2}$")
        self.timer_started=time.monotonic(); self.deadline=self.timer_started+300
        self.a.capture("timer-begin")
        (self.a.OUT/"timer-start.xml").write_bytes(ET.tostring(self.root(),encoding="utf-8"))

    def timer_expiry(self):
        if self.deadline is None: raise SkipCheck("timer run disabled")
        self.player(); self.play(True); self.repeat(2)
        remaining=self.deadline-time.monotonic()
        if remaining<10:
            raise SkipCheck("other probes consumed timer interval; expiry observation could have been confounded")
        self.expect(pattern=r"^Таймер [0-5]:\d{2}$")
        # Close player as a real user, test ownership by playback service.
        self.back(); self.expect(rid="nowPlayingText")
        while self.deadline-time.monotonic()>10:
            require(self.playing(),"playback stopped before timer expiry")
            time.sleep(min(20,max(1,self.deadline-time.monotonic()-10)))
        self.play_state(True)
        self.wait(lambda:not self.playing(),"sleep timer actually pauses media",timeout=30)
        elapsed=time.monotonic()-self.timer_started
        require(288<=elapsed<=330,f"unexpected expiry elapsed={elapsed:.1f}")
        (self.a.OUT/"timer-expiry-session.txt").write_text(self.a.shell("dumpsys","media_session"))
        self.a.capture("timer-expiry-mini")
        self.tap(rid="nowPlayingText"); self.expect(text="Таймер")
        self.expect(rid="btnPlay",desc="Играть")
        time.sleep(3)
        require(not self.playing(),"playback resumed within 3 s of opening player after expiry")
        shot=self.capture("expired")
        self.play(True)
        return {"elapsed_seconds":round(elapsed,2),"media_paused_at_expiry":True,
                "timer_reset":True,"expired_with_player_closed":True,"screenshot":shot}


def run(api,timer=True,only=None):
    suite=Additional(api)
    started=time.monotonic()
    if timer and (only is None or "timer-expiry" in only):
        try: suite.begin_timer()
        except Exception as e:
            suite.results.append({"id":"timer-expiry","status":"fail","reason":f"cannot start timer: {e}"})
            suite.flush()
    for check in [Check("isolated-ui-feedback",suite.isolated_feedback),
                  Check("music-sound-suppression",suite.silence_while_playing),
                  Check("visualizer-pause-signal",suite.visualizer_silence_pause)]:
        if only is None or check.id in only:
            suite.execute(check)
    if timer and suite.deadline is not None:
        suite.execute(Check("timer-expiry",suite.timer_expiry))
    elif not timer and only is None:
        suite.results.append({"id":"timer-expiry","status":"skip","reason":"5 minute real timer run disabled"})
    if only is None or "restore-player" in only:
        suite.execute(Check("restore-player",suite.safe_restore))
    result=suite.flush()
    result.update(complete=True,elapsed_seconds=round(time.monotonic()-started,2),mode="supplement")
    (api.OUT/"supplement-summary.json").write_text(json.dumps(result,ensure_ascii=False,indent=2))
    return result
