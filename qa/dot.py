"""Package original captures and matched pairs from the same AVD."""
import json,shutil
from pathlib import Path
from PIL import Image, ImageDraw

root=Path("qa-results")
target=Path("dot")
target.mkdir(exist_ok=True)
files=sorted(root.glob('still-*.png'))
def sheet(groups,cols,width,name):
    if not groups: return
    n=len(groups[0])
    h=width*16//9
    dx=width*n+18
    dy=h+32
    canvas=Image.new("RGB",(cols*dx,((len(groups)+cols-1)//cols)*dy),(16,16,19))
    d=ImageDraw.Draw(canvas)
    for i,group in enumerate(groups):
        x=i%cols*dx
        y=i//cols*dy
        for j,path in enumerate(group):
            with Image.open(path) as im:
                canvas.paste(im.convert("RGB").resize((width,h),Image.Resampling.LANCZOS),(x+width*j,y))
            d.text((x+width*j+5,y+h+6),path.stem.split("-")[1]+(("   1a289f0" if j==0 else "   "+json.loads(Path("qa/request.json").read_text())["target_sha"][:7]) if n==2 else ""),fill="white")
    canvas.save(target/(name+".jpg"),quality=94)
if len(files)==54:
    sheet([(f,) for f in files],6,320,"54")
if (root/"before").exists():
    pairs=[(root/"before"/f.name,f) for f in files if (root/"before"/f.name).exists()]
    sheet(pairs,2,450,"comparison")
    print("Matched pairs",len(pairs))
for pattern in ["theme-*-video.mp4","interaction-*-video.mp4","clicks.json","supplement/*feedback-high-video.mp4","supplement/*visualizer-active-video.mp4",
                "interaction-*-queue-order.png","*summary.json","supplement/*summary.json","*plain*.json"]:
    for f in root.glob(pattern):
        shutil.copy(f,target/f.name)
        if f.name.endswith("summary.json"):
            j=json.loads(f.read_text())
            print(f.name,j.get('errors'),j.get('counts'))
            for row in j.get("checks",[]) if isinstance(j.get("checks"),list) else []:
                print(row["id"],row.get("status"),row.get("reason",""))

for m in root.glob("**/quality-metrics/*-plain-*.txt"):
    side = "base" if "before" in m.parts else "current"
    if m.name.endswith(("gfxinfo.txt","meminfo.txt","cpuinfo.txt")):
        shutil.copy(m,target/(side+"-"+m.name))
