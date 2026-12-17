# Exercise animations (doc/fitness/IMPLEMENTATION_PLAN.md § 7.4): Blender 4.5 LTS headless with the MPFB add-on
# (GPLv3, used as a tool only) and the MakeHuman system assets (CC0). Output is CC0 as well.
FROM debian:13-slim
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl xz-utils python3 \
      libxi6 libxxf86vm1 libxfixes3 libxrender1 libgl1 libegl1 libxkbcommon0 libsm6 libice6 libx11-6 libxext6 \
      libwayland-client0 ffmpeg \
 && rm -rf /var/lib/apt/lists/*
COPY sha256sums.txt /tmp/sha256sums.txt
RUN cd /tmp \
 && curl -sSfLO https://download.blender.org/release/Blender4.5/blender-4.5.18-linux-x64.tar.xz \
 && curl -sSfL -o mpfb2-2.0.18.tar.gz https://github.com/makehumancommunity/mpfb2/archive/refs/tags/v2.0.18.tar.gz \
 && curl -sSfLO https://files.makehumancommunity.org/asset_packs/makehuman_system_assets/makehuman_system_assets_cc0.zip \
 && sha256sum -c sha256sums.txt \
 && tar xJf blender-4.5.18-linux-x64.tar.xz -C /opt && ln -s /opt/blender-4.5.18-linux-x64/blender /usr/local/bin/blender \
 && tar xzf mpfb2-2.0.18.tar.gz \
 && python3 -c "import shutil; shutil.make_archive('/tmp/mpfb', 'zip', 'mpfb2-2.0.18/src', 'mpfb')" \
 && mkdir -p /mh && python3 -c "import zipfile; zipfile.ZipFile('makehuman_system_assets_cc0.zip').extractall('/mh')" \
 && mkdir -p /home/blender && HOME=/home/blender blender -b --command extension install-file -r user_default -e /tmp/mpfb.zip \
 && chmod -R a+rX /home/blender /mh \
 && rm -rf /tmp/*
# MPFB writes logs and settings below its config directory; the renderer runs as an unprivileged user
RUN chmod -R a+rwX /home/blender
ENV HOME=/home/blender
WORKDIR /work
