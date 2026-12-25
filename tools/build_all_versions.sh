#!/usr/bin/env bash
set -euo pipefail

project_dir="$(cd "$(dirname "$0")/.." && pwd)"
cd "$project_dir"

build_target() {
    local minecraft_version="$1"
    local build_suffix="$2"
    ./gradlew --no-daemon clean test build prepareRelease \
        -Pminecraft_version="$minecraft_version" \
        -Ptarget_build_dir="build/$build_suffix"
}

release_channel="$({ sed -n 's/^release_channel=//p' gradle.properties | head -n 1; } \
    | tr -d '[:space:]' \
    | tr '[:upper:]' '[:lower:]')"

if [[ $# -eq 0 ]]; then
    if [[ "$release_channel" == "beta" || "$release_channel" == "release" ]]; then
        set -- 26.2 26.3
    else
        set -- 26.3
    fi
fi

for target in "$@"; do
    case "$target" in
        26.1.2|26.2|26.3) ;;
        *) echo "Unsupported Minecraft target: $target" >&2; exit 2 ;;
    esac
done
for target in "$@"; do
    build_target "$target" "$target"
done
echo "Built Minecraft $* in release/."

# Never combine a partial build with stale JARs from another run.
if [[ "$release_channel" == "release" && " $* " == *" 26.2 "* && " $* " == *" 26.3 "* ]]; then
    python3 tools/prepare_release_updates.py
fi
