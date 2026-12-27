"""Read the actual target catalog, including renamed and additional presets."""
import json, re, sys
from pathlib import Path

def catalog(root):
    root = Path(root) / "app/src/main/java/com/musmusik/app"
    presets = (root / "ThemePresets.kt").read_text()
    collection = (root / "StudioCollection.kt").read_text()
    result = dict(re.findall(r'\bt\("([^"]+)",\s*"([^"]+)"', presets))
    result.update(re.findall(r'"([^"]+)"\s*->\s*t\.copy\(name\s*=\s*"([^"]+)"', collection))
    result.update(re.findall(r'\banime\("([^"]+)",\s*"([^"]+)"', collection))
    if len(result) != 54:
        raise ValueError(f"Expected 54 current presets, found {len(result)}")
    if len(set(result.values())) != len(result):
        raise ValueError("Duplicate theme names")
    return result

def select(themes, request):
    if request["scope"] == "all":
        return list(themes.items())
    chosen = request.get("theme_ids") or ["p01", "lofi", "p49"]
    if len(set(chosen)) != len(chosen) or any(t not in themes for t in chosen):
        raise ValueError("Invalid theme IDs")
    return [(t, themes[t]) for t in chosen]

if __name__ == "__main__":
    req = json.loads(Path(sys.argv[2]).read_text())
    print(json.dumps(select(catalog(sys.argv[1]), req), ensure_ascii=False))
