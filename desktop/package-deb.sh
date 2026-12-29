#!/usr/bin/env bash
# Build a standard Debian/Ubuntu .deb package from the self-contained app image.
#
# Usage: desktop/package-deb.sh [--skip-build] [--output-dir <dir>] [--help]
#   --skip-build       reuse the existing Gradle installDist / LocalAPI bundle
#   --output-dir <dir> package output directory (default: desktop/build/packages)
#
# Requirements: dpkg-deb (Arch: dpkg). The script invokes desktop/package.sh to
# build the app image and then wraps it as
# nocturn-mcdaliu-edition_<version>-1_amd64.deb.
set -euo pipefail

script_dir="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd -P)"
root="$(dirname "$script_dir")"
build="$script_dir/build"
output_dir="$build/packages"
skip_build=0
pkgname=nocturn-mcdaliu-edition
pkgrel=1

usage() {
    sed -n '2,10p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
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
command -v dpkg-deb >/dev/null 2>&1 || die 'dpkg-deb is required (Arch: install dpkg).'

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

stage="$build/deb/$pkgname"
if [ -L "$stage" ]; then die "Unexpected symlink at $stage"; fi
rm -rf -- "$stage"
payload="$stage"

step 'Staging installation tree'
"$script_dir/linux/stage-payload.sh" "$image" "$payload"
mkdir -p -- "$payload/DEBIAN"
mkdir -p -- "$payload/usr/share/doc/$pkgname"
{
    printf 'Format: https://www.debian.org/doc/packaging-manuals/copyright-format/1.0/\n'
    printf 'Upstream-Name: %s\n' "$pkgname"
    printf 'Source: https://github.com/MC-DALIU/Nocturn-mcdaliu-edition\n\n'
    cat "$root/LICENSE"
} >"$payload/usr/share/doc/$pkgname/copyright"
chmod 0644 -- "$payload/usr/share/doc/$pkgname/copyright"

installed_kb="$(du -sk "$payload" | awk '{print $1}')"
cat >"$payload/DEBIAN/control" <<EOF
Package: $pkgname
Version: $app_version-$pkgrel
Section: sound
Priority: optional
Architecture: amd64
Maintainer: MC-DALIU <mc-daliu@users.noreply.github.com>
Installed-Size: $installed_kb
Homepage: https://github.com/MC-DALIU/Nocturn-mcdaliu-edition
Depends: libgtk-3-0 | libgtk-3-0t64, libgstreamer1.0-0 | libgstreamer1.0-0t64, gstreamer1.0-plugins-base, gstreamer1.0-plugins-good, libasound2 | libasound2t64, libgl1, libegl1, libglx-mesa0, libfontconfig1, libfreetype6, libharfbuzz0b, libdbus-1-3 | libdbus-1-3t64, libx11-6, libxext6, libxrender1, libxtst6, libxi6, libxxf86vm1, libstdc++6, libgcc-s1, zlib1g, hicolor-icon-theme
Suggests: mpv, gstreamer1.0-plugins-bad, gstreamer1.0-libav, pipewire-alsa | pulseaudio-alsa
Provides: nocturn
Conflicts: nocturn
Description: Nocturn MC-DALIU Edition desktop music player
 A third-party NetEase Cloud Music Linux desktop client with local playback,
 MPRIS integration, system tray support and a persistent audio cache.
EOF
chmod 0644 -- "$payload/DEBIAN/control"

cat >"$payload/DEBIAN/postinst" <<'EOF'
#!/bin/sh
set -e
if command -v gtk-update-icon-cache >/dev/null 2>&1; then
    gtk-update-icon-cache -q -t -f /usr/share/icons/hicolor || true
fi
if command -v update-desktop-database >/dev/null 2>&1; then
    update-desktop-database -q /usr/share/applications || true
fi
EOF
chmod 0755 -- "$payload/DEBIAN/postinst"

package_file="$output_dir/${pkgname}_${app_version}-${pkgrel}_amd64.deb"
step 'Running dpkg-deb'
rm -f -- "$package_file"
dpkg-deb --root-owner-group --build "$stage" "$package_file"
[ -s "$package_file" ] || die 'dpkg-deb did not produce the package.'
printf '%s\n' "$package_file"
