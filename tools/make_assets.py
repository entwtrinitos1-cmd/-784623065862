"""
Запускается на GitHub при сборке (там есть интернет):
  1) скачивает контурные иконки Tabler (MIT) и превращает их в Android vector drawables;
  2) скачивает точечный шрифт Doto (Google Fonts, OFL) — ровно как в концепте.
"""
import glob
import os
import re
import shutil
import subprocess
import sys
import tarfile

RES_DIRS = sys.argv[1:]  # пути к .../src/main/res

ICONS = [
    "coin", "book", "books", "triangle", "math-function", "atom", "device-laptop",
    "ball-football", "world", "pencil", "language", "building-castle", "hourglass",
    "flask", "leaf", "palette", "school", "moon", "chef-hat", "run", "calendar-event",
]

# ---------- иконки ----------
subprocess.run(["npm", "pack", "@tabler/icons@3", "--silent"], check=True, cwd="/tmp")
tgz = sorted(glob.glob("/tmp/tabler-icons-*.tgz"))[-1]
with tarfile.open(tgz) as t:
    t.extractall("/tmp/tabler")


def to_paths(svg: str):
    paths = []
    for tag in re.findall(r"<(path|circle|line|rect|polyline|polygon)\b([^>]*)/?>", svg):
        name, attrs = tag
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', attrs))
        if name == "path":
            d = a.get("d", "")
            if d.replace(" ", "") == "M0 0h24v24H0z":
                continue
            paths.append(d)
        elif name == "circle":
            cx, cy, r = float(a["cx"]), float(a["cy"]), float(a["r"])
            paths.append(f"M{cx - r},{cy}a{r},{r} 0 1,0 {2 * r},0a{r},{r} 0 1,0 {-2 * r},0")
        elif name == "line":
            paths.append(f"M{a['x1']},{a['y1']}L{a['x2']},{a['y2']}")
        elif name == "rect":
            x, y = float(a.get("x", 0)), float(a.get("y", 0))
            w, h = float(a["width"]), float(a["height"])
            paths.append(f"M{x},{y}h{w}v{h}h{-w}z")
        elif name in ("polyline", "polygon"):
            pts = a["points"].split()
            d = "M" + " L".join(pts)
            paths.append(d + ("z" if name == "polygon" else ""))
    return paths


for n in ICONS:
    cands = [f"/tmp/tabler/package/icons/outline/{n}.svg", f"/tmp/tabler/package/icons/{n}.svg"]
    path = next((c for c in cands if os.path.exists(c)), None)
    if path is None:
        sys.exit(f"icon not found: {n}")
    ps = to_paths(open(path).read())
    if not ps:
        sys.exit(f"icon has no paths: {n}")
    body = "\n".join(
        f'    <path android:pathData="{d}" android:fillColor="#00000000" '
        f'android:strokeColor="#FFFFFFFF" android:strokeWidth="1.8" '
        f'android:strokeLineCap="round" android:strokeLineJoin="round" />'
        for d in ps
    )
    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp" android:height="24dp"\n'
        '    android:viewportWidth="24" android:viewportHeight="24">\n'
        f"{body}\n</vector>\n"
    )
    for RES in RES_DIRS:
        os.makedirs(f"{RES}/drawable", exist_ok=True)
        with open(f"{RES}/drawable/ti_{n.replace('-', '_')}.xml", "w") as f:
            f.write(xml)
print("icons ok:", len(ICONS))

# ---------- шрифт ----------
subprocess.run(
    ["curl", "-fsSL", "-o", "/tmp/doto.ttf",
     "https://github.com/google/fonts/raw/main/ofl/doto/Doto%5BROND%2Cwght%5D.ttf"],
    check=True,
)
subprocess.run(
    ["fonttools", "varLib.instancer", "/tmp/doto.ttf", "wght=800", "ROND=0",
     "-o", "/tmp/doto800.ttf"],
    check=True,
)
for RES in RES_DIRS:
    os.makedirs(f"{RES}/font", exist_ok=True)
    shutil.copy("/tmp/doto800.ttf", f"{RES}/font/doto.ttf")
print("font ok")
