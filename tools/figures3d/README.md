# Exercise figures (3D)

Renders the animation and the start/end stills of every exercise for `src/main/resources/fitness-seed/animations/`
(plan § 7.4). The output is committed; plan-man only copies it (`MediaSeeder`). Nothing here runs in the build.

Tools: Blender 4.5 LTS headless with the MPFB add-on (GPLv3, used as a tool only) and the MakeHuman system assets
(CC0), all in the Docker image built from `Dockerfile` (downloads checked against `sha256sums.txt`). The rendered
files are CC0.

| File | What it does |
|---|---|
| `human.py` | Builds the figure once (body, skin, hair, clothes, game_engine rig) into `human.blend` |
| `figure.py` | Posing (IK targets for hands and feet, body control at the pelvis), props, scene, camera |
| `exercises.py` | One function per exercise slug: poses, keyframes, camera angle |
| `render.py` | Renders one exercise: `preview` (marked frames, 480 × 320) or `final` (every frame, 720 × 480) |
| `encode.py` | Frames → `<slug>.webm` (VP9) and `<slug>-start.jpg`, `<slug>-end.jpg` on the page background |
| `preview.sh` | Preview stills of some exercises as one contact sheet |
| `batch.sh` | Renders and encodes all exercises; skips finished ones |

## Build

```sh
docker build -t fitness-figures:1 tools/figures3d
mkdir -p ~/src/fitness-figures/build
docker run --rm -u "$(id -u):$(id -g)" -v "$PWD/tools/figures3d":/work:ro -v ~/src/fitness-figures/build:/build \
  fitness-figures:1 blender -b --python /work/human.py -- /build/human.blend
```

## Change an exercise

Edit its function in `exercises.py`, then check the start and end pose:

```sh
tools/figures3d/preview.sh ~/src/fitness-figures/preview goblet-squat bird-dog   # → preview/sheet.png
```

Posing rules (plan § 7.4): give every hand an orientation; hands match the load (dumbbell, fist around the band,
open hand); compute joints that must stay still from the bone lengths (`elbow_fixed`, `knee_fixed`); the moving part
moves across the picture, not towards the camera. A support (forearm, knee, hand) must be visible as such: a forearm that points at the camera looks like a
straight arm. Check the stills against the exercise's setup text and cues.

## Render

A full run takes 5–6 hours on 4 CPUs (about 4 s a frame). Run it detached, so it survives the terminal, from a
copy of this directory (later edits then don't change a running batch):

```sh
D=~/src/fitness-figures; mkdir -p $D/tools $D/out; cp tools/figures3d/*.py tools/figures3d/*.sh $D/tools/
docker run -d --name fitness-figures-batch --restart on-failure:2 -u "$(id -u):$(id -g)" --cpus 4 --cpu-shares 256 \
  -v $D/tools:/work:ro -v $D/build:/build:ro -v $D/out:/out fitness-figures:1 sh /work/batch.sh [slug...]
docker logs -f fitness-figures-batch
```

To render an exercise again, delete `out/<slug>.json` and `out/frames/<slug>/` first. Then copy the result into
plan-man; a changed file asks for the user's check again (*Programm → Übung*):

```sh
cp $D/out/*.webm $D/out/*-start.jpg $D/out/*-end.jpg src/main/resources/fitness-seed/animations/
```
