#!/bin/sh
# Renders and encodes every exercise (or the slugs given) into /out; runs inside the image fitness-figures:1.
# Resumable: an exercise with /out/<slug>.json is done and skipped, and frames already rendered are kept.
# Start it detached, so it survives the terminal (see README.md):
#   docker run -d --name fitness-figures-batch -u "$(id -u):$(id -g)" --cpus 4 --cpu-shares 256 \
#     -v "$PWD":/work:ro -v <build dir>:/build:ro -v <out dir>:/out fitness-figures:1 sh /work/batch.sh
# SAMPLES overrides the Cycles samples (default 16).
slugs=${*:-$(sed -n 's/^@ex("\([a-z0-9-]*\)".*/\1/p' /work/exercises.py)}
mkdir -p /out/frames /out/log
failed=0
for slug in $slugs; do
  [ -f "/out/$slug.json" ] && continue
  echo "$(date -Is) $slug: rendering"
  if blender -b /build/human.blend -t 4 --python /work/render.py -- "$slug" final /out/frames ${SAMPLES:-16} \
       > "/out/log/$slug.log" 2>&1 && grep -q "^rendered $slug" "/out/log/$slug.log" \
     && python3 /work/encode.py /out/frames /out "$slug" >> "/out/log/$slug.log" 2>&1; then
    echo "$(date -Is) $slug: done"
  else
    echo "$(date -Is) $slug: FAILED, see log/$slug.log"; failed=$((failed + 1))
  fi
done
echo "$(date -Is) finished, $failed failed"
[ "$failed" -eq 0 ]
