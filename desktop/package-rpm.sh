#!/usr/bin/env bash
# Build a standard RPM package from the self-contained app image.
#
# Usage: desktop/package-rpm.sh [--skip-build] [--output-dir <dir>] [--help]
#   --skip-build       reuse the existing Gradle installDist / LocalAPI bundle
#   --output-dir <dir> package output directory (default: desktop/build/packages)
#
# Requirements: rpmbuild (Arch: rpm-tools). The script invokes desktop/package.sh
# to build the app image and then wraps it as
# nocturn-mcdaliu-edition-<version>-1.x86_64.rpm.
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
command -v rpmbuild >/dev/null 2>&1 || die 'rpmbuild is required (Arch: install rpm-tools).'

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

stage="$build/rpm/$pkgname"
if [ -L "$stage" ]; then die "Unexpected symlink at $stage"; fi
rm -rf -- "$stage"
payload="$stage/payload"
mkdir -p -- "$payload"

step 'Staging installation tree'
"$script_dir/linux/stage-payload.sh" "$image" "$payload"

spec="$stage/$pkgname.spec"
cat >"$spec" <<EOF
%global __os_install_post %{nil}
%global debug_package %{nil}
%global __strip /bin/true

Name: $pkgname
Version: $app_version
Release: $pkgrel
Summary: Nocturn MC-DALIU Edition desktop music player
License: MIT
URL: https://github.com/MC-DALIU/Nocturn-mcdaliu-edition
BuildArch: x86_64
AutoReqProv: no
Provides: nocturn = $app_version-$pkgrel
Conflicts: nocturn
Requires: libc.so.6()(64bit)
Requires: libm.so.6()(64bit)
Requires: libdl.so.2()(64bit)
Requires: libpthread.so.0()(64bit)
Requires: libstdc++.so.6()(64bit)
Requires: libgcc_s.so.1()(64bit)
Requires: libz.so.1()(64bit)
Requires: libasound.so.2()(64bit)
Requires: libEGL.so.1()(64bit)
Requires: libGL.so.1()(64bit)
Requires: libfontconfig.so.1()(64bit)
Requires: libfreetype.so.6()(64bit)
Requires: libgtk-3.so.0()(64bit)
Requires: libX11.so.6()(64bit)
Requires: libXext.so.6()(64bit)
Requires: libXrender.so.1()(64bit)
Requires: libXtst.so.6()(64bit)
Requires: libXi.so.6()(64bit)
Requires: libXxf86vm.so.1()(64bit)
Requires: gstreamer1
Requires: gstreamer1-plugins-base
Requires: gstreamer1-plugins-good
Requires: hicolor-icon-theme
Suggests: mpv

%description
Nocturn MC-DALIU Edition is a third-party NetEase Cloud Music Linux desktop
client with local playback, MPRIS integration, system tray support and a
persistent audio cache.

%install
rm -rf %{buildroot}
mkdir -p %{buildroot}
cp -a "%{payload_dir}/." "%{buildroot}/"

%files
/opt/nocturn
/usr/bin/nocturn
/usr/share/applications/Nocturn.desktop
/usr/share/icons/hicolor/256x256/apps/nocturn.png
/usr/share/licenses/$pkgname/LICENSE

%changelog
* $(LC_ALL=C date '+%a %b %d %Y') MC-DALIU <mc-daliu@users.noreply.github.com> - $app_version-$pkgrel
- Initial RPM package
EOF

step 'Running rpmbuild'
rpmbuild -bb \
    --define "_topdir $stage/rpmbuild" \
    --define "payload_dir $payload" \
    "$spec" >"$stage/rpmbuild.log" 2>&1 || {
        tail -n 80 "$stage/rpmbuild.log" >&2
        die 'rpmbuild failed.'
    }

built_rpm=$(find "$stage/rpmbuild/RPMS" -type f -name "$pkgname-$app_version-$pkgrel.x86_64.rpm" | head -n 1)
[ -n "$built_rpm" ] || die 'rpmbuild did not produce the expected RPM.'
package_file="$output_dir/$(basename "$built_rpm")"
rm -f -- "$package_file"
cp -- "$built_rpm" "$package_file"
[ -s "$package_file" ] || die 'RPM output is empty.'
printf '%s\n' "$package_file"
