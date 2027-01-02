<p align="center"><img src="docs/icon.png" width="128" height="128" alt="MiracleLoader"></p>

# MiracleLoader

> Forge hammers. Fabric stitches. Miracle just happens.

A mod loader for Minecraft Java Edition 26.x that works *by miracle*. Well, technically: since 26.1 the game ships unobfuscated, and half the pain that Gradle plugins, mappings and remapping existed to solve has simply evaporated. We take that and run with it, shamelessly.

- **No toolchain.** A mod is `javac`, `jar` and one `miracle.mod.toml`. No Gradle, no Loom, no five-minute project syncs.
- **No mixins.** Instead there's **RGCT**, the Runtime Game Class Transformer, built on the JDK's own ClassFile API. Zero dependencies. Actually zero.
- **No magic, in the bad sense.** Who patched what is printed at startup. Who crashed the game is written in the crash report.

For those who'd rather not write everything from scratch, there's **MiracleToolChain**: a command line that creates, builds and runs mods, and a library mod with events, merge-ready game values, commands, configs and resource loading. The library is an ordinary mod with no special privileges, so anything it can do, you can do too.

> **Status: 1.55.1, stable:** within 1.x, nothing a mod can use breaks (the promise, and what it covers, is in [the specification, section 12](docs/SPEC.md#12-versioning-and-stability), Event Horizon Extension 1.0 included; what isn't settled yet lives in its experimental channel). Runs on real Minecraft 26.x (client and server) and, through baked variants, on obfuscated 1.21.11, back to 1.18.2 for plain RGCT; Machina Temporis writes out old JDK calls a new Java denies, so every one of them runs on Java 25. RGCT hooks observe, change or cancel game methods, and when several mods hook the same method their effects merge by fixed rules instead of overwriting each other. MiracleToolChain's `miracle` command creates, builds and runs mods with no Gradle in sight, and its library covers the common cases without naming a single game method.

The full contract of the toolchain, the build and the library is in the [specification](docs/SPEC.md); the whole of it, part by part, in [the guide](docs/GUIDE.md); what changed, version by version, in [the changelog](CHANGELOG.md).

---

## Installing with Sacerdos Miraculi, the installer (Windows, Linux)

To play with Miracle mods you don't need a terminal, a JDK or this repository: download `miracle-hub.exe` (Windows) or `miracle-hub` (Linux) from the release page and run it. It's **Sacerdos Miraculi** (Latin: the priest of the miracle; Miracle Hub, if you'd rather), the installer grown into a hub in 1.54: it was `miracle-installer` before, and that name still works. Three tabs: installing, your instances, and about.

1. **Launcher.** It finds Prism Launcher (the Flatpak too), MultiMC and the official Minecraft Launcher's `.minecraft` by itself; a portable one, or one it missed, you pick with "Browse...". Launchers that read `.minecraft/versions`, like TLauncher, see what it puts there too.
2. **Instance** (Prism, MultiMC): one of yours, or a new one with the name and Minecraft version you give. For the official launcher, the Minecraft version: it adds a version and a profile "MiracleLoader 26.4.1", with its own game folder (`.minecraft/miracleloader/26.4.1`, mods in its `mods/`).
3. **Extras:** the MiracleToolChain library (most Miracle mods need it, on by default), Event Horizon Extension, and the Fabric bridge (OPWGB and Miracle Embroidery, for Fabric mods, 26.3 and newer).
4. **Version:** the one inside the program, which needs no network; "Other versions..." lists the releases on GitHub from 1.52.1 on, and the one you pick is downloaded and checked against its release's `SHA256SUMS` before anything is installed.
5. **Install.** MiracleLoader needs Java 25, and the installer sees to it: the official launcher already runs 26.x on its own Java 25 (and gets told to use it for 1.21.11 too); Prism and MultiMC get a Java 25 that's on the machine, or Eclipse Temurin 25 downloaded from Adoptium (about 50 MB, its checksum checked) into the launcher's `java/` folder. Nothing else is downloaded unless you pick another version: the loader and the libraries are inside the program.

**The Instances tab** shows where MiracleLoader is in the launcher picked, older versions in orange, with a button that updates them all to the version chosen (each keeps the libraries it had; Java is left alone), and a folder button for each. It also takes in an instance a friend sent: "Import a zip..." or drop the zip on the window, and what won't work on this machine is fixed as it comes in. **About** says where the program came from (version, commit) and, when you ask, whether a newer release is out. GitHub is asked only then, and for other versions; nothing else is sent anywhere.

Close Prism or MultiMC first: they rewrite an instance's files on exit, so the installer waits while one runs. "Uninstall" takes MiracleLoader out again and puts the instance's Java settings back; mods and worlds stay. The window speaks Russian and English (the system's language, switchable at the top).

The same from a terminal, for scripts and for those who'd rather type:

```bash
miracle-hub --list
miracle-hub --install --launcher prism --instance "My Instance" --version 26.4.1 --yes   # created if missing
miracle-hub --install --launcher official --version 26.4.1 --fabric
miracle-hub --uninstall --launcher prism --instance "My Instance"
miracle-hub --update --yes                              # every install older than this version
miracle-hub --install --launcher prism --instance "My Instance" --release 1.53.1   # another version, checked
miracle-hub --import friend.zip
```

**Giving your instance to a friend.** Prism's instance folder keeps your machine's settings: the path of your Java, a wrapper command like Linux's `taskset` that Windows hasn't. Copied as it is, it won't start there ("The wrapper command "taskset" couldn't be found"). "Pack for a friend..." in Sacerdos (`miracle-hub --share --instance "My Instance"`) makes a zip without them (and without logs and worlds; `--saves` keeps the worlds), which your friend adds in Prism with Add Instance, Import. An instance that came as it was: pick it in the installer, which says what won't work on this machine and fixes it with one button (`--repair --instance "..."`; `--check` only says).

(`--java auto|leave|PATH`, `--no-toolchain`, `--horizon`, `--dir` for a portable launcher or another `.minecraft`, `--help` for the rest. `--about` for its version, commit and SHA-256.) The whole contract is in [the specification, 8.56](docs/SPEC.md#856-the-installer-since-1520). It's built with `cargo build --release -p miracle-installer` (the crate keeps its name; the program is `miracle-hub`) in `rust/` after `./build.sh`, and for Windows with `--target x86_64-pc-windows-gnu` (MinGW's linker).

### Checking what you downloaded, or building it yourself

The release page lists each file's SHA-256, and `SHA256SUMS` beside the downloads has them too. To check:

- **In the installer:** the bottom of its window shows its own SHA-256 (and `miracle-installer --about` prints it, with the commit). It should be the one on the release page.
- **Any file:** `sha256sum -c SHA256SUMS` next to the downloads (Windows: `Get-FileHash miracle-installer-*.exe` in PowerShell, or `certutil -hashfile FILE SHA256`).
- **Which code:** on Windows, the exe's Properties → Details name the commit (also in `--about`).

Nothing is hidden: every line of the loader, the tool and the installer is in this repository, and none of it is obfuscated. To build it all yourself: a JDK 25 and [Rust](https://rustup.rs) (for Windows binaries from Linux, the `x86_64-pc-windows-gnu` target and MinGW), then `./build.sh` (Windows: `build.cmd`). The installer is then in `build/installer/<target>/`, the native `miracle` in `build/miracle-cli/<target>/`; `tools/release/pack.sh` makes the same set of files a release has. Builds aren't byte-for-byte reproducible (compilers and paths differ between machines), so your own build's SHA-256 won't match the release's.

## Quick start: making a mod

```bash
git clone https://github.com/Hronosin/MiracleLoader && cd MiracleLoader
ln -s "$PWD/miracle" ~/.local/bin/miracle     # the MiracleToolChain command line

miracle genesis holy-hops                     # a new mod project. Let there be mod.
cd holy-hops
miracle pray client                           # compile, bake, and play it
miracle scriptorium                           # optional: open the folder in IntelliJ IDEA or VS Code
```

That's the whole setup. No Gradle, no IDE plugin, no launcher: `miracle` downloads Minecraft, its libraries and assets from Mojang (cached in `~/.cache/miracle`), compiles the mod, runs the game with MiracleLoader and your mod, and logs you in offline. Details in [MiracleToolChain](docs/GUIDE.md#miracletoolchain).

`miracle` is a native program (since 1.52, written in Rust; `build.sh` builds it when [Rust](https://rustup.rs) is installed, the release zip has it ready). It needs no Java to start, and when a command needs one (compiling, baking, playing) it uses your Java 25, or fetches Eclipse Temurin 25 into its cache by itself, once. Without Rust in a checkout, the same commands run on the Java tool (`miracle.jar`, kept for one release; `MIRACLE_CLI=java` picks it).

**On Windows** it's the same, minus bash. Unzip `miracle-toolchain-<version>.zip` from the [releases](https://github.com/Hronosin/MiracleLoader/releases) somewhere, and add that folder to your `PATH` (or clone the repo: `miracle.cmd` builds it on first use). No need to install Java first: `miracle` finds one or fetches it. Then, in cmd or PowerShell:

```bat
miracle genesis holy-hops
cd holy-hops
miracle pray client
```

`miracle.cmd` runs the native `miracle.exe`; only its Java fallback looks for Java through `JAVA_HOME` or the `PATH` (and says so if it's too old). No PowerShell scripts, so no execution policy to fight.

Two things Windows does to everyone the first time:

- **PowerShell doesn't run files from the current folder by name.** Until the folder is on your `PATH`, type `.\miracle.cmd` there, not `miracle.cmd` (cmd doesn't mind either way).
- **Files from a downloaded zip are marked "from the internet"**, and double-clicking them brings up SmartScreen. Unblock the zip before extracting it (right-click > Properties > Unblock), or afterwards run `Get-ChildItem -Recurse | Unblock-File` in the extracted folder. (Notepad asking whether to trust `SPEC.md` is the same mark.)

Keep projects out of OneDrive-synced folders (the Desktop often is one): OneDrive syncing a running game's world files gets in the way.

## Quick start: hacking on the loader

You need **JDK 25+** (Minecraft 26.x requires it anyway). On Fedora: `sudo dnf install java-25-openjdk-devel`; on Windows: `winget install EclipseAdoptium.Temurin.25.JDK`.

```bash
./build.sh   # build the loader, the fake game and the example mods
./run.sh     # run the fake game with the example mods
./test.sh    # smoke tests (including baking for a fake obfuscated game)
```

On Windows: `build.cmd` and `run.cmd` (`.\build.cmd` in PowerShell). The build itself is one Java program, [tools/build/Build.java](tools/build/Build.java), which both scripts run, so it's the same build everywhere and needs nothing but the JDK. The tests are still a bash script for Linux and macOS; on Windows, run them in WSL.

With several JDKs installed: `JAVA_HOME=/usr/lib/jvm/java-25-openjdk ./build.sh` (Windows: `set JAVA_HOME=C:\path\to\jdk-25` first).

The MiracleToolChain library and the real-game examples compile against Minecraft itself, so `build.sh` builds them only when it finds a 26.x client: from Prism Launcher, from the toolchain's own cache (anything `miracle pray` ever ran), or from `MC_JAR=... MC_LIBS=...`. It then fetches the dictionaries it bakes against by itself, for `1.21.11` and every `26.*` release (`MIRACLE_TARGETS` to choose others, `MIRACLE_OFFLINE=1` to use only what's cached).

## How it works

What happens between pressing Play and the title screen:

```mermaid
flowchart TD
    L["A launcher<br/>Prism, the official one, a server"] --> M["MiracleMain<br/>or -javaagent, or Resurrection<br/>when the game came with an older Java"]
    M --> D["mods/ read<br/>dependencies first, then by id<br/>each mod's baked variant for this game"]
    D --> Q{"a Fabric jar?"}
    Q -- "yes, with opwgb.jar there" --> O["OPWGB translates it, once<br/>mixins become grafts<br/>and a plan of RGCT hooks<br/>kept in .miracle/translated"]
    O --> E["Miracle Embroidery<br/>Fabric API written again on RGCT,<br/>hooking only what the mods name"]
    Q -- "no, a Miracle mod" --> T
    E --> T["transform(Rgct) on every mod<br/>each says what it hooks, where"]
    T --> R["RGCT freezes<br/>layers merged by fixed rules,<br/>conflicts named, miracle.lock compared,<br/>the report printed"]
    R --> LA["onLaunch() on every mod"]
    LA --> G["the game's main"]
    G --> C["each game class, as it loads:<br/>patched by RGCT with the JDK's ClassFile API,<br/>old JDK calls rewritten by Machina Temporis"]
```

And what the parts are, from the bottom up: a mod stands on whatever it needs, and nothing stands on a mod.

```mermaid
flowchart BT
    subgraph core["miracle-loader.jar: the loader"]
        RGCT["RGCT<br/>hooks, layers, grafts, limbs"]
        MT["Machina Temporis<br/>old calls on a new Java"]
        OSHI["OSHI<br/>one source, many game versions"]
    end
    MTC["MiracleToolChain library<br/>events, registries, configs, packs"] --> core
    EH["Event Horizon Extension<br/>models, particles, fluids, lights"] --> MTC
    EMB["Miracle Embroidery<br/>Fabric API"] --> MTC
    OPWGB["OPWGB<br/>Fabric mods translated"] --> core
    MODS["your mod"] --> core
    MODS -.-> MTC
    MODS -.-> EH
    FAB["a Fabric mod"] --> OPWGB
    FAB -.-> EMB
    CLI["miracle: the command line<br/>genesis, bake, pray, exhume, lacuna"] -.-> MODS
    HUB["Sacerdos Miraculi<br/>installs, updates, repairs"] -.-> core
```

How to find your way in the rest, by what you want to do:

| I want to | Read |
|---|---|
| play with Miracle mods | [Installing](#installing-with-sacerdos-miraculi-the-installer-windows-linux), then [the compatibility list](docs/COMPATIBILITY.md) for Fabric mods |
| make a mod | [Quick start](#quick-start-making-a-mod), then [the guide](docs/GUIDE.md): [RGCT](docs/GUIDE.md#rgct), [the library](docs/GUIDE.md#the-miracletoolchain-library), [Event Horizon](docs/GUIDE.md#event-horizon-extension) |
| run a Fabric mod | [OPWGB](docs/GUIDE.md#opwgb-old-problems-will-go-back) and [Miracle Embroidery](docs/GUIDE.md#miracle-embroidery-fabric-api) |
| know exactly what's promised | [the specification](docs/SPEC.md) |
| see what changed | [the changelog](CHANGELOG.md) |
| see what's next | [the plans](docs/NOTES.md) and [the ideas](docs/IDEAS.md) |
| hack on the loader | [Quick start](#quick-start-hacking-on-the-loader) |

## License

Please read carefully: [EULA.md](EULA.md).
