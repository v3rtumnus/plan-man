#!/bin/sh
# Preview stills (start/end) of some exercises as one contact sheet: preview.sh <out dir> <slug>...
# Needs the image fitness-figures:1 and <out dir>/../build/human.blend (see README.md).
set -e
here=$(cd "$(dirname "$0")" && pwd); out=$1; shift
build=$(cd "$out/.." && pwd)/build
mkdir -p "$out"
for slug in "$@"; do
  docker run --rm -u "$(id -u):$(id -g)" --cpus 4 -v "$here":/work:ro -v "$build":/build:ro -v "$out":/out \
    fitness-figures:1 blender -b /build/human.blend --python /work/render.py -- "$slug" preview /out 2>&1 \
    | grep -E "Traceback|Error|error:|^  File|rendered" | grep -v "Scale socket" || true
done
# one row per exercise, in the order given: start, end (and end2), on the page background
docker run --rm -i -u "$(id -u):$(id -g)" -v "$out":/out fitness-figures:1 python3 - "$@" <<'PY'
import subprocess, sys, os
rows = []
for slug in sys.argv[1:]:
    imgs = [f"/out/{slug}-{m}.png" for m in ("start", "end", "end2") if os.path.exists(f"/out/{slug}-{m}.png")]
    if not imgs:
        continue
    while len(imgs) < 3:
        imgs.append(None)
    rows.append((slug, imgs))
args, filt, n = [], [], 0
for slug, imgs in rows:
    for im in imgs:
        if im:
            args += ["-i", im]
            filt.append(f"color=c=0xeef1f6:s=480x320[b{n}];[b{n}][{n}]overlay=shortest=1[v{n}]")
        else:
            args += ["-f", "lavfi", "-i", "color=c=0xffffff:s=480x320"]
            filt.append(f"[{n}]null[v{n}]")
        n += 1
filt.append("".join(f"[v{i}]" for i in range(n)) + f"xstack=inputs={n}:layout=" +
            "|".join(f"{(i % 3) * 480}_{(i // 3) * 320}" for i in range(n)) + "[o]")
subprocess.run(["ffmpeg", "-v", "error", "-y", *args, "-filter_complex", ";".join(filt), "-map", "[o]", "-frames:v", "1",
                "/out/sheet.png"], check=True)
print("sheet", len(rows), "rows")
PY
