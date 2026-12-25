#!/usr/bin/env bash
# Stage the common installed filesystem tree for deb/rpm/pacman packages.
# Usage: desktop/linux/stage-payload.sh <app-image> <payload-root>
set -euo pipefail

[ "$#" -eq 2 ] || { printf 'usage: %s <app-image> <payload-root>\n' "$0" >&2; exit 2; }
image=$1
payload=$2
script_dir="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd -P)"
root="$(dirname "$(dirname "$script_dir")")"
pkgname=nocturn-mcdaliu-edition

[ -x "$image/bin/Nocturn" ] || { printf 'error: missing app image: %s\n' "$image" >&2; exit 1; }
[ -d "$image/assets/node" ] || { printf 'error: missing bundled Node assets: %s\n' "$image" >&2; exit 1; }

rm -rf -- "$payload"
mkdir -p -- "$payload/opt" "$payload/usr/bin" "$payload/usr/share/applications" \
    "$payload/usr/share/icons/hicolor/256x256/apps" "$payload/usr/share/licenses/$pkgname"
cp -a -- "$image" "$payload/opt/nocturn"
# The image-local desktop file contains build-time absolute paths; use the packaged entry below.
rm -f -- "$payload/opt/nocturn/Nocturn.desktop" "$payload/opt/nocturn/Nocturn.png"
ln -s /opt/nocturn/bin/Nocturn "$payload/usr/bin/nocturn"
install -m 0644 -- "$script_dir/Nocturn-app-icon.png" \
    "$payload/usr/share/icons/hicolor/256x256/apps/nocturn.png"
install -m 0644 -- "$root/LICENSE" "$payload/usr/share/licenses/$pkgname/LICENSE"

cat >"$payload/usr/share/applications/Nocturn.desktop" <<'EOF'
[Desktop Entry]
Type=Application
Version=1.0
Name=Nocturn MC-DALIU Edition
Comment=Nocturn MC-DALIU Edition desktop music player
Exec=/usr/bin/nocturn
Icon=/usr/share/icons/hicolor/256x256/apps/nocturn.png
Terminal=false
Categories=AudioVideo;Audio;Player;
StartupNotify=true
StartupWMClass=Nocturn
EOF
chmod 0644 -- "$payload/usr/share/applications/Nocturn.desktop"
