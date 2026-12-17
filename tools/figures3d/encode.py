# Turns the rendered frames of one exercise into what the app shows: encode.py <frames dir> <out dir> <slug>
#   <slug>.webm (VP9, loops) and <slug>-<mark>.jpg for each marked frame, on the page background #eef1f6.
#   A hold has a single frame and gets only <slug>-start.jpg.
import glob, json, os, subprocess, sys

frames, out, slug = sys.argv[1:4]
meta = json.load(open(f"{frames}/{slug}.json"))
pngs = sorted(glob.glob(f"{frames}/{slug}/f*.png"))
if len(pngs) != meta["frames"] and not (meta["kind"] == "hold" and len(pngs) == 1):
    sys.exit(f"{slug}: {len(pngs)} frames, expected {meta['frames']}")
bg = "color=c=0xeef1f6:s=720x480"


def ff(*args):
    subprocess.run(["ffmpeg", "-v", "error", "-y", *args], check=True)


for name, idx in meta["marks"].items():
    src = pngs[0] if meta["kind"] == "hold" else pngs[idx]
    ff("-f", "lavfi", "-i", bg, "-i", src, "-filter_complex", "[0][1]overlay=shortest=1", "-frames:v", "1",
       "-q:v", "3", f"{out}/{slug}-{name}.jpg.tmp.jpg")
    os.replace(f"{out}/{slug}-{name}.jpg.tmp.jpg", f"{out}/{slug}-{name}.jpg")
if meta["kind"] != "hold":
    ff("-framerate", str(meta["fps"]), "-pattern_type", "glob", "-i", f"{frames}/{slug}/f*.png", "-f", "lavfi", "-i", bg,
       "-filter_complex", "[1][0]overlay=shortest=1,format=yuv420p", "-c:v", "libvpx-vp9", "-crf", "34", "-b:v", "0",
       "-row-mt", "1", "-an", f"{out}/{slug}.tmp.webm")
    os.replace(f"{out}/{slug}.tmp.webm", f"{out}/{slug}.webm")
json.dump(meta, open(f"{out}/{slug}.json", "w"))
print("encoded", slug, len(pngs), "frames")
