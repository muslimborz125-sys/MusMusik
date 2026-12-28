"""Bounded end-to-end UI checks on the already-running, isolated QA emulator.

All app changes use the same public UI a listener would use. Shared preferences
are read solely as postconditions for controls that explicitly persist settings.
The caller seeds two original QA tracks before calling run(runtime_module).
"""
from __future__ import annotations

import inspect
import json
import re
import time
from dataclasses import dataclass
import xml.etree.ElementTree as ET


class SkipCheck(RuntimeError):
    """An explicit unmet prerequisite, not a pass."""


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def bounds(node):
    values = tuple(map(int, re.findall(r"-?\d+", node.get("bounds", ""))))
    return values if len(values) == 4 and values[2] > values[0] and values[3] > values[1] else None


def center(rect):
    l, t, r, b = rect
    return (l + r) // 2, (t + b) // 2


def find(root, pkg, *, rid=None, text=None, desc=None, klass=None, pattern=None):
    for n in root.iter("node"):
        if rid is not None and n.get("resource-id") != f"{pkg}:id/{rid}":
            continue
        if text is not None and n.get("text") != text:
            continue
        if desc is not None and n.get("content-desc") != desc:
            continue
        if klass is not None and n.get("class") != klass:
            continue
        if pattern is not None and not re.search(pattern, n.get("text", "")):
            continue
        if bounds(n):
            return n
    return None


def pref_value(root, name, default=None):
    for n in root:
        if n.get("name") == name:
            if n.tag == "boolean":
                return n.get("value") == "true"
            if n.tag in ("int", "long"):
                return int(n.get("value", 0))
            return n.text if n.text is not None else default
    return default


def seconds(text):
    if not re.fullmatch(r"\d+:\d{2}", text or ""):
        return None
    m, s = map(int, text.split(":"))
    return m * 60 + s


@dataclass
class Check:
    id: str
    action: object
    evidence: bool = False


