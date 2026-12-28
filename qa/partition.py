"""One fixed APK, each catalog ID exactly once. Lab compares the two APKs in the same AVD."""
import json, sys
from pathlib import Path
from plan import catalog, select

p = Path("qa/request.json")
request = json.loads(p.read_text())
part = sys.argv[1]
if part == "lab":
    base = json.loads(Path("qa/benchmark-base.json").read_text())
    for key in ["scope", "theme_ids", "interaction_mode", "theme_press", "benchmark", "compact_probe"]:
        request[key] = base[key]
elif part != "targeted":
    ids = list(catalog("target-source"))
    assert [t for t, _ in select(catalog("target-source"), request)] == ids
    groups = {"A": ids[:18], "B": ids[18:36], "signal": ids[36:48], "controls": ids[48:]}
    assert sum(groups.values(), []) == ids
    request.update(scope="focused", theme_ids=groups[part])
    if part != "controls":
        request.update(interaction_mode="none", compact_probe=False)
p.write_text(json.dumps(request, indent=2))
Path("qa-results/partition.json").write_text(p.read_text())
