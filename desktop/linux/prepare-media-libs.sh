#!/usr/bin/env bash
# Prepare a portable JavaFX-Media-compatible FFmpeg runtime for Linux x64.
#
# Usage: prepare-media-libs.sh <output-dir> [cache-dir]
#
# JavaFX 21's Linux Media backend ships avplugins for FFmpeg libavcodec 54-60.
# When the host only provides a newer FFmpeg (for example Arch's 9.x,
# libavcodec.so.63), MP3/M4A playback fails with AUDIO_FORMAT_UNSUPPORTED while
# WAV still works. In that case fetch the BtbN FFmpeg 6.1 LGPL shared build,
# compiled for RHEL/CentOS 8 (glibc 2.28) and newer, into <output-dir>; put
# <output-dir> on LD_LIBRARY_PATH for the app process.
# If the system already provides a supported libavcodec/libavformat pair, nothing
# is copied and the marker `<output-dir>/.source` says `system`.
set -euo pipefail

out_dir=${1:?'usage: prepare-media-libs.sh <output-dir> [cache-dir]'}
cache_dir=${2:-"$out_dir/../linux-media-cache"}

die() { printf 'error: %s\n' "$*" >&2; exit 1; }

[ "$(uname -s)" = Linux ] || die 'This helper prepares Linux media libraries.'
[ "$(uname -m)" = x86_64 ] || die 'This helper prepares x86_64 media libraries.'

mkdir -p -- "$out_dir" "$cache_dir"
out_dir="$(cd "$out_dir" && pwd -P)"
cache_dir="$(cd "$cache_dir" && pwd -P)"

# Remove only files this helper manages, so a previously bundled set cannot
# shadow a now-compatible system FFmpeg.
clean_managed() {
    rm -f -- "$out_dir"/libavcodec.so.58 "$out_dir"/libavcodec.so.59 "$out_dir"/libavcodec.so.60 \
        "$out_dir"/libavformat.so.58 "$out_dir"/libavformat.so.59 "$out_dir"/libavformat.so.60 \
        "$out_dir"/libavutil.so.56 "$out_dir"/libavutil.so.57 "$out_dir"/libavutil.so.58 \
        "$out_dir"/libswresample.so.3 "$out_dir"/libswresample.so.4 \
        "$out_dir"/libmfx.so.1 "$out_dir"/LICENSE.libmfx.txt \
        "$out_dir"/LICENSE.ffmpeg4.4.txt "$out_dir"/FFMPEG-LICENSE.txt "$out_dir"/NOTICE.txt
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

clean_managed
command -v python3 >/dev/null 2>&1 || die 'python3 is required to extract compatible FFmpeg libraries.'

fetch() {
    local url=$1 destination=$2
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL --retry 2 --max-time 180 -o "$destination.part" "$url"
    elif command -v wget >/dev/null 2>&1; then
        wget -q --timeout=180 -O "$destination.part" "$url"
    else
        die 'curl or wget is required to download compatible FFmpeg libraries.'
    fi
    mv -- "$destination.part" "$destination"
}

extract_archive() {
    local archive=$1 destination=$2
    rm -rf -- "$destination"
    mkdir -p -- "$destination"
    if command -v bsdtar >/dev/null 2>&1; then
        bsdtar -xf "$archive" -C "$destination"
    elif tar --zstd -tf "$archive" >/dev/null 2>&1 || tar -tJf "$archive" >/dev/null 2>&1; then
        tar -xf "$archive" -C "$destination"
    else
        die 'bsdtar or tar with zstd/xz support is required to extract FFmpeg archive.'
    fi
}

ffmpeg_version=6.1.3
ffmpeg_archive="$cache_dir/ffmpeg-n$ffmpeg_version-linux64-lgpl-shared-6.1.tar.xz"
ffmpeg_url="https://github.com/BtbN/FFmpeg-Builds/releases/download/autobuild-2025-08-31-13-00/ffmpeg-n$ffmpeg_version-linux64-lgpl-shared-6.1.tar.xz"
if [ ! -s "$ffmpeg_archive" ]; then
    echo "Downloading FFmpeg $ffmpeg_version LGPL shared build..." >&2
    fetch "$ffmpeg_url" "$ffmpeg_archive"
fi

staging=$(mktemp -d "$out_dir/.media-XXXXXX")
trap 'rm -rf -- "$staging"' EXIT
extract_archive "$ffmpeg_archive" "$staging/ffmpeg"
ffmpeg_lib=$(find "$staging/ffmpeg" -type d -path '*/lib' | head -n 1)
[ -n "$ffmpeg_lib" ] || die 'FFmpeg shared library directory was not found in the archive.'

for lib in libavcodec.so.60 libavformat.so.60 libavutil.so.58 libswresample.so.4; do
    [ -e "$ffmpeg_lib/$lib" ] || die "Missing $lib in the FFmpeg archive."
    cp -L -- "$ffmpeg_lib/$lib" "$out_dir/$lib"
done

license=$(find "$staging/ffmpeg" -maxdepth 2 -name 'LICENSE.txt' -type f | head -n 1)
if [ -n "$license" ]; then
    cp -- "$license" "$out_dir/FFMPEG-LICENSE.txt"
else
    {
        echo 'FFmpeg 6.1 LGPL shared build. License text:'
        echo 'https://www.gnu.org/licenses/lgpl-3.0.txt'
    } >"$out_dir/FFMPEG-LICENSE.txt"
fi

cat >"$out_dir/NOTICE.txt" <<'EOF'
Nocturn bundles these libraries only when the host FFmpeg is incompatible with
JavaFX Media:
  libavcodec.so.60, libavformat.so.60, libavutil.so.58, libswresample.so.4
    from BtbN FFmpeg-Builds ffmpeg-n6.1.3-linux64-lgpl-shared-6.1
    (LGPL-3.0), built for glibc 2.28+:
    https://github.com/BtbN/FFmpeg-Builds/releases/download/autobuild-2025-08-31-13-00/ffmpeg-n6.1.3-linux64-lgpl-shared-6.1.tar.xz
Sources: https://ffmpeg.org/ and https://github.com/BtbN/FFmpeg-Builds
EOF

printf 'bundled-btbn-ffmpeg6.1\n' >"$out_dir/.source"
echo "Prepared portable JavaFX-Media-compatible FFmpeg libraries in $out_dir"