class Suite:
    def __init__(self, api, extended):
        self.a = api
        self.results = []
        self.initial_theme = api.active_theme() or "standard_system"
        self.current_id = None
        self.initial_prefs = {}
        self.video_supported = "action" in inspect.signature(api.record).parameters
        self.w, self.h = 720, 1280
        try:
            output = api.shell("wm", "size")
            sizes = re.findall(r"(\d+)x(\d+)", output)
            if sizes:
                self.w, self.h = map(int, sizes[-1])
        except Exception:
            pass
        self.track_names = ("QA-Original-Test", "QA-Tempo-Test")

    def root(self):
        return self.a.dump()

    def lookup(self, **sel):
        return find(self.root(), self.a.PKG, **sel)

    def wait(self, fn, label, timeout=12):
        # ElementTree leaves are false in boolean context even when found.
        # Wrap real nodes in a truthy tuple for the shared polling helper.
        def present():
            value = fn()
            return (value,) if isinstance(value, ET.Element) else value
        result = self.a.wait_for(present, label, timeout=timeout)
        return result[0] if isinstance(result, tuple) and len(result)==1 and isinstance(result[0], ET.Element) else result

    def expect(self, **sel):
        return self.wait(lambda: self.lookup(**sel), str(sel))

    def tap_node(self, n, *, long=False):
        x, y = center(bounds(n))
        if long:
            self.a.shell("input", "swipe", str(x), str(y), str(x), str(y), "850")
        else:
            self.a.shell("input", "tap", str(x), str(y))
        time.sleep(.25)

    def swipe(self, x1, y1, x2, y2, duration=350):
        self.a.shell("input", "swipe", *map(str, (int(x1), int(y1), int(x2), int(y2), duration)))
        time.sleep(.28)

    def scroll(self, direction="down", *, area=None):
        # Respect scrollable region bounds (e.g. StudioPicker grid, editor pane)
        # rather than dragging the fixed playback preview or modal footer.
        if area:
            l, t, r, b = area
        else:
            l, t, r, b = int(self.w*.1), int(self.h*.2), int(self.w*.9), int(self.h*.86)
        x = (l + r)//2
        lo, hi = t+(b-t)*.18, t+(b-t)*.82
        self.swipe(x, hi if direction == "down" else lo, x, lo if direction == "down" else hi)

    def scrollable(self, root):
        nodes = [n for n in root.iter("node") if n.get("scrollable") == "true" and bounds(n)]
        rects = [bounds(n) for n in nodes]
        if not rects:
            return None
        return max(rects, key=lambda b: (b[2]-b[0])*(b[3]-b[1]))

    def locate(self, *, scroll=False, limit=14, **sel):
        root = self.root()
        hit = find(root, self.a.PKG, **sel)
        if hit is not None:
            return hit
        if not scroll:
            return self.expect(**sel)
        # The catalog jumps directly to component mixing. Within a panel, find
        # the target with bounded swipes, trying upward if already below it.
        for direction in ("down", "up"):
            last = None
            unchanged = 0
            for _ in range(limit):
                self.scroll(direction, area=self.scrollable(root))
                root = self.root()
                hit = find(root, self.a.PKG, **sel)
                if hit is not None:
                    return hit
                sig = tuple((n.get("text"), n.get("content-desc"), n.get("bounds"))
                            for n in root.iter("node") if n.get("text") or n.get("content-desc"))
                unchanged = unchanged+1 if sig == last else 0
                last = sig
                if unchanged >= 2:
                    break
        raise AssertionError(f"not reachable in bounded scroll: {sel}")

    def tap(self, *, scroll=False, long=False, **sel):
        self.tap_node(self.locate(scroll=scroll, **sel), long=long)

    def back(self):
        self.a.shell("input", "keyevent", "4")
        time.sleep(.3)

    def hide_keyboard(self):
        s = self.a.shell("dumpsys", "input_method", timeout=10)
        if "mInputShown=true" in s or "mIsInputViewShown=true" in s:
            self.back()

    def set_text(self, value, *, rid=None):
        n = self.expect(rid=rid) if rid else self.expect(klass="android.widget.EditText")
        self.tap_node(n)
        # The same accessibility set-text action is used by ordinary UI tests.
        # Unlike shell input text, this supports JSON and non-Latin text safely.
        d = self.a.DEVICE
        selector = d(resourceId=f"{self.a.PKG}:id/{rid}") if rid else d(className="android.widget.EditText", instance=0)
        selector.set_text(value)
        time.sleep(.3)

    def pref(self, name, default=None):
        return pref_value(self.a.pref(), name, default)

    def check_pref(self, name, expected, default=None):
        return self.wait(lambda: self.pref(name, default) == expected, f"{name} persisted {expected!r}")

    def override_map(self):
        return json.loads(self.pref("theme_overrides_json", "{}"))

    def custom_themes(self):
        return json.loads(self.pref("custom_themes_json", "[]"))

    def title(self):
        n = self.expect(rid="trackName")
        return n.get("text", "")

    def playing(self):
        return self.a.media_state()

    def play_state(self, wanted):
        return self.wait(lambda: self.playing() is wanted, "PLAYING" if wanted else "not PLAYING")

    def play(self, wanted):
        if self.playing() is not wanted:
            self.tap(rid="btnPlay")
        self.play_state(wanted)
        self.expect(rid="btnPlay", desc="Пауза" if wanted else "Играть")

    def restart_library(self):
        self.a.shell("am", "start", "-W", "-f", "0x14000000", "-n", f"{self.a.PKG}/.LibraryActivity", timeout=30)
        self.expect(rid="navLibrary")

    def library(self):
        if self.lookup(rid="navLibrary") is None:
            self.restart_library()
        self.tap(rid="navLibrary")
        self.tap(rid="tabTracks")
        self.expect(rid="trackList")

    def player(self):
        if self.lookup(rid="trackName") is not None and self.lookup(rid="btnPlay") is not None:
            return
        self.restart_library()
        mini = self.lookup(rid="nowPlayingText")
        if mini is not None:
            self.tap_node(mini)
        else:
            self.library()
            target = self.lookup(text=self.track_names[0], rid="text1")
            if target is None:
                target = self.expect(rid="text1")
                require(target.get("text", "").startswith("QA-"), "not a seeded QA track")
            self.tap_node(target)
            self.play_state(True)
            self.tap(rid="nowPlayingText")
        self.expect(rid="trackName")
        self.expect(rid="btnPlay")

    def standard(self, name="Тёмное"):
        self.player()
        self.tap(desc="Темы и оформление")
        self.tap(desc=f"Стандартное оформление, {name}", scroll=True)
        expected = {"Тёмное": "standard_dark", "Светлое": "standard_light", "Как в системе": "standard_system"}[name]
        self.wait(lambda: self.a.active_theme() == expected, f"standard theme {expected}")
        self.back()
        self.expect(rid="trackName")

    def settings(self):
        self.player()
        self.tap(desc="Темы и оформление")
        self.expect(text="Оформление")

    def repeat(self, target):
        for _ in range(3):
            if self.pref("repeat_mode", 0) == target:
                break
            before = self.pref("repeat_mode", 0)
            self.tap(rid="btnRepeat")
            self.check_pref("repeat_mode", (before+1)%3, 0)
        self.check_pref("repeat_mode", target, 0)

    def capture(self, suffix):
        return self.a.capture(f"interaction-{self.current_id}-{suffix}")

    def video(self, label, action, duration=12):
        if not self.video_supported:
            action()
            return {"recording": "not supported by integrated runtime"}
        result = self.a.record(f"interaction-{label}", seconds=duration, action=action)
        require(not result.get("action_error"), f"recorded action failed: {result.get('action_error')}")
        return result

    def safe_restore(self):
        # No destructive operations. The isolated emulator may be left with the
        # QA-created custom theme in storage, but the original theme is reapplied.
        self.player()
        if self.a.active_theme() != self.initial_theme:
            standard = {"standard_system":"Как в системе", "standard_dark":"Тёмное", "standard_light":"Светлое"}
            if self.initial_theme in standard:
                self.standard(standard[self.initial_theme])
            elif self.initial_theme:
                from plan import catalog
                names = dict(catalog("target-source"))
                if self.initial_theme in names:
                    self.a.search_theme(self.initial_theme, names[self.initial_theme])
        self.repeat(self.initial_prefs.get("repeat_mode", 2))
        if self.pref("shuffle", False) != self.initial_prefs.get("shuffle", False):
            self.tap(rid="btnShuffle")
            self.check_pref("shuffle", self.initial_prefs["shuffle"], False)
        self.play(True)
        return {"active_theme": self.a.active_theme(), "playing": self.playing(), "title": self.title()}

    # --- Functional cases (actual UI clicks, with independent postconditions) ---
    def pause_resume(self):
        self.player()
        self.play(True)
        timings = {}
        def actions():
            self.tap(rid="btnPlay")
            self.play_state(False)
            self.expect(rid="btnPlay", desc="Играть")
            first = self.a.playing_time()
            time.sleep(2)
            second = self.a.playing_time()
            require(first is not None and second is not None and abs(second-first) <= 1,
                    f"paused position moved: {first} → {second}")
            timings.update(paused_before=first, paused_after=second)
            self.tap(rid="btnPlay")
            self.play_state(True)
            self.expect(rid="btnPlay", desc="Пауза")
            first = self.a.playing_time()
            time.sleep(2)
            second = self.a.playing_time()
            require(first is not None and second is not None and second != first,
                    f"resumed position did not move: {first} → {second}")
            timings.update(resumed_before=first, resumed_after=second)
        result = self.video("pause-resume", actions, 14)
        return dict(timings, **result)

    def rapid_taps(self):
        self.player()
        self.play(True)
        x,y = center(bounds(self.expect(rid="btnPlay")))
        # Four taps in one ADB shell command; no arbitrary app internals.
        seq = f"input tap {x} {y}; input tap {x} {y}; input tap {x} {y}; input tap {x} {y}"
        self.a.shell(seq)
        self.play_state(True)
        self.expect(rid="btnPlay", desc="Пауза")
        return {"taps":4,"final_playing":True}

    def repeat_shuffle(self):
        self.player()
        original_repeat = self.pref("repeat_mode",0)
        original_shuffle = self.pref("shuffle",False)
        descriptions={0:"Повтор выключен",1:"Повтор очереди",2:"Повтор трека"}
        for _ in range(3):
            expected=(self.pref("repeat_mode",0)+1)%3
            self.tap(rid="btnRepeat")
            self.check_pref("repeat_mode",expected,0)
            self.expect(rid="btnRepeat",desc=descriptions[expected])
        require(self.pref("repeat_mode",0)==original_repeat,"repeat cycle did not restore")
        before=self.title()
        self.tap(rid="btnShuffle")
        self.check_pref("shuffle",not original_shuffle,False)
        self.expect(rid="btnShuffle",desc="Играть по порядку" if not original_shuffle else "Перемешать")
        require(self.title()==before,"shuffle unexpectedly changed active track")
        self.tap(rid="btnShuffle")
        self.check_pref("shuffle",original_shuffle,False)
        return {"repeat_sequence":[(original_repeat+i)%3 for i in range(1,4)],"shuffle_toggled_twice":True}

    def next_previous(self):
        self.player()
        count=self.expect(rid="counterText").get("text","")
        if not re.fullmatch(r"\d+/\d+",count) or int(count.split("/")[1])<2:
            raise SkipCheck("next/previous require >=2 tracks in the real playback queue")
        before=self.title()
        old_repeat=self.pref("repeat_mode",0)
        self.repeat(1)  # wraps consistently at both ends of a seeded queue
        detail={"before":before}
        def actions():
            try:
                self.tap(rid="btnNext")
                self.wait(lambda:self.title()!=before,"next track title")
                most_recent=self.title()
                require(most_recent in self.track_names, f"next was not the QA fixture: {most_recent}")
                self.play_state(True)
                detail["next"]=most_recent
                self.tap(rid="btnPrev")
                self.wait(lambda:self.title()==before,"previous track restored")
                self.play_state(True)
                detail["previous"]=self.title()
            finally:
                self.repeat(old_repeat)
        result=self.video("next-previous",actions,12)
        return dict(detail,**result)

    def seek(self):
        self.player()
        self.standard()
        self.play(False)
        duration=seconds(self.expect(rid="durationText").get("text"))
        require(duration and duration>=20,"fixture duration must allow seek")
        details={"duration_seconds":duration}
        def actions():
            n=self.expect(rid="seekBar")
            l,t,r,b=bounds(n); y=(t+b)//2
            self.swipe(l+(r-l)*.16,y,l+(r-l)*.71,y,450)
            def position_near_target():
                value=self.a.playing_time()
                if value is not None and abs(value-duration*.71)<=max(6,duration*.15):
                    return value
            observed=self.wait(position_near_target,"seek lands near 71%",timeout=10)
            details["seek_seconds"]=observed
            self.play(True)
        # Use a normal horizontal player layout to avoid assuming hit-zone of
        # radial designs; ring gestures are not claimed verified by this check.
        result=self.video("seek-resume",actions,10)
        return dict(details,**result)

    def favorite(self):
        self.player()
        uri=self.pref("last_uri")
        require(uri,"current track URI absent")
        key=f"fav_{uri}"
        before=self.pref(key,False)
        self.tap(rid="btnHeart")
        self.check_pref(key,not before,False)
        self.expect(rid="btnHeart",desc="Убрать из избранного" if not before else "Добавить в избранное")
        self.tap(rid="btnHeart")
        self.check_pref(key,before,False)
        # Retain exact starting preference; no unncessary persistent favorite.
        return {"favorite_toggled_twice":True,"restored":before}

    def queue(self):
        self.player()
        start=self.title()
        self.tap(rid="btnQueue")
        self.expect(rid="queueList")
        root=self.root()
        rows=[n for n in root.iter("node") if n.get("resource-id")==f"{self.a.PKG}:id/text1" and bounds(n)]
        require(rows and start in {n.get("text") for n in rows},"active track absent in queue")
        before_shuffle = self.pref("shuffle",False)
        for enabled in (not before_shuffle, before_shuffle):
            self.tap(rid="queueShuffle")
            self.check_pref("shuffle",enabled,False)
            self.expect(text=start,rid="text1")
        self.capture("queue-order")
        self.tap_node(rows[0],long=True)
        self.expect(text="Убрать из очереди?")
        self.capture("long-press-dialog")
        self.tap(pattern=r"(?i)^отмена$")
        self.expect(rid="queueList")
        after=self.root()
        after_titles={n.get("text") for n in after.iter("node") if n.get("resource-id")==f"{self.a.PKG}:id/text1" and bounds(n)}
        require({n.get("text") for n in rows} <= after_titles,"cancel removed queue entry")
        self.tap(rid="queueBack")
        self.expect(rid="trackName")
        return {"visible_queue_titles":sorted(after_titles),"long_press_cancel_preserved":True}

    def timer(self):
        self.player()
        self.tap(pattern=r"^Таймер(?: \d+:\d{2})?$")
        self.expect(text="Таймер сна")
        self.tap(text="5 минут")
        n=self.wait(lambda:self.lookup(pattern=r"^Таймер \d+:\d{2}$"),"timer countdown visible")
        countdown=n.get("text")
        self.tap(pattern=r"^Таймер \d+:\d{2}$")
        self.tap(text="Выкл")
        self.expect(text="Таймер")
        return {"set_countdown":countdown,"cancelled":True,"expiry":"not tested; no 5-minute wait"}

    def mini_player(self):
        self.player()
        title=self.title()
        def actions():
            self.back()
            self.expect(rid="nowPlayingText",text=title)
            self.tap(rid="barPlay")
            self.play_state(False)
            self.expect(rid="barPlay",desc="Играть")
            self.tap(rid="barPlay")
            self.play_state(True)
            self.expect(rid="barPlay",desc="Пауза")
            self.tap(rid="nowPlayingText")
            self.expect(rid="trackName",text=title)
        return self.video("mini-player",actions,12)

    def library_navigation(self):
        self.library()
        self.tap(rid="navHome")
        self.expect(rid="libraryTitle",text="MusMusik")
        self.expect(rid="homePage")
        self.capture("home")
        self.tap(rid="navLibrary")
        self.tap(rid="tabAlbums")
        self.expect(rid="albumGrid")
        self.tap(rid="tabArtists")
        self.expect(rid="artistGrid")
        self.tap(rid="tabTracks")
        self.expect(rid="trackList")
        sort_control = "sortSummary" if self.lookup(rid="sortSummary") is not None else "btnSort"
        self.tap(rid=sort_control)
        self.expect(text="Сортировка")
        self.back()
        # A two-track fixture cannot guarantee a scroll offset, but swiping is
        # a real interaction and the list must remain operational afterwards.
        self.swipe(self.w*.55,self.h*.68,self.w*.55,self.h*.42,330)
        n=self.expect(rid="text1")
        require(n.get("text","").startswith("QA-"),"fixture missing after scrolling")
        self.tap_node(n,long=True)
        self.expect(text="Выбрать…")
        self.tap(text="Выбрать…")
        self.expect(rid="selBar")
        self.tap(rid="btnSelClose")
        self.expect(rid="trackList")
        self.tap(rid="navFav")
        self.expect(rid="libraryTitle",text="Избранное")
        self.tap(rid="navLibrary")
        self.tap(rid="tabTracks")
        return {"pages":["home","library","albums","artists","tracks","favorites"],"long_press_selection_closed":True,"scroll_gesture":"survived; content movement requires more tracks"}

    def search(self):
        self.library()
        self.tap(rid="navSearch")
        self.expect(rid="searchField")
        self.set_text("QA-ZZZ-No-Match",rid="searchField")
        self.hide_keyboard()
        self.expect(rid="emptyText",pattern=r"Ничего не найдено")
        self.set_text(self.track_names[0],rid="searchField")
        self.hide_keyboard()
        self.expect(rid="text1",text=self.track_names[0])
        self.tap(rid="clearSearch")
        self.expect(rid="text1")
        self.tap(rid="navLibrary")
        self.expect(rid="trackList")
        return {"no_match_empty_state":True,"matching_track_found":True,"cleared":True}

    def settings_screen(self):
        self.library()
        self.tap(rid="btnSettings")
        self.expect(rid="settingsUp")
        self.expect(rid="switchAutoMetadata")
        auto_metadata=self.pref("auto_metadata",True)
        # Do not toggle online metadata or use any API key, rescan, write tags,
        # or full-rebuild action under a cost-free UI check.
        self.tap(rid="btnThemes")
        self.expect(text="Оформление")
        self.back()
        self.expect(rid="settingsUp")
        self.tap(rid="settingsUp")
        self.expect(rid="navLibrary")
        return {"settings_opened":True,"theme_link_opened":True,"online_metadata_untouched":auto_metadata}

    # --- Theme/customization checks ---
    def independent_library_theme(self):
        self.settings()
        initial=self.a.active_theme()
        self.tap(pattern=r"^Медиатека\s+·",scroll=True)
        self.expect(text="Оформление медиатеки")
        self.tap(text="Светлое",scroll=True)
        self.check_pref("library_theme_id","standard_light")
        require(self.a.active_theme()==initial,"changing library theme changed player theme")
        self.capture("separate-library-theme")
        self.tap(pattern=r"^Медиатека\s+·",scroll=True)
        self.tap(text="Как у плеера",scroll=True)
        self.wait(lambda:self.pref("library_theme_id") is None,"library theme unpinned")
        self.back()
        self.expect(rid="trackName")
        return {"player_theme_preserved":initial,"library_theme_selected":"standard_light","library_theme_restored":True}

    def jump_to_mix(self):
        self.tap(pattern=r"^Настроить плеер, обложки и эффекты",scroll=True)
        time.sleep(.4)

    def picker(self, component, choice, *, preview=False):
        self.tap(pattern=rf"^(?:●\s+)?{re.escape(component)}$",scroll=True)
        self.expect(text=component)
        self.tap(pattern=rf"^(?:✓\s+)?{re.escape(choice)}$",scroll=True)
        if preview:
            before=self.override_map()
            self.tap(text="Примерить")
            self.expect(rid="trackName")
            require(self.override_map()==before,"preview mutated persistent overrides")
            self.capture("non-persistent-preview")
            self.back()
            self.expect(text="Применить")
        self.tap(text="Применить")
        self.wait(lambda:self.lookup(text="Применить") is None,"picker dismissed")

    def mix_components(self):
        self.player()
        self.standard()
        self.settings()
        base=self.a.active_theme()
        self.jump_to_mix()
        pairs=[("Плеер · макет","Классика","playerLayout","classic"),
               ("Прогресс-бар","Свечение","progressStyle","glow"),
               ("Обложка","Круглая","coverStyle","circle"),
               ("Размер обложки","Большая","coverSize","large")]
        for idx,(title,label,key,value) in enumerate(pairs):
            self.picker(title,label,preview=(idx==1))
            self.wait(lambda:self.override_map().get(key)==value,f"override {key}")
            require(self.a.active_theme()==base,"mix changed active base theme")
        expected={key:value for _,_,key,value in pairs}
        require(all(self.override_map().get(k)==v for k,v in expected.items()),"previous mixed component overwritten")
        self.back()
        self.expect(rid="trackName")
        self.capture("mixed-player")
        # Reopening settings verifies preferences still visible. The next check
        # controls global effects, then restart explicitly tests persistence.
        return {"base":base,"coexisting_overrides":expected,"preview_non_persistent":True}

    def appearance_toggles(self):
        self.settings()
        self.jump_to_mix()
        changed={}
        for label,key,default in (("Режим производительности","performance_mode",False),
                                  ("Меньше движения","reduce_motion",False),
                                  ("Визуализатор","visualizer_enabled",True),
                                  ("Звуки кнопок","studio_sounds",False),
                                  ("Тишина во время музыки","studio_silence_while_playing",True),
                                  ("Тактильный отклик","studio_haptics",False)):
            before=self.pref(key,default)
            self.tap(desc=label,scroll=True)
            self.check_pref(key,not before,default)
            changed[key]=(before,not before)
        self.capture("global-effects-settings")
        n=self.locate(desc="Громкость отклика",scroll=True)
        l,t,r,b=bounds(n); y=(t+b)//2
        before_volume=self.pref("studio_fx_volume",30)
        target=.8 if before_volume<55 else .2
        self.swipe(l+(r-l)*.5,y,l+(r-l)*target,y,300)
        def changed_volume():
            value=self.pref("studio_fx_volume",30)
            return {"value":value} if value!=before_volume else None
        observed=self.wait(changed_volume,"effect volume changed")["value"]
        media_before=self.playing()
        feedback=self.video("sound-preview",lambda:self.tap(text="Прослушать пример",scroll=True),6)
        require(self.playing()==media_before,"effect sample changed media playback state")
        self.back()
        self.expect(rid="trackName")
        self.capture("effects-toggled-player")
        # Verify a full process restart at the genuine app entrypoint. This is
        # the isolated emulator, and no app storage is cleared or deleted.
        expected={key:after for key,(_,after) in changed.items()}
        expected["studio_fx_volume"]=observed
        overrides=self.override_map(); theme=self.a.active_theme()
        self.a.shell("am","force-stop",self.a.PKG)
        self.restart_library()
        require(self.a.active_theme()==theme,"active theme lost on restart")
        require(self.override_map()==overrides,"mixed choices lost on restart")
        for key,value in expected.items():
            self.check_pref(key,value)
        self.capture("post-restart-library")
        self.player()
        self.settings()
        self.jump_to_mix()
        for label,key,default in (("Режим производительности","performance_mode",False),
                                  ("Меньше движения","reduce_motion",False),
                                  ("Визуализатор","visualizer_enabled",True),
                                  ("Звуки кнопок","studio_sounds",False),
                                  ("Тишина во время музыки","studio_silence_while_playing",True),
                                  ("Тактильный отклик","studio_haptics",False)):
            initial,_=changed[key]
            if self.pref(key,default)!=initial:
                self.tap(desc=label,scroll=True)
                self.check_pref(key,initial,default)
        # Restore volume with a real slider tap, allowing rounding by the thumb.
        n=self.locate(desc="Громкость отклика",scroll=True)
        l,t,r,b=bounds(n); y=(t+b)//2
        delta=(r-l)*before_volume/100
        self.a.shell("input","tap",str(int(l+delta)),str(y))
        time.sleep(.5)
        restored_volume=self.pref("studio_fx_volume",30)
        self.back()
        self.expect(rid="trackName")
        return {"toggle_values_verified_after_restart":expected,"global_toggles_restored":True,
                "mixed_components_persisted":overrides,"theme_persisted":theme,
                "effect_sound":"preview invoked; playback state stayed the same; sound not isolated from playing track",
                "sound_preview_evidence":feedback,"effect_volume_restore":{"target":before_volume,"observed":restored_volume},
                "haptics":"preference toggled only; physical sensation unverified"}

    def editor_save_export_import(self):
        self.player()
        self.standard()
        self.settings()
        self.tap(pattern=r"Создать свою тему",scroll=True)
        self.expect(text="Редактор темы")
        name=f"QA-Theme-{int(time.time())}"
        self.set_text(name)
        self.hide_keyboard()
        self.tap(desc="Открыть плеер с текущим оформлением")
        self.expect(rid="trackName")
        self.capture("editor-preview")
        self.back()
        self.expect(text="Редактор темы")
        self.tap(text="Сохранить")
        saved=self.wait(lambda:next((t for t in self.custom_themes() if t.get("name")==name),None),"new custom theme persisted")
        custom_id=saved["id"]
        self.wait(lambda:self.a.active_theme()==custom_id,"custom theme applied")
        self.capture("editor-saved")
        self.back()
        self.expect(text="Оформление")
        self.tap(text="Экспорт текущей темы",scroll=True)
        box=self.expect(klass="android.widget.EditText")
        exported=json.loads(box.get("text",""))
        require(exported.get("id")==custom_id and exported.get("name")==name,"export JSON does not match saved theme")
        self.tap(pattern=r"(?i)^закрыть$")
        self.tap(text="Импорт JSON",scroll=True)
        self.expect(text="Импорт темы")
        self.set_text(json.dumps(exported,ensure_ascii=False))
        self.hide_keyboard()
        self.tap(pattern=r"(?i)^импортировать$")
        imported=self.wait(lambda:next((t for t in self.custom_themes() if t.get("id")!=custom_id and t.get("name","").startswith(name)),None),"import created distinct theme")
        self.wait(lambda:self.a.active_theme()==imported["id"],"imported theme applied")
        for field in ("background","accent","playerLayout","progressStyle","coverStyle","visualizer"):
            require(imported.get(field)==exported.get(field),f"import changed {field}")
        self.capture("imported-theme")
        self.back()
        self.expect(rid="trackName")
        self.a.shell("am","force-stop",self.a.PKG)
        self.restart_library()
        require(self.a.active_theme()==imported["id"],"imported ID lost on restart")
        restored = self.custom_themes()
        require(saved in restored and imported in restored, "custom JSON changed after restart")
        self.capture("import-after-restart")
        return {"saved_theme":custom_id,"imported_copy":imported["id"],"exported_fields_verified":6,"restart_verified":True,
                "note":"QA-created custom themes retained only on isolated emulator; no user data deleted"}

    def execute(self, check):
        started=time.monotonic()
        self.current_id=check.id
        row={"id":check.id,"status":"pass","detail":{}}
        try:
            row["detail"]=check.action() or {}
            if check.evidence:
                row["evidence"]=self.capture("verified")
        except SkipCheck as e:
            row.update(status="skip",reason=str(e))
        except Exception as e:
            row.update(status="fail",reason=f"{type(e).__name__}: {e}")
            try:
                row["evidence"]=self.capture("failure")
                (self.a.OUT/f"interaction-{check.id}-failure.xml").write_bytes(
                    ET.tostring(self.root(),encoding="utf-8"))
            except Exception:
                pass
        finally:
            row["elapsed_seconds"]=round(time.monotonic()-started,2)
            self.results.append(row)
            self.flush()
        return row

    def flush(self):
        counts={status:sum(r["status"]==status for r in self.results) for status in ("pass","fail","skip")}
        report={"checks":self.results,"counts":counts,"complete":False}
        (self.a.OUT/"interaction-summary.json").write_text(json.dumps(report,ensure_ascii=False,indent=2))
        return report


