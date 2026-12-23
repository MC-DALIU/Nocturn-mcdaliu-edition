#!/usr/bin/env bash
# Build a self-contained Linux x64 Nocturn app image.
#
# Usage: desktop/package.sh [--skip-build] [--output <name>] [--help]
#   --skip-build     reuse an existing :desktop:installDist and LocalAPI bundle
#   --output <name>  directory under desktop/build (default: linux-x64)
#
# Requirements: Linux x86_64, JDK 21 with jpackage (JAVA_HOME, ~/.jdks/temurin-21,
# ~/.jdks/jdk-21*, or /usr/lib/jvm/java-21*), x64 Node.js 18+ on PATH, and python3.
# Output: desktop/build/<name>/Nocturn (run bin/Nocturn). Previous images are kept with a
# timestamp suffix. The LocalAPI needs npm only when the assets are built; --skip-build
# reuses the existing generated assets.
set -euo pipefail

APP_VERSION=0.2.0
MAIN_CLASS=dev.nocturn.desktop.MainKt
SKIKO_LIBRARY=libskiko-linux-x64.so

usage() {
    sed -n '2,12p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
}
die() { printf 'error: %s\n' "$*" >&2; exit 1; }
warn() { printf 'warning: %s\n' "$*" >&2; }
step() { printf '==> %s\n' "$*"; }

skip_build=0
output_name=linux-x64
while [ "$#" -gt 0 ]; do
    case "$1" in
        --skip-build) skip_build=1; shift ;;
        --output)
            [ "$#" -ge 2 ] || die '--output requires a directory name.'
            output_name=$2; shift 2 ;;
        --output=*) output_name=${1#*=}; shift ;;
        -h|--help) usage; exit 0 ;;
        *) usage >&2; die "Unknown option: $1" ;;
    esac
