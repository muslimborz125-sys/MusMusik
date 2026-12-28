import time
from interactions import Suite, bounds, require
from plan import catalog

def capture(api):
    suite = Suite(api, False)
    suite.play(False)
    left, top, right, bottom = bounds(suite.expect(rid='seekBar'))
    api.shell('input','tap',str(int(left+.42*(right-left))),str((top+bottom)//2))
    time.sleep(.8)
    stamp = api.playing_time()
    require(stamp is not None and 22 <= stamp <= 28, f"Unexpected paused position {stamp}")
    ids = catalog("target-source")
    for tid in (ids if api.REQ.get("catalog_stills") else ["p13","p49","p02","p24","p42","p40","summer","p47"]):
        api.search_theme(tid,ids[tid])
        api.wait_for(lambda:api.playing_time()==stamp, f"{tid} restored paused time",8)
        require(api.playing_time()==stamp and suite.title()=="QA-Original-Test" and not suite.playing(), tid)
        api.capture(f"still-{tid}-{stamp}")
        print(f"Confirmed {tid} paused at {stamp}",flush=True)
    suite.play(True)
    if api.REQ.get("catalog_stills"):
        require(len(list(api.OUT.glob("still-*.png")))==54,"Incomplete catalog")
        api.click(rid="btnStop")
        time.sleep(2)
        require(not api.media_state(),"X did not stop playback")
        api.capture("stopped")
        print("X confirmed",flush=True)