def run(api, extended=True, only=None):
    """Execute after app launch on the test-only emulator; never clear app data.

    Integration: result = interactions.run(sys.modules[__name__], extended=...)
    Each check is pass/fail/skip; a failure is persisted immediately and does not
    hide later checks. Use counts.fail to fail/annotate CI as appropriate.
    """
    suite=Suite(api,extended)
    suite.initial_prefs={"repeat_mode":suite.pref("repeat_mode",2),"shuffle":suite.pref("shuffle",False)}
    checks=[Check("pause-resume",suite.pause_resume),Check("rapid-taps",suite.rapid_taps),
            Check("repeat-shuffle",suite.repeat_shuffle),Check("next-previous",suite.next_previous),
            Check("seek",suite.seek),Check("favorite",suite.favorite),Check("queue",suite.queue),
            Check("timer",suite.timer),Check("mini-player",suite.mini_player),
            Check("library-navigation",suite.library_navigation),Check("search",suite.search),
            Check("settings-navigation",suite.settings_screen)]
    if extended:
        checks.extend([Check("independent-library-theme",suite.independent_library_theme),
                       Check("component-mix",suite.mix_components),Check("appearance-persistence",suite.appearance_toggles),
                       Check("custom-editor-export-import",suite.editor_save_export_import)])
    if only is not None:
        require(bool(only) and len(only)==len(set(only)) and set(only) <= {c.id for c in checks}, "invalid targeted interaction selection")
        checks=[c for c in checks if c.id in only]
    started=time.monotonic()
    deadline=started+(600 if extended else 300)
    for check in checks:
        if time.monotonic()>=deadline:
            suite.results.append({"id":check.id,"status":"skip","reason":"interaction suite time budget exceeded"})
            suite.flush()
        else:
            suite.execute(check)
    suite.execute(Check("restore-player",suite.safe_restore))
    result=suite.flush()
    result.update(complete=True,elapsed_seconds=round(time.monotonic()-started,2),mode="targeted" if only is not None else ("extended" if extended else "smoke"))
    (api.OUT/"interaction-summary.json").write_text(json.dumps(result,ensure_ascii=False,indent=2))
    return result
