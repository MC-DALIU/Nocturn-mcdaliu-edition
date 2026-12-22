#!/usr/bin/env bash
# Build a standard Arch Linux pacman package from the self-contained app image.
#
# Usage: desktop/package-pacman.sh [--skip-build] [--output-dir <dir>] [--help]
#   --skip-build      reuse the existing Gradle installDist / LocalAPI bundle
#   --output-dir <dir> package output directory (default: desktop/build/packages)
#
# Requirements: Arch Linux x86_64, makepkg and fakeroot. The script invokes
# desktop/package.sh to build the app image and then wraps it as
# nocturn-mcdaliu-edition-<version>-<pkgrel>-x86_64.pkg.tar.zst.
set -euo pipefail

script_dir="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd -P)"
root="$(dirname "$script_dir")"
build="$script_dir/build"
output_dir="$build/packages"
skip_build=0
pkgname=nocturn-mcdaliu-edition
pkgrel=1

usage() {
    sed -n '2,11p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
}
die() { printf 'error: %s\n' "$*" >&2; exit 1; }
step() { printf '==> %s\n' "$*"; }

while [ "$#" -gt 0 ]; do
    case "$1" in
        --skip-build) skip_build=1; shift ;;
        --output-dir)
            [ "$#" -ge 2 ] || die '--output-dir requires a directory.'
            output_dir=$2; shift 2 ;;
        --output-dir=*) output_dir=${1#*=}; shift ;;
        -h|--help) usage; exit 0 ;;
        *) usage >&2; die "Unknown option: $1" ;;
    esac
done

[ "$(uname -s)" = Linux ] || die 'This script packages Linux x86_64.'
[ "$(uname -m)" = x86_64 ] || die 'This script packages x86_64 only.'
command -v makepkg >/dev/null 2>&1 || die 'makepkg is required (install base-devel).'
command -v fakeroot >/dev/null 2>&1 || die 'fakeroot is required (install base-devel).'

app_version="$(sed -n 's/^APP_VERSION=//p' "$script_dir/package.sh" | head -n 1)"
[[ "$app_version" =~ ^[0-9]+(\.[0-9]+)*([+._-][A-Za-z0-9]+)*$ ]] || die "Invalid APP_VERSION: ${app_version:-missing}"
[[ "$output_dir" = /* ]] || output_dir="$root/$output_dir"
mkdir -p -- "$output_dir"
output_dir="$(cd "$output_dir" && pwd -P)"

if [ "$skip_build" = 1 ]; then
    step 'Building Linux app image (reusing existing Gradle/LocalAPI outputs)'
    "$script_dir/package.sh" --skip-build
else
    step 'Building Linux app image'
    "$script_dir/package.sh"
fi

image="$build/linux-x64/Nocturn"
[ -x "$image/bin/Nocturn" ] || die "Missing app image: $image/bin/Nocturn"
[ -d "$image/app/node" ] || die "Missing bundled Node assets: $image/app/node"

stage="$build/pacman/$pkgname"
if [ -L "$stage" ]; then die "Unexpected symlink at $stage"; fi
rm -rf -- "$stage"
payload="$stage/payload"
mkdir -p -- "$payload/opt" "$payload/usr/bin" "$payload/usr/share/applications" \
    "$payload/usr/share/icons/hicolor/256x256/apps" "$payload/usr/share/licenses/$pkgname"

step 'Staging installation tree'
cp -a -- "$image" "$payload/opt/nocturn"
# The image-local desktop file contains build-time absolute paths; use the packaged entry below.
rm -f -- "$payload/opt/nocturn/Nocturn.desktop" "$payload/opt/nocturn/Nocturn.png"
ln -s /opt/nocturn/bin/Nocturn "$payload/usr/bin/nocturn"
install -m 0644 -- "$script_dir/linux/Nocturn-app-icon.png" \
    "$payload/usr/share/icons/hicolor/256x256/apps/nocturn.png"
install -m 0644 -- "$root/LICENSE" "$payload/usr/share/licenses/$pkgname/LICENSE"

cat >"$payload/usr/share/applications/Nocturn.desktop" <<'EOF'
[Desktop Entry]
Type=Application
Version=1.0
Name=Nocturn MC-DALIU Edition
Comment=Nocturn MC-DALIU Edition desktop music player
Exec=/usr/bin/nocturn
Icon=nocturn
Terminal=false
Categories=AudioVideo;Audio;Player;
StartupNotify=true
StartupWMClass=Nocturn
EOF
chmod 0644 -- "$payload/usr/share/applications/Nocturn.desktop"

cat >"$stage/PKGBUILD" <<EOF
pkgname=$pkgname
pkgver=$app_version
pkgrel=$pkgrel
pkgdesc="Nocturn MC-DALIU Edition - third-party NetEase Cloud Music Linux desktop client"
arch=('x86_64')
url="https://github.com/MC-DALIU/Nocturn-mcdaliu-edition"
license=('MIT')
depends=(
    'gtk3'
    'gstreamer'
    'gst-plugins-base'
    'gst-plugins-good'
    'alsa-lib'
    'libglvnd'
    'mesa'
    'fontconfig'
    'freetype2'
    'harfbuzz'
    'dbus'
    'hicolor-icon-theme'
    'libx11'
    'libxext'
    'libxrender'
    'libxtst'
    'libxi'
    'libxxf86vm'
)
optdepends=(
    'pipewire-alsa: ALSA output through PipeWire'
    'gst-plugins-bad: additional audio codec support'
    'gst-libav: additional audio codec support'
)
provides=('nocturn')
conflicts=('nocturn')
options=('!strip' '!debug')
source=()
noextract=()
sha256sums=()

package() {
    cp -a "\$startdir/payload/." "\$pkgdir/"
    chown -R 0:0 "\$pkgdir"
}
EOF

step 'Running makepkg'
(
    cd "$stage"
    PACKAGER="MC-DALIU <mc-daliu@users.noreply.github.com>" PKGDEST="$output_dir" makepkg \
        --noconfirm --nodeps --force --clean
)

package_file=$(find "$output_dir" -maxdepth 1 -type f \
    -name "$pkgname-$app_version-$pkgrel-x86_64.pkg.tar.zst" -printf '%f\n' | head -n 1)
[ -n "$package_file" ] || die 'makepkg did not produce the expected package.'
printf '%s\n' "$output_dir/$package_file"
