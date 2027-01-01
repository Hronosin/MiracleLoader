#!/usr/bin/env bash
# MiracleLoader build. No Gradle, no Maven, no Loom: javac and jar, as promised.
# The build itself is tools/build/Build.java, so Windows (build.cmd) and macOS run the same one.
set -euo pipefail
cd "$(dirname "$0")"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
spec="$("$JAVA" -XshowSettings:properties -version 2>&1 | sed -n 's/.*java.specification.version = //p')"
case "$spec" in
    ""|1.*|[0-9]|10) echo "Need a JDK 25 or newer, found: $("$JAVA" -version 2>&1 | head -1)" >&2
                     echo "Fedora: sudo dnf install java-25-openjdk-devel; or adoptium.net" >&2
                     exit 1 ;;
esac
"$JAVA" tools/build/Build.java "$@" || exit $?

# The native miracle (rust/, 1.52), when there's a cargo: build/miracle-cli/<target>/miracle[.exe],
# and Sacerdos Miraculi, the installer (with the jars just built inside): build/installer/<target>/miracle-hub[.exe]
# (and the same program as miracle-installer[.exe], its name before 1.54),
# for this machine and for Windows (x86_64-pc-windows-gnu) when that target and MinGW are installed.
# MIRACLE_NO_RUST=1 skips it; without cargo the Java tool (build/miracle.jar) is all there is.
CARGO="$(command -v cargo || echo "$HOME/.cargo/bin/cargo")"
if [ -z "${MIRACLE_NO_RUST:-}" ] && [ -x "$CARGO" ]; then
    host="$("$(dirname "$CARGO")/rustc" -vV 2>/dev/null | sed -n 's/^host: //p')"
    targets="$host"
    if [ "$host" != x86_64-pc-windows-gnu ] && command -v x86_64-w64-mingw32-gcc > /dev/null \
        && "$(dirname "$CARGO")/rustup" target list --installed 2>/dev/null | grep -qx x86_64-pc-windows-gnu; then
        targets="$targets x86_64-pc-windows-gnu"
    fi
    for t in $targets; do
        CARGO_TARGET_X86_64_PC_WINDOWS_GNU_LINKER=x86_64-w64-mingw32-gcc \
            "$CARGO" build -q --release --manifest-path rust/Cargo.toml --target "$t" -p miracle-cli -p miracle-installer \
            || { echo "the native miracle didn't build for $t" >&2; exit 1; }
        exe=miracle; case "$t" in *windows*) exe=miracle.exe ;; esac
        mkdir -p "build/miracle-cli/$t"
        cp "rust/target/$t/release/$exe" "build/miracle-cli/$t/$exe"
        echo "==> native miracle: build/miracle-cli/$t/$exe"
        mkdir -p "build/installer/$t"
        cp "rust/target/$t/release/miracle-hub${exe#miracle}" "build/installer/$t/miracle-hub${exe#miracle}"
        cp "rust/target/$t/release/miracle-hub${exe#miracle}" "build/installer/$t/miracle-installer${exe#miracle}"
        echo "==> Sacerdos Miraculi (Miracle Hub): build/installer/$t/miracle-hub${exe#miracle}"
    done
fi
