#!/usr/bin/env bash
# tools/release/pack.sh [out-dir]: a release's assets from this checkout's build/ (run ./build.sh
# first), the same whether GitHub Actions or you run it. Writes into out-dir (default dist/):
#   - the loader, the libraries, the examples and Apocrypha's binding, each with its version;
#   - miracle-toolchain-<v>.zip: the Java tool, the native miracle (miracle-cli/<target>/), the wrappers;
#   - miracle-installer-<v>-windows-x86_64.exe and -linux-x86_64;
#   - SHA256SUMS (check with: sha256sum -c SHA256SUMS), and hashes.md, the same as a table for the
#     release notes.
set -euo pipefail
cd "$(dirname "$0")/../.."
a="$(realpath -m "${1:-dist}")"
v="$(sed -n 's/.*static final String VERSION = "\(.*\)";/\1/p' tools/cli/src/io/github/hronosin/miracle/cli/Miracle.java)"
[ -n "$v" ] || { echo "no version in Miracle.java" >&2; exit 1; }
[ -f build/miracle-loader.jar ] || { echo "no build/: run ./build.sh first" >&2; exit 1; }
rm -rf "$a"; mkdir -p "$a"
ver() { grep -m1 '^version' "$1" | cut -d'"' -f2; }

cp build/apocrypha/apocrypha-bind.jar "$a/apocrypha-bind-$(ver apocrypha/bind/miracle.mod.toml).jar"
for m in dirt-diamonds hallelujah jump-counter sprint-jump super-jump; do
    cp "build/$m.jar" "$a/$m-$(ver "examples/$m/miracle.mod.toml").jar"
done
cp build/event-horizon.jar "$a/event-horizon-$(ver horizon/miracle.mod.toml).jar"
cp build/event-horizon-experimental.jar "$a/event-horizon-experimental-$(ver horizon/experimental/miracle.mod.toml).jar"
cp build/miracle-embroidery.jar "$a/miracle-embroidery-$(ver embroidery/miracle.mod.toml).jar"
cp build/opwgb.jar "$a/opwgb-$(ver opwgb/miracle.mod.toml).jar"
cp build/miracle-loader.jar "$a/miracle-loader-$v.jar"
cp build/miracle-toolchain.jar "$a/miracle-toolchain-$v.jar"

z="$(mktemp -d)"; d="$z/miracle-toolchain-$v"; mkdir -p "$d"
for f in event-horizon-experimental.jar event-horizon.jar miracle-toolchain.jar miracle-toolchain-sources.jar miracle-bake.jar \
         miracle-loader-sources.jar miracle.jar miracle-loader.jar event-horizon-experimental-sources.jar event-horizon-sources.jar; do
    cp "build/$f" "$d/"
done
cp miracle miracle.cmd LICENSE EULA.md docs/SPEC.md "$d/"
[ -d build/miracle-cli ] && cp -r build/miracle-cli "$d/"
(cd "$z" && zip -q -r -X "$a/miracle-toolchain-$v.zip" "miracle-toolchain-$v")
rm -rf "$z"

inst=build/installer
[ -f "$inst/x86_64-pc-windows-gnu/miracle-installer.exe" ] && cp "$inst/x86_64-pc-windows-gnu/miracle-installer.exe" "$a/miracle-installer-$v-windows-x86_64.exe"
[ -f "$inst/x86_64-unknown-linux-gnu/miracle-installer" ] && cp "$inst/x86_64-unknown-linux-gnu/miracle-installer" "$a/miracle-installer-$v-linux-x86_64"

(cd "$a" && sha256sum -- * > SHA256SUMS)
{
    echo "| File | SHA-256 |"
    echo "|---|---|"
    while read -r h f; do echo "| \`$f\` | \`$h\` |"; done < "$a/SHA256SUMS"
} > "$a/hashes.md"
# hashes.md is for the notes, not an asset of its own
mv "$a/hashes.md" "$a/../hashes-$v.md"
echo "$v: $(ls "$a" | wc -l) files in $a; hashes table in $(dirname "$a")/hashes-$v.md"