done
[[ "$output_name" =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || die "Invalid --output name: $output_name"

[ "$(uname -s)" = Linux ] || die 'This script packages Linux app images.'
[ "$(uname -m)" = x86_64 ] || die 'This script packages Linux x86_64 only.'

script_dir="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd -P)"
root="$(dirname "$script_dir")"
build="$script_dir/build"
lib="$build/install/desktop/lib"
assets="$root/local-api-node/dist"
out_dir="$build/$output_name"
image="$out_dir/Nocturn"

# Refuse symlinked build roots so backups and later writes stay under desktop/build.
assert_ordinary_dir_or_absent() {
    if [ -L "$1" ]; then die "Expected an ordinary directory at $1 (symlink found)."; fi
    if [ -e "$1" ] && [ ! -d "$1" ]; then die "Expected a directory at $1."; fi
}
assert_ordinary_dir_or_absent "$build"
mkdir -p -- "$build"
build_real="$(cd "$build" && pwd -P)"
assert_ordinary_dir_or_absent "$out_dir"
mkdir -p -- "$out_dir"
out_real="$(cd "$out_dir" && pwd -P)"
[ "$out_real" = "$build_real/$output_name" ] || die "Unexpected output path: $out_real"

jdk_is_21_x64() {
    local candidate=$1
    [ -x "$candidate/bin/jpackage" ] || return 1
    [ -f "$candidate/release" ] || return 1
    grep -Eq '^JAVA_VERSION="21[."]' "$candidate/release" || return 1
    grep -Eq '^OS_ARCH="(x86_64|amd64)"' "$candidate/release" || return 1
}

find_jdk() {
    local candidates=() candidate old_nullglob
    if [ -n "${JAVA_HOME:-}" ]; then candidates+=("$JAVA_HOME"); fi
    if command -v jpackage >/dev/null 2>&1; then
        local path_jpackage path_jdk
        path_jpackage="$(readlink -f "$(command -v jpackage)")"
        path_jdk="$(cd "$(dirname "$path_jpackage")/.." && pwd -P)"
        candidates+=("$path_jdk")
    fi
    old_nullglob=$(shopt -p nullglob || true)
    shopt -s nullglob
    if [ -n "${HOME:-}" ]; then
        candidates+=("$HOME/.jdks/temurin-21")
        local jdks=("$HOME"/.jdks/jdk-21*)
        if [ "${#jdks[@]}" -gt 0 ]; then
            while IFS= read -r candidate; do candidates+=("$candidate"); done \
                < <(printf '%s\n' "${jdks[@]}" | sort -r)
        fi
    fi
    local system_jdks=(/usr/lib/jvm/java-21* /usr/lib/jvm/temurin-21* /usr/lib/jvm/jdk-21*)
    if [ "${#system_jdks[@]}" -gt 0 ]; then
        while IFS= read -r candidate; do candidates+=("$candidate"); done \
            < <(printf '%s\n' "${system_jdks[@]}" | sort -r)
    fi
    eval "$old_nullglob"
    for candidate in "${candidates[@]}"; do
        if jdk_is_21_x64 "$candidate"; then printf '%s\n' "$candidate"; return 0; fi
    done
    return 1
}

jdk="$(find_jdk || true)"
[ -n "$jdk" ] || die 'Need an x86_64 Linux JDK 21 with jpackage: set JAVA_HOME or install one at ~/.jdks/temurin-21 or ~/.jdks/jdk-21*.'
step "JDK 21: $jdk"

node_path="$(command -v node || true)"
[ -n "$node_path" ] || die 'Node.js 18+ x64 was not found on PATH.'
node_path="$(readlink -f "$node_path")"
node_info="$("$node_path" -p 'process.arch + " " + process.version' 2>/dev/null | tail -n 1 || true)"
read -r node_arch node_version <<<"$node_info" || true
[ "$node_arch" = x64 ] || die "Need an x64 Node.js 18+ on PATH (found '${node_info:-unknown}')."
[[ "$node_version" =~ ^v([0-9]+)\.[0-9]+\.[0-9]+$ ]] || die "Unrecognized Node.js version: ${node_version:-unknown}."
[ "${BASH_REMATCH[1]}" -ge 18 ] || die "Node.js 18+ required (found $node_version)."
[ "$(head -c 4 -- "$node_path" | od -An -tx1 | tr -d ' \n')" = 7f454c46 ] \
    || die "$node_path is not a standalone ELF executable; point PATH at the real node binary."
step "Node.js: $node_path ($node_version, x64)"

if [ "$skip_build" -eq 0 ]; then
    [ -x "$root/gradlew" ] || die "Missing executable $root/gradlew."
    step 'Building :desktop:installDist and :desktop:buildNodeAssets'
    (cd "$root" && ./gradlew "-Dorg.gradle.java.home=$jdk" :desktop:installDist :desktop:buildNodeAssets) \
        || die 'Desktop build failed.'
fi

[ -f "$lib/desktop.jar" ] || die "Missing $lib/desktop.jar. Run without --skip-build."
[ -f "$assets/main.cjs" ] || die "Missing $assets/main.cjs. Run without --skip-build."
[ -d "$assets/api/data" ] || die "Missing $assets/api/data. Run without --skip-build."
[ -f "$assets/THIRD_PARTY_NOTICES.txt" ] || die "Missing $assets/THIRD_PARTY_NOTICES.txt. Run without --skip-build."

# Skiko ships one runtime jar per OS. Require the Linux x64 artifact and extract its native
# before touching the previous image. Recent Skiko (0.156.x, used by Compose 1.13.0) embeds
# ICU data in the .so and no longer ships icudtl.dat, so that file is optional.
shopt -s nullglob
skiko_jars=("$lib"/skiko-awt-runtime-*.jar)
shopt -u nullglob
[ "${#skiko_jars[@]}" -eq 1 ] || die "Expected exactly one skiko-awt-runtime-*.jar in $lib (found ${#skiko_jars[@]}); add the Linux Compose desktop artifact."
skiko_jar=${skiko_jars[0]}
skiko_stage="$build/skiko-linux-x64"
[ -L "$skiko_stage" ] && die "Expected an ordinary directory at $skiko_stage."
mkdir -p -- "$skiko_stage"
step "Extracting Skiko runtime from $(basename "$skiko_jar")"
python3 - "$skiko_jar" "$skiko_stage" "$SKIKO_LIBRARY" <<'PY' || die 'Skiko native extraction failed.'
import sys
import zipfile
from pathlib import Path

archive, destination, required = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3]
with zipfile.ZipFile(archive) as jar:
    names = jar.namelist()
    for member in (required, "icudtl.dat"):
        matches = [name for name in names if name == member or name.endswith("/" + member)]
        if not matches:
            if member == required:
                print(f"{archive.name} does not contain {required}; entries: {', '.join(names[:20])}", file=sys.stderr)
                raise SystemExit(1)
            print(f"note: {archive.name} has no {member} (recent Skiko embeds ICU data); skipped.")
            continue
        (destination / member).write_bytes(jar.read(matches[0]))
        print(f"extracted {matches[0]}")
PY
chmod 0755 -- "$skiko_stage/$SKIKO_LIBRARY"

icon_png=""
step 'Preparing icon'
icon_source="$script_dir/linux/Nocturn-app-icon.png"
if [ -f "$icon_source" ]; then
    cp -- "$icon_source" "$build/Nocturn.png"
    icon_png="$build/Nocturn.png"
else
    warn "Missing $icon_source; packaging without --icon."
fi

media_libs="$build/linux-media-libs"
mkdir -p -- "$media_libs"
if [ "${NOCTURN_SKIP_MEDIA_LIBS:-0}" = 1 ]; then
    warn 'Skipping compatible JavaFX media libraries (NOCTURN_SKIP_MEDIA_LIBS=1).'
else
    step 'Preparing JavaFX-Media-compatible FFmpeg libraries'
    bash "$script_dir/linux/prepare-media-libs.sh" "$media_libs" "$build/linux-media-cache" \
        || die 'Could not prepare compatible FFmpeg libraries for JavaFX Media.'
fi

# Keep the previous image, including extra files, by renaming it inside the validated output dir.
if [ -e "$image" ] || [ -L "$image" ]; then
    [ -L "$image" ] && die "Unexpected symlink at $image."
    [ -d "$image" ] || die "Unexpected non-directory at $image."
    resolved_image="$(cd "$image" && pwd -P)"
    [ "$resolved_image" = "$out_real/Nocturn" ] || die "Unexpected image path: $resolved_image"
    backup="$out_real/Nocturn-$(date +%Y%m%d-%H%M%S-%3N)"
    [ ! -e "$backup" ] || die "Backup path already exists: $backup"
    mv -- "$resolved_image" "$backup"
    step "Previous image preserved in $backup"
fi

# $APPDIR expands to <image>/lib/app in jpackage's Linux launcher, not the image root;
# ../../assets/skiko therefore points at <image>/assets/skiko. Keep the extra assets
# outside an "app" directory: jpackage package launchers identify their app dir by
# matching a package file path ending in "/app", and <image>/app would shadow lib/app.
jpackage_args=(
    --type app-image
    --name Nocturn
    --dest "$out_dir"
    --input "$lib"
    --main-jar desktop.jar
    --main-class "$MAIN_CLASS"
    --app-version "$APP_VERSION"
    --java-options '-Dfile.encoding=UTF-8'
    --java-options '-Xms32m'
    --java-options '-Xmx256m'
    --java-options '-XX:ActiveProcessorCount=2'
    --java-options '-XX:+UseSerialGC'
    --java-options '-XX:TieredStopAtLevel=1'
    --java-options '-Dskiko.renderApi=OPENGL'
    --java-options '-Dprism.order=es2'
    --java-options '-Dskiko.library.path=$APPDIR/../../assets/skiko'
    --jlink-options '--strip-debug --no-man-pages --no-header-files'
)
if [ -n "$icon_png" ]; then jpackage_args+=(--icon "$icon_png"); fi

step 'Running jpackage (app-image)'
"$jdk/bin/jpackage" "${jpackage_args[@]}" || die 'jpackage failed.'
[ -x "$image/bin/Nocturn" ] || die "Missing $image/bin/Nocturn."
[ -x "$image/lib/runtime/bin/java" ] || die "Missing bundled runtime $image/lib/runtime/bin/java."
[ -f "$image/lib/app/desktop.jar" ] || die "Missing $image/lib/app/desktop.jar."

step 'Bundling Skiko, Node and LocalAPI assets'
mkdir -p -- "$image/assets/skiko"
cp -a -- "$skiko_stage"/. "$image/assets/skiko"/
[ -f "$image/assets/skiko/$SKIKO_LIBRARY" ] || die "Missing $image/assets/skiko/$SKIKO_LIBRARY."

media_dir="$image/assets/media-libs"
mkdir -p -- "$media_dir"
cp -a -- "$media_libs"/. "$media_dir"/

node_dir="$image/assets/node"
[ -L "$node_dir" ] && die "Unexpected symlink at $node_dir."
mkdir -p -- "$node_dir"
cp -a -- "$assets"/. "$node_dir"/
install -m 0755 -- "$node_path" "$node_dir/node"
[ -x "$node_dir/node" ] || die "Missing executable $node_dir/node."

copy_node_license() {
    local destination=$1 candidate prefix license
    prefix="$(dirname "$(dirname "$node_path")")"
    for candidate in "$(dirname "$node_path")/LICENSE" "$prefix/LICENSE"; do
        if [ -f "$candidate" ]; then
            cp -- "$candidate" "$destination"
            echo "Node license: $candidate"
            return 0
        fi
    done
    if "$node_path" --help 2>/dev/null | grep -q -- '--license'; then
        if "$node_path" --license >"$destination" 2>/dev/null && [ -s "$destination" ]; then
            echo 'Node license: node --license'
            return 0
        fi
    fi
    # Some Node builds ship only the binary; cache the matching upstream license.
    local url="https://raw.githubusercontent.com/nodejs/node/$node_version/LICENSE"
    local cached="$build/node-$node_version-LICENSE.txt"
    local partial="$cached.part"
    if [ ! -s "$cached" ]; then
        rm -f -- "$partial"
        if command -v curl >/dev/null 2>&1; then
            curl -fsSL --max-time 20 --retry 1 -o "$partial" "$url" || true
        elif command -v wget >/dev/null 2>&1; then
            wget -q --timeout=20 -O "$partial" "$url" || true
        fi
        if [ -s "$partial" ]; then mv -- "$partial" "$cached"; else rm -f -- "$partial"; fi
    fi
    if [ -s "$cached" ]; then
        cp -- "$cached" "$destination"
        echo "Node license: downloaded $url"
    else
        warn "Node license unavailable. Include $url before redistribution."
        printf '%s\n' "$url" >"$destination"
    fi
}
copy_node_license "$node_dir/NODE-LICENSE.txt"

cp -- "$root/LICENSE" "$image/LICENSE"

# JavaFX's bundled avplugin resolves its FFmpeg sonames through the process loader
# path, so the jpackage launcher gets a tiny wrapper that adds the app's copy.
mv -- "$image/bin/Nocturn" "$image/bin/Nocturn.bin"
cp -- "$image/lib/app/Nocturn.cfg" "$image/lib/app/Nocturn.bin.cfg"
cat >"$image/bin/Nocturn" <<'EOF'
#!/bin/sh
# Keep the bundled JavaFX FFmpeg runtime discoverable when the host only ships a
# newer libavcodec soname. Nocturn.bin is the real jpackage launcher.
self=$0
if command -v readlink >/dev/null 2>&1; then
    resolved=$(readlink -f -- "$self") && self=$resolved
fi
bin_dir=$(CDPATH= cd -- "$(dirname -- "$self")" && pwd -P) || exit 1
image_dir=$(dirname -- "$bin_dir")
media_dir="$image_dir/assets/media-libs"
if [ -d "$media_dir" ]; then
    if [ -n "${LD_LIBRARY_PATH:-}" ]; then
        export LD_LIBRARY_PATH="$media_dir:$LD_LIBRARY_PATH"
    else
        export LD_LIBRARY_PATH="$media_dir"
    fi
fi
exec "$bin_dir/Nocturn.bin" "$@"
EOF
chmod 0755 -- "$image/bin/Nocturn"

if [ -n "$icon_png" ]; then
    cp -- "$icon_png" "$image/Nocturn.png"
fi

# Quote one Exec argument per the Desktop Entry specification (field codes, quotes, escapes).
desktop_exec_quote() {
    local value=$1
    value=${value//%/%%}
    value=${value//\\/\\\\}
    value=${value//\"/\\\"}
    value=${value//\`/\\\`}
    value=${value//\$/\\\$}
    printf '"%s"' "$value"
}
exec_path="$image/bin/Nocturn"
{
    echo '# Generated by desktop/package.sh. Paths are absolute to this image.'
    echo '[Desktop Entry]'
    echo 'Type=Application'
    echo 'Version=1.0'
    echo 'Name=Nocturn MC-DALIU Edition'
    echo 'Comment=Nocturn MC-DALIU Edition desktop music player'
    echo "Exec=$(desktop_exec_quote "$exec_path")"
    echo "Path=$image"
    if [ -n "$icon_png" ]; then echo "Icon=$image/Nocturn.png"; fi
    echo 'Terminal=false'
    echo 'Categories=AudioVideo;Audio;Player;'
    echo 'StartupNotify=true'
} >"$image/Nocturn.desktop"
chmod 0644 -- "$image/Nocturn.desktop"

echo "Ready: $image/bin/Nocturn"
echo "Launcher: $image/Nocturn.desktop"
