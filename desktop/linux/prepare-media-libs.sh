#!/usr/bin/env bash
# Prepare a JavaFX-Media-compatible FFmpeg runtime for Linux x64.
#
# Usage: prepare-media-libs.sh <output-dir> [cache-dir]
#
# JavaFX 21's Linux Media backend ships avplugins for FFmpeg libavcodec 54-60.
# When the host only provides a newer FFmpeg (for example Arch's 9.x,
# libavcodec.so.63), MP3/M4A playback fails with AUDIO_FORMAT_UNSUPPORTED while
# WAV still works. In that case fetch Arch's official ffmpeg4.4 + libmfx packages
# into <output-dir>; put <output-dir> on LD_LIBRARY_PATH for the app process.
# If the system already provides a supported libavcodec/libavformat pair, nothing
# is copied and the marker `<output-dir>/.source` says `system`.
set -euo pipefail

out_dir=${1:?'usage: prepare-media-libs.sh <output-dir> [cache-dir]'}
cache_dir=${2:-"$out_dir/../linux-media-cache"}
mirror=${NOCTURN_ARCH_MIRROR:-https://geo.mirror.pkgbuild.com}

die() { printf 'error: %s\n' "$*" >&2; exit 1; }

[ "$(uname -s)" = Linux ] || die 'This helper prepares Linux media libraries.'
[ "$(uname -m)" = x86_64 ] || die 'This helper prepares x86_64 media libraries.'

mkdir -p -- "$out_dir" "$cache_dir"
out_dir="$(cd "$out_dir" && pwd -P)"
cache_dir="$(cd "$cache_dir" && pwd -P)"

# Remove only files this helper manages, so a previously bundled set cannot
# shadow a now-compatible system FFmpeg.
clean_managed() {
    rm -f -- "$out_dir"/libavcodec.so.58 "$out_dir"/libavformat.so.58 "$out_dir"/libavutil.so.56 \
        "$out_dir"/libswresample.so.3 "$out_dir"/libmfx.so.1 "$out_dir"/LICENSE.libmfx.txt \
        "$out_dir"/LICENSE.ffmpeg4.4.txt "$out_dir"/NOTICE.txt
}

ldconfig_cmd=ldconfig
if ! command -v "$ldconfig_cmd" >/dev/null 2>&1 && [ -x /sbin/ldconfig ]; then
    ldconfig_cmd=/sbin/ldconfig
fi

system_libavcodec=""
if command -v "$ldconfig_cmd" >/dev/null 2>&1; then
    for v in 56 57 58 59 60; do
        if "$ldconfig_cmd" -p 2>/dev/null | grep -q "libavcodec.so.$v" \
                && "$ldconfig_cmd" -p 2>/dev/null | grep -q "libavformat.so.$v"; then
            system_libavcodec=$v
            break
        fi
    done
fi

if [ -n "$system_libavcodec" ]; then
    clean_managed
    printf 'system\n' >"$out_dir/.source"
    echo "System FFmpeg is compatible with JavaFX Media (libavcodec.so.$system_libavcodec)."
    exit 0
fi

[ "$(uname -m)" = x86_64 ] || die 'Arch fallback packages are x86_64 only.'
command -v python3 >/dev/null 2>&1 || die 'python3 is required to download compatible FFmpeg libraries.'

fetch() {
    local url=$1 destination=$2
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL --retry 2 --max-time 120 -o "$destination.part" "$url"
    elif command -v wget >/dev/null 2>&1; then
        wget -q --timeout=120 -O "$destination.part" "$url"
    else
        die 'curl or wget is required to download compatible FFmpeg libraries.'
    fi
    mv -- "$destination.part" "$destination"
}

package_filename() {
    local package=$1 metadata=$cache_dir/$1.json
    if [ ! -s "$metadata" ]; then
        fetch "https://archlinux.org/packages/extra/x86_64/$package/json/" "$metadata"
    fi
    python3 - "$metadata" <<'PY'
import json
import re
import sys

filename = json.load(open(sys.argv[1], encoding="utf-8")).get("filename") or ""
if not re.fullmatch(r"[A-Za-z0-9._+-]+\.pkg\.tar\.zst", filename):
    raise SystemExit(f"unexpected package filename: {filename!r}")
print(filename)
PY
}

download_package() {
    local package=$1 filename archive
    filename=$(package_filename "$package")
    archive=$cache_dir/$filename
    if [ ! -s "$archive" ]; then
        echo "Downloading $package ($filename) from $mirror..." >&2
        fetch "$mirror/extra/os/x86_64/$filename" "$archive"
    fi
    printf '%s\n' "$archive"
}

extract_package() {
    local archive=$1 destination=$2
    rm -rf -- "$destination"
    mkdir -p -- "$destination"
    if command -v bsdtar >/dev/null 2>&1; then
        bsdtar -xf "$archive" -C "$destination"
    elif tar --zstd -tf "$archive" >/dev/null 2>&1; then
        tar --zstd -xf "$archive" -C "$destination"
    else
        die 'bsdtar or tar with zstd support is required to extract FFmpeg packages.'
    fi
}

ffmpeg_archive=$(download_package ffmpeg4.4)
libmfx_archive=$(download_package libmfx)
staging=$(mktemp -d "$out_dir/.media-XXXXXX")
trap 'rm -rf -- "$staging"' EXIT

extract_package "$ffmpeg_archive" "$staging/ffmpeg"
extract_package "$libmfx_archive" "$staging/libmfx"
for lib in libavcodec.so.58 libavformat.so.58 libavutil.so.56 libswresample.so.3; do
    [ -e "$staging/ffmpeg/usr/lib/$lib" ] || die "Missing $lib in $ffmpeg_archive."
    cp -L -- "$staging/ffmpeg/usr/lib/$lib" "$out_dir/$lib"
done
[ -e "$staging/libmfx/usr/lib/libmfx.so.1" ] || die "Missing libmfx.so.1 in $libmfx_archive."
cp -L -- "$staging/libmfx/usr/lib/libmfx.so.1" "$out_dir/libmfx.so.1"

[ -f "$staging/libmfx/usr/share/licenses/libmfx/LICENSE" ] \
    && cp -- "$staging/libmfx/usr/share/licenses/libmfx/LICENSE" "$out_dir/LICENSE.libmfx.txt"
cat >"$out_dir/NOTICE.txt" <<'EOF'
Nocturn bundles these libraries only when the host FFmpeg is incompatible with
JavaFX Media:
  libavcodec.so.58, libavformat.so.58, libavutil.so.56, libswresample.so.3
    from Arch Linux package ffmpeg4.4 (GPL-3.0-only), https://archlinux.org/packages/extra/x86_64/ffmpeg4.4/
  libmfx.so.1
    from Arch Linux package libmfx (MIT), https://archlinux.org/packages/extra/x86_64/libmfx/
Sources: https://git.ffmpeg.org/ffmpeg.git (n4.4.8), https://github.com/Intel-Media-SDK/MediaSDK
EOF
if [ ! -s "$cache_dir/GPL-3.0.txt" ]; then
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL --retry 2 --max-time 60 -o "$cache_dir/GPL-3.0.txt.part" \
            "https://www.gnu.org/licenses/gpl-3.0.txt" 2>/dev/null \
            && mv -- "$cache_dir/GPL-3.0.txt.part" "$cache_dir/GPL-3.0.txt" \
            || rm -f -- "$cache_dir/GPL-3.0.txt.part"
    elif command -v wget >/dev/null 2>&1; then
        wget -q --timeout=60 -O "$cache_dir/GPL-3.0.txt.part" \
            "https://www.gnu.org/licenses/gpl-3.0.txt" 2>/dev/null \
            && mv -- "$cache_dir/GPL-3.0.txt.part" "$cache_dir/GPL-3.0.txt" \
            || rm -f -- "$cache_dir/GPL-3.0.txt.part"
    fi
fi
if [ -s "$cache_dir/GPL-3.0.txt" ]; then
    cp -- "$cache_dir/GPL-3.0.txt" "$out_dir/LICENSE.ffmpeg4.4.txt"
else
    {
        echo 'FFmpeg 4.4 is licensed under GPL-3.0-only. The license text is available at:'
        echo 'https://www.gnu.org/licenses/gpl-3.0.txt'
        echo 'Source: https://git.ffmpeg.org/ffmpeg.git (tag n4.4.8)'
    } >"$out_dir/LICENSE.ffmpeg4.4.txt"
fi

printf 'bundled-arch-ffmpeg4.4\n' >"$out_dir/.source"
echo "Prepared JavaFX-Media-compatible FFmpeg libraries in $out_dir"
