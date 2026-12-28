"""One pass for stills, separate emulator jobs for the existing runtime suites."""
import json, sys
from pathlib import Path
p = Path("qa/request.json")
r = json.loads(p.read_text())
part = sys.argv[1]
if part == 'lab':
    r.update(scope="focused", theme_ids=["p49","lofi"], benchmark=True, pairs=True,
             interaction_mode="none", theme_press=False)
elif part == 'catalog':
    r.update(scope="focused",theme_ids=r.get("visual_theme_ids",["summer"]),catalog_stills=True,interaction_mode="none")
elif part == 'targeted':
    r.update(compact_probe=True, catalog_stills=False, theme_press=False, interaction_mode="targeted")
elif part == 'materials':
    r.update(scope="focused",theme_ids=["p13","p02"],interaction_mode="none")
elif part == 'signal':
    r.update(scope="focused",theme_ids=["p13"],interaction_mode="none")
elif part == 'controls':
    r.update(scope="focused",theme_ids=["p02"],interaction_mode="extended")
p.write_text(json.dumps(r,indent=2))
Path("qa-results/partition.json").write_text(p.read_text())
