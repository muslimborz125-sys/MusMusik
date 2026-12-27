"""Pure-helper checks; the live emulator behavior is tested only by CI."""
import unittest
from xml.etree import ElementTree as ET

from interactions import bounds, center, find, pref_value, seconds, require, Suite


class Helpers(unittest.TestCase):
    def setUp(self):
        self.tree = ET.fromstring('''<hierarchy>
          <node resource-id="com.musmusik.app:id/btnPlay" content-desc="Пауза" bounds="[10,20][30,60]" />
          <node text="Скрытый" bounds="[0,0][0,0]" />
          <node text="Таймер 4:58" bounds="[10,10][40,40]" />
          <node text="ОТМЕНА" bounds="[100,250][250,280]" />
        </hierarchy>''')
        self.prefs = ET.fromstring('''<map>
          <boolean name="yes" value="true" />
          <boolean name="no" value="false" />
          <int name="count" value="2" />
          <long name="position" value="123000" />
          <string name="json">{"coverStyle":"circle"}</string>
        </map>''')

    def test_selectors(self):
        n = find(self.tree, "com.musmusik.app", rid="btnPlay", desc="Пауза")
        self.assertEqual(center(bounds(n)), (20, 40))
        self.assertIsNone(find(self.tree, "com.musmusik.app", rid="btnPlay", desc="Играть"))
        self.assertIsNone(find(self.tree, "com.musmusik.app", text="Скрытый"))
        self.assertEqual(find(self.tree, "com.musmusik.app", pattern=r"^Таймер \d+:\d{2}$").get("text"), "Таймер 4:58")
        self.assertEqual(find(self.tree, "com.musmusik.app", pattern=r"(?i)^отмена$").get("text"), "ОТМЕНА")

    def test_leaf_selector_wait_and_existing_player(self):
        class FakeAPI:
            PKG="com.musmusik.app"
            def active_theme(self): return "p49"
            def shell(self,*args,**kwargs): return "720x1280"
            def record(self, name, action=None): pass
            def dump(self):
                return ET.fromstring('<hierarchy><node resource-id="com.musmusik.app:id/trackName" bounds="[1,1][30,30]"/><node resource-id="com.musmusik.app:id/btnPlay" bounds="[30,1][60,30]"/></hierarchy>')
            def wait_for(self, fn, label, timeout=12):
                value=fn()
                if not value: raise AssertionError("incorrectly falsey leaf")
                return value
        suite=Suite(FakeAPI(),False)
        self.assertEqual(suite.expect(rid="btnPlay").get("resource-id"), "com.musmusik.app:id/btnPlay")
        suite.restart_library=lambda: self.fail("player already active; must not restart")
        suite.player()

    def test_preferences(self):
        self.assertIs(pref_value(self.prefs,"yes"), True)
        self.assertIs(pref_value(self.prefs,"no"), False)
        self.assertEqual(pref_value(self.prefs,"count"), 2)
        self.assertEqual(pref_value(self.prefs,"position"), 123000)
        self.assertEqual(pref_value(self.prefs,"json"), '{"coverStyle":"circle"}')
        self.assertEqual(pref_value(self.prefs,"absent", True), True)

    def test_seconds_and_assertions(self):
        self.assertEqual(seconds("1:20"), 80)
        self.assertEqual(seconds("0:00"), 0)
        self.assertIsNone(seconds("unknown"))
        self.assertIsNone(seconds(None))
        with self.assertRaisesRegex(AssertionError, "failure"):
            require(False,"failure")


if __name__ == "__main__":
    unittest.main()
