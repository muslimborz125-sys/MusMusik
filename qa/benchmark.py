"""Same 8 s of QA-Original-Test, metrics collected before pulling/encoding files."""
import time
import quality
from interactions import Suite, bounds

def measure(api, tid):
    suite = Suite(api, False)
    def window(label, recording):
        left, top, right, bottom = bounds(suite.expect(rid="seekBar"))
        x = str(int(left + .16 * (right-left)))
        y = str((top+bottom)//2)
        api.shell("input","tap",x,y)
        time.sleep(1)
        assert api.media_state()
        print(label, api.playing_time(), flush=True)
        assert quality.capture_metrics(api,label,reset=True)["gfxinfo_reset"]
        if recording:
            api.shell("screenrecord","--size",f"{api.WIDTH}x{api.HEIGHT}","--bit-rate","1800000",
                      "--time-limit","8","/sdcard/qa-screen.mp4")
        else:
            time.sleep(8)
        quality.capture_metrics(api,label)
    for off in [False, True]:
        mode = "off" if off else "on"
        for recording in [False,True]:
            window(f"{tid}-{mode}-{'record' if recording else 'plain'}",recording)
        suite.settings()
        suite.jump_to_mix()
        suite.tap(desc="Режим производительности",scroll=True)
        suite.check_pref("performance_mode",not off,False)
        suite.back()
        suite.expect(rid="trackName")
        time.sleep(1)
