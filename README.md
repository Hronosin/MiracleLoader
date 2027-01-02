<p align="center"><img src="docs/icon.png" width="128" height="128" alt="MiracleLoader"></p>

# MiracleLoader

> Forge hammers. Fabric stitches. Miracle just happens.

A mod loader for Minecraft Java Edition 26.x that works *by miracle*. Well, technically: since 26.1 the game ships unobfuscated, and half the pain that Gradle plugins, mappings and remapping existed to solve has simply evaporated. We take that and run with it, shamelessly.

- **No toolchain.** A mod is `javac`, `jar` and one `miracle.mod.toml`. No Gradle, no Loom, no five-minute project syncs.
- **No mixins.** Instead there's **RGCT**, the Runtime Game Class Transformer, built on the JDK's own ClassFile API. Zero dependencies. Actually zero.
- **No magic, in the bad sense.** Who patched what is printed at startup. Who crashed the game is written in the crash report.

For those who'd rather not write everything from scratch, there's **MiracleToolChain**: a command line that creates, builds and runs mods, and a library mod with events, merge-ready game values, commands, configs and resource loading. The library is an ordinary mod with no special privileges, so anything it can do, you can do too.

> **Status: 1.55.0, stable:** within 1.x, nothing a mod can use breaks (the promise, and what it covers, is in [the specification, section 12](docs/SPEC.md#12-versioning-and-stability), Event Horizon Extension 1.0 included; what isn't settled yet lives in its experimental channel). Runs on real Minecraft 26.x (client and server) and, through baked variants, on obfuscated 1.21.11, back to 1.18.2 for plain RGCT; Machina Temporis writes out old JDK calls a new Java denies, so every one of them runs on Java 25. RGCT hooks observe, change or cancel game methods, and when several mods hook the same method their effects merge by fixed rules instead of overwriting each other. MiracleToolChain's `miracle` command creates, builds and runs mods with no Gradle in sight, and its library covers the common cases without naming a single game method.

The full contract of the toolchain, the build and the library is in the [specification](docs/SPEC.md).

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

That's the whole setup. No Gradle, no IDE plugin, no launcher: `miracle` downloads Minecraft, its libraries and assets from Mojang (cached in `~/.cache/miracle`), compiles the mod, runs the game with MiracleLoader and your mod, and logs you in offline. Details in [MiracleToolChain](#miracletoolchain).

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

## How it launches

Put the loader on the class path next to the game and use `MiracleMain` as the main class instead of the game's:

```bash
java -cp miracle-loader.jar:minecraft.jar:<libraries> \
     io.github.hronosin.miracle.MiracleMain <game arguments>
```

The launcher can leave everything else as it is. Mods are loaded from `./mods`.

**Any Java will do to start it.** MiracleLoader needs Java 25 (RGCT is built on the JDK's ClassFile API, so its bytecode can't be downgraded), but launchers start each Minecraft version with the Java that version asks for, 21 for 1.21.11. So there's a second door: `io.github.hronosin.miracle.Resurrection`, the one class compiled for Java 8. On Java 25 or newer it hands over to `MiracleMain` in the same process. On anything older it finds a Java 25 or newer on the machine and resurrects the game in it, with the same JVM options, class path and arguments; it stays behind as a thin shepherd, so the output passes straight through, closing the launcher's process closes the game, and the exit code is the game's own:

```
[Miracle] This game was started with Java 21 (Minecraft 1.21.11 asks for Java 21), and MiracleLoader needs Java 25 or newer.
[Miracle] Resurrecting the game in Java 25: /usr/lib/jvm/java-25-openjdk-amd64/bin/java
```

It looks in `-Dmiracle.java` or `MIRACLE_JAVA` (a Java home or a `java` binary) first, then `JAVA_HOME`, the `PATH`, and the usual places: system JVM folders, SDKMAN, IntelliJ's `~/.jdks`, Prism's and the official launcher's downloaded runtimes, Adoptium, Zulu and Microsoft on Windows, macOS's `JavaVirtualMachines`. If there's no Java 25 anywhere, it says so, lists what it found, and exits.

| Property | Default | Purpose |
|---|---|---|
| `-Dmiracle.target` | `net.minecraft.client.main.Main` | the game's main class (`net.minecraft.server.Main` for servers) |
| `-Dmiracle.modsDir` | `mods` | mods folder |
| `-Dmiracle.gameClasspath` | JVM class path minus the loader | if the game is not on the class path |
| `-Dmiracle.dump` | none | folder to write every patched class into, for debugging |
| `-Dmiracle.java` | none | `Resurrection`: the Java 25+ to relaunch in (a Java home or a `java` binary); also `MIRACLE_JAVA` |
| `-Dmiracle.javaSearch` | `auto` | `Resurrection`: `explicit` looks only at `miracle.java`/`MIRACLE_JAVA` and `JAVA_HOME` |
| `-Dmiracle.showCommand` | `false` | `Resurrection`: print the relaunch command |
| `-Dmiracle.temporis.unsafe` | `auto` | Machina Temporis' stand-in for `sun.misc.Unsafe`: `auto` when this Java denies Unsafe's memory access, `on` always, `off` never |

### As a Java agent: any launcher, the official one included

The loader jar is also a Java agent. Leave the game's main class alone and add one JVM argument:

```
-javaagent:/path/to/miracle-loader.jar
```

Before the game's own `main` runs, the agent finds the mods, puts them on the class path and patches game classes as they load: the same mods, variants, layers, `miracle.lock` and crash reports as with `MiracleMain`. In the official Minecraft Launcher that's Installations > Edit > More options > JVM arguments; name the mods folder after an `=` if it isn't `mods` in the game folder: `-javaagent:C:\miracle\miracle-loader.jar=C:\Users\You\AppData\Roaming\.minecraft\mods`. The profile's Java has to be 25 or newer (26.x runs on 25 anyway); an agent can't relaunch the game in another Java the way `Resurrection` does, so on an older one it says which setting to change and stops. The whole test suite also runs this way: `AGENT=1 ./test.sh`. One of the two is enough: an instance set up for Prism (main class `Resurrection`) that also gets the `-javaagent` argument runs fine, the agent does the work and the main class just hands over.

### The last word

When the game ends the way it should (you quit, the server stops), the loader says goodbye: `Cool :D`, the last line before the launcher's own "exited with code 0". Not after a crash, and not when the process is killed. `-Dmiracle.cool=false` keeps it quiet.

### Prism Launcher

```bash
miracle consecrate --list                   # list instances
miracle consecrate "My Instance"            # install (close Prism first)
miracle consecrate --uninstall "My Instance"  # remove
```

`consecrate` (boring name: `install`) puts the loader into the instance's `libraries/`, adds a MiracleLoader custom component (it overrides `mainClass` with `Resurrection`, so the instance's Java doesn't have to be 25), and copies the MiracleToolChain library into `mods/`. The instance can be named by its folder or by the name Prism shows. Prism's data is found where it lives on Linux (Flatpak or not), macOS and Windows (`%APPDATA%\PrismLauncher`); for a portable Prism, `--prism "folder"` or `PRISM_DATA`. Use a clean vanilla instance: Fabric or NeoForge in the same instance would fight over `mainClass`. Close Prism first: it rewrites the instance's files on exit, so `consecrate` refuses while it runs, and says which process it saw (the Flatpak's Prism runs as `prismrun`, seen since 1.50).

Without a terminal: the [installer](#installing-with-sacerdos-miraculi-the-installer-windows-linux) does the same, and finds a Java 25 for the instance.

In a checkout, `./prism-install.sh "My Instance"` (Windows: `prism-install.cmd`) builds first and copies the example mods as well.

The instance's Mods page lists Miracle mods with their names, versions, icons, authors and descriptions (since 1.47). Prism doesn't read `miracle.mod.toml`, so `miracle bake` also writes an `mcmod.info` from it, the old Forge file Prism, MultiMC and ATLauncher read; nothing loads a mod by it any more, so it's only read. Prism files such mods under "Forge" in its Loaders column, and gives one without an icon Forge's anvil. `launcher_mirror = false` in `miracle.project.toml` leaves it out; an `mcmod.info` of your own in `resources/` is kept. `miracle litany "My Instance"` (boring: `mods`) lists an instance's mods from the command line, other loaders' included, and `miracle hagiography <id>` (boring: `mod`) shows one mod's whole card.

Tip: Mojang's 26.x launch arguments include `--enable-native-access=ALL-UNNAMED` and `--sun-misc-unsafe-memory-access=allow`. Adding them to the instance's JVM arguments silences LWJGL's startup warnings.

## Writing a mod without a toolchain

`miracle.mod.toml`:

```toml
id = "hello-mod"
name = "Hello Mod"
version = "0.1.0"
entrypoint = "com.example.hello.HelloMod"
authors = ["Hronosin"]
```

And, for mod lists and launchers, as much as you like to say (since 1.47; `examples/hallelujah` says most of it):

```toml
description = "Holy water, heretics, an altar and a reliquary."   # fun name: gospel
contributors = ["Ann Scribe: the idea", "Bo"]                     # fun name: apostles
license = "MIT"
links = { homepage = "https://example.org", source = "https://github.com/you/mod", issues = "https://github.com/you/mod/issues" }  # fun name: relics
icon = { 32 = "icon32.png", 128 = "icon.png" }                    # or one path; the largest is the icon
banner = "banner.png"                                             # a wide PNG for cards
color = "#d4af37"
```

Since 1.50 the file may be written as TOML usually is: arrays over several lines, `'literal'` and `"""multi-line"""` strings, `\u` escapes, and a table as a section (`[links]`, then `homepage = "..."` lines, at the end of the file) or as dotted keys (`links.homepage = "..."`). A file saved by Notepad (with a byte order mark) reads too. Still out, on purpose: nested tables, arrays of tables, dates, arrays of anything but strings.

**Namespaces** (since 1.51). Two mods with a class of the same full name used to get one class between them, the first jar's, and one of them broke. One line keeps yours out of it, as in C++, with any words you like as tags at the end:

```toml
namespace = "hronosin::legacy::client#old#fork_by_someone"
```

Your code stays as it is: `import legacy.LegacyClient;`. Only if another mod brings its own `legacy.LegacyClient` do your classes move into your namespace, as the game starts, along with the mods built on yours. Without the line, the clash is at least said at the start, naming both jars.

The startup log shows each mod as `Hello Mod (hello-mod 0.1.0), by Hronosin: <the description's first line>`, and the contributors on a line of their own. Mods see it all through `Mods.of(id)`: `description()`, `contributors()` (with roles), `license()`, `links()`, `icon(size)` and `iconBytes(size)`, `bannerBytes()`, `color()`.

The code:

```java
public final class HelloMod implements MiracleMod {
    @Override
    public void transform(Rgct rgct) {
        rgct.target("net.minecraft.world.entity.player.Player")
            .method("jumpFromGround")
            .atHead(self -> System.out.println("hop, bytecode patch"));
    }

    @Override
    public void onLaunch() {
        System.out.println("Miracles are real.");
    }
}
```

The entire build:

```bash
javac --release 25 -cp miracle-loader.jar:minecraft.jar -d classes HelloMod.java
cp miracle.mod.toml classes/
jar --create --file hello-mod.jar -C classes .
```

More examples live in `examples/`.

### Dependencies and libraries

```toml
depends = ["miracle-toolchain>=1.0.0", "some-other-mod", "miracle>=1.0.0"]
```

Every mod listed must be in `mods/`, at least that version if one is given, and loads before the mod that needs it. `miracle` means the loader itself. A missing or outdated dependency, or a circle of mods waiting for each other, stops the game before it starts, with every problem listed at once.

Since 1.1, a mod can also be **entangled** with mods it doesn't need: `entangles = ["create>=6.0"]`. If that mod is there (and new enough), it loads first, and `Mods.entangled("your-mod")` lists it; if it isn't, nothing happens. That's for optional compatibility: Event Horizon's `Wormhole` runs your code for another mod only when it's there, and `against = ["libs/create.jar"]` in `miracle.project.toml` lets you compile against its jar without shipping it.

A mod with `library = true` and no `entrypoint` just brings classes for other mods.

**Stable and experimental** (since 1.9). A library can come in two channels: the stable one, whose API is promised, and an experimental one with everything the stable one has plus what isn't settled yet. New things, real bugs, and no promises about them, but one: once they settle, they move to the stable channel. Both have the same id; the experimental jar says so:

```toml
id = "event-horizon"
version = "1.1.0"
channel = "experimental"
```

Only one of them goes in `mods/` (both is an error saying to keep one), and mods made for the stable one run on the experimental one too. A mod that uses what only the experimental one has asks for it: `depends = ["event-horizon@experimental>=1.1"]`; with the stable one there instead, the game stops before it starts, saying which jar to swap in. The startup report marks the experimental one, and `Mods.of(id).experimental()` says which is running. In a library's sources the experimental channel is a folder laid over the stable one (`experimental/` with its own `miracle.mod.toml`, files that replace or add to the stable ones), so what settles only moves out of it. A library that needs to patch things for the mods using it can register patches in their name: `rgct.onBehalfOf("their-mod")`, allowed only for mods that depend on it. `io.github.hronosin.miracle.api.Mods` tells any mod who else is loaded, which jar a class came from, and which game is running.

### A real gameplay mod: `examples/dirt-diamonds`

The classic: 1 dirt → 1 diamond. The recipe is a plain JSON file in `data/dirt_diamonds/recipe/` inside the mod jar. The mod hooks `VanillaPackResourcesBuilder#build` and adds its own jar as one more root of the built-in vanilla pack, so the game finds the recipe as if it were its own. No recipe objects in code.

The same builder also assembles the client's vanilla *resource* pack, so the hook reads its `PackLocationInfo` argument and only touches the data pack.

On a dedicated 26.2 server the recipe count at startup goes from 1585 to 1586, and stays there after `/reload`.

### `examples/super-jump` + `examples/sprint-jump`: two mods, one method

Both hook `LivingEntity#getJumpPower`. super-jump multiplies players' jump power by 1.5; sprint-jump adds 0.1 while sprinting. Neither overwrites the other: RGCT merges them into `(vanilla + 0.1) × 1.5`, in whatever order they load.

```java
// super-jump
.interceptReturn(ctx -> {
    if (ctx.self() instanceof Player) ctx.multiplyReturnValue(1.5f);
})
// sprint-jump
.interceptReturn(ctx -> {
    if (ctx.self() instanceof Player p && p.isSprinting()) ctx.addToReturnValue(0.1f);
})
```

Easy to check in game:

| installed | jump height |
|---|---|
| vanilla | 1.25 blocks |
| sprint-jump, sprinting | 1.84 |
| super-jump | 2.59 (over a 2-block wall, no fall damage) |
| both, sprinting | 3.79 (onto a 3-block wall; landing on flat ground costs half a heart) |

Only with both mods can you sprint-jump onto a 3-block wall.

### Compiling against Minecraft

The mods above compile directly against the Minecraft client. `build.sh` finds the newest 26.x client jar Prism has downloaded, and reads Prism's metadata for that version to put exactly its libraries on the class path (Minecraft's classes extend Brigadier, DataFixerUpper and friends, so javac needs them too). Jars left over from other instances, like an old Forge, stay out. Elsewhere: `MC_JAR=/path/to/client.jar MC_LIBS=/folder/with/that/versions/jars ./build.sh`.

## RGCT

```java
rgct.target("a.b.SomeClass")
    .method("name")                 // every overload
    .atHead(self -> ...)            // observe: before the first instruction
    .atReturn(self -> ...)          // observe: before every normal return
    .and()
    .method("name", "(IF)Z")        // one exact overload
    .interceptHead(ctx -> ...)      // read/change arguments, or cancel the method
    .interceptReturn(ctx -> ...)    // read/replace the return value
    .redirect(Foo::bar, Mine::bar)  // replace one call the method makes, for free
    .and()
    .raw(classTransform);           // raw ClassFile API: you're on your own
```

### Observing: `atHead` / `atReturn`

The hook gets `self`, the object the method was called on. It is `null` for static methods and at the head of a constructor, where `this` is not initialized yet. Observing is nearly free: one static call, no allocation.

### Intercepting: `interceptHead` / `interceptReturn`

The hook gets a `HookContext`. It can read the call, and ask for **effects**:

| | `interceptHead` | `interceptReturn` |
|---|---|---|
| read | `self()`, `arg(i)` | `self()`, `arg(i)`, `returnValue()` |
| set | `setArg(i, v)` | `setReturnValue(v)` |
| stack | `addToArg`, `multiplyArg`, `clampArg` | `addToReturnValue`, `multiplyReturnValue`, `clampReturnValue` |
| skip | `cancel()`, `cancel(value)` | |

```java
// (method names are illustrative)
.method("damage").interceptHead(ctx -> ctx.multiplyArg(0, 0.5))                 // half damage
.method("explode").interceptHead(ctx -> ctx.cancel())                           // no explosions
.method("getMaxHealth").interceptReturn(ctx -> ctx.addToReturnValue(20))        // +10 hearts
```

### Locals: `ctx.local(...)`

An intercept hook (`interceptHead`, `interceptReturn`, `interceptCall`) can read the method's local variables as they are at its spot, read only:

```java
rgct.target("net.minecraft.world.entity.player.Player")
    .method("actuallyHurt", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)V")
    .interceptReturn(ctx -> {
        float original = (float) ctx.local("originalDamage");   // by name: 26.x keeps them
        float absorbed = ctx.local(float.class, 1);             // by type and number: everywhere
        log(ctx.localNames());   // [level: ServerLevel, source: DamageSource, dmg: float, originalDamage: float, absorbedDamage: float]
    });
```

- **By name** (`local("originalDamage")`, a parameter's name too): from the method's local variable table, which 26.x ships with real names. Obfuscated versions name them `$$0`, `$$1`...
- **By type and number** (`local(float.class, 1)`, Mixin's `@Local(ordinal = 1)`): among the locals the method body declares (parameters aside) that are in scope, in the order it declares them, of exactly that type. `local(type)` when there's one. Types are translated when the mod is baked, so this works on 1.21.11 too.
- **Only what's in scope**: a variable of an `if` block exists inside it. Asking for one that isn't there says what is (`localNames()`, also handy to find the right one).
- **Free when unused**: RGCT reads the hook's code at startup, and only a site whose hooks call `ctx.local` captures anything. A hook that reads locals through a method of another class isn't seen: it gets an error saying so; call `ctx.local` in the hook, or in its own class.
- **Setting them** (`ctx.setLocal("before", 7)`, `setLocal(float.class, 1, 0f)`, Mixin's `LocalRef.set`): the method goes on with the new value once the hooks at that spot are done. Only the method body's own locals (arguments have `setArg`), at the head or a call: at a return they're about to vanish. A hook that sets locals is `[changes locals]` and counts as changing how the game plays.
- **In wraps too**: a wrapper's `original.here()` is where the call is made, with the same `local`, `localNames` and `setLocal`; `modifyArg` and `modifyResult` take `(value, here) -> ...` for the same. A wrapper's change of a local shows to the layers inside it and to the method after the call:

```java
.wrapVoid((Redirect.Do2<LivingEntity, Float>) LivingEntity::setHealth, (self, health, original) -> {
    float dealt = original.here().local(float.class, 0);       // originalDamage, where setHealth is called
    log(self + " loses " + dealt);
    original.call(self, health);
})
.modifyArg(Rgct.call((Redirect.Do2<LivingEntity, Float>) LivingEntity::setHealth), 0,
           (Float health, Here here) -> health + (float) here.local("absorbedDamage"))
```

- **The object and the arguments** (since 1.21): `here.self()` is the object whose method makes the call (not in a static method, nor in a constructor, where it may not be made yet), and `here.arg(n)` the method's own argument `n`, counted from 0. A wrapper otherwise sees only the call's values; Mixin's handlers have them as `this` and as extra parameters.

### Layers: many mods, one method

This is the part MiracleLoader exists for. Hooks don't change the game directly. **Every hook on a method sees the same snapshot**, the values as vanilla produced them, and only declares what it wants. Once all hooks have run, RGCT merges their effects by fixed rules and applies the result once:

1. **set** replaces the base value.
2. **addTo** amounts are summed onto it.
3. **multiply** factors are all multiplied in.
4. **clamp** ranges are intersected and applied last.
5. **cancel**: if any mod cancels, the method doesn't run.

So `result = clamp((base + Σ adds) × Π factors)`, and it never depends on which mod loaded first. Three mods that give ×2, ×1.5 and +0.1 to jump power always give `(v + 0.1) × 3`.

**Conflicts.** Adding and multiplying always stack. Setting is exclusive, so when several mods `set` the same value (or `cancel` with a value):

- if they set the same value, fine;
- otherwise the highest `priority` wins: `.method("motd").priority(10).interceptReturn(...)`;
- a tie with different values stops the game with an error naming every mod involved:

```
RgctConflictException: RGCT conflict at Player#motd()Ljava/lang/String;, return value (priority 0):
'clash-a' sets "A", 'clash-b' sets "B". Mods that set the same value must agree, or one of them
needs a higher priority
```

Crashing sounds harsh, but the alternative is one mod silently not working and nobody knowing why.

**Ties, settled** (since 1.45). A tie doesn't have to end there. The same rules settle it in RGCT's layers, in MiracleToolChain's Blessings and in Event Horizon's Penrose, in this order, whatever the load order:

1. **A weaker or a stronger word.** `ctx.suggestReturnValue(v)` is taken only if nobody sets it; `ctx.insistReturnValue(v)` wins a tie over plain sets (two insists that disagree still conflict). The same for arguments: `suggestArg`, `insistArg`.
2. **Yielding.** `rgct.yieldTo("other-mod")` in `transform()`: in a tie with that mod (here, in Blessings and in Penrose), its value stands. A mod that another depends on yields to it by itself: the dependent goes after it.
3. **A merge.** `ctx.setReturnValue(4f, Ties.Merge.MAX)`: when every set in the tie gives the same merge, the values fold: a number's `MAX`, `MIN` or `MEAN`, a flag's `ANY` or `ALL`, a list's `UNION`, damage's `HURT` (as the game takes two blows inside the invulnerability frames: the bigger one), or `DICE`. A Penrose value's owner picks one for it (`Penrose.number(id, 1).merge(Ties.Merge.MAX)`); the library picks one for each Blessing, neutral: `HURT` for fall damage and damage taken, `DICE` for jump power and movement speed.

   **The dice.** `DICE` picks one of the values by the start's seed and the tie itself (where it is, and the values), never by who said which or the load order: the same seed, the same pick, in any order. The seed is in the log, and `-Dmiracle.ties.seed=<number>` plays a start again. A mod that would rather not decide at all says `rgct.diceOnTies()`, as Mixin leaves its order to chance, but out loud: a tie nothing else settles is rolled for instead of stopping the game, when every mod in it asked for dice (a mod that didn't still gets the conflict, and two insists still conflict). The player's pick still comes first.
4. **The player.** A tie nothing settles is written to `config/miracle/ties.toml`, with every value, and the game stops as before, saying where to choose. Writing the winner's mod id in its `pick` settles it from the next start on:

```toml
# net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value
#   'clash-a' sets "A"
#   'clash-b' sets "B"
# Pick one of: "clash-a", "clash-b"
tie-1 = "net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value | clash-a, clash-b"
pick-1 = "clash-b"
```

Whatever settles a tie says so, once, so the mod that lost knows why: `[Miracle] Ties: ...: settled by yield: 'clash-a' yields to 'clash-b': 'clash-b''s "B" stands.` (and in Event Horizon's `/horizon ties`). With nothing of this declared, a tie is the conflict above.

**Checked before the game starts.** RGCT reads each hook's bytecode at startup (following calls into helper methods of the same class) to see which effects it can produce. The startup report shows it next to every hook, and possible conflicts are flagged before a single block is rendered:

```
[Miracle]   net.minecraft.world.entity.LivingEntity
[Miracle]     getJumpPower()F   intercept@RETURN  <- sprint-jump  [modifies return]
[Miracle]     getJumpPower()F   intercept@RETURN  <- super-jump  [modifies return]
[Miracle/WARN] RGCT: mods 'clash-a', 'clash-b' may all set its return value (...#motd) at priority 0.
               Fine while they agree; if they ever don't, the game stops with a conflict error.
```

It's a warning, not an error, because hooks usually set things conditionally (only for players, only while sprinting...) and two mods may never actually disagree.

Details:

- Primitives travel boxed: an `int` argument is an `Integer`, a `float` return is a `Float`. Plain Java casts unbox them: `(float) ctx.returnValue()`.
- `set` needs exactly the right type, and a wrong one (a `Double` where the game wants a `float`) fails right away with an error that names the method, the expected type and your mod. The stacking effects take any `Number`; integral results are rounded to the nearest value.
- Interception boxes the arguments into an `Object[]` on every call; the JIT usually makes all of it disappear (see *What a hook costs* below). Where it can't (a hook that keeps the context, or effects too many to merge simply), a redirect is the cheaper tool.
- **Constructors** (since 1.6): `interceptHead` on `"<init>"` runs before `super(...)`. `self()` is null there (the object isn't made yet), the arguments can be changed, and `cancel()` throws: an object can't be left half made. `interceptReturn` on a constructor sees the finished object. Raw transforms are outside the layer system entirely.

### Direct calls

Every patched spot in a game method is an `invokedynamic` site. The first time it runs, RGCT binds it for good to the hook it calls: an observing hook's `run`, or, for a method with a single intercepting hook, that hook with no loop and no lookup around it. The JIT then sees the hook as a constant and inlines it into the game method, as if it had been written there; a hook that only reads leaves nothing behind but the check it makes. Methods with several hooks get a chain of them bound, each hook a constant of its own (since 1.6; before, a loop the JIT couldn't see through). Hooks that only look (most of them) skip the layer merging entirely.

**What a hook costs** (since 1.6). The context remembers the commonest effects without a list: one `set` or `cancel`, and additions and factors for one argument or the return value. Merging those is a few lines of arithmetic, so the JIT can inline the whole thing and the context, the arguments array and their boxes never exist. On a method called 20 million times in a loop (JDK 25, one core):

| hook | 1.5 | 1.6 |
|---|---|---|
| reads only (`interceptReturn`) | 1.2 ns, 0 B | 1.2 ns, 0 B |
| `multiplyReturnValue` | 35 ns, 176 B | 1.2 ns, 0 B |
| `addToArg` (4 arguments) | 84 ns, 360 B | 2.8 ns, 0 B |
| `setReturnValue` / `cancel(value)` | 185 ns, 1 KB | 1.2 ns, 0 B |
| two hooks on one method | 31-53 ns, 104-208 B | 1.2-2.8 ns, 0 B |

The bare method costs the same 1.2 ns. More than that (two `set`s, a `clamp`, effects on several arguments) goes the full way, with the same rules and the same results: priorities and conflicts are worked out only when there is something to work out.

| patched method (100 million calls, JDK 25) | 0.4 | 0.5 |
|---|---|---|
| observed (`atHead`) | 5.4 ns | 4.3 ns |
| one hook that reads (`interceptHead`, maybe cancels) | 103 ns | 3.7 ns |
| one hook that multiplies the return value | 100 ns | 34 ns |
| two hooks that multiply it | 145 ns | 57 ns |

`-Dmiracle.directCalls=false` patches the old way (a static call with an id per spot), for comparison or suspicion; the results are the same either way, and the test suite checks both.

### Transubstantiation: `redirect`

Sometimes the method is fine and one call inside it isn't. `redirect` replaces a call that a method makes, at the spot where it makes it, and nowhere else:

```java
rgct.target("net.minecraft.client.renderer.LevelRenderer")
    .method("extractSectionDrawGroups")
    .redirect(ChunkSectionLayer::values, Layers::cached);   // no array clone per section per frame
```

- **Both sides have the same shape**, so the compiler checks that the replacement takes and returns exactly what the call did. For an instance method the object comes first: `Player::getName` is replaced by something taking a `Player` and returning a `String`. `redirectVoid` is the same for calls that return nothing. Up to nine values, the object included (a wrap of a call of more takes them in one array: `wrapMany`, since 1.43). An overloaded method is picked by the replacement's types: `.redirectVoid(PrintStream::print, (PrintStream out, String s) -> ...)`.
- **Wider is fine.** The replacement may take wider types than the call passes, and may return `Object`, which is cast back where the game uses it. That's how a mod names game classes that moved or don't exist in every version it supports: as `Object`. If the call is overloaded too, say which one with a type witness: `.<PrintStream, String>redirectVoid(PrintStream::println, Mine::shout)`.
- **Free.** The call becomes an `invokedynamic` site bound once, for good, to the replacement itself: no context, no boxing, no array. A static method (or a lambda that captures nothing) is called with its own types, and the JIT inlines it as if the game had called it.
- **The call can be a lambda** that makes exactly one call (`p -> p.getName()`), for when `Foo::bar` would be ambiguous.
- **Calls Java won't let you write** (since 1.6): a private, package-private or protected method, or a `super` call, is named by strings, like a target:

  ```java
  .method("updateTitle")
  .redirect(Rgct.call("net.minecraft.client.Minecraft", "createTitle", "()Ljava/lang/String;"), MyMod::title)
  .and()
  .method("updateIsUnderwater")      // in LocalPlayer: super.updateIsUnderwater()
  .redirect(Rgct.superCall("net.minecraft.world.entity.player.Player", "updateIsUnderwater", "()Z"), MyMod::dry)
  ```

  The descriptor is required, and the strings are translated for obfuscated versions like a target's, so keep them constants. The class must have the method, declared or inherited; a misnamed one matches nothing and the startup log says so. The compiler can't check a replacement against strings: it takes the receiver first (for an instance method), then the call's arguments. One that doesn't fit stops the game on the first call, saying what it takes and what the call passes. A replacement can't make the private or super call itself; redirecting one replaces it.
- **Inherited methods too** (since 1.5.2): javac writes `ServerLevel::getBlockRandomPos` down as `Level.getBlockRandomPos`, the class that declares it, while the game's call names `ServerLevel`. A call naming a subclass, a subinterface or an implementing class is the same method, and matches. (Before 1.5.2 it didn't, and was warned about as a call the method never makes.)
- **A `new` too** (since 1.5.0): `.redirect(Point::new, Points::of)` hands every `new Point(x, y)` in the method to a factory with the same arguments, which may return a shared or a recycled object, or a subclass. Constructor calls without a `new` (`super(...)`, `this(...)`) are never touched.
- **Safe in `transform()`**: naming `Player::getName` doesn't load `Player`. As a mod class loads, RGCT relinks its redirect lambdas so that they are written down by name and only looked up when the game first makes the call.
- **One mod per call.** Effects merge; replacements can't. Two mods redirecting the same call in the same method stop the game with an error naming both. Redirecting different calls in the same method, or hooking a method whose calls are redirected, is fine.
- A call the method never makes (a different game version, most likely) is warned about, like a missing method. Baking translates the names: a redirect of `Player::getName` becomes one of `o.a::c` on 1.21.11.

### Wrapping: `wrap`, `modifyArg`, `modifyResult`

`redirect` is one mod per call: two replacements can't both win. Often a mod doesn't want to replace a call, only to stand around it: double what it returns, skip it sometimes, nudge one argument. `wrap` does that, and wraps stack, so every mod gets its turn:

```java
rgct.target("net.minecraft.world.entity.LivingEntity")
    .method("jumpFromGround", "()V")
    .wrap(Rgct.call("net.minecraft.world.entity.LivingEntity", "getJumpPower", "()F"),     // protected: by strings
          (LivingEntity self, Redirect.Call1<LivingEntity, Float> original) -> original.call(self) * 1.5f)
    .wrapVoid((Redirect.Do4<Entity, Double, Double, Double>) Entity::setDeltaMovement,
              (self, x, y, z, original) -> { if (!frozen(self)) original.call(self, x, y, z); })
    .modifyArg(Rgct.call((Redirect.Do4<Entity, Double, Double, Double>) Entity::setDeltaMovement), 1, (Double dy) -> dy + 0.1)
    .modifyResult(Rgct.call(Entity::isSprinting), (Boolean sprinting) -> sprinting && !tired());
```

- **The wrapper gets the call's values and the call itself**, `original`, to make once, never, or with other values. The shapes match the call's like a redirect's, so the compiler checks the wrapper and an implicit lambda gets its types from the call. `wrapVoid` for calls that return nothing; skipping `original` there is what Mixin calls `@WrapWithCondition`.
- **They stack.** Every mod's wrapper of one call runs, each around the next, the first in load order outermost: it sees the arguments first and the result last. A wrap of a redirected call goes around the replacement.
- **One time of a call: `encore`.** `Rgct.call(...).encore(1)` is the call's second time in the method, for `wrap`, `modifyArg`, `modifyResult`, `redirect` (two mods can then redirect different times of one call) and the hooks at a call. French, and counted like a concert: `encore(0)` is the performance itself, `encore(1)` the first encore. Mixin's `ordinal` counts the same way and just doesn't say so. Fields take it too: `Rgct.harvest(...).encore(1)`.
- **`modifyArg` and `modifyResult`** change one argument (counted from 0, without the receiver) or what the call returned, and layer like wraps. They're plain filters: no `original`, nothing made but the boxing of a primitive.
- **Named like any call**: a method reference, `Rgct.call(...)` with a cast for an overloaded one, strings with a descriptor for a private method, `Rgct.superCall` for a super call (give the lambda's types then: the compiler can't check strings). A `new` can't be wrapped: redirect it.
- **The cost**: the values reach `original` boxed, which escape analysis usually takes back out, and each layer is bound once, as a constant the JIT inlines through. For no cost at all, one mod can `redirect`.
- **Checked at startup**: wrapping a void call with `wrap` (or the other way round), or changing an argument the call doesn't have, stops the game saying why; a wrapper whose `original` is the wrong shape stops it the first time the call is made. A call the method never makes is warned about. In the report and `miracle.lock`: `main  wrap  <- my-mod  [...Player.getJumpPower()F]`, `modifyArg 1`, `modifyResult`.

**More than calls are calls** (since 1.24). Whatever takes a call takes these too:

- **A `new`**: `Foo::new`, or `Rgct.construct("pkg.Foo", "(I)V")` by strings, acts as a call that takes the constructor's arguments and returns the object. Wrap it, change an argument, change the object made; redirecting one was there since 1.6.
- **A constant** in the code: `Rgct.constant(0.42f)` (an `int`, `long`, `float`, `double` or `String`) acts as a static call that returns it, wherever the method loads it (`iconst_1`, `bipush`, `ldc` alike); `encore` picks one of several. Mixin's `@ModifyConstant`.

- **A comparison** (since 1.29): `Rgct.compare("!=", "Ljava/lang/Object;")`, `Rgct.compare("<", "I")`, `Rgct.compareToZero(">")`, `Rgct.compareToNull("==")` name the comparisons the code jumps on, as a call giving the comparison's value as the source writes it (javac jumps on the opposite; either matches): `modifyResult` changes the outcome, `wrap` gets the values. Not for longs, floats and doubles yet.
- **A store to a local** (since 1.25): `Rgct.store("total", "I")` is a call that takes the value being stored, named by the local's name in the method's table: `interceptCall` before it, `interceptAfterCall` right after, where the local already holds it (`ctx.local("total")`). For hooks only.
- **A lambda made** (since 1.25): `Rgct.lambda("pkg.Foo", "canHit", "(Lpkg/Entity;)Z")`, a `this::canHit` or a lambda whose body is that method, is a call that returns the function made: `modifyResult` changes it.

```java
.modifyResult(Rgct.constant(0.42f), (Float jump) -> jump * 2)
.wrap(Player::new, (String name, Redirect.Call1<String, Player> original) -> original.call(name + "!"))
```

**Compiled in: `replaceBody`, `wrapCompiled`** (since 1.41). For code that lives in a graft (a method of an interface the class gets), RGCT can put a plain call where a hook would go, with no dispatcher in between. The JIT inlines it like the game's own code. This is how OPWGB runs Mixin's `@Overwrite` and `@Redirect`, and what makes Lithium run as fast as on Fabric:

```java
rgct.target("net.minecraft.world.entity.player.Player").graft(Body.class)
    .method("getJumpPower", "()F")
    .replaceBody("my.mod.Body", "mymod$jumpPower", "()F", true)        // the body is now this.mymod$jumpPower()
    .and()
    .method("heal", "(I)I")
    .wrapCompiled(Rgct.call((Redirect.Call2<Integer, Integer, Integer>) Math::min), fallback,
                  "my.mod.Body", "mymod$min", "(III)I", true);          // Math.min(a, b) is now this.mymod$min(a, b, amount)
```

- **`replaceBody`**: the method's body becomes one call, with the method's arguments, on the object or static. Other mods' hooks on the method go around the new body, as Mixin injects into an overwritten method. Two bodies for one method are a conflict, unless one has a higher `priority`.
- **`wrapCompiled`**: a method call replaced by another, taking the call's values (receiver first) and then as many of the method's own arguments as it asks for, like a `@Redirect`. This applies where it's the call's only layer. Where other mods wrap the same call too, `fallback` (an ordinary wrapper) takes its place in the chain. A `new`, a field, a constant and the other calls-that-aren't stay wrapped.

**The whole method: `wrapMethod`** (since 1.24). A wrapper around everything the method does, its body as `original`, with whatever other mods did inside it. Mixin's `@WrapMethod`, MixinExtras' really.

```java
rgct.target("net.minecraft.world.entity.LivingEntity").method("getJumpPower", "()F")
    .wrapMethod((LivingEntity self, Redirect.Call1<LivingEntity, Float> original) -> original.call(self) * 2);
```

- The wrapper gets the method's values, its object first unless it's static, and `original`, to call once, never, or many times; `wrapMethodVoid` for a method that returns nothing. Several mods' wrappers nest, the first in load order outermost.
- The body moves into a private static method of its own (`rgct$wrapped$<name>`), and the method calls it through the wrappers. Every other hook of the method, any mod's, is inside: that's what `original` runs.
- One method, so its descriptor is required. A constructor can't be wrapped whole: its body can't leave it.

### At a call: `atCall` / `afterCall` / `interceptCall`

`atHead` and `atReturn` are the method's two ends. Often the moment that matters is in the middle: right before the game asks for the jump power, right after it sets the speed. Name the call, like a redirect's, and the hook runs there:

```java
rgct.target("net.minecraft.world.entity.LivingEntity")
    .method("jumpFromGround", "()V")
    .atCall(Rgct.call("net.minecraft.world.entity.LivingEntity", "getJumpPower", "()F"),  // protected: by strings
            self -> ...)                                                   // before every such call
    .afterCall(Rgct.call((Redirect.Do4<Entity, Double, Double, Double>) Entity::setDeltaMovement),
               self -> ...)                                                // after it has returned
    .interceptCall(Rgct.call(Entity::isSprinting), ctx -> {                // may cancel the method there
        if (holdsFeather(ctx.self())) ctx.cancel();
    })
    .interceptAfterCall(Rgct.call(Entity::hasImpulse), ctx -> ...);        // the same, once the call has returned
```

- **The call is named as for `redirect`**, through `Rgct.call(...)`: a method reference (`Player::getName`), one with a cast to its shape when it's overloaded (`(Redirect.Do2<PrintStream, String>) PrintStream::println`), or strings with a descriptor for what Java won't let you write. Inherited calls match as for redirect. A `new` can't be hooked: redirect it. `Rgct.superCall` works too.
- **Every such call, or one.** `atCall(call, 1, hook)` (or `atCall(call.encore(1), hook)`) is the second such call only, counting from 0 in the method's order. A method that makes the call fewer times (another game version, most likely) is warned about, like a missing method.
- **`atCall` and `afterCall` observe.** `interceptCall` (before the call) and `interceptAfterCall` (after it, since 1.22) are `interceptHead` in the middle: the hook sees the method's arguments as they are by then and may change them (from there on: the call's own are already made), and may cancel the method at that spot, with a value if it returns one. Several mods' intercepts at one call merge as at the head.
- In a constructor `self` is null: the object isn't made until `super(...)` returns, and a hook may come before.
- **In the report and `miracle.lock`** like any hook, with where: `@CALL net.minecraft.world.entity.player.Player.getScore()I #1 <- my-mod`.

### Fields: `Rgct.harvest` and `Rgct.sow`

In Mixin, touching a field means `@At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;noJumpDelay:I", opcode = Opcodes.PUTFIELD)`. Here we're farmers: you **harvest** a field (read it) and **sow** it (write it):

```java
rgct.target("net.minecraft.world.entity.LivingEntity")
    .method("aiStep", "()V")
    .wrapVoid(Rgct.sow("net.minecraft.world.entity.LivingEntity", "noJumpDelay", "I"),
              (LivingEntity e, Integer delay, Redirect.Do2<LivingEntity, Integer> original) -> {
                  if (!bunnyHops(e)) original.call(e, delay);     // not called: a scarecrow, nothing grows
              })
    .modifyResult(Rgct.harvest("net.minecraft.world.entity.LivingEntity", "noJumpDelay", "I"), (Integer d) -> d / 2);
```

- **A read acts as a call `T get(owner)`, a write as `void put(owner, T)`** (no owner for a static field), so they go wherever a call goes: `modifyResult` changes what's harvested, `modifyArg(sow, 0, ...)` what's sown, `wrap`/`wrapVoid` get the access as `original`, `redirect` replaces it, `atCall`/`afterCall`/`interceptCall` hook right at it, with an nth, and locals work there too.
- **Named by strings**: the class, the field, its type as a descriptor (`"I"`, `"Lnet/minecraft/world/phys/Vec3;"`). Reads and writes through a subclass match too. Baked like calls: on 1.21.11, `noJumpDelay` is `cx`.
- **In the report**: `modifyResult  <- my-mod  [harvest net.minecraft.world.entity.LivingEntity.noJumpDelay:I]`.
- **An element of an array field: `.element()`** (since 1.21). `Rgct.harvest(owner, "propertyValues", "[Ljava/lang/Comparable;").element()` is the `[i]` in `this.propertyValues[i]`: the element read right after the field. It acts as a call `T get(T[] array, int index)`, no receiver, so a `wrap` gets the array, the index and the read as `original` (and the object as `original.here().self()`). Mixin's `@At(value = "FIELD", args = "array=get")`, which FerriteCore needs. The element read is the first one after the field's: the field's own, unless the index is itself read from an array.

### Grafts: `graft`

Hooks change what a game class does. Sometimes a mod needs the class to *have* something: a count, an owner, a cooldown of its own, kept in the object itself instead of a map on the side. `graft` makes a game class implement an interface of the mod's:

```java
public interface Counted {                 // examples/jump-counter
    int jump_counter$jumps();              // a getter and a setter of one name: a field of the class
    void jump_counter$jumps(int value);

    default int jump_counter$jump() {      // logic: default methods, as they are
        jump_counter$jumps(jump_counter$jumps() + 1);
        return jump_counter$jumps();
    }
}

rgct.target("net.minecraft.server.level.ServerPlayer")
    .graft(Counted.class)
    .method("jumpFromGround", "()V")
    .atHead(self -> show((ServerPlayer) self, ((Counted) self).jump_counter$jump()));
```

- **Abstract methods are fields.** `T name()` is a getter, `void name(T)` a setter; each name becomes one private field of the class, of that type, which they read and write. Either may come alone. Fields start at 0, `false` or `null`.
- **Default methods come along** as they are, and the game class's subclasses get it all: a graft on `LivingEntity` is on every mob and player.
- **Named after the mod, strictly.** Every abstract method starts with the mod's id and a `$` (dashes become underscores: `jump-counter` is `jump_counter$`). That's checked, not advised: two mods can't meet, and nor can a mod and the game. Anything abstract that isn't a getter or a setter, a getter and setter of one name with two types, or a graft that extends other interfaces is refused at startup, saying why.
- **Safe in `transform()`**: the interface is read from its class file, so the game types it names aren't loaded.
- **In the report and `miracle.lock`** like any patch (`<graft> graft <- jump-counter [+ Counted: jumps int]`). The same interface grafted twice onto one class, or one name in two grafts of a mod, stops the game; a default method the class already has is warned about (the class's wins, as Java has it). A graft changes no rule of the game, so it doesn't count toward "mods that change how you play".
- On obfuscated versions the mod's interface is baked with the mod, so the types in it are translated like everything else.
- **As it is: `graftAsIs`** (since 1.21), for interfaces a mod didn't write for MiracleLoader (OPWGB's translations): no `<mod id>$` rule, and it may extend other interfaces, whose methods the graft's defaults or the class must have (missing ones are warned about, unless a superclass has them, grafted or not).
- **Where a field starts: `@AbOvo`**, Latin for "from the egg". Without it a graft's field starts at 0, false or null, as Java's do; with it, at what a default method of the graft returns, the egg:

```java
@AbOvo("jump_counter$jumps")
default int jump_counter$firstJumps() { return 3; }
```

  The egg hatches the first time the field is read (unless something set it first): no constructor of the game's is touched. Mixin copies a field's initializer into every constructor instead. The report says `jumps int (ab ovo)`.
- **A field's own name: `@Nomen`** (since 1.23). The field is named as its accessors; code that finds it by reflection (`getDeclaredField`) may want another name, a Mixin field's name, say. `@Nomen("jump_counter$jumps")` on the getter or setter names it so, and makes it public, so reflection reaches it without `setAccessible`. A name the class already has stays out: the field keeps its accessors' name, with a warning. OPWGB names each translated mixin's field after the mixin's own field.

### Limbs: `@Limb`, a graft's reach into the class

Sometimes the class already has what the mod needs, behind `private`: the jump delay, a method nobody outside may call. Mixin's answer is `@Shadow`, a game of Russian roulette: whether the field is still there you find out when the game is already running. MiracleLoader's answer is a limb, an arm stretched into the class's private fields. The class sees it, and so does everyone else:

```java
public interface Jumpy {
    @Limb(field = "net.minecraft.world.entity.LivingEntity#noJumpDelay")
    int my_mod$jumpDelay();
    @Limb(field = "net.minecraft.world.entity.LivingEntity#noJumpDelay")
    void my_mod$jumpDelay(int ticks);

    @Limb(method = "net.minecraft.world.entity.LivingEntity#jumpOutOfFluid")
    void my_mod$swimUp(double speed);
}

rgct.target("net.minecraft.world.entity.LivingEntity").graft(Jumpy.class);
// in any hook: ((Jumpy) self).my_mod$jumpDelay(0)   // bunny hop
```

- **A limb is a graft's method** that makes no field of its own: a getter or setter reads or writes the class's field, a method limb calls the class's method (an override wins, as in Java). Private, protected and static ones too: a static one is reached through any object of the class.
- **Written `"<class>#<member>"`**, the class being the one the graft goes on, which must declare the member itself. The field's type is the accessor's, exactly; a method's parameters and return type are the limb's own. Named after the mod, like every method of a graft.
- **No limbo.** `miracle bake` checks every limb against every version it targets, like any reference, and on obfuscated ones translates it (`noJumpDelay` is `cx` on 1.21.11). At run time, a limb that reaches for something the class doesn't have (or a setter of a final field) is reported by name when the class loads: a dead limb, which throws `NoSuchFieldError` or `NoSuchMethodError` if anyone pulls it, saying whose and why.
- **Named like one of the class's public methods** (an accessor `getXSize` and the class's own `getXSize()`): the class answers it itself, as under Mixin (since 1.21).
- **In the report and `miracle.lock`**: `[+ Jumpy: limb noJumpDelay int, limb jumpOutOfFluid(D)V]`, `graft [...Jumpy: 0 field(s), 2 limb(s)]`. Fields and limbs can share a graft.
- **A final field: `@Henshin`.** Japanese 変身, "transform!", as heroes shout it: on a limb's setter of a `final` field, the field loads without `final` and the limb sets it. Mixin's `@Mutable`. The report says `limb defaultFlySpeed float (henshin!)`, the lock `henshin`. A `static final` constant the game was compiled with (a number, a string) is already copied into its code: setting the field doesn't change those copies.

**Super limbs** (since 1.24): `@Limb(superMethod = "pkg.Foo#name")` calls the method as `super.name(...)` in the class would, past the class's own override: what a mixin's `super` calls become under OPWGB. Checked when it's called, not when the class loads.

### Sesame: opening the game's doors

A limb reaches one member for one mod's graft. Sometimes the mod's own code needs the door open: a private class to name, a method to call from anywhere, a `final` field to set. Ali Baba's words, said as the class loads (since 1.22):

```java
rgct.target("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase$Cache")
    .sesame(Rgct.Sesame.ACCESSIBLE)                          // the class: public
    .sesame(Rgct.Sesame.ACCESSIBLE, "faceSturdy")              // a private field: public
    .sesame(Rgct.Sesame.MUTABLE, "collisionShape")             // a final one: not final
    .sesame(Rgct.Sesame.ACCESSIBLE, "getFaceSupportIndex",     // a private method: public
            "(Lnet/minecraft/core/Direction;Lnet/minecraft/world/level/block/SupportType;)I");
```

- **What Fabric's access wideners do**, and OPWGB turns them into exactly this. `ACCESSIBLE` makes it public (a private instance method becomes `final` too, so calls to it stay what they were); `EXTENDABLE` takes `final` away and makes a method at least `protected`; `MUTABLE`, for fields only, takes `final` away.
- **No limbo here either**: a member the class doesn't have is warned about when it loads, naming the mod. The report says `<sesame>  opens  <- my-mod  [accessible field faceSturdy]`, `miracle.lock` pins it.
- Opening is for code compiled against the opened game (or reaching it reflectively); a `static final` constant the game was compiled with stays copied into its code.

An interface can be added to a game class the same way, by name, as it loads (since 1.23): `rgct.target("net.minecraft.world.entity.Entity").implement("my.mod.Talks")`. The class doesn't need to have its methods (they're the interface's defaults, or nobody calls them), and naming it by string loads nothing early. It's what a mixin's `implements` of a game interface and an access widener's `inject-interface` become, and how Embroidery puts Fabric API's interfaces on the game's classes. `miracle.lock` pins `<class> sesame [implements <interface>]`.

### General

- If a hook throws, the exception keeps its type, but gets a note attached saying which mod is to blame.
- If a target method doesn't exist, RGCT warns you. The mod was most likely built for another game version.

### The one rule

**Don't touch game classes inside `transform()`.** Patches are still being collected at that point, so the class would load unpatched. The loader catches this and refuses to start, naming the mod. An honest crash right away beats a patch that silently didn't apply half an hour into a session.

That goes for the mod's main class itself, as Java loads it: to check its code, Java loads the classes it has to compare. A `new MyBlock(...)` returned as a `Block` there loads `Block` (and what it extends) before any patch is in. Make such things in a class of their own, as `examples/hallelujah` does (`Made`); since 1.24 the refusal says who loaded the class, and when.

Since 1.40 a game class loaded early that nobody patches is no longer let pass in silence: the loader starts, and the log says who loaded which (`<mod> loaded 3 of the game's classes before the patches were in (...)`), as information since 1.44, since nothing is lost: only a patch on such a class stops the start. Miracle's own libraries load none.

## Machina Temporis: old calls on a new Java

(Boring name: TimeMachine.) Every game runs on Java 25 here, 1.18.2 as much as 26.3. Old bytecode runs as it is; what breaks is the odd JDK call a new Java took away or denies. So instead of an old JVM, the old call is written out with what Java has now: a macro of new calls. Since 1.8.

### Macros: `everywhere`

A redirect for every method of every class in some packages, libraries included:

```java
rgct.everywhere("com.example.oldlib.")
    .redirectVoid(Thread::stop, Thread::interrupt);   // Thread.stop() throws since Java 20
```

The same shapes as `redirect`: method references, lambdas, `Rgct.call(...)` for what Java won't let you name, and the same cost (an `invokedynamic` site bound to the replacement, inlined like the call it replaced). Kept plain, so it stays cheap over thousands of classes:

- **The packages are named**, as prefixes of binary names (a whole class name works too). There's no "everything", and `java.`, `jdk.`, `sun.` and the loader can't be named: they never pass through RGCT.
- **The call exactly as written**: a call spelled on `Thread` itself, not on a subclass.
- **A class whose constant pool never names the call is left as it is**, so a macro costs one look at each class's pool in its packages, and nothing for the rest.
- **The class the replacement is written in is left alone** (with its nested classes), so the replacement can still make the original call, the way a backport usually wants to.
- **A redirect for one method wins** over a macro there. Two mods' macros for the same call in overlapping packages stop the game before it starts, naming both.
- Classes older than Java 7 are left alone with a warning: they can't hold the rewritten call.

The startup report lists macros (`RGCT: 41 macro(s) (Machina Temporis)`, dozens of calls on one class as one line), and the log says when a mod's macros first rewrite something.

### The first anachronism: `Unsafe` → `java.lang.foreign`

Every Minecraft up to 26.2 ships an LWJGL whose `MemoryUtil` reads and writes memory through `sun.misc.Unsafe`: 107 calls in 1.21.11's, 140 in 26.2's. Java 25 only warns about it; with `--sun-misc-unsafe-memory-access=deny` (the default some day) LWJGL dies in its static initializer and so does the game. When this Java denies it (or with `-Dmiracle.temporis.unsafe=on`), the loader installs macros of its own, as `machina-temporis`, over `org.lwjgl.`: 40 of Unsafe's memory methods, each written out with the new memory API.

- An address goes through one segment over all of memory, unaligned and in the platform's byte order, as `Unsafe` did; a primitive array through a segment over the array.
- Fields of other objects (LWJGL builds a `ByteBuffer` around an address by writing its fields) go through method handles. The new API can't see an object's real layout, so each class gets a layout made up here, `objectFieldOffset` answers in it, and LWJGL's way of finding offsets, reading one after another until a known value turns up, finds them in it too.
- Netty, which also likes Unsafe, has a switch to do without it: `io.netty.noUnsafe` is set for it.
- It needs two JVM flags, `--enable-native-access=ALL-UNNAMED` and `--add-opens=java.base/java.nio=ALL-UNNAMED`. `Resurrection` adds them to every relaunch, and on Java 25 or newer, finding Unsafe (or native access) denied and the flags missing, resurrects the game in the same Java with them; `pray` passes them too. Started any other way without them, the game stops before it begins, saying which to add.

Checked on real clients, 1.18.2 and 1.21.11, with Unsafe's memory access denied: from the title screen into a world, commands and all. Measured: the hot path (a read and a write at an address, what `memGetInt` and friends do) costs the same as Unsafe's once the JIT is warm, 2.2 ns per pair in a loop either way; building a buffer around an address (`memByteBuffer`) takes 21 ns instead of 8.5. In a game standing in a world, the stand-in never showed up in the profiler (JFR, 60 s, not one sample).

### Writing your own backport

The loader goes back to 1.18.2 and stops there (see Known limits). Older versions, other libraries, other JDK calls: a backport is a mod, and the tools are the ones above.

1. Run the game on Java 25 and read the first stack trace: it names the call and the class making it. `miracle zandatsu` on a library jar lists what it reaches for.
2. Write the replacement with what Java has now, taking the receiver first for an instance method, as for any redirect. Keep it in a class of its own: that class is left alone, so it may still make the old call when it can.
3. `rgct.everywhere("<the library's packages>").redirect(<the old call>, <the replacement>)` in the mod's `transform()`.
4. Try it with the new Java's strictest settings (`miracle pray client --version <v> --jvm --sun-misc-unsafe-memory-access=deny`), then without.

A library that has its own way of doing without (Netty's `io.netty.noUnsafe`) is better asked than rewritten: a system property set in `transform()` is in time for anything the game loads.

### Apocrypha: what Java took away, as a library

(Boring name: Legacy.) Macros fix a call. Sometimes Java took away a whole API: Java 11 dropped JAXB (`java.xml.bind`), CORBA (`java.corba`), JAX-WS (`java.xml.ws`), `javax.activation`, `javax.annotation`; Nashorn went in 15. Old code still calls them, and on today's Java the class just isn't there (`NoClassDefFoundError: javax/xml/bind/DatatypeConverter`). There's nothing to redirect: the API comes back whole, as a library mod, in its old package, and old code calls it without knowing anything happened.

This works because a package no module of today's JDK has is free for a mod to define. The loader asks the JDK first for anything under `javax.`, `jdk.`, `sun.` and `com.sun.`, so a book can never shadow what Java still has; only what's gone comes from it. Under `java.` this can't work (the JVM defines those only itself): for those, macros.

`apocrypha/bind` is the example, small on purpose: JAXB's `javax.xml.bind.DatatypeConverter` (old mods and the libraries they bundled called it for base64 and hex), written again with `Base64`, `HexFormat` and `javax.xml.datatype`, which Java kept. One class, one `miracle.mod.toml`:

```toml
id = "apocrypha-bind"
name = "Apocrypha: The Book of Binding"
version = "0.1.0"
library = true
```

```java
package javax.xml.bind;                 // the old package, as it was

public final class DatatypeConverter {
    public static String printBase64Binary(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }
    public static byte[] parseBase64Binary(String text) {
        return Base64.getMimeDecoder().decode(text);   // lenient, as JAXB was
    }
    // ... the rest of the class, the same way
}
```

A mod that needs it says so (`depends = ["apocrypha-bind>=0.1"]`), and without it the game stops before it starts, saying which book is missing, instead of crashing half an hour in. `tests/old-bind-mod` is such a mod.

How to write a book of your own:

1. Find what's missing: the `NoClassDefFoundError` names the class, `miracle zandatsu <jar>` lists everything a jar reaches for.
2. Small: write it yourself, in the old package, with what Java has now, only as much as old code really calls (`DatatypeConverter` is 50 methods, mods called four).
3. Big (CORBA's ORB, JAX-WS, Nashorn): don't write it, wrap it. Every one of them lives on outside the JDK (GlassFish's ORB, the Jakarta reference implementations, standalone Nashorn): put that jar's classes, under their own license and with their notices, into a library mod and you have a book. MiracleLoader doesn't ship those; whoever needs one makes it.
4. `library = true`, an id that starts with `apocrypha-` (so a missing one is named as a book), and `depends` on it from the mod that needs it.

Honestly: mods for 1.18.2 and newer were made for Java 17 and need none of this. It's here for old libraries a backport drags along, and for anyone going below the floor.

## OSHI: Old School Hook Integration

Two things for people who still remember `ClassNode`s and mapping files.

### Bring your own tools: `rawBytes`

```java
rgct.target("net.minecraft.world.entity.player.Player").rawBytes(bytes -> {
    ClassNode node = new ClassNode();          // your ASM, shaded into your mod
    new ClassReader(bytes).accept(node, 0);
    // ... the monstrous tree surgery of your dreams ...
    ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
    node.accept(w);
    return w.toByteArray();
});
```

The loader stays dependency-free: whatever library you use, you bring it. `rawBytes` runs after every other patch on the class, is outside the layer system, and the startup report and log say who did it. Your library must read Java 25 class files (ASM 9.8+). A Mixin bridge would be a mod of its own built on this.

### Reversed mapping: one source, many versions

Minecraft 1.21.11 and older ship with scrambled names: `LivingEntity` is `chl`, `getJumpPower()` is `fF`, and short names get reused across overloads (`a`, `a`, `a`...). Other loaders translate the whole game to stable names at every launch. MiracleLoader does the opposite: **the mod is translated once, at build time, for every version you target**, and the loader just picks the right variant. Nothing is remapped at runtime.

You write and compile against readable names (an unobfuscated 26.x jar). Then:

```bash
tools/fetch-dictionary.sh 1.21.11   # Mojang's client jar + official mappings, into ~/.cache/miracle
tools/fetch-dictionary.sh 26.1.2    # unobfuscated versions: the jar is its own dictionary
./build.sh                          # compiles, then checks and bakes against every fetched dictionary
```

Before anything is baked, every reference the mod makes into the game is looked up in every version's dictionary at once:

```
[bake] dirt-diamonds.jar (1 classes)
         26.2      unobfuscated  ok, 12 game references present
         1.21.11   obfuscated    ok, 13 game references translated, baked
         26.1.2    unobfuscated  ok, 12 game references present
[bake] fly-mod.jar (1 classes)
         fake-obf  obfuscated    MISSING 1:
             - RGCT target net.minecraft.world.entity.player.Player#fly
             not baked. Drop this version, or add a fallback for what's missing.
```

- **Unobfuscated versions** are only checked. The jar records them as `checked`; on any other 26.x the loader still runs the mod, with a warning.
- **Obfuscated versions** get a variant under `META-INF/miracle/baked/<version>/`. It's used on exactly that version and no other, because obfuscated names differ between every two releases.
- Translated: class, method and field references, `instanceof`/casts, lambdas and method references (including game functional interfaces), methods of your classes that override game methods, and the strings of RGCT targets. `method("build")` becomes `method("a", "(Lazk;)Lazp;")`: a baked target always carries its exact descriptor, since `a` alone would hit every method called `a`. An overloaded target without a descriptor is a bake error.
- At startup the loader reads `version.json` from the game jar, picks the variant, and fails clearly if an obfuscated version has none. The report shows readable names next to the scrambled ones (a few lines baked in for RGCT targets only).

Tested on real dedicated servers: the same `dirt-diamonds`, `super-jump` and `sprint-jump` jars run on 26.2 as they are and on 1.21.11 from their baked variants (1470 → 1471 recipes).

### Fallback functions: filling the holes

When the check shows a hole, you don't fork the mod. You write a **fallback**: the one method that has to be different in that version, next to your normal sources.

`examples/jump-counter` shows your jump count above the hotbar. In 26.2 that's `player.sendOverlayMessage(msg)`; 1.21.11 doesn't have that method. The main source is written for 26.2:

```java
// src/com/example/jumpcounter/JumpCounter.java
public final class JumpCounter implements MiracleMod {
    // ... hook, counter ...
    static void show(ServerPlayer player, Component message) {
        player.sendOverlayMessage(message);
    }
}
```

and one file fills the hole for 1.21.11:

```java
// fallback/1.21.11/src/com/example/jumpcounter/JumpCounter.java
final class JumpCounter {
    static void show(ServerPlayer player, Component message) {
        player.displayClientMessage(message, true);
    }
}
```

```
[bake] jump-counter.jar (2 classes, fallbacks for [1.21.11])
         26.2      unobfuscated  ok, 8 game references present
         1.21.11   obfuscated    ok, 8 game references translated, 1 fallback method(s), baked
```

Without the fallback, the same check says `MISSING 1: method ServerPlayer#sendOverlayMessage(...)` and 1.21.11 isn't baked.

The fallback file is a **partial class** with the same name as the real one:

- a method with a body replaces the method of the same name and descriptor, or is added if there's none; and (since 1.8.6) when a game type moved between versions, a method saying it in this version's types replaces the one with the same name and number of parameters that this version can't link (`its types aren't in this version`, the bake notes);
- a `native` method and any field are only declarations, so the file compiles: they refer to the real class's members (`static native void flap(String how);` calls the real `flap`);
- constructors and static initializers of the partial class are ignored; lambdas are fine (their synthetic methods are renamed so they can't collide);
- **nested classes** (since 1.6): a named one is whole, not partial, and replaces the real nested class of the same name, header and all. A class that `implements` something only the newer game has gets an older twin that doesn't. Anonymous and local classes are renamed like lambdas (`Outer$fallback$1_21_11$1`) and just work, private access to the real class included;
- **what only replaced code used goes** (since 1.6): the real class's lambdas and anonymous classes that nothing else uses any more are dropped from that version's variant, so the 26.x calls inside them don't show up as holes. The bake notes each drop;
- classes that only exist in the fallback folder are added as they are.

`miracle bake` compiles `fallback/<v>/` only when `<v>` is one of the targets, and against that version's own libraries (since 1.6).

Fallbacks are merged in before the dictionary check, so a version is baked only once they cover every hole. They work for unobfuscated versions too: then the variant is baked just for that version.

**What fallbacks compile against.** Code for 1.21.11 has to see 1.21.11's API, with readable names. miracle-bake builds that from the dictionary: `miracle-bake --api 1.21.11=client.jar,mappings.txt api.jar` writes a jar with every class, method, field, generic signature and nested class under its Mojang name, and method bodies replaced by `throw null`. `build.sh` makes it on demand, caches it next to the mappings, and compiles `fallback/<version>/src` against it. Add it to your IDE for that folder and you write old-version code with readable names.

Limits, honestly:

- MiracleLoader itself needs Java 25, and so does every game it runs: `Resurrection` relaunches whatever the launcher started in a Java 25 it finds. Old versions are happier there than you'd think: vanilla 1.16.5 (a Java 8 game) and 1.20.4 (Java 17) go from the title screen into a world and back on Java 25 untouched. The loader's own floor is **1.18.2**, the oldest version checked with it (a mod baked for it, patched in a real client, in a world); below it, down to 1.16.5, it should work technically (the loader asks nothing of a version, and vanilla 1.16.5 runs), but that's unchecked and stays so unless there's a real need: it's Forge's and Fabric's ground, and their war isn't ours. Mojang's mappings run out at 1.14.4, and nothing older is promised. MiracleToolChain is built on 26.x's rendering and runs on 1.21.11 and 26.x only: a mod for 1.18.2 is plain RGCT.
- Machina Temporis stands in for `Unsafe` in LWJGL only (and asks Netty to do without); another library that a new Java denies needs a backport of its own. Under the Java agent nobody can add JVM flags for it: put `--enable-native-access=ALL-UNNAMED --add-opens=java.base/java.nio=ALL-UNNAMED` into the launcher's JVM arguments by hand.
- Mojang's mappings may be used for development but not redistributed: they stay in your cache and are only read. Mods carry just the handful of readable names their RGCT targets need.
- References into libraries (Brigadier, DataFixerUpper...) aren't obfuscated and aren't checked. Game names hidden in your own strings (reflection) aren't translated; only RGCT targets are.
- Official Mojang mappings only, for now.
- Fallbacks compile against the primary version's libraries (Brigadier, DFU...), not the target version's; that has been fine so far.

## OPWGB: Old Problems Will Go Back

Fabric mods on MiracleLoader (since 1.21). Put `opwgb.jar` into `mods/` next to them, and a Fabric mod's jar (one with `fabric.mod.json` and no `miracle.mod.toml`) is translated into a MiracleLoader mod when the game starts, once: the translation waits in `.miracle/translated/` next to `mods/`, until the jar, OPWGB or the game changes.

```
mods/
  opwgb.jar
  ferritecore-9.0.0-fabric.jar      # as downloaded for Fabric
```

```
[Miracle] OPWGB: translating ferritecore-9.0.0-fabric.jar (once; then it waits in .../.miracle/translated)
[Miracle]   - FerriteCore (ferritecore 9.0.0)
[OPWGB] ferritecore: 12 mixin(s) applied, 1 left out by the mod's own config (PalettedContainerMixin)
```

What a mixin becomes, everything through RGCT, so it's in the report and in `miracle.lock` like any mod's patch:

- **A class mixin is a graft.** Its instance methods are a graft interface's default methods (`this` is the game's object); its own fields, the graft's fields (their first values are eggs, `@AbOvo`); its `@Shadow` fields and methods, limbs (`@Mutable` is `@Henshin`); what it `implements`, the game class implements. What's left of the mixin class is its static members.
- **Its injections are hooks**, registered by the mod's entrypoint (OPWGB's) from a plan the translator wrote: `@Inject` at `HEAD`, `RETURN`, `TAIL` (a constructor's too) is `interceptHead`/`interceptReturn`, at a call `interceptCall` (`shift = AFTER`: `interceptAfterCall`), cancellable with a `CallbackInfo`; `@Overwrite`, said or not (a mixin method with a target method's name and descriptor replaces it, as in Mixin), is an `interceptHead` that always cancels; `@Redirect`, `@WrapOperation`, `@WrapWithCondition` are wraps, of calls, field reads and writes, and elements of array fields (`args = "array=get"`); `@ModifyArg`, `@ModifyExpressionValue` and `@ModifyReturnValue` are `modifyArg`, `modifyResult` and a return value set. Handlers that take the target method's arguments get them; `ordinal` is `encore`.
- **Whole methods, news and constants** (since 1.24): `@WrapMethod` is `wrapMethod`; `@At("NEW")` (by the class, the constructor, or the constructor as a factory, `(I)Lpkg/Foo;`) under `@WrapOperation`, `@Redirect` or `@ModifyExpressionValue` wraps the `new`; `@ModifyConstant` and `@At("CONSTANT")` change a constant. A mixin's `super.foo()` is a super limb.
- **MixinExtras' expressions** (since 1.25): `@At("MIXINEXTRAS:EXPRESSION")` with its `@Expression("this.width / 2 - 100")` and `@Definition`s (fields, methods, types, locals) is matched against the game's method when translating: the code is read back into expressions, a stack's worth at a time, and what matches comes to a point RGCT names (a call, a field, a constant, a `new`, a store, a lambda; `@(...)` picks a part). An `@Inject` before an operation of pure arithmetic lands right after the value before it, which is the same place. A comparison isn't hooked yet, and says so.
- **More of Mixin's points** (since 1.25): `INVOKE_ASSIGN` (after the call's result is stored), `@ModifyVariable` at `STORE` (and at `LOAD` since 1.26), `@ModifyArgs` (the call's arguments as an `Args`), `@ModifyReceiver` (the call made on what the handler gives back).
- **Locals are worked out when translating** (since 1.22): `@Local` (by type, `ordinal`, `name`, `index`, `argsOnly`, as Mixin counts), `@ModifyVariable` and old-style capture are resolved against the game's own method to a local's name or an argument's number, the same at every spot or refused; the handler gets them through `ctx.local`/`here.local`, and what it sets in a `LocalRef` goes back with `setLocal`. `@Share` values live for one call of the method.
- **What a mixin reaches is opened** (since 1.22): its access widener's lines become `sesame`s, and so does whatever of the game its code names that isn't public (under Mixin that code sat in the target's package). Static `@Shadow`s, static accessors and invokers (constructors too) and what the mixin `extends` are reached directly.
- **An accessor mixin** (`@Accessor`, `@Invoker`) is grafted as it is, its methods made limbs.
- **Config plugins run**, as under Mixin: `onLoad`, then `shouldApplyMixin` for each mixin. A mixin for another mod's class (an integration with a mod that isn't here) stays out.
- **Fabric's entrypoints** (`preLaunch`, `main`, and `client` or `server` by side) run when Fabric runs them (since 1.23): `preLaunch` before the game's main, the others once the game's client exists (in `Minecraft`'s constructor) or, on a server, as its registries are made, which freeze after them; any other key (Mod Menu's...) is there for `FabricLoader.getEntrypoints`. `Class::method` and `Class::field` entrypoints too (since 1.22).
- **Jars inside jars come out** (since 1.22), as Fabric Loader lets them: a nested Fabric mod is translated like any, a plain library becomes a library mod; each id once, its newest, and none that `mods/` has itself. Fabric API's modules stay inside: they're Miracle Embroidery's to bring. OPWGB stands in for what of Fabric Loader and Mixin such mods call: `FabricLoader` (mods with their `fabric.mod.json`'s metadata, entrypoints, config folder, side; every name is its own, as on 26.x), versions (`SemanticVersion`), `CallbackInfo`, `Operation`, `LocalRef`, `IMixinConfigPlugin`, Mixin's service (asked whether a class exists).
- **The signature goes** (the translated jar isn't what was signed); the rest of the jar stays as it was.
- **What a mod shows of itself goes both ways** (since 1.47): the translation's `miracle.mod.toml` keeps the Fabric mod's description, contributors, license, links and icon sizes; and Fabric mods see MiracleLoader's own mods through `FabricLoader` with what their `miracle.mod.toml` says, so Mod Menu lists them with their description, contributors (and roles), links, license and icon.

**All or nothing.** A mod with anything the translator can't do yet isn't translated at all, and the game doesn't start, saying, for each such mod, what's in the way; half a mod is worse than none. Take it out of `mods/`, or wait. `miracle exhume` says the same without starting anything.

Since 1.44, `miracle exhume` takes several jars or a `mods/` folder, and checks a mixin into another mod's classes against that mod (Iris against Sodium); a mixin into a mod that isn't there is said as Fabric says it. Since 1.40, `miracle exhume` translates the mod too, and says what translating finds: a mixin the translator can't bring back is "not yet" in the report, at the handler it's about, so the report and the game can't disagree. It checks against the game's classes, its libraries' and the JDK's, as the game does, and against OPWGB's and Miracle Embroidery's jars next to `miracle.jar`; `--game` takes a class path. Old-style local capture and `@Local` see the locals javac leaves unnamed (a for-each loop's iterator), as Mixin does, from the method's frames. An interface mixin's `@Shadow` methods that the target declares become limbs to the target's own, private ones included; `@Local` works at a constant under `@ModifyExpressionValue` and `@WrapOperation`; a mixin can check a class constant (`instanceof`, `Foo.class`) and inject into a method another mixin grafted.

An `@At("INVOKE")` naming a constructor (`<init>`) is taken as Mixin takes it: a `new`'s constructor call, or the constructor's own `this(...)`/`super(...)`. `@ModifyArg` changes that call's arguments (its handler static, as Mixin requires), and `@Inject` with `shift = AFTER` runs right after it. The translator puts every line of its plan to a scratch RGCT, as the game will, so what RGCT refuses is reported when translating and by `miracle exhume`, not when the game starts. A class mixin's abstract `@Accessor`/`@Invoker` methods reach the target's field or method and answer the mod's duck interfaces (Lithium's inventory accessors); mixins with the same simple name in different packages keep their fields apart.

A class mixin's methods are the class's own (since 1.40). Mixin merges a mixin's method into its target, so it overrides what a superclass declares and beats every interface's default of that name. A graft's default method doesn't: a superclass's method wins over it, and another interface's default of the same name is a conflict the JVM throws for (Lithium's `Level.getMinY` met `LevelReader`'s). So a mixin method that a duck interface asks for, or that the target inherits, keeps its name and is marked `@Own` in the graft: RGCT gives the class a method of that name calling the graft's (`Graft.super.m()`), as Mixin merges it, and a subclass that declares it still overrides it. A method the target declares itself is an overwrite, its handler renamed so it can't call itself. `miracle exhume --detail` says which methods are the class's own. A Miracle mod's own grafts are unchanged: their default methods are the interface's, and `@Own` on one is refused.

Checked on Minecraft 26.3: **FerriteCore** runs on the client and on a dedicated server, and does what it's for: on one world, after GC, a server's heap holds 106.7 MB with it against 114.9 MB without, its 61,000 neighbor tables, 35,000 property arrays and 34,000 tables of tables replaced by FerriteCore's own maps. Since 1.22, **Entity Texture Features** (44 mixins, `@Local`s, `@Share`s, an access widener) and **Cloth Config** (with the library it carries inside) run on the client too. Since 1.23, with [Miracle Embroidery](#miracle-embroidery-fabric-api) for Fabric API, **AppleSkin**, **Xaero's Minimap**, **Simple Voice Chat** and **YACL** run on the client together, the minimap drawing. Since 1.24, **Entity Model Features**, **Not Enough Animations** (with the library it carries) and **GeckoLib** run with them. Since 1.25, **Mod Menu**, **Skin Layers 3D**, **Xaero's World Map**, **Entity Culling** and **Placeholder API** run with them: 15 mods at once on one client. Since 1.26, **Continuity** joins them, its connected textures drawn through Fabric's renderer API (Embroidery's Applique). Since 1.40, **Lithium** (285 mixins applied) runs on a 26.4.1 client with the bench's lives mod: a world made, lived in, hoppers moving items through its own transfer code, saved and left, every line the same as on the real Fabric with Lithium but one that hangs on speed (Lithium's `@Overwrite`s of tiny hot methods, `Direction.getOpposite` and the like, go through the hook dispatcher here, and its world generation ran at about half the real Fabric's pace). Since 1.41 its `@Overwrite`s and `@Redirect`s are compiled into the game's classes, and the pace is the real Fabric's: 1167 to 1299 chunks at the bench's moment against 1288, every line the same as on the real Fabric with Lithium. Since 1.42, **Sodium** (0.9.4), **JEI** and **Jade** run on a 26.4.1 client: Sodium draws the bench's world with its own renderer (it writes classes with ASM, which OPWGB's jar now carries, as Fabric's loader does), JEI shows the server's synced recipes, Jade its HUD, every line of the benches the same as on the real Fabric. Since 1.43, **Iris** (shaders too: Complementary Reimagined draws its shadows and fog), **Sodium Extra** and **ImmediatelyFast** join them: all seven at once on one client, the bench's output the same as on the real Fabric with the same seven. Since 1.44, **Reese's Sodium Options** too, and **with a real Fabric server or client on the other end**: Embroidery speaks Fabric API's configuration handshake, so a Miracle client on a Fabric server, or a Fabric client on a Miracle server, sync recipes (JEI shows the server's) and know each other's channels, as Fabric with Fabric does. Since 1.46, **Kotlin mods**: put Fabric Language Kotlin into `mods/` as on Fabric, and **Zoomify** zooms, **Veinminer** mines whole veins and **Inventory Profiles Next** sorts, each as on Fabric; **More Culling** culls leaves with Sodium, the faces the game draws counted the same as on Fabric. Of 30 popular Fabric mods, 21 translate whole (20 in 1.25.1, 13 in 1.23); OPWGB says what the rest need, of Fabric API too: most often more of its events, the lookup and transfer APIs, wildcard targets, slices. **Which mods run, and what the others need: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).** [docs/IDEAS.md](docs/IDEAS.md) has the order.

Without OPWGB in `mods/`, a Fabric mod is skipped with a word saying what it is.

**What the game says it runs** (since 1.42). The game's brand, the client's and the server's, is `miracle` (`-Dmiracle.brand=...` for another), as Fabric's is `fabric`: a client knows the server isn't vanilla. A Fabric mod asking hears Fabric's, `fabric`, as it would under Fabric; everyone else hears the truth. The title screen says it too, in a column at its bottom left (since 1.53): Mojang's copyright, moved over from the right, then `Minecraft 26.4.1 (Modded)`, `MiracleLoader 1.53.0`, and `FabricMC via OPWGB` when a Fabric mod runs (a bridge names itself with `Mods.alongside`).

**The corner** (since 1.53). The title screen's bottom right, where the copyright was, is for mods to write in: `Marginalia.write(() -> "...")` (or `TitleCorner.write`), one note at a time by priority, asked for each time the title screen opens. MiracleToolChain puts a joke there, a second splash text, unless a mod writes in the corner or its config says `title_jokes = false`; `-Dmiracle.marginalia=off` keeps it empty.

## Miracle Embroidery: Fabric API

Fabric API, written again on RGCT (since 1.23; Embroidery 0.1). Fabric mods are nearly always made with it, so OPWGB's translations want it in `mods/` with them:

```
mods/
  opwgb.jar
  miracle-embroidery.jar        # Fabric API, embroidered
  miracle-toolchain.jar         # Embroidery's own library
  appleskin-fabric-mc26.3-3.0.10.jar
  xaerominimap-fabric-26.3-26.6.2.jar
```

```
[Embroidery] for 14 Fabric mod(s): server lifecycle, ticks, players copied, payloads, connections, commands,
  reload listeners, keys, HUD (2 of the game's elements anchored), picture-in-picture renderers,
  3 interface(s) of Fabric API's in the game's classes, 2 thing(s) of the game opened as Fabric API opens them
```

- **Only what the mods use.** At startup Embroidery reads the translated mods' jars, as MiracleToolChain's Prophecy reads its mods', and hooks into the game exactly what of Fabric API they name. A mod that only listens for server ticks costs one hook.
- **What it brings (0.1):** events and their phases (`Event`, `EventFactory`), the server's lifecycle, server and client ticks, entities loading and unloading, players copied on respawn, block attacks and breaks, commands (`CommandRegistrationCallback`), networking with payloads both ways (`PayloadTypeRegistry`, `ServerPlayNetworking`, `ClientPlayNetworking`, joins and leaves), key mappings, HUD elements (before, after and around vanilla's 24), picture-in-picture renderers, resource reload listeners, permission checks without a permissions mod (the vanilla level), particle textures of block models; Fabric API's access wideners (what a mod names), and its interfaces injected into the game's classes (`model.particleMaterial(level, pos, state)`).
- **What Fabric does, when Fabric does it.** Mods' entrypoints run in `Minecraft`'s constructor, as under Fabric (their keys get saved with the options); registries freeze after them (the game's own bootstrap waits); each mod's `data/` and `assets/` are a pack right above vanilla's, through MiracleToolChain's Scripture, so a mod's shaders, textures and recipes are there.
- **Honest about the rest.** OPWGB checks a mod against Embroidery's classes, members, and what Fabric API injects into the game, before translating it, and says what's missing instead of letting it crash later: `it calls BlockStateModel.emitQuads(), which Fabric API adds to the game and Miracle Embroidery doesn't yet`.
- **Since 0.2** (with 1.24): client commands (`ClientCommandRegistrationCallback`, run on the client, completed among the server's), `PlayerLookup`, connections' `INIT` and each connection's own receivers, `canSend` both ways, and `PayloadTypeRegistryImpl`, an inside class some mods reach for anyway.
- **Since 0.4** (with 1.26): Fabric's renderer API, by its own renderer, **Applique**: what a mod's model emits through a `QuadEmitter` is turned into the game's own quads, and the game draws them as its own (its light, ambient occlusion, culling, layers); meshes as a part's quads (`MeshQuadCollection`); quads emitted into an item's layer; a mod bringing a renderer (Sodium) takes its place. Model loading: `ModelLoadingPlugin`s and their block and item model modifiers, `WrapperBlockStateModel`. The resource loader's orderings (among mods' reload listeners and the game's) and built-in packs (always on, or in the resource pack menu, through MiracleToolChain). Block getters' biomes and render data, blocks' appearance, `InvalidateRenderStateCallback`.
- **Since 0.6** (with 1.31): Fabric API's content registries, sewn onto MiracleToolChain's `Sacraments`: `FlammableBlockRegistry`, `OxidizableBlocksRegistry.registerWaxable`, `BlockTransformerHelper`'s stripping, tilling and flattening of blocks, and `DefaultItemComponentEvents` (how 26.3's Fabric mods make fuel and compost). Fabric's registries let anyone write and nobody sign; here every word carries the id of the mod that said it (a `Vicar` speaks for it), so a Fabric mod and a Miracle mod that disagree on a block are told apart, the first by id stands, and the log names both. Every public member is Fabric API 0.170.0's own, signature and all (the self-test compares them). What isn't here yet, OPWGB names, class by class and call by call with its parameters, before the mod runs.
- **Since 0.8** (with 1.33): weathering, `OxidizableBlocksRegistry.registerNextStage` and `registerWeatheringCopperBlocks`: a block of copper's kind ages into the next stage, lightning takes the age off, an axe scrapes it. Two blocks said to age into one: the axe scrapes it back into the first by id, and the log says so once (Fabric keeps a `BiMap`, and the second mod's `put` takes the game down with `value already present`).
- **Since 0.9** (with 1.34): the rest of `BlockTransformerHelper`, all 24 of its forms: `BlockPredicate`s, `BlockStateProvider`s, and the game's own transforms (`registerAxe`, `registerHoe`, `registerShovel`, a `BlockTransformer` or one `BlockTransformData`). They are made as Fabric makes them, field for field (the self-test writes both out with the game's codec and compares), and tried after the game's own transforms, as Fabric appends them. A predicate can't be merged block by block, so the mods' are tried in id order, each mod's in the order it gave them: whoever loads first, the same mod's gravel turns to moss. Every public member of the classes listed then was here, nothing more (70 of them, the self-test checks both ways); `BlockTransformerEvents` came in 0.10.
- **Since 0.10** (with 1.35): `BlockTransformerEvents.MODIFY` and `ResourceSource`: each block transformer the game loads (its own, a mod's, a datapack's) passes through the Fabric mods' listeners, in the order they registered, with where it came from (`VANILLA`, `MOD`, `DATA_PACK`) and the registries being loaded; what they leave is what the registry holds. As in Fabric, the mods' own transforms for the axe, the hoe and the shovel are added to the registry's as it loads, so the listeners see them, and so does anyone reading `transforms()`; a word given after the registries loaded (as the server starts, say) is tried after all of them. Like Fabric's, these are read when a world loads, not on `/reload`. `EventFactory.create(Class)` (Fabric's `INVOKE_ALL`: every listener in order, an exception passed on) came with it; the rest of `EventFactory`'s new forms (`Behavior`, `invokerUntil`...) aren't here yet. 79 members now, checked both ways.
- **Since 0.11** (with 1.36): Fabric API's lifecycle events, most of them ("whole", as it said then, it wasn't: the levels, chunks and block entities came in 0.12): `ServerLifecycleEvents` (datapack reloads, their syncs to players, saves), `ServerPlayerEvents` (`JOIN`, `LEAVE`, `AFTER_RESPAWN`, `ALLOW_DEATH`), `ServerEntityEvents` (`ALLOW_LOAD`, `EQUIPMENT_CHANGE`), `CommonLifecycleEvents.TAGS_LOADED` on both sides, `EntityLoadData` (an entity's spawn reason, and whether it came from disk), and the client's `ClientEntityEvents` and `ClientChunkEvents`. Each fires where Fabric's mixins fire it. A reload's end comes on the server's thread, as Fabric's does, even when the reload was asked from elsewhere; a player kept from dying is left with whatever health the listener gave. 48 members, checked both ways. A real client tests it from start to finish: it makes a world, lives in it (a helmet, a death refused, a death, a respawn, a zombie let in and one kept out, a save, a reload, a narrower view) and leaves.
- **Since 0.14** (with 1.39): checked against Fabric itself. Every stand-in, in every module, is compared with Fabric API's own jar: each public class must be Fabric's, and each public or protected member Fabric's, descriptor and all (`test-fixtures/fabric-api-members.txt`, Fabric API 0.170.0, one section per module; the few deliberate differences are listed with their reasons). A coverage line per module says how much is here; the lifecycle and interaction events are whole. It found and removed two methods Fabric doesn't have. The bench's real-client run now also runs on the real Fabric Loader with the real Fabric API, and the two outputs are the same, line for line.
- **Since 0.15** (with 1.40): two more of Fabric API's modules whole: `fabric-api-lookup-api-v1` (block, item and entity API lookups, `BlockApiCache`, `ApiLookupMap`, `ApiProviderMap`) and `fabric-transfer-api-v1` (transactions, storages, item and fluid variants with their attributes and rendering, container and player inventory storages, and Fabric's own registrations for the game's buckets, bottles, cauldrons, composters, chests, shulker boxes and bundles). Hoppers, droppers and crafters move items into and out of any storage a mod offers, as on Fabric, and `FabricLoader.isModLoaded` answers true for every module Embroidery brings whole, so mods like Lithium switch their storage paths on.
- **Since 0.16** (with 1.42): four more of Fabric API's modules whole. `fabric-item-api-v1`: `FabricItem`, `FabricItemStack` and the component builder on the game's classes, enchanting asked where Fabric asks it (the anvil, `/enchant`, `enchant_randomly`, the table), `EnchantmentEvents.MODIFY` rebuilding only what a listener changed, crafting remainders, the tooltip registry in the game's own order. `fabric-convention-tags-v2`: the `c:` tags, `TagUtil`, Fabric's tag data and English names (the game's entries optional, so 26.3 loads them too). `fabric-message-api-v1`: chat and game messages, on both sides. `fabric-rendering-fluids-v1`: fluid handlers at the game's renderer, block tints by factory, and the submit records. Also the screens' keyboard and mouse events, recipe sync on Fabric's own wire, and packet contexts (one per connection, in scope while its packets are coded). With these, **JEI** and **Jade** run.
- **Since 0.17** (with 1.43): `fabric-screen-api-v1` whole: with the keyboard and mouse, the screens' drawing events (`beforeExtract`, `afterBackground`, `afterForeground`, `afterExtract`) where Fabric fires them, container and recipe-book screens included, and `Screens.getWidgets` as Fabric's.
- **Since 0.19** (with 1.46): `fabric-permission-api-v1` and `fabric-data-attachment-api-v1` whole: permissions as Fabric's mixins give them; data attachments on MiracleToolChain's `Phylactery`, saved in Fabric's format, so worlds move between Fabric and MiracleLoader both ways. Fabric API's convention tags for any mod that depends on `fabric-api`.
- **Since 0.21** (with 1.48): Fabric API's login networking (`ServerLoginNetworking`, `ClientLoginNetworking` and their events: a server asks a player's client before letting it in), client tags (`ClientTags`), `FriendlyByteBufs`.
- **Since 0.22** (with 1.49): resource conditions whole (`"fabric:load_conditions"` in any JSON, `"fabric:overlays"` in a `pack.mcmeta`, mods' own conditions), and keys' contexts (`KeyMappingContext`: keys that work in the game, in screens, or in some of them).
- **Since 0.18** (with 1.44): Fabric API's configuration handshake (`minecraft:register` with a ping, `c:version`, `c:register`): a real Fabric server or client on the other end hears our channels while configuring, and the recipe sync asks first, as Fabric's does.
- **The witness** (since 0.14). When a ported Fabric mod doesn't react, ask the witness: `MIRACLE_WITNESS=1` (or `-Dmiracle.witness=1`; plainly, `MIRACLE_EVENT_LOG=1`) logs a `[Witness]` line per event fired: the event, its arguments, every listener asked (by index and the class it was written in) with its answer or its exception, who stopped it, and what came back: `[Witness] ServerLifecycleEvents.SERVER_STARTED(DedicatedServer) 1 listener: #0 wit.WitnessProbe (lambda) => done`. Name events to narrow it: `MIRACLE_WITNESS=UseBlockCallback,ServerTickEvents.END_SERVER_TICK`. With every event on, frequent ones (ticks, frames) are folded into "fired N times in the last second"; named ones are logged at every firing. The witness only watches: the same listeners in the same order, the same answers, the same exceptions (logged with their listener, then rethrown as they were). Off, nothing is wrapped.
- **Since 0.13** (with 1.38): the interaction events module whole: using blocks, items and entities (`UseBlockCallback`, `UseItemCallback`, `UseEntityCallback`), hitting entities (`AttackEntityCallback`), blocks and items answering in their own place (`BlockEvents`, `ItemEvents`), the middle click (`PlayerPickItemEvents`), `FakePlayer` for machines that act as players, `BlockAttackInteractionAware`, and on the client the attack key asked first (`ClientPreAttackCallback`), breaks the client predicts (`ClientPlayerBlockBreakEvents`) and the hotbar scrolled (`ClientHotbarScrollEvents`). Where the client's answer consumes the action, the server is still told, as Fabric tells it. `EventFactory` makes invokers by behavior too (`FIRST_NON_NULL`, `STOP_ON_TRUE`, `CHAIN` and the rest, and what to do with a listener's exception), refusing what Fabric refuses, in its words. The real client uses a note block, a stick, snowballs, a lead on a pig, picks, a fake player, the attack key and the mouse wheel; the server hears the client's side of each.
- **Since 0.12** (with 1.37): the lifecycle module whole, every class of it: `ServerLevelEvents` (a level made, a level closing), `ServerChunkEvents` (a chunk loaded, made, let go of, and its status one step at a time), `ServerBlockEntityEvents` and `ClientBlockEntityEvents` (a block entity placed, replaced, removed, or gone with its chunk or level), `ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE`. Fabric's own listeners ride on them as in Fabric: a chunk let go of takes its block entities with it, a level closing its block entities and entities. Fabric registers them in its module's initializer, among the mods' in an order it doesn't promise (it shuffles them in development); Embroidery registers them first, one of the orders Fabric allows. The self-test's list of members is now Fabric's module as its jar has it, all 80 members of its 14 classes (90 with the player events), so a class left out can't pass unseen again. The real client places a chest, replaces its block entity, breaks it, leaves one standing and another in a chunk far away, narrows its view and leaves; the server's side and the client's both heard.
- **Since 0.7** (with 1.32): the `TagKey` forms of the same (`FlammableBlockRegistry.add(BlockTags.LOGS, 5, 5)`, `BlockTransformerHelper.registerStripping(tag, block)`), on tags in the Sacraments: what's in a tag is what the data says at the time, so a datapack and `/reload` change it. A Fabric mod's word on a tag and a Miracle mod's word on a block in it are still told apart, and the first by id stands.
- **Since 0.3** (with 1.25): screens (`ScreenEvents`: init for every screen, then each screen's own events for its ticks, drawing and removal; `Screens.getWidgets`, a list whose changes reach the screen), the client's lifecycle (`ClientLifecycleEvents`).
- **Both sides.** On a dedicated server, client mixins and client mods stay out, as under Fabric; checked with AppleSkin, FerriteCore and Simple Voice Chat (its voice server and `/voicechat` up).
- **Its own work.** Embroidery's code is new, not Fabric API's: the same classes and names, so translated mods link to them, and RGCT behind them.

## MiracleToolChain

Forge's toolchain is huge and has everything you need, and plenty you don't. Ours aims for the same, minus the Gradle. One command, solemn names, boring aliases for scripts and people without a sense of humour:

| command | alias | does |
|---|---|---|
| `miracle genesis <name>` | `new` | creates a mod project: sources, `miracle.mod.toml`, `miracle.project.toml`, a sample mod using the library (`--ascetic`: plain RGCT) |
| `miracle bake` | `build` | compiles, adds fallbacks, then checks and bakes against every target |
| `miracle pray client` | `run` | bakes, then plays the mod: offline, singleplayer |
| `miracle pray server` | `run` | bakes, then hosts it (asks you to accept Mojang's EULA first, with `--eula`) |
| `miracle dictionary <versions>` | `mappings` | fetches what baking needs for those versions (client jar; Mojang's mappings where obfuscated). `bake` and the build do it by themselves; `--list` shows the cache |
| `miracle confess` | `doctor` | lists what's wrong with your setup and your Aura (RWBY), then absolves you anyway |
| `miracle scribe item\|block <name>` | `assets` | writes what a new item or block needs besides code: model definitions, models, a placeholder texture, the English name, and for blocks a blockstate and a loot table. Keeps existing files unless `--force`; `--title "Holy Wafer"` names it |
| `miracle scribe sound <name> <file>` | | the cantor: a wav, mp3, flac or ogg becomes the game's Ogg Vorbis (mono, so it's heard from where it plays; `--music` keeps stereo and streams it), with its `sounds.json` entry and subtitle. The same name again adds a variant the game picks at random. Ready Vorbis files are copied; anything else needs ffmpeg (or oggenc) |
| `miracle bonfire [list\|rest [name]]` | `backup` | Dark Souls: checkpoints the worlds in `run/`; `rest` brings one back (the world you leave is kept too). Refuses while the game has the world open (`--anyway` to light one regardless) |
| `miracle grace ...` | | the same, for the Tarnished |
| `miracle messages` | `todo` | Elden Ring: your TODO/FIXME/HACK/XXX comments as messages on the ground ("Try repent", "Be wary of the mixins") |
| `miracle zandatsu [jar]` | `inspect` | Metal Gear Rising: Blade Mode for a mod jar. What it patches, which library parts it uses, what it was baked for, and what its code reaches for outside the game: processes, native code, network, files, classes from bytes, Unsafe, private members, raw OpenGL/Vulkan, exits |
| `miracle exhume <jar>...` | `opwgb` | digs up Fabric mods (OPWGB's reader): for each mixin's injection and member, what it becomes in RGCT, or what's still missing; the loader API it calls and who'd provide it (OPWGB, Miracle Embroidery), the mods it needs, and a verdict. `--detail` lists everything, `--minecraft 26.3` (or `--game client.jar`) checks the targets against the game and judges `TAIL` exactly |
| `miracle lacuna <jar\|folder>... [--minecraft <v> \| --game <jar>]` | `gap` | the gaps in the manuscript: the Fabric API classes and members these Fabric mods use that Miracle Embroidery hasn't got, jars nested in `META-INF/jars` read too, Fabric API's own jars skipped; and the methods Fabric API injects into the game's classes (`Item.getCreatorNamespace`, through `FabricItem`), marked `injected`. Grouped by package, each with the mods using it, then a summary. A member counts when Embroidery's class or a supertype has it (an interface's default or a JDK method too); an injected one when Embroidery injects an interface with it. `--minecraft 26.4.1` or `--game client.jar` walks the game's classes too (injected methods called through a subclass, what Embroidery's classes inherit from the game's). Against the `miracle-embroidery.jar` beside `miracle.jar`, or `--embroidery JAR`; `--detail` names the classes using each. Exit 0 when nothing is missing, 1 when something is, 2 when it couldn't look |
| `miracle exorcise [--yes]` | `clean` | casts out `build/`, logs and crash reports. Worlds, bonfires and configs are spared |
| `miracle scriptorium` | `ide` | writes IntelliJ IDEA, VS Code and Eclipse project files with the class path `bake` uses, the loader's and library's sources attached, each `fallback/<version>` as its own IntelliJ module against that version's API, and run configurations for bake and pray |
| `miracle litany [folder\|instance]` | `mods` | the mods in a mods folder, a game folder or a Prism instance, ours and Fabric's, Quilt's, (Neo)Forge's: name, version, id, loader, authors, and the description under each |
| `miracle hagiography <id\|jar>` | `mod` | one mod's whole card: description, authors, contributors with their roles, license, links, icon and banner (with their sizes), colour, and what launchers see of it |
| `miracle consecrate "Instance"` | `install` | puts MiracleLoader and the library into a Prism Launcher instance, on any OS; `--list`, `--uninstall` |
| `miracle ascend github\|modrinth` | `publish` | bakes, then publishes the jar as a new version: a GitHub release, or a Modrinth version. It claims exactly the Minecraft versions the bake checked or baked for. `--dry-run` shows what would go up |

When the game dies, `pray` says `YOU DIED` and, for the deaths people hit most (no OpenGL in a VM or over Remote Desktop, no display, a taken port, no memory), what killed it in plain words, since the game's own message is a stack trace. Errors also come with a remark from Yukari Yakumo, who watches from a gap and has opinions; `MIRACLE_YUKARI=0` (plainly, `MIRACLE_REMARKS=0`) lets her sleep.

`bake` grades itself Devil May Cry style, from `D Dismal` to `SSS Smokin' Sexy Style!!`, by how long it took. A game that crashes under `pray` gets a proper `YOU DIED` and the path to its crash report, even when a dedicated server exits politely afterwards.

And the rituals nobody needs, because Forge's toolchain has plenty you don't need and ours shouldn't be outdone:

| command | does |
|---|---|
| `miracle gradle [--really]` | a faithful reenactment of a Gradle build: daemon, configuring, remapping, decompiling, `BUILD SUCCESSFUL in 5m 3s`. Builds nothing. `--really` takes the full five minutes |
| `miracle forge` | did you mean: miracle? (also answers to `neoforge`, `fabric`, `loom`) |
| `miracle heresy` | finds Forge, NeoForge, Fabric, Quilt, Mixin and Architectury imports in your sources and assigns penance |
| `miracle fast [--seconds 40]` | the Great Lent of the build: forty seconds of doing nothing, with feeling |
| `miracle tithe` | offers 10% of your cache to the heavens. Symbolically: deletes nothing |

In the game, operators get `/smite [reason]`: it crashes the server on purpose, the proper way (a crash report blaming `Smitten by MiracleToolChain: <reason>`, then a normal shutdown). `smite = false` in `config/miracle-toolchain.toml` turns it off.

### Templates

`miracle genesis <name> --template <t>` starts from a small, working mod instead of the default sample. All of them use the library, check on 26.2 and 26.3, and bake for 1.21.11 as they are:

| template | after | what |
|---|---|---|
| `aura` | RWBY | an Aura shield that soaks up hits until it breaks, then regenerates when you're out of combat. `/aura` |
| `stylish` | Devil May Cry | a style meter from D to SSS: variety and kills climb, taking hits drops a rank, idling drains it. `/style` |
| `zandatsu` | Metal Gear Rising | sneak-kills tear out full health ("cut and take"); nanomachines cancel a killing blow now and then. `/nanomachines` |
| `you-died` | Dark Souls | `YOU DIED` across the screen, a death tally that survives restarts, `VICTORY ACHIEVED` for bosses, and praising the sun. `/deaths` |
| `grace` | Elden Ring | "Rise, Tarnished" on joining; `/message` leaves a message on the ground for others to find, `/appraise` rates it; `GREAT ENEMY FELLED` |

`miracle genesis --templates` lists them.

A project is two small files:

```toml
# miracle.project.toml
minecraft = "26.3"                       # written and compiled against: unobfuscated, readable names
targets = ["26.*", "1.21.11"]            # checked by bake; obfuscated ones get a baked variant
```

```
$ miracle bake
Baking Holy Hops 0.1.0 against Minecraft 26.3
  libraries for 26.3: 66/66 (66 downloaded)
  compiling main sources (1 file)
[bake] holy-hops-0.1.0.jar (1 classes)
         26.3      unobfuscated  ok, 3 game references present
         26.2      unobfuscated  ok, 3 game references present
         1.21.11   obfuscated    ok, 3 game references translated, baked
Baked: build/holy-hops-0.1.0.jar

$ miracle pray server --eula --version 1.21.11
Praying for Minecraft 1.21.11 in run/server-1.21.11 ...
[Miracle] Game: Minecraft 1.21.11 (obfuscated)
[Miracle] OSHI: holy-hops uses its variant baked for 1.21.11
```

- `targets` takes versions and patterns: `"26.2"`, `"26.*"` (every 26.x release), `">=1.21.11"` (every release since), `"latest"`. Bake expands them against Mojang's version list and fetches each version's dictionary itself (client jar, plus the mappings for obfuscated ones), so a project picks up new releases without anyone typing mappings in. New projects start with `["<minecraft>", "26.*", "1.21.11"]`.
- `pray` runs in `run/<side>-<version>/`, so worlds and settings survive between runs. `--version` runs any target; `--username` names your offline player; `--no-build` skips the bake; anything after `--` goes to the game.
- The first `pray server` writes a dev `server.properties`: bound to localhost, offline logins allowed, no whitelist, so `pray client` can join it.
- Everything Mojang-sourced is cached by hash: the first client run downloads about half a gigabyte of assets, later ones nothing.
- The toolchain has no dependencies either: its own JSON reader, javac through `javax.tools`, downloads through `java.net.http`.

Verified: `genesis`, `bake` and `pray server` end to end on 26.3 and 1.21.11, and `genesis` → `pray client` on a real desktop (Fedora, Wayland, AMD): the 26.3 client downloads, starts through MiracleLoader with the mod, and drops you into a fresh world as an offline player. The `401` and Realms errors in the log are just the game noticing you're offline.

**Ascending.** `miracle ascend github` makes a release in the repository named by `github = "you/your-mod"` in `miracle.project.toml` (token from `GITHUB_TOKEN`, or the GitHub CLI's login), with the jar attached and the versions it was checked on in the notes. `miracle ascend modrinth` uploads a version to the project named by `modrinth = "your-slug"` (token from `MODRINTH_TOKEN`), with the right game versions, changelog (`-m` or `--notes CHANGES.md`) and type. One catch: Modrinth only accepts versions for loaders on its list, and MiracleLoader isn't on it yet. `ascend modrinth` checks the list first and says so, instead of failing halfway; once Modrinth adds it, the command works as it is.

Next for the toolchain: `miracle ide` (IDE project files, including readable API jars for fallbacks).

## The MiracleToolChain library

Everything you need, and several things you don't, in `miracle-toolchain.jar`. Every part has a solemn name and a boring alias; they are the same class, pick whichever you can say with a straight face.

| part | alias | what |
|---|---|---|
| `Omens` | `Events` | things that happen: `serverStarted`, `serverStopping`, `serverTick`, `playerJoined`, `playerLeft`, `playerJumped`, `chat` (cancellable), `blockBroken` (cancellable), `entityHurt` (cancellable), `entityDied`, `clientTick`, and the moments of the day: `dawn`, `noon`, `dusk`, `midnight` (since 1.27) |
| `Blessings` | `Tweaks` | well-known values with merge rules: `jumpPower`, `movementSpeed`, `fallDamage`, `damageTaken` |
| `Sermons` | `ChatCommands` | commands, in plain Brigadier; they survive `/reload` |
| `Commandments` | `Config` | `config/<mod id>.toml`, written with defaults and comments the first time |
| `Scripture` | `Resources` | the `data/` and `assets/` in your jar, loaded as if they were the game's own |
| `Proclamations` | `Notices` | overlay lines, titles and broadcasts, the same on every version (the game renamed these; the packets stayed) |
| `Creation` | `Content` | new items, blocks and entities, with block items, spawn eggs and creative tabs; entities look like a vanilla mob, like their item, like your own renderer, or like a model you made in Blockbench (`sculpted()`), and turn up by themselves in the biomes you name (`spawns(...)`); `miracle scribe` writes models, placeholder textures, names and loot tables |
| `Shrine`, `Sanctuary`, `Reliquary`, `Vision` | | block entities: `Creation.shrine` makes the type, a `Sanctuary` block holds it, ticks it (`Vigil`) and opens its menu; a `Reliquary` is a chest of your own in one line; `Hallowed` shows its data to clients; `enshrines(slot)` floats an item above the block, `Altarpiece` draws whatever you like, on every version; `Creation.vision` makes a menu, with the chest screen, your own screen, or a caption line that works on every version |
| `Spring` | | (since 1.27) a fluid of your own, from `Creation.fluid`: its source and flowing halves, the block and the bucket; a color or textures, light, how fast and far it spreads, whether it's infinite; a `Spring.Flow` of your own for one that behaves differently |
| `Joshua` | `TickRate` | (since 1.27) the whole game faster, slower or standing still for a while; several mods' decrees merge by Penrose's rules |
| `Sacraments` | `Uses` | (since 1.30) what burns in a furnace and how long, what a composter takes, what catches fire, and what an axe, a hoe, a shovel or a honeycomb makes of a block, and (since 1.33) what ages as copper does; yours or vanilla's, on every version. Since 1.32 a tag will do (`Sacraments.fuel("#minecraft:wool", 77)`), and a datapack that changes it changes the word. Fabric API needs seven registries for that; the Church had seven sacraments first |
| `Telepathy` | `Networking` | messages between client and server: per-tick batches, hashed channel names, typed `Scroll`s, and the Inquisition watching for forged packets |
| `Rites` | `Animations` | play a sculpted being's animation from code, on every client that sees it (since 1.6) |
| `Gestures` | `Keybinds` | keys players can rebind in Controls, by name (`"G"`, `"LEFT_ALT"`, `"F6"`) |
| `Rosary` | `StateMachines` | (since 1.45) state machines for anything (an entity, a block entity, a level, an object of yours): states and events of your own types, guards, moves from any state, timers, states inside states, hooks on entering, leaving, ticking and moving; knows nothing of the game |
| `Beads` | `MachineBindings` | (since 1.45) a `Rosary` strung onto the game, each piece optional: ticked per entity, block entity or level on the server, kept in their saved data, seen by clients (late joiners too), fired by a key, read by a sculpted being's animation controllers |
| `Communion` | `Handshake` | before a player joins, both sides compare mods; a mismatch ends with a list of what's missing instead of a crash. Runs by itself |
| `Sacristy` | `ModData` | (since 1.45) your mod's own data in files: this world's (`<world>/miracle/<mod id>/`, saved with the world) and this game's (`miracle-data/<mod id>/`, whatever the world), typed and readable, written so that a power cut never leaves half a file |
| `Phylactery` | `Attachments` | (since 1.45) data worn by an entity, a block entity, a chunk or a level, in one line: saved with it, shown to the clients that see it, kept through death or not, as you say |

```java
public final class Hallelujah implements MiracleMod {
    static final Telepathy.Channel PRAYER = Telepathy.channel("hallelujah:prayer");

    @Override
    public void onLaunch() {
        Commandments config = Commandments.mine();
        double jump = config.number("jump_multiplier", 1.25, "Player jump power. 1 = vanilla.");

        Omens.playerJoined(p -> p.sendSystemMessage(Component.literal("Welcome, pilgrim.")));
        Omens.chat((player, msg) -> msg.contains("creeper") ? Verdict.SMITE : Verdict.SPARE);

        Blessings.jumpPower().forPlayers().multiply(jump);
        Blessings.damageTaken().when(e -> e instanceof Cow).clamp(0, 2);

        Creation.item("holy_water", p -> new HolyWaterItem(p.stacksTo(16))).inTab("food_and_drinks");
        altar = Creation.block("altar", p -> new Sanctuary(p.strength(2f))).inTab("functional_blocks");
        altarEntity = Creation.shrine("altar", AltarEntity::new, altar)      // blesses bottles, keeps Vigil
                .enshrines(0);                                                // and shows them floating above
        altarMenu = Creation.vision("altar", AltarMenu::new)
                .caption(menu -> Component.literal("Blessing: " + menu.progress() + "%"));
        Creation.reliquary("reliquary", 3,                                  // a chest of our own
                Creation.block("reliquary", p -> new Sanctuary(p.strength(2.5f))));
        Creation.entity("heretic", () -> EntityType.Builder.of(Heretic::new, MobCategory.MONSTER).sized(0.6f, 1.95f))
                .attributes(() -> Zombie.createAttributes())
                .sculpted()                                   // assets/hallelujah/geo/heretic.geo.json, from Blockbench
                .spawnEgg()
                .spawns(30, 1, 2, "#minecraft:is_overworld");   // at night, like other monsters

        // Press G: the client asks, the server decides.
        Gestures.key("pray", "G", () -> PRAYER.toServer(new Scroll().writeString("hallelujah")));
        PRAYER.onServer((player, scroll) -> player.heal(4f));

        Sermons.preach(d -> d.register(Commands.literal("hallelujah").executes(c -> {
            Sermons.reply(c.getSource(), "Amen.");
            return 1;
        })));
    }
}
```

With `depends = ["miracle-toolchain"]` in `miracle.mod.toml`. That's `examples/hallelujah`, give or take a sanctuary where only operators may break blocks, a cooldown on prayers, holy water you can throw (a projectile drawn as its item, which heals the living, burns the undead and hits heretics twice as hard), and the altar's insides: `AltarEntity` extends `Reliquary` and keeps `Vigil`, filling an empty bottle with holy water every five seconds, and `AltarMenu` is a one-row `ChestMenu` that carries the progress to the caption. Its textures, models, names and loot tables came from `miracle scribe item holy_water`, `miracle scribe block altar` and `miracle scribe entity heretic --egg zombie`. `miracle genesis` starts every project like this (`--ascetic` for plain RGCT).

**Why `onLaunch()`, and the Prophecy.** A handler that takes a `ServerPlayer` loads the `ServerPlayer` class the moment the handler is created, and with it `Player`, `LivingEntity` and `Entity`. Do that in `transform()` and those classes can no longer be patched, by you or anyone. So handlers are added in `onLaunch()`, when the game classes are fair game. The patches they need must exist before that, though, and that's the Prophecy: at startup the library reads the classes of every mod that depends on it (reads, not loads) and sees which omens, values and commands each one uses. It patches exactly those methods, in that mod's name.

```
[Miracle] MiracleToolChain foresees for hallelujah: serverStarted, playerJoined, chat, blockBroken, jumpPower:multiply, fallDamage:multiply, sermons
[Miracle]   net.minecraft.world.entity.LivingEntity
[Miracle]     getJumpPower()F              intercept@RETURN  <- blessed  [modifies return]
[Miracle]     getJumpPower()F              intercept@RETURN  <- hallelujah  [modifies return]
```

Parts nobody uses patch nothing. The startup report, conflict checks and crash blame name your mod, not the library. Calling an omen from `transform()`, or from code the Prophecy couldn't read, fails with a message that says so. `Blessing.priority(n)` only matters for `set` (and, since 1.45, `suggest` and `insist`), and wants `n` written as a number. Two mods setting one blessing to different values at the same priority settle by the value's merge: the higher jump power and movement speed, the lower fall damage and damage taken, said in the log.

**Blessings merge.** A blessing is RGCT's layers with the targets filled in: `clamp((vanilla + adds) × factors)`, so ten mods multiplying jump power all get their way, and `set` only where you mean it. The library knows where each value lives in every supported version, including where vanilla computes it twice: a player's speed comes from a different method than a mob's, and `movementSpeed` covers both.

**Communion, briefly.** A mod that creates things or talks over Telepathy has to be on both sides, in the same version; the library works that out at startup, and checks it when a player joins, during the game's configuration phase. What the player sees when it doesn't match:

```
Communion refused. Your mods and the server's don't match:
  Missing: hallelujah 1.0.0

No miracle today.
```

A vanilla client meeting a server with such mods gets the list of what to install. Server-only mods (commands, omens, blessings) don't count: vanilla clients still join those servers. `Communion.bothSides()` and `eitherSide()` adjust it, and `Communion.modsOf(player)` tells the server what a player has.

**Vanilla servers** (since 1.10). A game with MiracleLoader joins servers that never heard of it: vanilla, Paper, 2b2t, Hypixel, whatever speaks its version. Mods of one side's business (keys, sounds, shaders, lights, the screen) just work there; mods that need the other side play alone, and the player is told which, once, in chat:

```
[Miracle] This server has no MiracleToolChain, so these mods play alone here: hallelujah. What they add isn't in this world, and what they'd tell the server stays unsaid.
```

Playing alone means: their blocks and items aren't in that world (and not in the creative tabs either, where taking one would get you kicked), and their Telepathy to the server isn't sent: nothing of ours goes up to a server without the library, so it sees a client like any other. The world itself is untouched, because the things mods create are numbered after the game's own. `Communion.serverMods()` tells a mod what the server has (empty there), so it can keep quiet or say something. `faithless_servers = "leave"` in `config/miracle-toolchain.toml` leaves such a server instead, with the list, as before 1.10.

**Mods that change how you play** (since 1.11). Some mods change the game's own rules, and a client runs those for its own player: super-jump makes you jump higher on any server, whether the server has the mod or not. To a server without it, that's a player jumping higher than they should, and anti-cheats (and the rules of most big servers) call that cheating. Many client mods everywhere are like this, so the loader just says so: at startup in the log, and, with MiracleToolChain, before the server list, once per game:

```
Mods that change how you play
These mods change the game itself, not only how it looks: sprint-jump, super-jump.
On a server that doesn't have them (vanilla, 2b2t, Hypixel...), anti-cheats may see that as cheating and kick or ban you, and many servers' rules forbid such mods. Read them first.
```

Which mods: those that change (not just look at) something in `net.minecraft.world`, the game's own rules, read from what they patch. `Mods.gameplay()` has the list. `multiplayer_warning = false` stops asking. It's a label, not a lock: whether a server allows a mod is that server's business.

"The same version" is strict by default. When a new version still talks to older ones (same blocks and items, same messages), say so in `miracle.mod.toml`: `communes_since = "1.2.0"` lets 1.3.0 meet any 1.2.x on the other side, server or client (since 1.6). The newer side decides, because only it knows what changed.

**Block entities, briefly.** A block entity is the part of a block that remembers things and may act every tick. `Creation.shrine("altar", AltarEntity::new, altar)` makes its type; the block, a `Sanctuary`, makes one per placed block, ticks it if it `implements Vigil`, and opens its menu on a right click if it has one. Extend `Reliquary` for an inventory (saved, dropped when broken, hopper-friendly, in the chest screen), or `Hallowed` for data the clients should see (`sync()` sends it). Menus of your own are `Vision`s: a `ChestMenu` subclass gets the chest screen for free, anything else names its screen class, and `caption(...)` puts a live line of text in the title row on 26.x and 1.21.11 alike, because that's where screen code differs most between versions and a caption shouldn't need a fallback.

![The altar's menu, with its caption](docs/altar.png)

**Models, briefly.** Make the model in Blockbench (a "Bedrock Entity" project, box UV), export it as `assets/<your mod>/geo/<name>.geo.json`, paint `textures/entity/<name>.png`, and call `.sculpted()`. The library reads the geometry when resources load and builds the game's model from it: Bedrock's feet-up coordinates turned into Java's, rotated cubes turned into parts of their own, the same model on 26.x and 1.21.11. It moves by part names: `head` looks where the mob looks, parts with `leg` walk, parts with `arm` swing. `miracle scribe entity ghoul --model` writes a biped to start from. The heretic below is hallelujah's, drawn by the headless 1.21.11 client; on 26.3 it looks the same.

![A heretic: hooded, horned, holding a book](docs/heretic.png)

**Animations, briefly.** Animate it in Blockbench too, and export the animations as `assets/<your mod>/animations/<name>.animation.json`, next to the model's name. They play by their names: `idle` while it stands, `walk` (or `move`, `run`) as fast as it walks, blended with idle, `attack` (or `swing`) through a melee swing, `death` while it dies. Keyframes are linear or Catmull-Rom, with pre and post values, and a value can be Molang: arithmetic, comparisons, `?:`, `math.*` and the queries a model needs (`query.anim_time`, `life_time`, `ground_speed`, `modified_distance_moved`, `head_x_rotation`, `head_y_rotation`). Without a `walk`, legs and arms still move the old way; the head always looks. Below, the heretic stands with its book, then swings it (the headless 26.3 client, the world frozen mid-swing).

![The heretic, idle and mid-swing](docs/heretic-swing.png)

**Controllers, queries and rites, briefly** (since 1.6). To decide *when* things play yourself, export Blockbench's animation controllers too, as `assets/<your mod>/animation_controllers/<name>.animation_controllers.json`: states with their animations (and weights), transitions on Molang conditions, `on_entry`/`on_exit` to set variables, `blend_transition` to crossfade. With them, the controllers decide and the names above don't. Molang now keeps variables per entity (`v.panics = v.panics + 1;`) and knows `query.is_on_ground`, `is_in_water`, `is_moving`, `health`, `attack_time`, `is_alive` and more. Your own state goes in as a query: `.query("is_burning", h -> h.isOnFire() ? 1 : 0)` makes `q.is_burning`, worked out on each client from what the entity syncs. And code plays an animation on demand: `Rites.play(heretic, "recoil")` (or `Animations.play`) from the server shows it to everyone nearby. `-Dmiracle.animations=trace` logs every state move. Below: hallelujah's heretic calm, panicking because it burns (a controller reading `q.is_burning`), and recoiling from holy water (`Rites.play`), on the headless 1.21.11 client.

![The heretic calm, panicking on fire, and recoiling](docs/heretic-moods.png)

**State machines, briefly** (since 1.45). A `Rosary` (or `StateMachines`) is a state machine described once and run per subject, whatever the subject is: its states and events are your own types (an enum, a string, a record), and it knows nothing of the game, so it works as well for a door in a mod's own logic as for a player. `on(from, event).to(state)` moves on an event, `onAny(event)` from whatever state, `after(state, ticks)` when time runs out there; `when(guard)` may refuse (the next move that fits is tried, a refused timer again next tick), `doing(hook)` runs on the move, `stay()` handles an event without leaving. `onEnter`, `onExit`, `whileIn` (each tick, with the ticks so far) and `onMove` hook in; `within(parent, children...)` nests states (an event the inner state doesn't handle goes to the outer one, whose time runs on through moves inside it). `machine.of(subject)` is the subject's instance (made the first time, in the initial state): `state()`, `ticks()`, `isIn(state)`, `fire(event)`, `tick()`, `set(state)`. Everything happens in a fixed order (moves as declared, subjects as they appeared), a subject is moved by one thread at a time, and an event fired from a subject's own hook waits until the move under way is done. Mistakes are said with the machine, the subject and the move: a description changed after the machine went to work, two states that print the same, hooks firing into each other forever. `-Dmiracle.rosary=trace` (or `-Dmiracle.statemachines=trace`) logs every move and every event that moved nothing, with why.

The game comes in through `Beads` (or `MachineBindings`), one piece at a time: `entities(machine)`, `blockEntities(machine)` and `levels(machine)` give every loaded one an instance and tick it on the server (`everyTick` ticks whatever subjects a machine has); `saved(machine)` keeps an entity's or block entity's instance in its saved data (a player's through logging out, a restart and respawning; for anything else, a `Rosary.Keeper` of your own says where); `sync(machine)` shows clients where each subject is (`Beads.glimpse(machine, entity)`, the time running on between updates), to the players near it as it moves and as they come near or join; `key(machine, name, key, event)` is a `Gestures` key whose press fires the event at the player's instance on the server, where its guards decide; `query(being, machine, "mood")` gives a sculpted being's animation controllers `q.mood`, `q.mood_time` and `q.mood_<state>`, so a state that lasts reaches the animations of everyone who sees it, late joiners too, which `Rites.play` can't. Keep machines in a class of their own, not the mod's entrypoint: their hooks name game classes, and the entrypoint class is made before the patches are in.

A worked example, an RPG buff: a key makes the steed you ride gallop faster for ten seconds (`Accretion`, from the Event Horizon Extension), it rears as the spell takes and holds a gallop pose while it lasts, then thirty seconds of cooldown. Nothing of it is built in; it's the core and four bindings, and the subject is the steed, found from the player who pressed:

```java
enum Phase { READY, ACTIVE, COOLDOWN }
enum Cue { CAST }

final class Haste {     // not the entrypoint: see above
    static final Rosary.Machine<Steed, Phase, Cue> BUFF =
            Rosary.machine("rpg:haste", Steed.class, Phase.READY, Cue.class)
                    .on(Phase.READY, Cue.CAST).when((steed, m) -> steed.isVehicle()).to(Phase.ACTIVE)
                    .after(Phase.ACTIVE, 200).to(Phase.COOLDOWN)        // ten seconds of haste
                    .after(Phase.COOLDOWN, 600).to(Phase.READY)         // thirty to wait
                    .onEnter(Phase.ACTIVE, (steed, m) -> {
                        Accretion.boost(steed, Attributes.MOVEMENT_SPEED, "rpg:haste").multiplyTotal(0.6)
                                .when(e -> m.instance().isIn(Phase.ACTIVE))   // gone with the state
                                .start();
                        if (m.kind() != Rosary.Kind.RESUME) {              // not again after a restart
                            Rites.play(steed, "rear");                     // once, to everyone near
                        }
                    });

    static void launch(Being<Steed> steed) {     // from onLaunch(), with Creation.entity("steed", ...).sculpted()
        Beads.entities(BUFF);                       // every steed's, ticked on the server
        Beads.saved(BUFF);                          // through unloading and restarts
        Beads.query(steed, BUFF, "haste");          // its controller: "q.haste_active" (synced, late joiners too)
        Beads.key(BUFF, "haste", "R", Cue.CAST,     // R asks; the server's guard decides
                player -> player.getVehicle() instanceof Steed s ? s : null);
    }
}
```

In the steed's animation controller, a state `"galloping": {"animations": ["gallop"], "transitions": [{"default": "!q.haste_active"}]}`, entered on `q.haste_active`. A HUD reads `Beads.glimpse(Haste.BUFF, player.getVehicle())`: in `COOLDOWN`, `(600 - glimpse.ticks()) / 20` seconds to go. The same machine on players (`Rosary.machine(..., ServerPlayer.class, ...)`, and `Beads.key(BUFF, "haste", "R", Cue.CAST)`) is a buff of the player's own; `Beads.saved` then carries it through logging out and respawning.

**Spawning, briefly.** `.spawns(weight, min, max, biomes...)` puts a mob on the list of what may turn up at a spot, with a weight against vanilla's (zombies are 95), in the biomes or `#tags` you name. The rest comes from its category: a `MONSTER` spawns in the dark and counts against the monster cap, a `CREATURE` wants grass and light, water categories spawn in water.

**Mod data, briefly** (since 1.45). Numbers on the scoreboard are fine for mana; for the rest, the Sacristy keeps books. `Sacristy.world()` is this world's, saved whenever the game saves; `Sacristy.instance()` is this game folder's, for what outlives a world: unlocks, collections, a player's own preferences. A book is a `Page`: named values of a few types (int, long, double, boolean, string, bytes, strings, and pages inside pages), and `of(uuid)` a page per player.

```java
Sacristy.world().putInt("bosses_slain", 3);
Sacristy.world().of(player.getUUID()).putString("title", "Pilgrim");
List<String> endings = ModData.instance().getStrings("seen_endings", List.of());
Sacristy.world().keep("door", door::writeTo, door::readFrom);   // your object's state, at every save
```

The file is plain text you can read (`int bosses_slain = 3`), and reading the wrong type says what's there (`'title' in hallelujah's world data 'data' > 0f8c... is a string ("Pilgrim"), not an int`). A book is written only when something changed, to a temporary file first, flushed, then moved over the old one, which stays as `.bak`: a power cut leaves the old file or the new one, never half. A file that won't read is set aside and the backup read instead, with a line in the log. A mod's books stay in its folder: no `..`, no absolute paths, no links.

**Attachments, briefly** (since 1.45). Data a holder wears, Fabric API's data attachments without the codecs:

```java
static final Phylactery.Attachment<Integer> FAITH = Phylactery.ofInt("faith", 0)
        .saved().synced().keptOnDeath();

FAITH.update(player, f -> f + 1);                      // on the server
int shown = FAITH.get(Minecraft.getInstance().player); // on the client: what the server sent
```

`saved()` keeps it with the holder (in an entity's or a block's own saved data; a chunk's and a level's in a world book), `synced()` shows it to every client that sees the holder, those who come later included (`syncedToOwner()` to the player wearing it only), and a player keeps it through portals but not through death unless it's `keptOnDeath()` (`copied(Copy.NEVER)` for neither). `ofString`, `ofPage`, and the rest, or `Phylactery.of(name, fallback, write, read)` for a record of your own. Values of a mod that's gone are kept, not dropped. `-Dmiracle.attachments=trace` logs what goes to the clients.

**Telepathy, briefly.** Each side collects what it has to say during a tick and sends it as one batch, in one custom payload packet, at the end of the tick. Channel names never cross the wire, only a hash of them; what crosses is data, never code, and a message can only reach a handler the receiving side registered itself. The server's Inquisition expects a client's batches numbered 1, 2, 3... and a few per tick at most; anything else (replayed, forged, flooded, garbage, unknown channels) is logged, and dropped or kicked as `config/miracle-toolchain.toml` says (`inquisition = "drop"`). It's a tripwire for crude packet injectors, not an anti-cheat: the server should still check everything it's told. Since 1.50, a message bigger than a packet goes in pieces and arrives whole (up to 1 MiB from a client, 64 MiB from the server), a message to a player who has left (or to `null`, what looking one up then gives) is simply not sent, and a mod's event handler that throws is logged instead of taking the server's tick, or a joining player, with it.

Every target was checked on 1.21.11, 26.1.2, 26.2 and 26.3, and the library jar carries a baked variant for 1.21.11 like any other mod, and one for 26.4 (since 1.21.1): 26.4 keeps registries, renderers, screens and particles in new places and takes only its own argument types in commands, and the library's fallbacks for it go there. Mods built from Brigadier's argument types (`StringArgumentType.greedyString()` and the like) need no change: on 26.4 the library hands the game its own types for them. Checked on a 26.4 dedicated server (`/smite` included) and client: items, blocks, the heretic from its Blockbench model with its spawn egg, the altar's screen and caption, the reliquary, auras and motes, Quasar's light. Verified on dedicated servers (26.3 and 1.21.11): the Prophecy's patches, commands before and after `/reload`, server omens, damage multiplied then clamped, a cow walking away from a 120-block fall, `entityHurt` and `entityDied` on mobs, all five templates together, `/smite`, new blocks placed and broken (with loot), new items summoned. And on real clients, 26.3 and 1.21.11, run headless (software OpenGL, an offscreen window) straight into a world: the chunk with the new blocks loads, the new items show in their creative tabs with their names, keys land in Controls and `options.txt` and fire when pressed, messages go client → server → client, and hand-forged packets get the Inquisition's attention while the honest ones pass. For 0.3, both versions again: heretics summoned, hit by thrown holy water (thrown by the item's real right-click code, too), killed, looted, saved with the world and loaded back; on the client, the heretic drawn by the zombie renderer and the holy water by the thrown-item renderer, the spawn egg in its tab. On a local server, with 26.3 and 1.21.11 clients: matching mods walk in (and Telepathy still works), a client missing a mod, a client with a mod the server lacks, a client without the library, and a client facing a server without it are each turned away with the right lines. For 0.4, both versions: an altar and a reliquary placed next to the player, filled, the altar opened by its real right-click code and a trial vision from the server, each in the screen it asked for with its caption drawn (the altar's picture is the headless 26.3 client's screenshot); bottles blessed on time, the reliquary broken and its diamonds on the ground; a `Hallowed` candle counting on the server and the client seeing every count; the same again with a client joining a dedicated 26.3 server; and on dedicated servers, items and blessing progress still there after a restart. For 0.5, both versions again: the heretic drawn from its Blockbench model (hood, horn on a rotated cube, book in hand), the altar's bottles floating above it, a candle drawn by an `Altarpiece`, and a dark stone room filled by the game's own spawner, where a test mob with weight 5000 made up 85 to 96 of every 100 monsters and the heretic turned up too; the same on a client joining a dedicated 26.3 server. For 0.6, both versions: the heretic idle and frozen mid-swing, its book raised over its head, on 26.3 and 1.21.11; and a real 1.21.11 client started with Java 21, the way a launcher starts it, resurrected in Java 25 and played through the whole trial. For 0.7: the build, now one Java program, run on Linux against Prism's metadata and the toolchain's cache; `consecrate` installing into, listing and leaving a Prism instance; and the Windows scripts run under Wine with stand-in Javas (8, 21, 25, none, one under `Program Files (x86)`), checking the version checks, arguments with spaces and parentheses, and exit codes. Then a real Windows 11 (in a VM): `miracle.cmd` from the release zip, a new mod created, baked and started, Minecraft downloaded with its Windows natives, the loader patching the game from a OneDrive folder with a Cyrillic name, as far as the VM's missing OpenGL let it, and `pray server` all the way to a running server; the second bake found the bug 0.7.1 fixes (folders OneDrive won't let go of). Reports from more Windows machines are welcome. For 1.0, on a real 26.1.2 client as well: the whole trial, Event Horizon included, with the trial's own two fallbacks for 26.1.2 that `bake` asked for by name. Players' eyes are still needed for textures, titles and meters.

## Event Horizon Extension

MiracleToolChain covers what most mods need. Event Horizon covers what they don't, yet: a library on top of the library (`event-horizon.jar`, `depends = ["miracle-toolchain", "event-horizon"]`, or `miracle genesis my-mod --horizon`). Since 1.0 its API is frozen like MiracleToolChain's: within 1.x, nothing a mod can use breaks. What's new comes first in its experimental channel (`event-horizon-experimental.jar`, `depends = ["event-horizon@experimental>=1.1"]`), marked `@Experimental`, and moves to the stable one once it settles.

| part | boring name | what |
|---|---|---|
| `Vec`, `Quat`, `Curve`, `Ease`, `Noise`, `Shape`, `Geodesic` | Vectors | vectors and quaternions in the game's axes, Bézier curves and splines through points (evenly spaced), easing, Perlin and fractal noise, shapes (sphere, box, cylinder, cone, beam, unions, holes) and the blocks inside them, frames of reference: "two blocks ahead, one to the left" |
| `Singularity` | Raycast | what an entity looks at (blocks and entities), clear line of sight, every entity or block in a shape |
| `Tidal`, `Ballistics` | Physics | push, pull, attract, knock away; launch something to land on a spot in exactly N ticks, or throw it at a target at a given speed, worked out tick by tick with the game's own gravity and air drag for mobs, arrows and thrown things, so it lands where you said |
| `Accretion` | Attributes | boosts to any attribute for a while, while a condition holds, or by a formula worked out every tick; stats of your own (mana, faith) kept on the scoreboard, so they're saved and `/scoreboard` sees them |
| `Ergosphere` | Auras | every few ticks, everything of a kind inside a shape around an entity or a point gets your code |
| `Redshift` | Scheduler | later, every N ticks, N times, smoothly over a stretch of ticks, bound to an entity's life; cooldowns per entity |
| `Hawking` | Particles | lines, circles, Fibonacci spheres, helices, curves and shape outlines, in particles; particles of your own (0.6): how they move, how long they live, how size, colour and transparency change over their life, glowing in the dark, through your own shaders if you like, nothing to write but a line and a texture; and (0.7) particle effects from Bedrock's files, as Snowstorm in Blockbench exports them: emitters, shapes, curves, flipbooks, gradients, collisions, Molang and all; and (0.8) on entities, following them, with Bedrock's events: effects that make effects, sounds, timelines, footsteps by distance; and (0.9) every facing mode and billboards that aren't square: rain streaks, sparks along their flight, rings flat on the ground |
| `Spaghettification` | Scale | grow and shrink living things through the game's scale attribute, eased over time |
| `QuantumFoam` | Dice | randomness for the especially lazy: weighted pools (nested, with "nothing"), a bag that deals everything once before repeating, pity that makes 25% feel like 25%, streams that are the same for the same world and key (a daily reward that can't be rerolled by relogging), points in shapes, safe spots to stand |
| `Penrose` | Values | the loader's merge rules for your own numbers, flags and choices: other mods change them by name without depending on you, in any load order, to the last bit the same; ties settle by the loader's rules (suggest, insist, yieldTo, the owner's merge, the player's pick; since 1.45), and what settles nothing is reported, never thrown |
| `Telescope` | Debug | `/horizon values`, `/horizon why <id>` (how a value came out, step by step, and who did what), `/horizon dice <rolls> <pool>` (what came up against what should have), `/horizon bridges` |
| `Wormhole` | Bridges | optional links between mods: a bridge class of yours runs only if the other mod is there (nothing of it is loaded otherwise; one that fails is logged and the game goes on), and services one mod offers by name and any mod seeks, with the highest priority winning |
| `Lensing` | Shaders | bring your own shaders: write GLSL the way you're used to, the 1.21.11–26.2 way or the 26.3 way, and every shader of your mod is translated to the running version's dialect as it loads. Post effects from the server (26.3+, stacking) or the client (any version), their uniforms from code every frame, and a broken one switched off instead of crashing the game. Pipelines of your own (0.5): your shaders on your sculpted beings, built from the game's own entity pipelines, and (0.6) on your particles |
| `Chirp` | Sounds | plays sounds by id with nothing to register: from a place, from a mob, to one player, as one player's music, or on the client |
| `Quasar` | Lights | *experimental channel, 1.1:* light that moves and changes, through the game's own light: on entities (following them), on spots, in hands (a torch you hold lights the cave), on anything a test is true for (whatever's burning); flickering, pulsing, blinking, fading in and out, or any curve you like; from the server for everyone near, or on one client |
| `Jet` | Upward fluid | *experimental channel, 1.2:* a fluid that falls up, made with MiracleToolChain's `Creation.fluid(name, Jet::new)`: it rises to the ceiling, spreads under it, and lifts whatever swims in it |
| `Dilation` | Local time | *experimental channel, 1.2:* time at its own speed in a sphere, around an entity or for one entity: stopped, slowed or sped up, for mobs, block entities and growing crops; bubbles merge by Penrose's rules |

Since Event Horizon 1.2 (MiracleLoader 1.50), a mistake in a mod's code stays the mod's: a scheduled task, a boost's formula, an aura or a Penrose formula that throws (even an `Error`) is stopped and logged, and the server goes on; shapes with nonsense sizes are empty, huge ones refuse instead of hanging, and rays and spot checks never load chunks to answer. What a world leaves behind (a client's post effects, nebulae and tasks, a player's timed effects) ends with it. The few deliberate caps are listed in [the specification, 9.15](docs/SPEC.md#915-event-horizon-extension).

```java
Singularity.Hit hit = Singularity.look(player, 32);
if (hit.entity() instanceof LivingEntity target && COOLDOWN.tryStart(player)) {
    Accretion.boost(target, Attributes.GRAVITY, "mymod:float").multiplyTotal(-0.9).forTicks(60).start();
    Tidal.launch(target, Geodesic.position(player).add(0, 8, 0), 20);        // there in a second, light as it now is
    Hawking.curve((ServerLevel) player.level(), ParticleTypes.END_ROD,
            Curve.bezier(Geodesic.eyes(player), Geodesic.eyes(player).add(0, 4, 0), Geodesic.middle(target)), 40);
}
```

Penrose and QuantumFoam, together:

```java
// your mod
static final Penrose.Number REACH = Penrose.number("mymod:reach", 4).range(0, 64);
static final QuantumFoam.Pool<Item> LOOT = QuantumFoam.<Item>pool("mymod:loot")
        .add(Items.DIAMOND, 1).add(Items.IRON_INGOT, 9).add(Items.DIRT, 90);
double reach = REACH.get(player);
Item daily = QuantumFoam.of(level, "mymod:daily", player, day).roll(LOOT);   // the same all day, relog or not

// someone else's mod, no depends on yours: does nothing unless yours is there
Penrose.touch("mymod:reach").add(1);
Penrose.touch("mymod:reach", Player.class).when(Player::isCrouching).multiply(2);
```

```
> /horizon why mymod:reach
mymod:reach = 10.0 (for Pilgrim)
  base 4.0 (mymod)
  + 1.0 (other-mod)
  × 2.0 (other-mod, for Player, when...)
  range 0.0..64.0 (mymod)
```

Wormhole and Lensing, together:

```java
// onLaunch(); with entangles = ["create"] in miracle.mod.toml
Wormhole.to("create>=6.0").open("com.me.mymod.compat.CreateBridge");    // runs only if Create is here

// assets/mymod/shaders/post/warp.fsh, written the way you know: translated for 26.3 when it loads
Lensing.add(player, "mymod:warp");              // server, 26.3+
Lensing.hereForTicks("mymod:warp", 40);         // client, any version
Lensing.uniform("mymod:warp", "Strength", () -> pulse * Lensing.screenEffectScale());   // every frame

// assets/mymod/shaders/core/ghost.vsh and .fsh: a pipeline of your own, on a sculpted being (0.5)
Lensing.draw(WISP, Lensing.pipeline("mymod:ghost").like(Lensing.Base.TRANSLUCENT).blend(Lensing.Blend.ADDITIVE));
Chirp.play(level, Geodesic.center(pos), "mymod:bell");    // from `miracle scribe sound bell bell.wav`
```

Particles of your own (0.6), from `miracle scribe particle ember` (a JSON and a texture, the game's way):

```java
// onLaunch(): both sides
EMBER = Hawking.radiation("mymod:ember").lifetime(30, 50).gravity(-0.05f)
        .size(0.3f, 0f).color(0xFFC040, 0xFF2000).fades().glows();
SPARK = Hawking.radiation("mymod:spark").lifetime(40).size(0.25f).color(0x40C0FF).glows()
        .through(Lensing.pipeline("mymod:sparkle").like(Lensing.Base.PARTICLE).blend(Lensing.Blend.ADDITIVE));

Hawking.burst(level, EMBER.get(), at, 30, 0.1);                 // server: everyone near sees it
Hawking.circle(level, SPARK.get(), at, Vec.UP, 2, 32);          // the shapes take them too
Hawking.here(SPARK.get(), at, new Vec(0, 0.1, 0));              // client: this screen only
```

Or draw them in Blockbench (0.7): make the effect in Snowstorm, export it as `assets/mymod/particle_effects/magic.json` (`miracle scribe nebula magic` writes a small one to start from), its texture in `textures/particle/`:

```java
MAGIC = Hawking.nebula("mymod:magic");      // onLaunch(): one line, the file does the rest
MAGIC.play(level, at);                      // server: everyone near sees it; /particle mymod:magic works too
```

On an entity (0.8), following it until it's gone or you stop it, with the file's local space and its hitbox shape:

```java
AURA.play(boss);                            // server: everyone near sees it follow the boss
AURA.stop(boss);
```

Events play too: a rocket whose death makes a burst (another nebula, by id or by the file's identifier), with a sound and variables handed on; footsteps every so many blocks; a timeline. What a file asks for that isn't played yet is named in the log, once; the rest plays.

Checked on real 26.3 and 1.21.11 clients, in a world: an armor stand launched onto a spot 12 ticks away landed within a millionth of a block of it; a player flung upward rose 6 blocks as their own client saw it; boosts applied and expired on time, a stat clamped and spent, an aura found what was in it, scaling eased to 1.5, the scheduler ran everything in order. For 0.2, on 26.3, 1.21.11 and 26.1.2: a value declared by one mod and changed by name by another, for a player and for nobody; world-keyed rolls the same twice and different the next day; a safe spot found on a platform in the sky; `/horizon values`, `why` (also `execute as` the player) and `dice` (10,000 rolls: 90.1% dirt, 8.7% iron, 1.2% diamond). For 0.3, on the same three: a bridge to hallelujah opened (compiled against its jar, loaded only because it was there), one to a missing mod stayed closed with nothing loaded, one that threw was logged and the game went on; services sought; sounds played four ways; a red tint written the classic way and a mirror written the 26.3 way, both shown on all three versions (stacked on 26.3, server and client together; one at a time before), as screenshots show. For 0.4, on the same three: a tint whose JSON says strength 0 shows at strength 1 from code (red over green 3.7 in the screenshots, 0.85 without), and a post effect that can't compile, put on screen on purpose, switched off with the game going on (26.3 used to crash there). And the whole trial again on 26.3's Vulkan backend (Mesa's software Vulkan): translation, stacking, uniforms (3.8), the broken effect, all of it. For 0.5, on 1.21.11, 26.1, 26.2 and 26.3 (OpenGL, and 26.3 on Vulkan too): a sculpted wisp drawn see-through and blue by shaders of its own, beside a husk drawn the game's way, with translucent and additive blending; with a typo in its shader, the log says so, the wisp is drawn the game's way, and F3+T tries again, the game going on (on 1.21.11, 26.2 and 26.3). For 0.6, on 1.21.11, 26.1, 26.2 and 26.3 (OpenGL, and 26.3 on Vulkan too), at noon and at midnight: 200 embers that rise, shrink, redden and fade, glowing in the dark, beside 200 sparks drawn additively by shaders of their own, from `/particle` like any of the game's; with a typo in the sparks' shader, the log says so and they're drawn the game's way. For 0.7, on 1.21.11, 26.1, 26.2 and 26.3 (OpenGL and Vulkan), by day and by night: a fountain bouncing off the ground and fading blue, a spiral climbing by parametric motion, a burst of spinning flipbook sparks added as light, coloured by an emitter's variable and swelling along a curve, and motes from `scribe nebula` played by server code; a file with what isn't played yet named those parts in the log and played the rest, and a missing file and a broken one were named and skipped, the game going on. For 0.8, on the same four and on dedicated 26.3 and 1.21.11 servers with a client joined: an aura on the player and a husk, following them, chiming each loop, leaving footprints every 0.75 blocks walked (and none for a teleport); a rocket trailing the game's own flame particles and bursting into a child effect found by its file's identifier, its colour picked by `randomize` and handed on by `pre_effect_expression`; an effect that makes itself stopped 8 deep; `stop` ending the aura. For 0.9, on the four: rain in thin streaks slanting with the wind (`lookat_direction`, 0.015 × 0.3) and splashing into the game's own splash particles, sparks drawn as streaks along their flight (`direction_x`, as rows of squares), and shockwave rings lying flat on the ground (`emitter_transform_xz`). Plus 193 checks in `SelfTest`, no game needed, among them 200 shuffled load orders giving the same value to the last bit, and every vanilla shader of 26.2 and 26.3 through the translator: untouched in its own dialect, and classic to 26.3 and back giving each file back exactly.

### Quasar: lights (experimental channel)

```java
// onLaunch(), both sides
Quasar.light("mymod:torch", 14).flicker(1).held("minecraft:torch");      // any torch in a hand, or on the ground
Quasar.light("mymod:embers", 12).flicker(1.5).whenever(Entity::isOnFire);
HALO = Quasar.light("mymod:halo", 12).pulse(40, 3).fade(20, 40);
ALARM = Quasar.light("mymod:alarm", 13).blink(10, 10);

HALO.on(boss);                              // server: everyone near sees it follow the boss, until HALO.off(boss)
Quasar.Spot s = ALARM.at(level, altar);     // server: a blinking spot, until s.off()
HALO.here(entity);                          // client: on this screen only
```

Nothing of the game's light engine is replaced: the world's own light stays as it is (mobs still spawn where it's dark), and Quasar only makes things look brighter, where one of its lights is brighter than the world's. Two hooks do it, on the way out of the game's two lookups of light for drawing, so blocks, fluids, block entities, particles, weather and entities all take it. A light is its level at its middle, one less per block away (`reach` stretches or shrinks that), as near as a whole level gets, the brightest one winning. Because it isn't the world's light, it goes through walls. Blocks around a light are drawn again when it moves to another block or its whole level changes, as with any dynamic light: one that flickers costs more than one that holds still.

Checked on 26.3, 26.2, 26.1 and 1.21.11 clients and a 26.3 dedicated server, at midnight on a stone floor: spots from the server, a torch in an armor stand's hand, burning zombies, a halo pulsing around the player and fading out when turned off, a strobe blinking every half second.

### Jet and Dilation: fluids that fall up, time of its own (experimental channel, 1.2)

```java
// onLaunch(): a fluid of MiracleToolChain's, made with Event Horizon's Jet
ANTI_WATER = Creation.fluid("anti_water", Jet::new).color(0xC040FF);

// server, any time
Dilation.around(level, altar, 8, 0).lasting(100);   // 8 blocks of stopped time, for 5 seconds
Dilation.around(wizard, 6, 0.25);                   // everything near the wizard at quarter speed
Dilation.of(zombie, 3);                             // one zombie at triple speed, until .end()
```

A `Jet` rises from its source until a ceiling stops it, spreads along the ceiling the way water spreads along the floor, and carries up whatever swims in it. It's drawn upside down: the game's own fluid drawing, mirrored, so a sheet hangs from the ceiling with its surface below and its flow runs up the sides. `Dilation` slows, speeds up or stops mobs, block entities (furnaces, hoppers) and the random ticks that grow crops, in a sphere or for one entity; players keep their own time, and overlapping bubbles multiply by Penrose's rules. For the whole game at once there's MiracleToolChain's `Joshua`.

Checked on a 26.3 client: a jet of anti water rose 6 blocks to a glass roof and covered the 7 blocks under it, a pool of golden holy water glowed at light 8, a zombie in a stopped bubble hung in the air without moving a hair for 100 ticks while a chicken at triple speed aged 300, the game ran at 40 ticks a second under `Joshua.rate(2, ...)` and went back to 20, and `noon` fired at 6000. The same, a mirrored jet sheet included, on 26.4 and 1.21.11 clients; there the holy water wore its own textures (lava's, tinted gold) as on 26.3.

## What a mod reaches for

Every start, the loader reads the mods' classes (without loading them) and says, for each mod that names something notable outside the game, what: `Reach: some-mod starts processes, uses the network. (miracle zandatsu shows where.)`. `miracle zandatsu some-mod.jar` lays out the rest: which classes, naming what. A mod that only uses the game and the library gets no line at all.

It's a label, not a lock. It reads what the code names, not what it does: reflection can hide more, and a mod that names the network may only check for updates. Java 25 has no sandbox (the Security Manager is gone), so a loader can't stop a mod from doing what Java allows; it can tell you what to ask about. Open source, Modrinth's own scans and `miracle.lock` do the rest.

One rule it does enforce, if you ask: **rendering goes through the game's own API** (blaze3d, renderpearl). A mod that calls OpenGL or Vulkan directly breaks on the other backend and in other mods' rendering. By default that's a warning naming the call, and saying what it means here: the loader knows which backend the game is set to use, from the game's own `options.txt` (`preferredGraphicsBackend`) or the player's `-Dmiracle.backend=opengl|vulkan`, and logs it (`Graphics: Vulkan (options.txt)`); mods ask `Mods.graphicsBackend()`. `-Dmiracle.rawGraphics=refuse` won't start with such mods, `allow` keeps quiet. `miracle bake` tells the author first.

## Lifecycle

1. Find mods in `mods/`, check their `depends`, and order them: dependencies first, otherwise by id, so load order never depends on the file system's mood.
   Read the game version from `version.json`, and put each mod's baked variant for it (if any) in front of the mod's own classes.
2. Call `transform(Rgct)` on every mod (libraries without an entrypoint have none). MiracleToolChain's Prophecy runs here.
3. Freeze RGCT, print the report of who layered what onto which method, and warn about possible conflicts. Compare with `miracle.lock` (below).
4. Call `onLaunch()` on every mod. Game classes may be used from here on.
5. Run the game's `main`. Classes get patched as they load.

### `miracle.lock`

After step 3 the loader writes down what every mod patches, one line per patch, in `miracle.lock` next to `mods/`, and every start compares against it. Commit it with your modpack or server, and a mod update that starts patching something new, stops, or starts cancelling where it used to only read, shows up as a diff, in the log and in `git diff`:

```
[Miracle/WARN] miracle.lock: what the mods patch has changed since it was pinned:
    miracle-toolchain 1.0.0 (same version, different patches: a setting?)
      + net.minecraft.util.Util#fetchChoiceType(...) intercept@HEAD [cancels with a value]
```

`-Dmiracle.lock=update` (the default) prints and pins the new state; `strict` refuses to start until someone deletes the file or starts once with `update`; `off` skips it. Patches a library makes for a mod are listed under that mod.

## Security, or: there is no security manager

MiracleLoader has no security manager, no sandbox and no permissions for mods. Not because the author is a lazy ass. Because there's nothing to build one on, here or anywhere else:

- **Java took its own away.** The Security Manager was deprecated in Java 17 (JEP 411) and switched off for good in Java 24 (JEP 486). MiracleLoader needs Java 25.
- **Forge, NeoForge, Fabric and Quilt don't have one either.** A mod there is code in the game's JVM with the game's rights: it reads your files, opens sockets, starts processes. A mixin rewrites any class it likes, and a mixin plugin or a coremod runs before the game does. Forge hammers, Fabric stitches, and nobody checks what's in the thread. Whatever safety you feel there comes from where you downloaded the jar, not from the loader. That's not a flaw of theirs: no Java loader can do better. They just don't put it on the box.
- **Rewriting bytecode is root inside the JVM.** Whoever rewrites the classes decides what the code does. A "safe" layer on top is one more class for the next mod to rewrite. Calling that security is theatre, and you'd only be praying it holds. We pray openly.

So the trust a mod needs is the trust you already give it: run mods from people and places you trust. What MiracleLoader does instead, it does in plain sight:

- **Who patches what** is printed every start, and `miracle.lock` shows when it changes (`-Dmiracle.lock=strict` won't start until you accept it).
- **What a mod reaches for** outside the game (processes, network, native code, files, Unsafe...) is said at start, and `miracle zandatsu` shows where.
- **What comes from outside is read with suspicion**, because a bug there hurts someone who did nothing wrong: a client's packets (Telepathy's Inquisition, Communion's mod list, cleaned before it's logged or shown, and forgotten when the player leaves), a server's resource pack (JSON, Molang and particle effects can't nest or multiply past sane limits), the jars inside a Fabric mod (their ids name files, so they're checked), downloads (Mojang's SHA-1s), and publishing tokens (sent to the site they're for, never after a redirect). 1.30 went through all of these.

Found a hole in those? Open an issue. If it shouldn't be public until it's fixed, say so in the issue without the details, and we'll find a private way.

## Roadmap

Ideas that aren't on it yet, OPWGB's next steps included, are in [docs/IDEAS.md](docs/IDEAS.md). What each version did, in more detail than here, is in [docs/NOTES.md](docs/NOTES.md).

- [x] Run the real 26.x client and server, Prism Launcher integration
- [x] Hook access to arguments and return values, cancellation
- [x] **Layers**: hooks declare effects that merge by fixed rules, so the result doesn't depend on mod order
- [x] Priorities as a tie-breaker, clear conflict errors naming the mods
- [x] Startup conflict check from the hooks' bytecode
- [x] OSHI: `rawBytes` for bring-your-own bytecode tools
- [x] OSHI: check against many versions' dictionaries at once, bake variants for obfuscated ones
- [x] OSHI: fallback functions, and readable API jars to compile them against
- [x] ~~Yarn dictionaries~~ Not needed: Fabric stopped Yarn and Intermediary after 1.21.11, the last obfuscated version, and Mojang's mappings cover every obfuscated version MiracleLoader can run
- [x] Merge rules for well-known game values (MiracleToolChain's Blessings)
- [x] `miracle.lock`: pin the startup analysis, so a mod update that changes behavior shows up as a diff
- [x] Direct calls: patched spots bound to their hooks, so the JIT inlines them
- [x] Transubstantiation: `redirect` replaces one call inside a method, at no cost per call
- [x] Redirecting a `new` to a factory
- [x] Mod dependencies in `miracle.mod.toml`, library mods, patching on behalf of dependents
- [x] **MiracleToolChain** command line: genesis, bake, pray client/server, confess
- [x] MiracleToolChain: `ascend` (publish to GitHub; to Modrinth once it lists the loader)
- [x] MiracleToolChain: `scriptorium` (`ide`): IntelliJ IDEA, VS Code and Eclipse projects, with sources and fallback modules
- [x] MiracleToolChain library: events, well-known values, commands, configs, data and assets
- [x] MiracleToolChain library: registries (items, blocks), networking, keybinds
- [x] MiracleToolChain library: entities (attributes, spawn eggs, vanilla or custom renderers)
- [x] MiracleToolChain library: Communion, a join-time mod check with readable refusals
- [x] MiracleToolChain library: block entities, inventories, menus and screens, portable captions
- [x] MiracleToolChain library: block entity renderers, custom entity models from Blockbench, natural spawning
- [x] MiracleToolChain library: Bedrock animations for sculpted models (with Molang)
- [x] Resurrection: started by an older Java, the game relaunches itself in Java 25
- [x] Java agent mode: `-javaagent:miracle-loader.jar` with the game's own main class, for any launcher
- [x] Event Horizon Extension: vectors, curves, raycasts, ballistics, boosts and stats, auras, scheduler, particles, scale
- [x] Event Horizon 0.2: QuantumFoam (random for the lazy), Penrose (merge rules for mods' own values), Telescope (`/horizon`)
- [x] `entangles` (soft dependencies) and `against` (compile against other mods); `miracle scribe sound`
- [x] Event Horizon 0.3: Wormhole (optional links between mods), Lensing (bring-your-own shaders, one dialect for every version), Chirp (sounds)
- [x] Event Horizon 0.4: uniforms from code for post effects; a broken post effect switched off instead of crashing the game
- [x] Reach: what each mod's code reaches for, at startup and in `zandatsu`; rendering only through the game's API (`-Dmiracle.rawGraphics`)
- [x] The graphics backend, known before the game starts (`options.txt` or `-Dmiracle.backend`), and what it actually runs (`Lensing.backend()`)
- [x] 1.6: fallbacks with nested classes; hooks that change things as cheap as hooks that look; `interceptHead` on constructors; each mod's resources a pack of its own (tags and atlases merge); `communes_since`; `bonfire` that sees a running game
- [x] 1.7: redirects of private and `super` calls (`Rgct.call`, `superCall`); animation controllers, Molang variables, a mod's own queries, and `Rites` to play an animation from code
- [x] 1.8: Machina Temporis: macros over whole packages (`everywhere`), `Unsafe`'s memory access written out with `java.lang.foreign` for LWJGL, the flags it needs added by `Resurrection`; `pray` unpacks natives the old way, and 1.18.2 is the loader's floor
- [x] Apocrypha: whatever Java took away whole, back as a library mod in its old package; `apocrypha-bind` (JAXB's `DatatypeConverter`) shows how, and big ones (CORBA) are wrapped, not rewritten
- [ ] Machina Temporis on 1.18.2, the floor: mapping lists, and example backports for Apocrypha (below 1.18.2 it should work, unchecked; not planned without a real need)
- [x] Event Horizon 0.5: Lensing's own pipelines, for mods' sculpted beings
- [x] Event Horizon 0.6: particles of a mod's own, from code, drawn through its pipelines
- [x] Event Horizon 0.7: particle effects from Bedrock's files (Snowstorm), emitters and curves included
- [x] Event Horizon 0.8: Bedrock effects that follow an entity, and their events
- [x] Event Horizon 0.9: billboards that aren't square, and facing modes along a direction
- [x] 1.9 / Event Horizon 1.0: Event Horizon's API frozen; libraries in two channels, stable and experimental; Quasar (lights) in Event Horizon Experimental 1.1
- [x] 1.10: modded clients on vanilla servers (2b2t, Hypixel, Paper): mods that need the server play alone there instead of the client leaving
- [x] 1.11: before Multiplayer, the player is asked when mods change how the game plays (jump higher, run faster): on servers without them, that's cheating to an anti-cheat
- [x] 1.12: grafts: a mod's interface on a game class, its getters and setters as fields (the first step toward OPWGB: Fabric and Forge mods on MiracleLoader, through RGCT)
- [x] 1.13: hooks at a call inside a method: before it, after it, or intercepting there, every time or the nth (the second step toward OPWGB)
- [x] 1.14: `wrap`, `modifyArg`, `modifyResult`: calls wrapped by any number of mods at once, unlike `redirect` (the third step toward OPWGB)
- [x] 1.15: limbs: a graft's reach into the class's own private fields and methods, checked when baked and when loaded, unlike Mixin's `@Shadow` (the fourth step toward OPWGB)
- [x] 1.16: locals: intercept hooks read the method's local variables, by name or by type and number (the fifth step toward OPWGB)
- [x] 1.17: locals set by hooks, and read and set by wraps and `modifyArg`/`modifyResult` (the sixth step toward OPWGB)
- [x] 1.18: fields: `Rgct.harvest` (reads) and `Rgct.sow` (writes), hooked like calls (the seventh step toward OPWGB)
- [x] 1.19: `encore` (one time of a call), `@AbOvo` (where a graft's field starts), `@Henshin` (a limb setting a final field): the last pieces before OPWGB's translator
- [x] 1.20: `miracle exhume`: OPWGB's reader, digging up Fabric mods to say what of them would come back (the first step of the translator)
- [x] 1.21: **OPWGB**: Fabric mods in `mods/`, translated once into grafts and RGCT hooks, their config plugins and entrypoints run; FerriteCore runs on 26.3. RGCT: elements of array fields (`.element()`), `here.self()` and `here.arg(n)`, `graftAsIs`
- [x] 1.22: OPWGB's second round: access wideners (and RGCT's `sesame`), `@Local`/`@Share`/`@ModifyVariable`/local capture, `@Inject` at a call (RGCT's `interceptAfterCall` for `shift = AFTER`), static and inherited members, jars inside jars, every entrypoint; Entity Texture Features and Cloth Config run on 26.3
- [x] 1.21.1: **Minecraft 26.4**: MiracleToolChain and Event Horizon run on it through fallbacks, 26.1–26.3 as before; mods' commands built from Brigadier's argument types keep working there
- [x] 1.23: **Miracle Embroidery** (Fabric API on RGCT): AppleSkin, Xaero's Minimap, Simple Voice Chat and YACL run on 26.3's client; Fabric's entrypoint timing and registry freeze; OPWGB checks what a mod calls of Fabric API and the game; RGCT: `implement` (an interface by name), `@Nomen` (a graft field's own name)
- [x] 1.24: OPWGB's third round: `@WrapMethod` (RGCT's `wrapMethod`), `@At("NEW")` (wraps of a `new`), `@ModifyConstant` (`Rgct.constant`), super calls (super limbs); Embroidery 0.2 with client commands; GeckoLib, Entity Model Features and Not Enough Animations run on 26.3; a class loaded too early names who loaded it
- [x] 1.25: OPWGB's fourth round: MixinExtras' expressions, `INVOKE_ASSIGN`, `@ModifyVariable` at `STORE`, `@ModifyArgs`, `@ModifyReceiver`; RGCT: stores to locals and lambdas made as calls; Embroidery 0.3 with screens; Mod Menu runs on 26.3
- [x] 1.26: Embroidery 0.4: Fabric's renderer API (Applique), model loading, the resource loader's orderings and built-in packs; RGCT: loads of locals as calls, hooks at calls in a constructor after `super()` see `this`; OPWGB: `@ModifyVariable` at `LOAD`; **Continuity runs**, its connected textures drawn
- [x] 1.28: **Minecraft 26.4.1**, Fabric mods included: Embroidery 0.5 with a variant for 26.4 (its HUD, screens and commands), OPWGB 1.5.1 leaves 26.4's client registries open for the Fabric mods; the 16 mods of the compatibility list run on 26.4.1; created fluids swim like water on 26.4 and color the fog inside them; a fallback for 26.4 covers 26.4.1
- [x] 1.29: OPWGB 1.6, the translator's fifth round: wildcard targets (`method = "*"`), `@Slice`, `shift = BY`, `@Inject` at a `NEW`, comparisons in expressions, `super` of an interface's default; RGCT: comparisons as calls (`Rgct.compare`), hooks at a `new`
- [x] 1.33: weathering in the Sacraments (`Sacraments.weather(SILVER, TARNISHED_SILVER)`): a block of copper's kind ages, lightning cleans it, an axe scrapes it, on 26.x and 1.21.11; Embroidery 0.8 with `registerNextStage` and `registerWeatheringCopperBlocks`
- [x] 1.34: the game's own block transforms from a library (`Vicar.transform`), after the game's, mods in id order; Embroidery 0.9 with every form of Fabric's `BlockTransformerHelper` (predicates, providers, whole transformers)
- [x] 1.35: block transformers as the game loads them (`Vicar.transformers`: a library's pass, told the source: the game, a mod, a datapack), the libraries' transforms added there as Fabric adds them; Embroidery 0.10 with `BlockTransformerEvents.MODIFY` and `ResourceSource`
- [x] 1.36: Embroidery 0.11: Fabric API's lifecycle events, whole (reloads, syncs, saves, tags, players joining, leaving, respawning and dying, entities let in, equipment, the client's entities and chunks), tested by a real client that makes a world and leaves it
- [x] 1.36.1: Embroidery 0.11.1, a bug hunt against Fabric's mixins. Events now fire where Fabric's do: `SERVER_STARTED` after `initServer`; the server's ticks not while it's paused empty, and the client level's start before its entities tick; block breaks only past the game's own refusals, after a real removal, before the drops; block attacks only within reach; a connection's `JOIN` while the player can still be changed
- [x] 1.37: Embroidery 0.12: the rest of Fabric API's lifecycle events, which 1.36 said were whole and weren't: levels, chunks (their statuses too), block entities on both sides, the client's level changing
- [x] 1.38: Embroidery 0.13: Fabric API's interaction events whole (blocks, items and entities used and hit, picks, fake players, the client's pre-attack, predicted breaks and hotbar scrolls), and `EventFactory`'s invokers by behavior; the client's block attack is now asked where Fabric asks it, after the game's own refusals, and told to the server
- [x] 1.39: `miracle lacuna` (what Fabric mods use that Embroidery hasn't got); Embroidery 0.14: every stand-in checked against Fabric API's jar, the witness (`MIRACLE_WITNESS`), and the bench's real client run on the real Fabric with the same output
- [x] 1.39.1: every churchly switch with its plain name, as every churchly command has: `MIRACLE_EVENT_LOG` for the witness, `MIRACLE_NO_PAUSES` for the impatient, `MIRACLE_REMARKS=0` for Yukari
- [x] 1.40: Lithium runs: OPWGB 1.8 translates the last of its mixins (class constants, injections into grafted methods, unnamed locals, interface shadows), `miracle exhume` translating as it reads, so the two can't disagree; Embroidery 0.15 with Fabric API's lookup and transfer modules whole (hoppers, droppers and crafters into any mod's storage); `miracle lacuna` sees what Fabric API injects into the game
- [x] 1.41: OPWGB 1.9 compiles `@Overwrite` and `@Redirect` into the game's classes (RGCT's `replaceBody` and `wrapCompiled`): Lithium as fast as on Fabric
- [x] 1.42: Sodium, JEI and Jade run: Embroidery 0.16 (items, convention tags, messages, fluid rendering, screens' keys and mouse, recipe sync, packet contexts), OPWGB 1.10 with ASM in its jar, the game's own entries in its registries before the Fabric mods start (as under Fabric), and the brand: `miracle`, `fabric` to Fabric mods
- [x] 1.43: Iris (with shaders), Sodium Extra and ImmediatelyFast run with Sodium, JEI and Jade: RGCT adds enum constants and wraps of any number of values (`wrapMany`); OPWGB 1.11 with Mixin's `CTOR_HEAD`, `method = "*"` with constructors, other Fabric mods' classes in sight, Fabric Loader's own mods; Embroidery 0.17 with the screen API whole
- [x] 1.44: OPWGB 1.12 and bug fixes: `CTOR_HEAD`'s `PRE_BODY`, `@WrapMethod` with `@Share`, invokers over the class's own, mixins into absent mods as Fabric says them, `exhume` over a mods folder; Embroidery 0.18 with Fabric's configuration handshake (a real Fabric peer, both ways); quiet where Mixin is quiet; ImmediatelyFast's map atlas checked; Reese's Sodium Options runs
- [x] 1.45: a break from OPWGB, for modders: state machines (`Rosary`/`StateMachines`, with `Beads`/`MachineBindings`), a mod's own data in files (`Sacristy`/`ModData`) and attachments (`Phylactery`/`Attachments`); ties between sets settled (suggest, insist, yieldTo, merges, the dice, the player's pick) in RGCT, Blessings and Penrose (Event Horizon 1.1); Telepathy on 26.4 no longer judges a client's batch twice
- [x] 1.46: Kotlin mods (language adapters as Fabric Loader has them, Fabric Language Kotlin as a library): Zoomify, Veinminer, Inventory Profiles Next; More Culling; OPWGB 1.13 with `owner.name(desc)` targets, injections into lambdas, a mixin's inner classes, config plugins reading real class nodes, invokers over public methods, `@ModifyVariable` shifted by; Embroidery 0.19 with permissions and data attachments whole
- [x] 1.47: mod cards: `description`, `contributors` with roles, `license`, `links`, icons by size, `banner`, `color` in `miracle.mod.toml`; launchers (Prism Launcher and its kin) show MiracleLoader mods' names, versions, icons, authors and descriptions through an `mcmod.info` mirror `bake` writes; `miracle litany` (`mods`) and `hagiography` (`mod`); Fabric mods (Mod Menu) see MiracleLoader mods' cards, and translations keep Fabric's
- [x] 1.48: Controlify and Dynamic Crosshair start on 26.4.1: OPWGB 1.15 reads MixinExtras' expressions by its own grammar, mixins that extend a mod's other mixins, targets by pattern; operations (`a - b`, `-x`) as calls for RGCT; Fabric's login networking in Miracle Embroidery
- [x] 1.49: LambDynamicLights and Ok Zoomer run on 26.4.1: Fabric's resource conditions and keys' contexts whole in Miracle Embroidery; `provides`, other ids a mod answers to; overlays in a mod's own `pack.mcmeta`
- [x] 1.50: fixes, speed and limits: Telepathy survives players who leave and carries messages in pieces (1 MiB up, 64 MiB down), a throwing event handler is logged instead of crashing; Event Horizon 1.2 holds on bad inputs, doesn't load chunks for rays, and its world state ends with the world; the loader starts faster (game jars read past their signatures, OPWGB handlers through generated classes), says what's wrong in a mods folder, and reads more of TOML
- [x] 1.51: namespaces: `namespace = "author::mod#tags"`, so two mods with a class of the same name both work, and a clash is said at the start
- [x] 1.52: the `miracle` tool is a native program (Rust) that fetches its own Java 25, and `miracle-installer` puts MiracleLoader into Prism, MultiMC or the official launcher from a window, Java included
- [x] 1.52.1: the installer works with TLauncher; releases are built by GitHub Actions, attested, with their SHA-256 listed and shown by the installer itself
- [x] 1.53.0: the title screen's lines in a column at the left, the corner for mods (`Marginalia`) and MiracleToolChain's jokes; releases built locally again
- [x] 1.53.1: an instance you can give to a friend: the installer packs one without your machine's Java and wrapper commands, and fixes one that came with them
- [x] 1.54.0: the installer becomes Sacerdos Miraculi (Miracle Hub): tabs, other versions from GitHub's releases (checked against their SHA256SUMS), updating every install at once, importing a friend's instance by dropping its zip
- [x] 1.55.0: Architectury runs whole: Miracle Embroidery brings all the Fabric API it asks for (level rendering, creative tabs with pages, menus with data, particles, entity events, loot tables, biome modifications, mod registries, attributes, resource loader v0), and a mod written on Architectury's API prints what it prints on real Fabric
- [x] 1.32: tags in the Sacraments (`Sacraments.fuel("#minecraft:wool", 77)`): a word on a tag is a word on what the data puts in it, `/reload` included, on 26.x and 1.21.11; Embroidery 0.7 with Fabric's `TagKey` forms
- [x] 1.31: Miracle Embroidery 0.6: Fabric API's content registries on `Sacraments`, every word signed with its mod's id (MiracleToolChain's `Vicar`); a mod's later word on a thing counts whichever name it used; OPWGB names a missing method's parameters
- [x] 1.30: MiracleToolChain's `Sacraments` (`Uses`): fuel, compost, fire, and tools on blocks (strip, till, flatten, wax), the same calls before 26.3's item components and block transformers and after. And a security pass over everything that comes from outside: a nested Fabric jar could write outside the cache by its id, a native library's entry by an absolute name; a client could fill the server's memory with mod lists or queue megabyte batches, and write into its log; a server's pack could crash clients with nesting or freeze them with particles; publishing tokens followed redirects. All fixed, with tests. [Why there's still no security manager](#security-or-there-is-no-security-manager)
- [x] 1.29.1: OPWGB 1.7: `fabric-api.jar` in `mods/` lends the modules Embroidery doesn't touch, translated like mods (those that can't be yet are left out with a word); a mixin into a game interface with default methods only; grafts read without loading anything (a mixin's game interfaces no longer load early)
- [x] 1.27.1: created fluids look like themselves on 1.21.11 too, and a `Jet` is drawn upside down, hanging from the ceiling (26.x and 1.21.11)
- [x] 1.27: MiracleToolChain's fluids (`Creation.fluid`, `miracle scribe fluid`), `Joshua` (the game's tick rate, merged) and the day's moments as omens; Event Horizon's experimental `Jet` (a fluid that falls up) and `Dilation` (time of its own in an area or for one entity)
- [x] 1.25.1: [the compatibility list](docs/COMPATIBILITY.md) (15 Fabric mods checked running together); a mixin with several targets and fields of its own translates (Entity Culling)
- [x] Windows: `build.cmd`, `miracle.cmd`, and one Java build for every OS; `miracle consecrate` installs into Prism anywhere
- [x] MiracleToolChain specification ([docs/SPEC.md](docs/SPEC.md))

## License

Please read carefully: [EULA.md](EULA.md).
