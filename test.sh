#!/usr/bin/env bash
# Smoke tests: run the fake game with different mod sets and check what comes out.
set -uo pipefail
cd "$(dirname "$0")"
export LC_ALL=C.UTF-8  # keep the JVM from turning non-ASCII output into ????
./build.sh > /dev/null || { echo "build failed"; exit 1; }

JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVAC_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
JARTOOL="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
ROOT="$(pwd)"
# The toolchain's command line: the Java tool, or with MIRACLE_CLI=rust the native one (1.52), which
# build.sh makes when there's a cargo. Every CLI check below goes through "${MIRACLE[@]}".
if [ "${MIRACLE_CLI:-java}" = rust ]; then
    MIRACLE=()
    for m in "$ROOT"/build/miracle-cli/*/miracle; do [ -x "$m" ] && MIRACLE=("$m") && break; done
    [ ${#MIRACLE[@]} -gt 0 ] || { echo "MIRACLE_CLI=rust, but build.sh made no native miracle (is cargo installed?)"; exit 1; }
    echo "CLI: the native miracle, ${MIRACLE[0]#"$ROOT/"}"
else
    MIRACLE=("$(command -v "$JAVA" || echo "$JAVA")" -jar "$ROOT/build/miracle.jar")   # by its path: some checks hide the PATH
fi
pass=0
fail=0

# run_with <name> <mod jars...>  -> sets $out and $code
run_with() {
    local name="$1"; shift
    local dir="$ROOT/build/test-runs/$name"
    rm -rf "$dir" && mkdir -p "$dir/mods"
    for j in "$@"; do cp "$j" "$dir/mods/"; done
    # shellcheck disable=SC2086
    if [ -n "${AGENT:-}" ]; then
        # The same game, started as it is, with MiracleLoader as a Java agent.
        out="$(cd "$dir" && "$JAVA" ${JAVA_OPTS:-} -Dmiracle.dump=dump -javaagent:"$ROOT/build/miracle-loader.jar" \
            -cp "${GAME_JAR:-$ROOT/build/fake-minecraft.jar}" net.minecraft.client.main.Main --username Steve 2>&1)"
    else
        out="$(cd "$dir" && "$JAVA" ${JAVA_OPTS:-} -Dmiracle.dump=dump \
            -cp "$ROOT/build/miracle-loader.jar:${GAME_JAR:-$ROOT/build/fake-minecraft.jar}" \
            io.github.hronosin.miracle.MiracleMain --username Steve 2>&1)"
    fi
    code=$?
}

# rerun <name>: the same run again in the same folder, with what the last one left there
rerun() {
    local dir="$ROOT/build/test-runs/$1"
    # shellcheck disable=SC2086
    if [ -n "${AGENT:-}" ]; then
        out="$(cd "$dir" && "$JAVA" ${JAVA_OPTS:-} -javaagent:"$ROOT/build/miracle-loader.jar" \
            -cp "${GAME_JAR:-$ROOT/build/fake-minecraft.jar}" net.minecraft.client.main.Main --username Steve 2>&1)"
    else
        out="$(cd "$dir" && "$JAVA" ${JAVA_OPTS:-} -cp "$ROOT/build/miracle-loader.jar:${GAME_JAR:-$ROOT/build/fake-minecraft.jar}" \
            io.github.hronosin.miracle.MiracleMain --username Steve 2>&1)"
    fi
    code=$?
}

expect() {
    local what="$1" needle="$2"
    if grep -qF -- "$needle" <<< "$out"; then
        pass=$((pass + 1))
    else
        fail=$((fail + 1))
        echo "FAIL [$what]: expected to see: $needle"
        echo "----- output -----"; echo "$out"; echo "------------------"
    fi
}

expect_not() {
    local what="$1" needle="$2"
    if grep -qF -- "$needle" <<< "$out"; then
        fail=$((fail + 1))
        echo "FAIL [$what]: did not expect: $needle"
    else
        pass=$((pass + 1))
    fi
}

expect_code() {
    local what="$1" want="$2"
    if [ "$code" -eq "$want" ]; then pass=$((pass + 1)); else
        fail=$((fail + 1)); echo "FAIL [$what]: exit code $code, wanted $want"; echo "$out"
    fi
}

# agree <name> <exhume's word> <the translator's word>: what exhume says isn't yet is what translating
# refuses, each way round (exhume translates too); Fabric API's aside, said in its own lines
agree() {
    local name="$1" ex="$2" tr="$3" line reason
    while IFS= read -r line; do
        reason="${line#"${line%%[![:space:]]*}"}"
        case "$reason" in *"Fabric API"*) continue ;; esac
        [[ "$reason" =~ ^[A-Za-z0-9_\$]+:\ (.*)$ ]] && reason="${BASH_REMATCH[1]}"
        [[ "$reason" == @* ]] && reason="${reason#*: }"
        if grep -qF -- "$reason" <<< "$ex"; then pass=$((pass + 1)); else
            fail=$((fail + 1)); echo "FAIL [$name]: the translator refuses, and exhume doesn't say: $reason"
        fi
    done < <(grep '^      [^ ]' <<< "$tr")
    while IFS= read -r line; do
        if [[ "$line" == *"]: "* ]]; then reason="${line#*]: }"; else reason="${line#*NOT   }"; reason="${reason#*: }"; fi
        if grep -qF -- "$reason" <<< "$tr"; then pass=$((pass + 1)); else
            fail=$((fail + 1)); echo "FAIL [$name]: exhume says not yet, and the translator doesn't: $reason"
        fi
    done < <(grep '^    NOT   ' <<< "$ex")
    # and its verdict: "translates" only when translating finds nothing in the way
    if grep -q "verdict: translates" <<< "$ex" && grep -q "can't come back yet" <<< "$tr"; then
        fail=$((fail + 1)); echo "FAIL [$name]: exhume says it translates, and the translator refuses it"
    else
        pass=$((pass + 1))
    fi
}

M=build/mods
T=build/test-mods

# --- vanilla: no mods ------------------------------------------------------------------------
run_with vanilla
expect_code vanilla 0
expect vanilla "Found 0 mod(s)."
expect vanilla "Vanilla, but with extra steps."
expect vanilla "[FakeMinecraft] brand=miracle/miracle"                     # the game says what runs it, mods or none (1.42)
# the title screen's bottom lines (1.53), placed where the menu leaves room (the fake's is 26.4.1's)
expect vanilla "[FakeMinecraft] 640x360 copyright at 2,330"                 # roomy: a column at the left, the copyright on top
expect vanilla "[FakeMinecraft] 640x360 text 2,340 #ffffffff: Minecraft 26.0"
expect vanilla "[FakeMinecraft] 640x360 text 2,350 #ffffffff: MiracleLoader $(sed -n 's/.*VERSION = "\(.*\)";/\1/p' "$ROOT/loader/src/io/github/hronosin/miracle/MiracleMain.java")"
expect vanilla "[FakeMinecraft] 427x240 copyright at 191,230"               # 854x480: no room over the game's line, the copyright stays right
expect vanilla "[FakeMinecraft] 427x240 text 2,220 #ffffffff: Minecraft 26.0"
expect vanilla "[FakeMinecraft] 427x240 text 2,230 #ffffffff: MiracleLoader $(sed -n 's/.*VERSION = "\(.*\)";/\1/p' "$ROOT/loader/src/io/github/hronosin/miracle/MiracleMain.java")"
expect vanilla "[FakeMinecraft] 427x200 text 2,190 #ffffffff: Minecraft 26.0"   # buttons by the bottom row: the game's line there, ours over it
expect vanilla "[FakeMinecraft] 427x200 text 2,180 #ffffffff: MiracleLoader $(sed -n 's/.*VERSION = "\(.*\)";/\1/p' "$ROOT/loader/src/io/github/hronosin/miracle/MiracleMain.java")"
expect vanilla "[FakeMinecraft] 320x240 text 2,230 #ffffffff: Minecraft 26.0 · MiracleLoader $(sed -n 's/.*VERSION = "\(.*\)";/\1/p' "$ROOT/loader/src/io/github/hronosin/miracle/MiracleMain.java")"   # no room at all: one line, as before
expect_not vanilla "#ffffff55"                                              # nothing in the corner: nobody wrote there
expect_not vanilla "FabricMC via OPWGB"                                     # nothing runs alongside
expect vanilla "Steve jumps"
expect vanilla "[FakeMinecraft] pantry shelf=jar2#3"
expect vanilla "[FakeMinecraft] pantry jars=7/e lids=10"
expect vanilla "[FakeMinecraft] pantry tag=plain stamp=-"
expect vanilla "[FakeMinecraft] pantry crate=[crate]"
expect vanilla "[FakeMinecraft] pantry tins=1|23"
expect vanilla "[FakeMinecraft] pantry pail=pail!"
expect vanilla "[FakeMinecraft] pantry sort=jjjjjjj"
expect vanilla "[FakeMinecraft] pantry loud=-"
expect vanilla "[FakeMinecraft] larder=-1/19 cupboard -1/19 buttery"
expect vanilla "[FakeMinecraft] done"
expect vanilla "[FakeMinecraft] shelf=apple,cake weight=10 label=shelf of alex sound=creak biggest=7 shout=ALEX"
expect vanilla "Cool :D"                                              # the last word of a good ending
expect_not vanilla "[hello-mod]"
expect_not vanilla "Gameplay:"

# --- Marginalia: the title screen's bottom right corner (1.53) -------------------------------
run_with margin "$T/margin-mod.jar"
expect_code margin 0
expect margin "[FakeMinecraft] 640x360 text 332,330 #ffffff55: note 1: did you know that MiracleLoader began as an"   # wrapped upward, right-aligned, splash yellow
expect margin "[FakeMinecraft] 640x360 text 494,350 #ffffff55: like picking a religion?"
expect margin "[FakeMinecraft] 427x240 text 335,190 #ffffff55: note 1: did you"    # over the copyright, beside the buttons
expect margin "[FakeMinecraft] 427x240 text 341,220 #ffffff55: began as an..."     # four lines at most
expect_not margin "a library's joke"                                          # a mod's note goes before a library's
expect margin "note 2: did you know"                                          # asked again for a new title screen
expect_not margin "note 3"                                                    # not for a resize
JAVA_OPTS=-Dmargin.libraryOnly=true run_with margin-library "$T/margin-mod.jar"
expect margin-library "[FakeMinecraft] 427x240 text 329,220 #ffffff55: a library's joke"
JAVA_OPTS=-Dmargin.boom=true run_with margin-boom "$T/margin-mod.jar"
expect_code margin-boom 0
expect margin-boom "Marginalia: margin-mod's note for the title screen failed: java.lang.IllegalStateException: no ink"
expect_not margin-boom "#ffffff55"
JAVA_OPTS=-Dmargin.blank=true run_with margin-blank "$T/margin-mod.jar"
expect_not margin-blank "#ffffff55"                                           # blank says nothing
JAVA_OPTS=-Dmiracle.marginalia=off run_with margin-off "$T/margin-mod.jar"
expect_not margin-off "#ffffff55"
expect margin-off "[FakeMinecraft] 640x360 text 2,350 #ffffffff: MiracleLoader"   # the rest stays
JAVA_OPTS=-Dmiracle.titleCorner=off run_with margin-corner-off "$T/margin-mod.jar"
expect_not margin-corner-off "#ffffff55"                                      # the plain name too

# --- hello-mod: head / return / ctor / static ------------------------------------------------
run_with hello "$M/hello-mod.jar"
expect_code hello 0
expect_not hello "Gameplay:"                                         # only looks
expect hello "[hello-mod] launched. Miracles are real."
expect_not hello "of the game's classes before the patches were in"     # a mod that keeps the rule: no word
expect hello "[hello-mod] hop, bytecode patch for Steve"
expect hello "[hello-mod] constructor head, self=null"
expect hello "[hello-mod] constructor done, self is a Player: true"
expect hello "[hello-mod] getScore returning for 'Steve'"
expect hello "[hello-mod] getScore returning for ''"
expect hello "[hello-mod] static method, self=null"
expect hello "[FakeMinecraft] score=42"
expect hello "[FakeMinecraft] nobody score=0"
expect hello "jumpFromGround"
expect hello "[FakeMinecraft] done"
if [ -f "build/test-runs/hello/dump/net/minecraft/world/entity/player/Player.class" ]; then
    pass=$((pass + 1)); else fail=$((fail + 1)); echo "FAIL [hello]: patched class was not dumped"; fi

# --- raw transform + hooks on the same class -------------------------------------------------
run_with chaos "$M/hello-mod.jar" "$M/chaos-mod.jar"
expect_code chaos 0
expect chaos "Steve levitates"
expect_not chaos "Steve jumps"
expect chaos "[hello-mod] hop, bytecode patch for Steve"
expect chaos "mod 'chaos-mod' raw-patches net.minecraft.world.entity.player.Player"

# --- target that doesn't exist -> warning, game still runs -----------------------------------
run_with ghost "$T/ghost-mod.jar"
expect_code ghost 0
expect ghost "no such method with a body exists. Wrong game version?"
expect_not ghost "but this game has no such class"                   # the class exists, only the method doesn't
expect ghost "[FakeMinecraft] done"

# --- target class that doesn't exist -> loud warning, game still runs ------------------------
run_with typo "$T/typo-mod.jar"
expect_code typo 0
expect typo "RGCT: typo-mod hook(s) net.minecraft.world.entity.player.Playre, but this game has no such class. Wrong game version, or a typo in the class name?"

# --- mod throws in transform() -> crash banner names it --------------------------------------
run_with boom "$T/boom-mod.jar"
expect_code boom 1
expect boom "NO MIRACLE OCCURRED"
expect boom "Mod Boom Mod (boom-mod 0.0.0) failed in transform()"
expect boom "kaboom"
expect_not boom "Cool :D"                                             # not after a crash
expect_not boom "[FakeMinecraft]"

# --- mod touches game classes during transform() -> refuse to start -------------------------
run_with eager "$T/eager-mod.jar"
expect_code eager 1
expect eager "net.minecraft.world.entity.player.Player (patched by eager-mod; loaded by eager-mod's transform())"
expect_not eager "[FakeMinecraft] starting"

# --- mod reads a game class nobody patches inside transform() -> starts, and the loader says who (1.40) ---
run_with peek "$T/peek-mod.jar"
expect_code peek 0
expect peek "[peek-mod] peeking early: cupboard"
expect peek "[Miracle] peek-mod's transform() loaded 1 of the game's classes before the patches were in (net.minecraft.world.level.Cupboard): nobody patches them, so nothing is lost."
expect_not peek "[Miracle/WARN] peek-mod's transform() loaded"                # nothing to fix: said, not warned (1.44)
expect peek "[FakeMinecraft] starting"

# --- two mods with the same id ---------------------------------------------------------------
cp "$M/hello-mod.jar" build/hello-copy.jar
run_with dupe "$M/hello-mod.jar" build/hello-copy.jar
expect_code dupe 1
expect dupe "Two mods claim the id 'hello-mod'"

# --- what else lies in a mods folder (1.50) ---------------------------------------------------
# a broken download: named, with what to do, not a bare ZipException; macOS's ._ twin: skipped; .JAR: a jar;
# a link to nothing: said and skipped; a name the system's encoding can't open: named, with "rename it"
printf 'not a zip at all' > build/broken-mod.jar
run_with broken-jar "$M/hello-mod.jar" build/broken-mod.jar
expect_code broken-jar 1
expect broken-jar "broken-mod.jar isn't a readable jar ("
expect broken-jar "Download it again, or take it out of mods/."
expect_not broken-jar "at java.base"
run_with odd-names "$M/hello-mod.jar"
D="$ROOT/build/test-runs/odd-names/mods"
printf 'AppleDouble' > "$D/._hello-mod.jar" && mv "$D/hello-mod.jar" "$D/Hello-Mod.JAR"
ln -s "$D/gone.jar" "$D/dangling.jar"
rerun odd-names
expect_code odd-names 0
expect odd-names "._hello-mod.jar is a hidden file (macOS leaves ._ ones beside copied jars): skipping it."
expect odd-names "dangling.jar is a link to nothing ("
expect odd-names "  - Hello Mod (hello-mod 0.1.0)"
expect odd-names "[FakeMinecraft] starting"
rm -f "$D/._hello-mod.jar" "$D/dangling.jar" && cp "$M/hello-mod.jar" "$D/$(printf 'caf\xe9-mod.jar')"   # Latin-1, not UTF-8
rerun odd-names
expect_code odd-names-encoding 1
expect odd-names-encoding "its name doesn't fit this system's character encoding"
expect odd-names-encoding "Rename it with plain letters."

# --- vanilla values of the methods intercept-mod changes -------------------------------------
run_with vanilla2
expect vanilla2 "jumpPower=0.42"
expect vanilla2 "Steve takes 10.0 damage from zombie"
expect vanilla2 "[FakeMinecraft] BOOM"
expect vanilla2 "moved=2.5"
expect vanilla2 "motd=vanilla"
expect vanilla2 "badge=evetS"

# --- interceptHead / interceptReturn ---------------------------------------------------------
run_with intercept "$T/intercept-mod.jar"
expect_code intercept 0
expect intercept "jumpPower=0.84"                                   # float return replaced
expect intercept "Steve takes 5.0 damage from reduced zombie"       # float + String args replaced
expect intercept "[intercept-mod] explosion cancelled"
expect_not intercept "[FakeMinecraft] BOOM"                         # void method cancelled
expect intercept "move 20 0.5 true x -> 1020.5"                     # long/boolean args, double & char untouched
expect intercept "[intercept-mod] move args at return: 20 x"        # args visible at return
expect intercept "moved=1020.75"                                    # double return replaced
expect intercept "motd=miracle, self=null"                          # static, reference return
expect intercept "[FakeMinecraft] score=42"
expect intercept "nobody score=1337"                                # cancel with an int value
expect intercept "ticks=101"                                        # static int return
expect_not intercept "on a constructor"                               # supported since 1.6
expect intercept "intercept@RETURN"
expect intercept "Gameplay: intercept-mod (Player#damage, Player#explode, Player#getJumpPower"   # changes the rules: named
expect intercept "anti-cheats may kick or ban"
expect intercept "[FakeMinecraft] done"

# --- interceptHead on a constructor: arguments change before super(), no self, no cancel ------
run_with ctor "$T/ctor-mod.jar"
expect_code ctor 0
expect ctor "[ctor-mod] making 'Steve', self=null"
expect ctor "player created: 'Saint Steve'"
expect ctor "Saint Steve jumps"
expect ctor "[ctor-mod] making '', self=null"
expect ctor "intercept@HEAD    <- ctor-mod"
JAVA_OPTS=-Dctor.cancel=true run_with ctor-cancel "$T/ctor-mod.jar"
expect_code ctor-cancel 1
expect ctor-cancel "is a constructor, which can't be cancelled"

# --- observe + intercept on the same methods -------------------------------------------------
run_with both "$M/hello-mod.jar" "$T/intercept-mod.jar"
expect_code both 0
expect both "[hello-mod] hop, bytecode patch for Steve"
expect both "[hello-mod] getScore returning for 'Steve'"
expect_not both "[hello-mod] getScore returning for ''"             # cancelled: return hooks skipped too
expect both "nobody score=1337"
expect both "[hello-mod] static method, self=null"
expect both "ticks=101"

# --- wrong value type -> clear error naming the mod ------------------------------------------
run_with badtype "$T/badtype-mod.jar"
expect_code badtype 1
expect badtype "NO MIRACLE OCCURRED"
expect badtype "return value must be a Float (primitive float), got java.lang.Double 2.0"
expect badtype "thrown by a hook of mod 'badtype-mod'"

# --- redirect: a call inside a method, replaced at the call site ------------------------------
run_with redirect "$T/redirect-mod.jar"
expect_code redirect 0
expect redirect "title=redirected/Mr. Steve"                        # static call + virtual call, both replaced
expect redirect "~Steve JUMPS"                                       # void JDK calls: the right overload; wider types
expect redirect "redirects net.minecraft.world.entity.player.Player.ticks()I in net.minecraft.world.entity.player.Player#title, but that method never makes that call"
expect redirect "[replaces net.minecraft.world.entity.player.Player.getName()Ljava/lang/String;]"
expect redirect "badge=!evetS~"                                      # a new, made by a factory instead
expect redirect "[replaces new java.lang.StringBuilder(Ljava/lang/String;)]"
expect redirect "status=gone"                                        # an inherited method, named by its declaring class
expect redirect "[replaces net.minecraft.world.entity.Entity.isAlive()Z]"
expect_not redirect "NO MIRACLE OCCURRED"                            # naming Player::getName loads nothing early
expect redirect "[FakeMinecraft] done"

run_with redirect-hooked "$M/hello-mod.jar" "$T/redirect-mod.jar"   # a redirect and a hook in one method
expect_code redirect-hooked 0
expect redirect-hooked "[hello-mod] hop, bytecode patch for Steve"
expect redirect-hooked "~Steve JUMPS"

# --- redirecting calls a method reference can't name: private, super (Rgct.call, superCall) ----
run_with whisper "$T/whisper-mod.jar"
expect_code whisper 0
expect whisper "secret=PSST!"                                       # a private call, replaced
expect whisper "describe=player, creature"                          # a super call, replaced
expect whisper "[replaces net.minecraft.world.entity.player.Player.whisper(Ljava/lang/String;)Ljava/lang/String;]"
expect whisper "[replaces super net.minecraft.world.entity.Entity.describe()Ljava/lang/String;]"
run_with whisper-wrong "$T/whisper-wrong.jar"
expect_code whisper-wrong 0
expect whisper-wrong "secret=psst..."                                # names a method Entity doesn't have: no match
expect whisper-wrong "net.minecraft.world.entity.Entity has no whisper(Ljava/lang/String;)Ljava/lang/String;, not even inherited"
JAVA_OPTS=-Dwhisper.misfit=true run_with whisper-misfit "$T/whisper-mod.jar"
expect_code whisper-misfit 1
expect whisper-misfit "replaces net.minecraft.world.entity.player.Player#status redirect net.minecraft.world.entity.Entity.isAlive()Z with something that takes ()boolean"
expect whisper-misfit "(an instance method's receiver comes first)"

run_with redirect-clash "$T/redirect-mod.jar" "$T/redirect-clash.jar"
expect_code redirect-clash 1
expect redirect-clash "redirect-mod"
expect redirect-clash "redirect-clash"
expect redirect-clash "Only one mod can replace a call."

# --- Machina Temporis' macros: a call replaced in every class of some packages ----------------
run_with macro "$T/macro-mod.jar"
expect_code macro 0
expect macro "macro(s) (Machina Temporis)"
expect macro "everywhere in org.fakelib., test.macro."
expect macro "legacy=<STEVE> <ALEX>! game=HEROBRINE"                  # the library and its nested class; not the game
expect macro "[macro-mod] helper=<X>"                                # a mod class in the packages, loaded later
expect macro "macros of 'macro-mod' at work, first in"
expect_not macro "StackOverflowError"                                # the replacement's own class is left alone
run_with macro-clash "$T/macro-mod.jar" "$T/macro-clash.jar"
expect_code macro-clash 1
expect macro-clash "'macro-clash' and 'macro-mod' both replace java.lang.String.toUpperCase()Ljava/lang/String; everywhere in org.fakelib.Legacy"
run_with macro-jdk "$T/macro-jdk.jar"
expect_code macro-jdk 1
expect macro-jdk "never pass through RGCT"
run_with macro-none
expect macro-none "legacy=STEVE ALEX! game=HEROBRINE"

# --- both at once: a -javaagent and the loader's main class (or Resurrection) ------------------
both_ways() {   # both_ways <name> <main class>
    local dir="$ROOT/build/test-runs/$1"
    rm -rf "$dir" && mkdir -p "$dir/mods" && cp "$M/hello-mod.jar" "$dir/mods/"
    out="$(cd "$dir" && "$JAVA" -javaagent:"$ROOT/build/miracle-loader.jar" \
        -cp "$ROOT/build/miracle-loader.jar:$ROOT/build/fake-minecraft.jar" "$2" --username Steve 2>&1)"; code=$?
}
for m in io.github.hronosin.miracle.MiracleMain io.github.hronosin.miracle.Resurrection; do
    both_ways "twice-${m##*.}" "$m"
    expect_code "twice-${m##*.}" 0
    expect "twice-${m##*.}" "already prays here as a Java agent, so the main class only hands over to net.minecraft.client.main.Main"
    expect "twice-${m##*.}" "[hello-mod] hop, bytecode patch for Steve"
    expect "twice-${m##*.}" "[FakeMinecraft] done"
    expect_not "twice-${m##*.}" "already revealed"
done

# --- Resurrection: started on an older Java, the game rises again in Java 25 -----------------
OLD_JAVA="${MIRACLE_TEST_OLD_JAVA:-$(ls -d /usr/lib/jvm/java-21*/bin/java /usr/lib/jvm/java-17*/bin/java 2>/dev/null | head -1)}"
NEW_HOME="$("$JAVA" -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.home = //p')"
res() {   # res <name> <java> [extra JVM options...]: the fake game through Resurrection
    local name="$1" java="$2"; shift 2
    local dir="$ROOT/build/test-runs/$name"
    rm -rf "$dir" && mkdir -p "$dir/mods" && cp "$M/hello-mod.jar" "$dir/mods/"
    out="$(cd "$dir" && env -u JAVA_HOME "$java" "$@" -cp "$ROOT/build/miracle-loader.jar:$ROOT/build/fake-minecraft.jar" \
        io.github.hronosin.miracle.Resurrection --username Steve 2>&1)"; code=$?
}
res resurrect-new "$JAVA"
expect_code resurrect-new 0
expect resurrect-new "[FakeMinecraft] done"
expect_not resurrect-new "Resurrecting"
# Machina Temporis: Java 25 denying Unsafe's memory access, and no flags to make up for it
res resurrect-temporis "$JAVA" --sun-misc-unsafe-memory-access=deny
expect_code resurrect-temporis 0
expect resurrect-temporis "resurrecting the game in the same Java, with them."
expect resurrect-temporis "(--enable-native-access=ALL-UNNAMED --add-opens=java.base/java.nio=ALL-UNNAMED)"
expect resurrect-temporis "Machina Temporis: sun.misc.Unsafe's memory access is denied by this Java"
expect resurrect-temporis "[FakeMinecraft] done"
res resurrect-temporis-flags "$JAVA" --sun-misc-unsafe-memory-access=deny --enable-native-access=ALL-UNNAMED \
    --add-opens=java.base/java.nio=ALL-UNNAMED
expect_not resurrect-temporis-flags "resurrecting"
expect resurrect-temporis-flags "denied by this Java"
JAVA_OPTS="--sun-misc-unsafe-memory-access=deny" run_with temporis-flagless   # MiracleMain itself, no flags: says which
expect_code temporis-flagless 1
expect temporis-flagless "Machina Temporis needs --enable-native-access=ALL-UNNAMED --add-opens=java.base/java.nio=ALL-UNNAMED"
if [ -n "$OLD_JAVA" ]; then
    MIRACLE_JAVA="$NEW_HOME" res resurrect "$OLD_JAVA" -Dmiracle.javaSearch=explicit -Dmiracle.test=kept
    expect_code resurrect 0
    expect resurrect "and MiracleLoader needs Java 25 or newer."
    expect resurrect "[Miracle] Resurrecting the game in Java"
    expect resurrect "[hello-mod] hop, bytecode patch for Steve"      # the mod ran, in the new Java
    expect resurrect "[FakeMinecraft] done"
    expect_not resurrect "restricted method"                         # the new body got --enable-native-access
    MIRACLE_JAVA="$(dirname "$(dirname "$OLD_JAVA")")" res resurrect-none "$OLD_JAVA" -Dmiracle.javaSearch=explicit
    expect_code resurrect-none 1
    expect resurrect-none "No Java 25 or newer was found, so there is no miracle today."
    expect resurrect-none "Found, but too old:"
    expect_not resurrect-none "[FakeMinecraft]"
else
    echo "  (no Java older than 25 around: Resurrection's relaunch not tested)"
fi

# --- layers: effects from several mods stack, whatever the load order ------------------------
run_with stack "$T/stack-a.jar" "$T/stack-b.jar"
expect_code stack 0
expect stack "jumpPower=0.78"                                       # (0.42 + 0.1) * 1.5
expect stack "[stack-b] sees jump power 0.42"
expect stack "ticks=1"                                              # clamp [0,50] leaves 1 alone
expect stack "<- stack-a  [modifies return]"
expect stack "<- stack-b  [modifies return]"                         # found through a helper method
expect stack "<- stack-a  [cancels]"
expect_not stack "may all"

run_with stack3 "$T/intercept-mod.jar" "$T/stack-a.jar" "$T/stack-b.jar"
expect_code stack3 0
expect stack3 "jumpPower=1.56"                                      # (0.42 + 0.1) * 2 * 1.5
expect stack3 "[stack-b] sees jump power 0.42"                      # snapshot, not intercept-mod's 0.84
expect stack3 "ticks=50"                                            # 1 + 100, clamped to 50
expect stack3 "Steve takes 5.0 damage from reduced zombie"
expect_not stack3 "[FakeMinecraft] BOOM"                            # both cancel: still cancelled

# --- direct calls: the same results the old way (a static call with an id per call) --------
# --- layers: the context's lanes and the full merge agree ---------------------------------------
for calls in true false; do
    JAVA_OPTS=-Dmiracle.directCalls=$calls run_with lanes-$calls "$T/lanes-mod.jar"
    expect_code lanes-$calls 0
    expect lanes-$calls "jumpPower=4.5"                                 # set 1, * 3, + 0.5: (1 + 0.5) * 3
    expect lanes-$calls "score=7"                                       # the same hook's second set
    expect lanes-$calls "Steve takes 15.0 damage from lanes"            # (10 + 1) * 2 = 22, clamped to 15
    expect lanes-$calls "move 3 1.0 false x -> 4.0"
    expect lanes-$calls "ticks=5"
    expect_not lanes-$calls "[FakeMinecraft] BOOM"
done

JAVA_OPTS=-Dmiracle.directCalls=false run_with stack3-old "$T/intercept-mod.jar" "$T/stack-a.jar" "$T/stack-b.jar"
expect_code stack3-old 0
expect stack3-old "jumpPower=1.56"
expect stack3-old "ticks=50"
expect stack3-old "Steve takes 5.0 damage from reduced zombie"
expect_not stack3-old "[FakeMinecraft] BOOM"
JAVA_OPTS=-Dmiracle.directCalls=false run_with badtype-old "$T/badtype-mod.jar"
expect badtype-old "thrown by a hook of mod 'badtype-mod'"
if [ -f "build/test-runs/stack/dump/net/minecraft/world/entity/player/Player.class" ]; then
    dumped="$("${JAVA_HOME:+$JAVA_HOME/bin/}javap" -c -p build/test-runs/stack/dump/net/minecraft/world/entity/player/Player.class)"
    grep -qE "InvokeDynamic #[0-9]+:(interceptReturn|interceptHead|fire):" <<< "$dumped" && ! grep -q "HookDispatch.interceptReturn" <<< "$dumped" \
        && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [direct]: patched code doesn't use direct call sites"; }
    dumped="$("${JAVA_HOME:+$JAVA_HOME/bin/}javap" -c -p build/test-runs/stack3-old/dump/net/minecraft/world/entity/player/Player.class)"
    grep -q "HookDispatch.interceptReturn" <<< "$dumped" && ! grep -qE "InvokeDynamic #[0-9]+:(interceptReturn|interceptHead|fire):" <<< "$dumped" \
        && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [direct]: directCalls=false still makes call sites"; }
else
    fail=$((fail + 1)); echo "FAIL [direct]: no dump to inspect"
fi

# --- layers: conflicts -----------------------------------------------------------------------
run_with clash "$T/clash-a.jar" "$T/clash-b.jar"
expect_code clash 1
expect clash "mods 'clash-a', 'clash-b' may all set its return value (net.minecraft.world.entity.player.Player#motd) at priority 0"
expect clash "NO MIRACLE OCCURRED"
expect clash "RgctConflictException: RGCT conflict at net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value (priority 0): 'clash-a' sets \"A\", 'clash-b' sets \"B\""
expect_not clash "motd="
expect clash "Or the player picks the winner in config/miracle/ties.toml"   # nothing new declared: the conflict it was, a pick offered (1.45)

JAVA_OPTS=-Dclash.b=A run_with agree "$T/clash-a.jar" "$T/clash-b.jar"
expect_code agree 0
expect agree "motd=A"                                               # same value: no conflict

run_with prio "$T/clash-a.jar" "$T/clash-b.jar" "$T/clash-hi.jar"
expect_code prio 0
expect prio "motd=HI"                                               # priority 5 beats the tie at 0
expect prio "<- clash-hi  [sets return, priority 5]"

# --- layers: ties between sets, settled (1.45) ------------------------------------------------
# tie-a, tie-b and tie-c are one mod under three ids (tests/tie-*): -Dtie.<id>=<how>:<value>[@<prio>]
# for Player#motd, -Dtie.<id>.jump=... for getJumpPower, -Dtie.<id>.yield=<mod>. tie_orders hands the
# same words to the three in all six orders (load order is by id, so each word runs first, second
# and third), and wants the same outcome each time. A word "<w>|yield><n>" yields to the mod given word n.
# What follows a tie_orders call looks at its last order, cba: tie-c has word 1, tie-b word 2, tie-a word 3.
TIE_ORDERS=("a b c" "a c b" "b a c" "b c a" "c a b" "c b a")
tie_orders() {     # tie_orders <name> <property suffix> <code> <want> <word1> <word2> <word3>
    local name="$1" suffix="$2" want_code="$3" want="$4" p i opts w m n
    shift 4
    local words=("$@")
    for p in "${TIE_ORDERS[@]}"; do
        read -r -a ids <<< "$p"
        opts=""
        for i in 0 1 2; do
            w="${words[$i]}"; m="tie-${ids[$i]}"
            [ "$w" = "-" ] && continue
            if [[ "$w" == *"|yield>"* ]]; then
                n="${w##*|yield>}"; opts+=" -Dtie.$m.yield=tie-${ids[$n]}"; w="${w%%|*}"
            fi
            opts+=" -Dtie.$m$suffix=$w"
        done
        JAVA_OPTS="$opts ${TIE_EXTRA:-}" run_with "$name-${p// /}" "$T/tie-a.jar" "$T/tie-b.jar" "$T/tie-c.jar"
        TIE_SEEN="${TIE_SEEN:-}$(grep -oE '(motd|jumpPower)=[^ ]*' <<< "$out" | head -1)
"
        expect_code "$name-${p// /}" "$want_code"
        expect "$name-${p// /}" "$want"
    done
}
# a suggestion counts only when nobody sets, whatever its priority
tie_orders tie-suggest "" 0 "motd=X" "suggest:S@9" "set:X" "-"
expect tie-suggest-cba "settled by a set over a suggestion: 'tie-b' sets \"X\"; 'tie-c' suggests \"S\" only suggested"
tie_orders tie-suggest-alone "" 0 "motd=S" "suggest:S" "-" "-"
expect_not tie-suggest-alone-cba "Ties:"                                   # one word: no tie, nothing said
tie_orders tie-suggests "" 1 "suggests \"T\"" "suggest:S" "suggest:T" "-"    # two suggestions, nothing settles
# an insist wins a tie over plain sets; two insists that disagree still conflict
tie_orders tie-insist "" 0 "motd=I" "insist:I" "set:X" "set:Y"
expect tie-insist-cba "[Miracle] Ties: net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value: settled by insist: 'tie-c' insists on \"I\"; 'tie-a' sets \"Y\", 'tie-b' sets \"X\" only set."
tie_orders tie-insists "" 1 "RgctConflictException: RGCT conflict at net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value (priority 0): " "insist:I" "insist:J" "set:X"
expect tie-insists-cba "'tie-a' sets \"X\", 'tie-b' insists on \"J\", 'tie-c' insists on \"I\"."
expect tie-insists-cba "Ties: written to config/miracle/ties.toml: net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value: 'tie-b' insists on \"J\", 'tie-c' insists on \"I\"."
expect tie-insists-cba "Or the player picks the winner in config/miracle/ties.toml"
# a priority still comes first: the higher set beats an insist below it
tie_orders tie-insist-low "" 0 "motd=H" "insist:I" "set:H@3" "set:Y"
# a mod that yields steps out; yields in a circle settle nothing
tie_orders tie-yield "" 0 "motd=Y" "set:X|yield>1" "set:Y" "-"
expect tie-yield-cba "settled by yield: 'tie-c' yields to 'tie-b': 'tie-b''s \"Y\" stands."
expect tie-yield-cba "RGCT: mods 'tie-b', 'tie-c' may all set its return value (net.minecraft.world.entity.player.Player#motd) at priority 0; a tie between them is settled by yield: 'tie-c' yields to 'tie-b'"
expect_not tie-yield-cba "Fine while they agree"                        # settled before the game starts: no warning
tie_orders tie-yields "" 1 "RGCT conflict at net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value (priority 0)" "set:X|yield>1" "set:Y|yield>0" "-"
tie_orders tie-yield3 "" 0 "motd=Z" "set:X|yield>2" "set:Y|yield>2" "set:Z"
# a merge every set gives: max, min, mean (in any order the same bits); merges that differ don't settle
tie_orders tie-max ".jump" 0 "jumpPower=5.0" "max:2" "max:5" "max:3"
expect tie-max-cba "settled by merge max: 'tie-a' sets 3.0, 'tie-b' sets 5.0, 'tie-c' sets 2.0; the max (given by each) is 5.0."
tie_orders tie-min ".jump" 0 "jumpPower=2.0" "min:2" "min:5" "min:3"
tie_orders tie-mean ".jump" 0 "jumpPower=3.3333333" "mean:2" "mean:5" "mean:3"
# a mean summed smallest first: the same bits in every order (in load order, -1e16 + 1e16 + 1 or 1e16 + 1 - 1e16 differ)
tie_orders tie-mean-bits ".jump" 0 "jumpPower=0.0" "mean:1e16" "mean:1" "mean:-1e16"
tie_orders tie-mean-not ".jump" 1 "RGCT conflict at net.minecraft.world.entity.player.Player#getJumpPower()F, return value (priority 0)" "mean:2" "set:5" "mean:3"
tie_orders tie-merges ".jump" 1 "RGCT conflict" "max:2" "min:5" "-"
# damage as the game takes two blows inside the invulnerability frames: the bigger one (1.45)
tie_orders tie-hurt ".jump" 0 "jumpPower=5.0" "hurt:2" "hurt:5" "hurt:3"
expect tie-hurt-cba "settled by merge hurt: 'tie-a' sets 3.0, 'tie-b' sets 5.0, 'tie-c' sets 2.0; as two blows inside the invulnerability frames (given by each), the bigger, 5.0, is taken."
# the dice (1.45): one of the values by the start's seed and the tie, never the load order: one pick in
# all six orders; another seed may pick another; each says its seed
tie_same() {    # tie_same <name>: every order of the last tie_orders settled on the same, and on something
    local n; n="$(printf '%s' "$TIE_SEEN" | sort -u | grep -c .)"
    if [ "$n" = 1 ]; then pass=$((pass + 1)); else fail=$((fail + 1)); echo "FAIL [$1]: the orders didn't agree: $(printf '%s' "$TIE_SEEN" | tr '\n' ' ')"; fi
}
TIE_SEEN=""; TIE_EXTRA="-Dmiracle.ties.seed=7" tie_orders tie-dice ".jump" 0 "; the dice (given by each, seed 7) gave '" "dice:2" "dice:5" "dice:3"
tie_same tie-dice; DICE7="$(printf '%s' "$TIE_SEEN" | head -1)"
DICE_PICKS="$DICE7"
for seed in 1 2 3 4 5 6 8 9 10 11 12 13; do
    TIE_SEEN=""; TIE_ORDERS_SAVED=("${TIE_ORDERS[@]}"); TIE_ORDERS=("a b c" "c b a")
    TIE_EXTRA="-Dmiracle.ties.seed=$seed" tie_orders "tie-dice-$seed" ".jump" 0 "seed $seed) gave" "dice:2" "dice:5" "dice:3"
    tie_same "tie-dice-$seed"; DICE_PICKS+=$'\n'"$(printf '%s' "$TIE_SEEN" | head -1)"; TIE_ORDERS=("${TIE_ORDERS_SAVED[@]}")
done
n="$(printf '%s\n' "$DICE_PICKS" | sort -u | grep -c .)"
if [ "$n" -ge 2 ]; then pass=$((pass + 1)); else fail=$((fail + 1)); echo "FAIL [tie-dice-seeds]: thirteen seeds, one pick: $DICE_PICKS"; fi
# a mod's own dice: a tie nothing else settles is rolled for when every mod in it asked; else the conflict
ALL_DICE="-Dtie.tie-a.dice=true -Dtie.tie-b.dice=true -Dtie.tie-c.dice=true"
TIE_SEEN=""; TIE_EXTRA="$ALL_DICE -Dmiracle.ties.seed=7" tie_orders tie-dice-mods "" 0 "every one of them asked for dice, and the dice (seed 7) gave" "set:X" "set:Y" "set:Z"
tie_same tie-dice-mods
expect tie-dice-mods-cba "may all set its return value (net.minecraft.world.entity.player.Player#motd) at priority 0; each asked for dice, so a tie nothing else settles is rolled for (seed 7)."
TIE_EXTRA="-Dtie.tie-a.dice=true -Dtie.tie-b.dice=true -Dmiracle.ties.seed=7" tie_orders tie-dice-some "" 1 "RGCT conflict at net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value (priority 0)" "set:X" "set:Y" "set:Z"
TIE_EXTRA="$ALL_DICE" tie_orders tie-dice-insists "" 1 "RGCT conflict" "insist:I" "insist:J" "-"
TIE_EXTRA="$ALL_DICE" tie_orders tie-dice-yield "" 0 "motd=Y" "set:X|yield>1" "set:Y" "-"
expect_not tie-dice-yield-cba "settled by dice"
# a mod that depends on another goes after it: the dependent's set stands
JAVA_OPTS="-Dtie.tie-a=set:A -Dtie.tie-dep=set:D" run_with tie-dep "$T/tie-a.jar" "$T/tie-dep.jar"
expect_code tie-dep 0
expect tie-dep "motd=D"
expect tie-dep "settled by yield: 'tie-a' is a dependency of 'tie-dep'"
# the player as the judge: the tie is written to config/miracle/ties.toml, the game stops saying where;
# the pick written there settles it from the next start on
JAVA_OPTS="-Dtie.tie-a=set:A -Dtie.tie-b=set:B" run_with tie-player "$T/tie-a.jar" "$T/tie-b.jar"
expect_code tie-player 1
expect tie-player "NO MIRACLE OCCURRED"
expect tie-player "Ties: written to config/miracle/ties.toml: net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value: 'tie-a' sets \"A\", 'tie-b' sets \"B\". Pick the winner there (pick-1)"
TIES_TOML="$ROOT/build/test-runs/tie-player/config/miracle/ties.toml"
out="$(cat "$TIES_TOML" 2>&1)"
expect tie-player-file 'tie-1 = "net.minecraft.world.entity.player.Player#motd()Ljava/lang/String;, return value | tie-a, tie-b"'
expect tie-player-file 'pick-1 = ""'
expect tie-player-file "#   'tie-a' sets \"A\""
expect tie-player-file "#   'tie-b' sets \"B\""
JAVA_OPTS="-Dtie.tie-a=set:A -Dtie.tie-b=set:B" rerun tie-player
expect_code tie-player-again 1                                         # no pick yet: still a conflict...
expect_not tie-player-again "Ties: written to"                         # ...and the tie isn't written twice
[ "$(grep -c '^tie-' "$TIES_TOML")" = 1 ] && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [tie-player]: the tie was written twice"; }
sed -i 's/^pick-1 = ""/pick-1 = "tie-b"/' "$TIES_TOML"
JAVA_OPTS="-Dtie.tie-a=set:A -Dtie.tie-b=set:B" rerun tie-player
expect_code tie-player-picked 0
expect tie-player-picked "motd=B"
expect tie-player-picked "settled by the player: 'tie-a' sets \"A\", 'tie-b' sets \"B\"; the player picked 'tie-b' in config/miracle/ties.toml."
cp "$T/tie-c.jar" "$ROOT/build/test-runs/tie-player/mods/"
JAVA_OPTS="-Dtie.tie-a=set:A -Dtie.tie-b=set:B -Dtie.tie-c=set:C" rerun tie-player
expect_code tie-player-third 1                                         # a third mod in it: another tie
expect tie-player-third "(pick-2)"
sed -i 's/^pick-2 = ""/pick-2 = "nobody"/' "$TIES_TOML"
JAVA_OPTS="-Dtie.tie-a=set:A -Dtie.tie-b=set:B -Dtie.tie-c=set:C" rerun tie-player
expect_code tie-player-wrong 1
expect tie-player-wrong "The player's pick in config/miracle/ties.toml, 'nobody', isn't one of them: pick one of 'tie-a', 'tie-b', 'tie-c'."
rm "$ROOT/build/test-runs/tie-player/mods/tie-c.jar"
echo 'this is not toml' >> "$TIES_TOML"
JAVA_OPTS="-Dtie.tie-a=set:A -Dtie.tie-b=set:B" rerun tie-player
expect_code tie-player-broken 1                                        # a broken file: no pick counts, nothing overwritten
expect tie-player-broken "can't be read"
grep -q "this is not toml" "$TIES_TOML" && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [tie-player-broken]: the file was overwritten"; }
# --- OSHI: bring-your-own bytecode tools ----------------------------------------------------
run_with oshi "$T/oshi-mod.jar" "$T/clash-hi.jar"
expect_code oshi 0
expect oshi "<- oshi-mod (OSHI: brought its own tools)"
expect oshi "OSHI: mod 'oshi-mod' brings its own hooks for net.minecraft.world.entity.player.Player"
expect oshi "motd=HI"                                               # layers run first, then rawBytes...
run_with oshi2 "$T/oshi-mod.jar"
expect oshi2 "motd=old school"                                      # ...which rewrote the vanilla constant

# --- no game: an empty jar where the game should be (TLauncher did that with 1.52.0's) ---------
if [ -z "${AGENT:-}" ]; then
    : > "$ROOT/build/empty-game.jar"
    GAME_JAR="$ROOT/build/empty-game.jar" run_with no-game "$T/variant-mod.jar"
    expect_code no-game 1
    expect no-game "Game main class net.minecraft.client.main.Main not found. Is the game jar on the class path?"
    expect_not no-game "Found 1 mod(s)"                                 # nothing prepared...
    [ ! -e "$ROOT/build/test-runs/no-game/miracle.lock" ] && pass=$((pass + 1)) \
        || { fail=$((fail + 1)); echo "FAIL [no-game]: miracle.lock pinned for no game"; }   # ...and nothing pinned
fi

# --- OSHI: baked variants picked by game version ---------------------------------------------
run_with variant-none "$T/variant-mod.jar"
expect_code variant-none 0
expect variant-none "Game: Minecraft unknown"
expect variant-none "[variant-mod] running the plain classes"

JAVA_OPTS=-Dmiracle.gameVersion=fake-1 run_with variant "$T/variant-mod.jar"
expect_code variant 0
expect variant "Game: Minecraft fake-1"
expect variant "OSHI: variant-mod uses its variant baked for fake-1"
expect variant "[variant-mod] running the variant baked for fake-1"
expect_not variant "running the plain classes"

JAVA_OPTS="-Dmiracle.gameVersion=fake-2 -Dmiracle.obfuscated=true" run_with variant-missing "$T/variant-mod.jar" "$M/hello-mod.jar"
expect_code variant-missing 1
expect variant-missing "Game: Minecraft fake-2 (obfuscated)"
expect variant-missing "Mod variant-mod (variant-mod 0.0.0) has no variant for Minecraft fake-2 (obfuscated). It was baked for [fake-1]"
expect variant-missing "Mod hello-mod was never baked"

# several mods without a variant: all named at once, each with the advice that fits
JAVA_OPTS="-Dmiracle.gameVersion=1.18.2 -Dmiracle.obfuscated=true" run_with variant-old \
    "$T/variant-mod.jar" "$T/modern-mod.jar" "$ROOT/build/miracle-toolchain.jar"
expect_code variant-old 1
expect variant-old "3 mods have nothing for Minecraft 1.18.2 (obfuscated):"
expect variant-old "runs on 1.21.11 and 26.x only. A mod for 1.18.2 is plain RGCT"
expect variant-old "Mod modern-mod (modern-mod 0.0.0) has no variant for Minecraft 1.18.2 (obfuscated): it was made for 1.21.11 and newer"
expect variant-old "It was baked for [fake-1] and checked on []. Obfuscated names differ"   # no release numbers: no "older"

JAVA_OPTS=-Dmiracle.gameVersion=fake-3 run_with variant-unchecked "$T/variant-mod.jar"
expect_code variant-unchecked 0
expect variant-unchecked "Mod variant-mod was checked on [], not on fake-3"
expect variant-unchecked "[variant-mod] running the plain classes"

# --- OSHI: bake once against the dictionaries, run on the obfuscated game --------------------
BAKED="$ROOT/build/test-baked"
rm -rf "$BAKED" && mkdir -p "$BAKED"
cp "$M/hello-mod.jar" "$T/intercept-mod.jar" "$T/stack-a.jar" "$T/stack-b.jar" \
   "$T/clash-a.jar" "$T/clash-hi.jar" "$T/fly-mod.jar" "$T/wings-mod.jar" "$T/redirect-mod.jar" "$T/whisper-mod.jar" "$BAKED/"
out="$("$JAVA" -jar build/miracle-bake.jar --native fake=build/fake-minecraft.jar \
        --obf fake-obf=build/fake-minecraft-obf.jar,test-fixtures/fake-obf-game/mappings.txt "$BAKED"/*.jar 2>&1)"
expect bake "[bake] intercept-mod.jar"
expect bake "MISSING 1:"
expect bake "RGCT target net.minecraft.world.entity.player.Player#fly"
expect bake "not baked. Drop this version, or add a fallback for what's missing (fallback/fake-obf/src in the mod's sources)."
[ "$(grep -c "game references translated.*, baked" <<< "$out")" -eq 9 ] && pass=$((pass + 1)) \
    || { fail=$((fail + 1)); echo "FAIL [bake]: expected 9 baked mods"; echo "$out"; }
expect bake "[bake] wings-mod.jar (1 classes, fallbacks for [fake-obf])"
expect bake "5 game references translated, 1 fallback method(s) + 1 added, baked"
expect bake "note: added test.wings.WingsMod#label(Lnet/minecraft/world/entity/player/Player;)Ljava/lang/String;"

# --- OSHI through a library: a mod class extends a library class that extends a game class ----
cp "$T/heir-lib.jar" "$T/heir-mod.jar" "$BAKED/"
out="$("$JAVA" -jar build/miracle-bake.jar --native fake=build/fake-minecraft.jar \
        --obf fake-obf=build/fake-minecraft-obf.jar,test-fixtures/fake-obf-game/mappings.txt "$BAKED/heir-mod.jar" 2>&1)"
expect bake-heir-blind "into libraries unchecked"           # without --lib, the baker can't see through heir-lib
out="$("$JAVA" -jar build/miracle-bake.jar --lib "$BAKED/heir-lib.jar" --native fake=build/fake-minecraft.jar \
        --obf fake-obf=build/fake-minecraft-obf.jar,test-fixtures/fake-obf-game/mappings.txt \
        "$BAKED/heir-lib.jar" "$BAKED/heir-mod.jar" 2>&1)"
expect_not bake-heir "into libraries unchecked"
expect bake-heir "[bake] heir-mod.jar"
GAME_JAR="$ROOT/build/fake-minecraft-obf.jar" run_with obf-heir "$BAKED/heir-lib.jar" "$BAKED/heir-mod.jar"
expect_code obf-heir 0
expect obf-heir "[heir-mod] Arthur scores 8 and is blessed"
run_with heir-native "$BAKED/heir-lib.jar" "$BAKED/heir-mod.jar"
expect heir-native "[heir-mod] Arthur scores 8 and is blessed"

# --- OSHI fallbacks: the hole is filled only where the fallback applies -----------------------
GAME_JAR="$ROOT/build/fake-minecraft-obf.jar" run_with obf-wings "$BAKED/wings-mod.jar"
expect_code obf-wings 0
expect obf-wings "OSHI: wings-mod uses its variant baked for fake-obf"
expect obf-wings "[wings-mod] main onLaunch"                                # untouched method kept
expect obf-wings "[wings-mod] no wings in this version, Steve jumps instead #1" # fallback + real flap() + real field
expect obf-wings "jumpPower=0.84"                                          # serializable lambda from the fallback
expect obf-wings "<- wings-mod  [modifies return]"                         # EffectScan found the renamed lambda
expect_not obf-wings "flap #"

run_with wings-native "$BAKED/wings-mod.jar"                               # readable game: no variant, main code
expect_code wings-native 0
expect wings-native "fly                          @HEAD             <- wings-mod"
expect_not wings-native "uses its variant"
expect wings-native "jumpPower=0.42"

# --- OSHI fallbacks with nested classes: whole replacements, renamed anonymous ones, orphans dropped
cp "$T/nest-mod.jar" "$BAKED/"
out="$("$JAVA" -jar build/miracle-bake.jar --native fake=build/fake-minecraft.jar \
        --obf fake-obf=build/fake-minecraft-obf.jar,test-fixtures/fake-obf-game/mappings.txt "$BAKED/nest-mod.jar" 2>&1)"
expect bake-nest "fake-obf  obfuscated    ok, 2 game references translated, 4 fallback method(s), 3 fallback class(es), baked"
expect bake-nest "note: replaced test.nest.Perch#on(Lnet/minecraft/world/entity/Wings;)Ljava/lang/String; with #on(Lnet/minecraft/world/entity/player/Player;)Ljava/lang/String; (abstract; its types aren't in this version)"
expect bake-nest "note: replaced test.nest.NestMod#perch(Lnet/minecraft/world/entity/Wings;)Ljava/lang/String; with #perch(Lnet/minecraft/world/entity/player/Player;)Ljava/lang/String; (its types aren't in this version)"
expect bake-nest "note: added class test.nest.NestMod\$fallback\$fake_obf\$1"
expect bake-nest "note: replaced class test.nest.NestMod\$Feathers"
expect bake-nest "note: added class test.nest.NestMod\$Step"
expect bake-nest "note: dropped test.nest.NestMod\$1 (only replaced code used it)"
expect bake-nest "note: dropped 2 lambda bodies in test.nest.NestMod (only replaced code used them)"  # not kept()'s
GAME_JAR="$ROOT/build/fake-minecraft-obf.jar" run_with obf-nest "$BAKED/nest-mod.jar"
expect_code obf-nest 0
expect obf-nest "[nest-mod] a fallback's anonymous walk, calm step by step / no feathers in this version / kept calm"
run_with nest-native "$BAKED/nest-mod.jar"
expect_code nest-native 0
expect nest-native "[nest-mod] an anonymous flight / feathers / kept calm"
expect nest-native "Alex flies"

OBF="$ROOT/build/fake-minecraft-obf.jar"
GAME_JAR="$OBF" run_with obf-vanilla
expect obf-vanilla "Game: Minecraft fake-obf (obfuscated)"
expect obf-vanilla "jumpPower=0.42"

GAME_JAR="$OBF" run_with obf-whisper "$BAKED/whisper-mod.jar"
expect_code obf-whisper 0
expect obf-whisper "OSHI: whisper-mod uses its variant baked for fake-obf"
expect obf-whisper "secret=PSST!"
expect obf-whisper "describe=player, creature"

GAME_JAR="$OBF" run_with obf-intercept "$BAKED/intercept-mod.jar"
expect_code obf-intercept 0
expect obf-intercept "OSHI: intercept-mod uses its variant baked for fake-obf"
expect obf-intercept "jumpPower=0.84"
expect obf-intercept "Steve takes 5.0 damage from reduced zombie"          # a(F,String), not a() or a(J,D,Z,C)
expect obf-intercept "[intercept-mod] explosion cancelled"
expect_not obf-intercept "[FakeMinecraft] BOOM"
expect obf-intercept "move 20 0.5 true x -> 1020.5"
expect obf-intercept "moved=1020.75"
expect obf-intercept "motd=miracle, self=null"
expect obf-intercept "nobody score=1337"                                   # ((Player) self) became ((o.a) self)
expect obf-intercept "ticks=101"

GAME_JAR="$OBF" run_with obf-stack "$BAKED/intercept-mod.jar" "$BAKED/stack-a.jar" "$BAKED/stack-b.jar"
expect_code obf-stack 0
expect obf-stack "jumpPower=1.56"
expect obf-stack "[stack-b] sees jump power 0.42"                          # method ref + helper, baked
expect obf-stack "ticks=50"
expect obf-stack "o.a  (net.minecraft.world.entity.player.Player)"
expect obf-stack "e()F (getJumpPower)"

GAME_JAR="$OBF" run_with obf-hello "$BAKED/hello-mod.jar"
expect_code obf-hello 0
expect obf-hello "[hello-mod] hop, bytecode patch for Steve"
expect obf-hello "[hello-mod] constructor done, self is a Player: true"   # instanceof Player -> o.a
expect obf-hello "[hello-mod] getScore returning for 'Steve'"

GAME_JAR="$OBF" run_with obf-prio "$BAKED/clash-a.jar" "$BAKED/clash-hi.jar"
expect_code obf-prio 0
expect obf-prio "motd=HI"

GAME_JAR="$OBF" run_with obf-redirect "$BAKED/redirect-mod.jar"
expect_code obf-redirect 0
expect obf-redirect "title=redirected/Mr. Steve"                     # Player::motd baked to o.a::g
expect obf-redirect "~Steve JUMPS"
expect obf-redirect "badge=!evetS~"
expect obf-redirect "status=gone"                                    # Entity::isAlive baked to o.b::k, called as o.a.k()
expect obf-redirect "[replaces o.a.c()Ljava/lang/String;]"

GAME_JAR="$OBF" run_with obf-fly "$BAKED/fly-mod.jar"
expect_code obf-fly 1
expect obf-fly "Mod fly-mod (fly-mod 0.0.0) has no variant for Minecraft fake-obf (obfuscated). It was baked for [] and checked on [fake]"

GAME_JAR="$OBF" run_with obf-unbaked "$M/hello-mod.jar"
expect obf-unbaked "Mod hello-mod was never baked, and Minecraft fake-obf is obfuscated."
expect obf-unbaked "RGCT: hello-mod hook(s) net.minecraft.world.entity.player.Player, but this game has no such class. Minecraft fake-obf is obfuscated: the mod needs a variant baked for it"

# --- MiracleToolChain command line (offline parts) --------------------------------------------
CLI_HOME="$ROOT/build/test-cli"
rm -rf "$CLI_HOME" && mkdir -p "$CLI_HOME"
cli() { out="$(cd "$CLI_HOME" && MIRACLE_HOME="$CLI_HOME/cache" "${MIRACLE[@]}" "$@" 2>&1)"; code=$?; }

cli help
expect_code cli-help 0
expect cli-help "Forge hammers, Fabric stitches, we just pray."
expect cli-help "miracle genesis <name>          (new)"

cli genesis holy-hops --minecraft 26.2 --package org.example.hops
expect_code genesis 0
expect genesis "In the beginning there was nothing. Then there was Holy Hops."
for f in miracle.mod.toml miracle.project.toml src/org/example/hops/HolyHops.java .gitignore fallback/README.md; do
    if [ -f "$CLI_HOME/holy-hops/$f" ]; then pass=$((pass + 1)); else fail=$((fail + 1)); echo "FAIL [genesis]: no $f"; fi
done
grep -q 'entrypoint = "org.example.hops.HolyHops"' "$CLI_HOME/holy-hops/miracle.mod.toml" && pass=$((pass + 1)) \
    || { fail=$((fail + 1)); echo "FAIL [genesis]: wrong entrypoint"; }
grep -q 'minecraft = "26.2"' "$CLI_HOME/holy-hops/miracle.project.toml" && pass=$((pass + 1)) \
    || { fail=$((fail + 1)); echo "FAIL [genesis]: wrong minecraft"; }

cli genesis holy-hops --minecraft 26.2
expect_code genesis-again 1
expect genesis-again "HERESY:"
expect genesis-again "already exists and isn't empty. Creation happens ex nihilo."

cli bake
expect_code bake-nowhere 1
expect bake-nowhere "HERESY: No miracle.project.toml here or in any parent folder. Start one with: miracle genesis my-mod"

cli smite
expect_code unknown 1
expect unknown "HERESY: 'smite' is not in the scripture."
expect yukari "  Yukari, from a gap: \""
out="$(cd "$CLI_HOME" && MIRACLE_YUKARI=0 "${MIRACLE[@]}" smite 2>&1)"
expect_not yukari-asleep "Yukari"
for plain in "MIRACLE_REMARKS=0" "JDK_JAVA_OPTIONS=-Dmiracle.remarks=false"; do
    out="$(cd "$CLI_HOME" && env "$plain" "${MIRACLE[@]}" smite 2>&1)"
    expect_not "yukari-asleep, plainly ($plain)" "Yukari"
    expect "yukari-asleep, plainly ($plain)" "HERESY: 'smite' is not in the scripture."
done

(cd "$CLI_HOME/holy-hops" && MIRACLE_HOME="$CLI_HOME/cache" "${MIRACLE[@]}" pray > "$CLI_HOME/pray.log" 2>&1); code=$?; out="$(cat "$CLI_HOME/pray.log")"
expect_code pray-what 1
expect pray-what "pray for what? miracle pray client, or miracle pray server"

# --- rituals and the useful ones -------------------------------------------------------------
export MIRACLE_IMPATIENT=1
pcli() { out="$(cd "$CLI_HOME/holy-hops" && MIRACLE_HOME="$CLI_HOME/cache" "${MIRACLE[@]}" "$@" 2>&1)"; code=$?; }

cli gradle
expect_code gradle 0
expect gradle "Starting a Gradle Daemon (subsequent builds will be faster)"
expect gradle "BUILD SUCCESSFUL in 5m 3s"
expect gradle "...just kidding. There is no Gradle here, and nothing was built."

cli forge
expect_code forge 1
expect forge "'forge' is not a miracle command. Did you mean:"

cli fast --seconds 1
expect_code fast 0
expect fast "The fast is over. You have built nothing, and you are better for it."
# the plain name of the impatience: no pause either, with MIRACLE_IMPATIENT out of the way
started=$(date +%s)
out="$(cd "$CLI_HOME" && env -u MIRACLE_IMPATIENT MIRACLE_NO_PAUSES=1 "${MIRACLE[@]}" fast --seconds 5 2>&1)"; code=$?
expect_code fast-no-pauses 0
expect fast-no-pauses "The fast is over. You have built nothing, and you are better for it."
if [ $(( $(date +%s) - started )) -lt 4 ]; then pass=$((pass + 1)); else fail=$((fail + 1)); echo "FAIL [fast-no-pauses]: MIRACLE_NO_PAUSES still paused"; fi

cli tithe
expect tithe "has been offered."
expect tithe "Nothing was deleted."

pcli heresy
expect_code heresy-clean 0
expect heresy-clean "No heresy found"
mkdir -p "$CLI_HOME/holy-hops/src/org/example/hops"
printf 'package org.example.hops;\nimport net.minecraftforge.fml.common.Mod;\nimport org.spongepowered.asm.mixin.Mixin;\n// TODO: repent\n// FIXME the mixins /* */\nclass Sinner {}\n' \
    > "$CLI_HOME/holy-hops/src/org/example/hops/Sinner.java"
pcli heresy
expect_code heresy 1
expect heresy "The Inquisition has found 2 heresies:"
expect heresy "Forge. The hammer has fallen"
expect heresy "Mixin. Cringe, as foretold"
expect heresy "Penance: 2 Hail Maries, and a rewrite with RGCT."

pcli messages
expect messages "2 message(s) left by past Tarnished:"
expect messages "Try repent"
expect messages "Be wary of the mixins"
expect_not messages "/*"
rm "$CLI_HOME/holy-hops/src/org/example/hops/Sinner.java"

pcli bonfire
expect_code bonfire-nothing 1
expect bonfire-nothing "No worlds yet"
mkdir -p "$CLI_HOME/holy-hops/run/server-26.2/world/region" "$CLI_HOME/holy-hops/run/server-26.2/logs"
echo "old" > "$CLI_HOME/holy-hops/run/server-26.2/world/level.dat"
echo "log" > "$CLI_HOME/holy-hops/run/server-26.2/logs/latest.log"
pcli bonfire
expect_code bonfire 0
expect bonfire "BONFIRE LIT"
echo "wrecked" > "$CLI_HOME/holy-hops/run/server-26.2/world/level.dat"
pcli grace rest
expect_code grace-rest 0
expect grace-rest "You rested at the site of grace."
grep -qx old "$CLI_HOME/holy-hops/run/server-26.2/world/level.dat" && pass=$((pass + 1)) \
    || { fail=$((fail + 1)); echo "FAIL [grace-rest]: world not restored"; }
pcli bonfire list
expect bonfire-list "_before-rest"
# A running game holds its world's session.lock: lighting needs --anyway, resting refuses.
"$JAVA" test-fixtures/LockHolder.java "$CLI_HOME/holy-hops/run/server-26.2/world/session.lock" > "$CLI_HOME/lock.out" 2>&1 &
holder=$!
for _ in $(seq 1 50); do grep -q holding "$CLI_HOME/lock.out" 2>/dev/null && break; sleep 0.2; done
pcli bonfire
expect_code bonfire-busy 1
expect bonfire-busy "The game is running in run/server-26.2/world"
pcli grace --anyway
expect_code grace-anyway 0
expect grace-anyway "lighting anyway, as asked"
expect grace-anyway "SITE OF GRACE DISCOVERED"
pcli bonfire rest
expect_code bonfire-rest-busy 1
expect bonfire-rest-busy "would save over the world you rest at"
kill "$holder" 2>/dev/null; wait "$holder" 2>/dev/null
pcli bonfire list
expect_code bonfire-free 0

pcli exorcise
expect_code exorcise-dry 0
expect exorcise-dry "run/server-26.2/logs"
expect exorcise-dry "Say the words to cast them out: miracle exorcise --yes"
# A leftover from a wipe Windows didn't let finish: swept up by the next one.
mkdir -p "$CLI_HOME/holy-hops/run/server-26.2/logs.old-deadbeef/stuck" && touch "$CLI_HOME/holy-hops/run/server-26.2/logs.old-deadbeef/stuck/x.log"
pcli exorcise --yes
expect exorcise "The power of Miracle compels you!"
[ ! -e "$CLI_HOME/holy-hops/run/server-26.2/logs.old-deadbeef" ] && [ -z "$(ls -d "$CLI_HOME"/holy-hops/run/server-26.2/logs.old-* 2>/dev/null)" ] \
    && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [exorcise-sweep]: leftovers stayed"; }
[ ! -e "$CLI_HOME/holy-hops/run/server-26.2/logs" ] && [ -e "$CLI_HOME/holy-hops/run/server-26.2/world/level.dat" ] \
    && [ -d "$CLI_HOME/holy-hops/run/server-26.2/bonfires" ] && pass=$((pass + 1)) \
    || { fail=$((fail + 1)); echo "FAIL [exorcise]: took the wrong things"; }

pcli scribe entity ghoul --model
expect_code scribe-model 0
expect scribe-model "wrote assets/holy_hops/geo/ghoul.geo.json"
expect scribe-model "wrote assets/holy_hops/textures/entity/ghoul.png"
expect scribe-model ".sculpted().spawnEgg()"
out="$("$JAVA" -cp build/miracle-loader.jar:build/miracle-toolchain.jar io.github.hronosin.miracle.toolchain.SelfTest \
    --geometry "$CLI_HOME/holy-hops/resources/assets/holy_hops/geo/ghoul.geo.json" 2>&1)"; code=$?
expect_code scribe-model-reads 0
expect scribe-model-reads "geometry 64x64: body, rightLeg, leftLeg, head, rightArm, leftArm"
out="$("$JAVA" -cp build/miracle-loader.jar:build/miracle-toolchain.jar io.github.hronosin.miracle.toolchain.SelfTest \
    --geometry examples/hallelujah/resources/assets/hallelujah/geo/heretic.geo.json 2>&1)"; code=$?
expect heretic-model "geometry 64x64: body, rightLeg, leftLeg, head, rightArm, leftArm, horn, book, horn_r1"
pcli scribe item wafer --model
expect_code scribe-model-item 1
expect scribe-model-item "--model is for entities"
pcli scribe fluid holy_water
expect_code scribe-fluid 0
expect scribe-fluid "wrote assets/holy_hops/blockstates/holy_water.json"
expect scribe-fluid "wrote assets/holy_hops/items/holy_water_bucket.json"
expect scribe-fluid "wrote data/minecraft/tags/fluid/water.json"
expect scribe-fluid 'Creation.fluid("holy_water")'
pcli scribe fluid wine
out="$(cat "$CLI_HOME/holy-hops/resources/data/minecraft/tags/fluid/water.json")"
expect scribe-fluid-tag '"holy_hops:flowing_holy_water",'
expect scribe-fluid-tag '"holy_hops:flowing_wine"'
out="$(cat "$CLI_HOME/holy-hops/resources/assets/holy_hops/lang/en_us.json")"
expect scribe-fluid-names '"item.holy_hops.holy_water_bucket": "Holy Water Bucket"'
pcli scribe particle spark
expect_code scribe-particle 0
expect scribe-particle "wrote assets/holy_hops/particles/spark.json"
expect scribe-particle "wrote assets/holy_hops/textures/particle/spark.png"
expect scribe-particle 'Hawking.radiation("holy_hops:spark")'
out="$(cat "$CLI_HOME/holy-hops/resources/assets/holy_hops/particles/spark.json")"
expect scribe-particle-list '"textures": [ "holy_hops:spark" ]'
pcli scribe nebula mist
expect_code scribe-nebula 0
expect scribe-nebula "wrote assets/holy_hops/particle_effects/mist.json"
expect scribe-nebula "wrote assets/holy_hops/textures/particle/mist.png"
expect scribe-nebula 'Hawking.nebula("holy_hops:mist")'
out="$(cat "$CLI_HOME/holy-hops/resources/assets/holy_hops/particle_effects/mist.json")"
expect scribe-nebula-file '"identifier": "holy_hops:mist"'
expect scribe-nebula-file '"texture": "textures/particle/mist"'

# --- ascend: everything short of the network ------------------------------------------------
pcli ascend
expect_code ascend-where 1
expect ascend-where "ascend where? miracle ascend modrinth, or miracle ascend github"
pcli ascend modrinth --no-build
expect_code ascend-nothing 1
expect ascend-nothing "Nothing to offer: build/holy-hops-0.1.0.jar doesn't exist."
mkdir -p "$CLI_HOME/holy-hops/build"
( cd "$CLI_HOME" && rm -rf jarroot && mkdir -p jarroot/META-INF/miracle \
    && printf 'baked = ["1.21.11"]\nchecked = ["26.2", "26.3"]\n' > jarroot/META-INF/miracle/bake.toml \
    && "${JAVA_HOME:+$JAVA_HOME/bin/}jar" --create --file holy-hops/build/holy-hops-0.1.0.jar -C jarroot . )
pcli ascend modrinth --no-build --dry-run
expect_code ascend-noproject 1
expect ascend-noproject "Which Modrinth project?"
pcli ascend modrinth --no-build --dry-run --project holy-hops -m "Amen"
expect_code ascend-dry 0
expect ascend-dry "Minecraft:  26.3, 26.2, 1.21.11  (what the bake checked or baked, nothing more)"
expect ascend-dry '"game_versions": ["26.3", "26.2", "1.21.11"]'
expect ascend-dry '"loaders": ["miracle"]'
expect ascend-dry '"changelog": "Amen"'
expect ascend-dry '"version_type": "release"'
pcli ascend github --no-build --dry-run --repo me/holy-hops --type beta
expect_code ascend-gh-dry 0
expect ascend-gh-dry "repository: me/holy-hops, tag v0.1.0"
expect ascend-gh-dry '"prerelease": true'
out="$(cd "$CLI_HOME/holy-hops" && env -u MODRINTH_TOKEN MIRACLE_HOME="$CLI_HOME/cache" "${MIRACLE[@]}" \
    ascend modrinth --no-build --project holy-hops 2>&1)"; code=$?
expect_code ascend-notoken 1
expect ascend-notoken "MODRINTH_TOKEN isn't set."

cli zandatsu "$ROOT/build/test-mods/needs-lib.jar"
expect_code zandatsu 0
expect zandatsu "BLADE MODE. Cutting needs-lib.jar"
expect zandatsu "Spine:      org.test.needslib.NeedsLib"
expect zandatsu "ZANDATSU! 1 class(es) taken. Rules of Nature."
expect zandatsu "Reaches for: nothing outside the game"
cli zandatsu "$ROOT/build/test-mods/nosy-mod.jar"
expect zandatsu-reach "Reaches for (what its code names; reflection can hide more, and naming isn't misusing):"
expect zandatsu-reach "! starts processes"
expect zandatsu-reach "in org.test.nosy.Nosy: java.lang.ProcessBuilder"
expect zandatsu-reach "! uses the network"
expect zandatsu-reach "java.net.http.HttpClient"
expect zandatsu-reach "  writes, moves or deletes files"
expect zandatsu-reach "java.nio.file.Files.writeString"
expect zandatsu-reach "java.lang.System.exit"
if [ -f "$ROOT/build/hallelujah.jar" ]; then   # built only when a real Minecraft jar is around
    cli zandatsu "$ROOT/build/hallelujah.jar"
    expect zandatsu-hallelujah "Creation.shrine"
    expect zandatsu-hallelujah "Creation.reliquary"
    expect zandatsu-hallelujah "Creation.vision"
    expect zandatsu-hallelujah "Vision.caption"
    expect zandatsu-hallelujah "Baked for:  1.21.11"
fi
cli zandatsu "$ROOT/build/test-mods/patron-lib.jar"
expect zandatsu-patches "Patches:    Player"

cli fabric
expect fabric-alias "'fabric' is not a miracle command."
cli fast --seconds soon
expect_code fast-bad 1
expect fast-bad "HERESY: --seconds wants a whole number of seconds, not 'soon'"
cli genesis "9Holy Relics!" --minecraft 26.2
grep -q 'id = "holy-relics"' "$CLI_HOME/9Holy Relics!/miracle.mod.toml" && pass=$((pass + 1)) \
    || { fail=$((fail + 1)); echo "FAIL [genesis-id]: trailing punctuation kept in the id"; }
pcli pray altar --no-build
expect_code pray-bad-side 1
expect pray-bad-side "HERESY: pray what? client or server, not 'altar'"

cli dictionary --list
expect dictionary-empty "No dictionaries yet."

cli genesis --templates
expect templates "grace       Elden Ring"
cli genesis stylish-mod --template stylish --minecraft 26.2
expect_code template 0
grep -q 'depends = \["miracle-toolchain>=1.0.0"\]' "$CLI_HOME/stylish-mod/miracle.mod.toml" \
    && grep -q "Smokin' Sexy Style" "$CLI_HOME/stylish-mod/src/com/example/stylishmod/StylishMod.java" \
    && ! grep -q "__" "$CLI_HOME/stylish-mod/src/com/example/stylishmod/StylishMod.java" && pass=$((pass + 1)) \
    || { fail=$((fail + 1)); echo "FAIL [template]: bad stylish project"; }
cli genesis nope --template bloodborne
expect_code template-bad 1
expect template-bad "No template called 'bloodborne'."

pcli scribe item holy_wafer
expect_code scribe-item 0
expect scribe-item "wrote assets/holy_hops/items/holy_wafer.json"
expect scribe-item "wrote assets/holy_hops/textures/item/holy_wafer.png"
pcli scribe block altar --title "Altar of Miracles"
expect scribe-block "wrote data/holy_hops/loot_table/blocks/altar.json"
expect scribe-block "wrote assets/holy_hops/blockstates/altar.json"
R="$CLI_HOME/holy-hops/resources"
grep -q '"item.holy_hops.holy_wafer": "Holy Wafer"' "$R/assets/holy_hops/lang/en_us.json" \
    && grep -q '"block.holy_hops.altar": "Altar of Miracles"' "$R/assets/holy_hops/lang/en_us.json" \
    && [ "$(head -c 8 "$R/assets/holy_hops/textures/block/altar.png" | od -An -tx1 | tr -d ' \n')" = "89504e470d0a1a0a" ] \
    && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [scribe]: lang or texture wrong"; }
pcli scribe item holy_wafer
expect scribe-again "kept  assets/holy_hops/items/holy_wafer.json (exists; --force to overwrite)"
pcli scribe potion x
expect_code scribe-bad 1
expect scribe-bad "HERESY: scribe what?"

# sounds: a mono Ogg Vorbis is copied as it is; anything else needs ffmpeg, hidden from it here
SND="$CLI_HOME/sounds" && rm -rf "$SND" && mkdir -p "$SND"
{ printf 'OggS\000\002'; printf '\000%.0s' $(seq 20); printf '\001\036\001vorbis\000\000\000\000\001'; printf '\000%.0s' $(seq 30); } > "$SND/chime.ogg"
{ printf 'OggS\000\002'; printf '\000%.0s' $(seq 20); printf '\001\023OpusHead\001\002'; printf '\000%.0s' $(seq 30); } > "$SND/opus.ogg"
printf 'RIFF....WAVEfmt ' > "$SND/bell.wav"
nopath() { out="$(cd "$CLI_HOME/holy-hops" && PATH=/nonexistent MIRACLE_HOME="$CLI_HOME/cache" "${MIRACLE[@]}" "$@" 2>&1)"; code=$?; }
nopath scribe sound chime "$SND/chime.ogg"
expect_code scribe-sound 0
expect scribe-sound "wrote assets/holy_hops/sounds/chime.ogg (Ogg Vorbis, mono, copied as it is)"
expect scribe-sound "It is sung. holy_hops:chime is a sound now"
nopath scribe sound chime "$SND/chime.ogg" --title "Chimes ring"
expect scribe-sound-variant "wrote assets/holy_hops/sounds/chime_2.ogg"
expect scribe-sound-variant "[chime, 2 variants]"
grep -q '"subtitles.holy_hops.chime": "Chimes ring"' "$R/assets/holy_hops/lang/en_us.json" \
    && grep -q '"name": "holy_hops:chime_2"' "$R/assets/holy_hops/sounds.json" \
    && cmp -s "$SND/chime.ogg" "$R/assets/holy_hops/sounds/chime.ogg" \
    && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [scribe-sound]: sounds.json, subtitle or file wrong"; }
nopath scribe sound bell "$SND/bell.wav"
expect_code scribe-sound-no-ffmpeg 1
expect scribe-sound-no-ffmpeg "Can't convert bell.wav: that needs ffmpeg"
expect scribe-sound-no-ffmpeg "winget install Gyan.FFmpeg"
[ ! -e "$R/assets/holy_hops/sounds/bell.ogg" ] && [ ! -e "$R/assets/holy_hops/sounds/bell.ogg.part" ] \
    && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [scribe-sound-no-ffmpeg]: left something behind"; }
nopath scribe sound theme "$SND/opus.ogg" --music
expect_code scribe-sound-opus 1
expect scribe-sound-opus "Can't convert opus.ogg"
pcli scribe sound bell
expect_code scribe-sound-bad 1
expect scribe-sound-bad "scribe sound <name> <file>"
pcli scribe item wafer2 --music
expect scribe-sound-music "--music is for sounds"
unset MIRACLE_IMPATIENT

# --- the library's own self-test (Telepathy's scrolls, litanies, Inquisition) -------------------
if [ -f build/miracle-toolchain.jar ]; then
    out="$("$JAVA" -cp build/miracle-loader.jar:build/miracle-toolchain.jar io.github.hronosin.miracle.toolchain.SelfTest 2>&1)"
    code=$?
    expect_code selftest 0
    expect selftest " 0 failed"
    expect selftest "ok    names never cross the wire"
    expect selftest "ok    a missing mod is named"
    expect selftest "ok    one-sided mods are nobody's business"
    expect selftest "ok    sacraments: load order doesn't matter"
    expect selftest "ok    blessings: what Prophecy reads of a tie's words (1.45): suggest and insist, at a priority like set"
    expect selftest "ok    blessings: each value's merge is neutral: damage as two blows in the frames, the rest by the dice"
    expect selftest "ok    sacraments: a disagreement is reported once, naming both"
    expect selftest "ok    sacraments: a mod's later word stands, by whichever of two names it came"
    expect selftest "ok    sacraments: a word taken back leaves the others' standing"
    expect selftest "ok    sacraments: taking back what wasn't said changes nothing"
    expect selftest "ok    sacraments: a later word whose value is dropped leaves the mod with none, not its earlier one"
    expect selftest "ok    sacraments: 300 load orders, one outcome and the same reports"
    expect selftest "ok    sacraments: weathering is a sacrament of its own (its hooks aren't the tools')"
    expect selftest "ok    sacraments: the game's own transforms go through the tools' hook (Vicar.transform)"
    expect selftest "ok    sacraments: a transform for anything but an axe, a hoe or a shovel is refused, saying so"
    expect selftest "ok    sacraments: libraries' transforms go by tool, then by mod id, each mod's in the order given (not as they came)"
    expect selftest "ok    tags: a word on a tag is a word on everything in it, and nothing else"
    expect selftest "ok    tags: a mod's word on the thing beats its later word on a tag"
    expect selftest "ok    tags: of two tags holding a thing, a mod's later word counts"
    expect selftest "ok    tags: between mods the first by id stands, its word on a tag or not"
    expect selftest "ok    tags: a disagreement asked about again is still reported once"
    expect selftest "ok    tags: a word on a tag taken back, the other's stands"
    expect selftest "ok    tags: who's in a tag isn't asked when nobody's word on it could count"
    expect selftest "ok    tags: a word on the thing that resolves to nothing still beats the tag"
    expect selftest "ok    tags: so a datapack taking birch out of the tag takes it out of the word"
    expect selftest "ok    tags: 300 load orders of words on tags and things, one outcome"
    expect selftest "ok    sacraments: every method's sacrament, and nothing else's (Vicar.prepare's names)"
    expect selftest "ok    rosary: a subject starts in the initial state, its entering hooks run as START"
    expect selftest "ok    rosary: an event moves, leaving and entering in order, then onMove"
    expect selftest "ok    rosary: after(ACTIVE, 3) moves on the third tick, whileIn running on each of the three"
    expect selftest "ok    rosary: a move's own hook runs after leaving and before entering"
    expect selftest "ok    rosary: a guard refuses, and the next move that fits is taken"
    expect selftest "ok    rosary: a timer its guard refuses is tried again each tick; its ticks asked of the subject"
    expect selftest "ok    rosary: onAny moves from whatever state, after the state's own moves"
    expect selftest "ok    rosary: stay() handles the event without leaving, and the time in the state goes on"
    expect selftest "ok    rosary: a move to the same state leaves and enters it again, its time from zero"
    expect selftest "ok    rosary: entering a state inside another enters the outer one first"
    expect selftest "ok    rosary: a move between two states inside one leaves the outer one alone, and its time goes on"
    expect selftest "ok    rosary: an event the inner state doesn't handle goes to the outer one, leaving inner first"
    expect selftest "ok    rosary: the outer state's timer counts from entering it, through moves inside"
    expect selftest "ok    rosary: an event fired from a hook waits until the move under way is done"
    expect selftest "ok    rosary: hooks firing into each other forever are stopped, saying so"
    expect selftest "ok    rosary: subjects are ticked in the order they appeared; those refused are forgotten"
    expect selftest "ok    rosary: describing a machine after it went to work is refused"
    expect selftest "ok    rosary: two states that print the same are refused when it goes to work"
    expect selftest "ok    rosary: a hook that throws is named, with the machine, the subject and the move"
    expect selftest "ok    rosary: restored where it was, the entering hooks run again (outer first)"
    expect selftest "ok    rosary: a keeper's memory is where a subject starts, resuming"
    expect selftest "ok    rosary: eight threads at one subject: every event and tick counted"
    # mod data (Sacristy, or ModData) and attachments (Phylactery, or Attachments), since 1.45
    for c in "data: every type survives the text form" \
             "data: reading the wrong type says what's there" \
             "data: a broken file names its line" \
             "data: putting the same value changes nothing" \
             "data: names that would leave the folder are refused" \
             "data: mod ids are checked" \
             "data: links out of the folder are refused" \
             "data: unchanged books aren't written again" \
             "data: saved, read back; the old file is the backup" \
             "data: kept state is written when it changes, and read back" \
             "data: a power cut mid-write leaves the old file whole" \
             "data: a power cut between the moves loses nothing" \
             "data: an unreadable file is set aside, the backup read, and it says so" \
             "data: no end line, no trust" \
             "data: a book has a size limit" \
             "attachments: saved ones are kept, unsaved ones aren't, a missing mod's stay" \
             "attachments: a saved value of the wrong type is kept as it was, not lost" \
             "attachments: others see synced values only, the owner their own too" \
             "attachments: through a portal, all but NEVER" \
             "attachments: through death, only what's kept on death" \
             "attachments: a client takes what's shown, keeps its own, ignores the unknown"; do
        expect selftest "ok    $c"
    done
fi

cli confess
expect confess "Forgive me, Father, for I have built mods."
expect confess "not inside a mod project"
expect confess "Aura: "

# --- depends: libraries, order, versions, patrons ----------------------------------------------
run_with depends "$T/needs-lib.jar" "$T/dep-lib.jar" "$T/patron-lib.jar" "$T/victim-mod.jar"
expect_code depends 0
expect depends "Dependency Library (dep-lib 1.2.0), a library"
expect depends "[needs-lib] The Lord is my shepherd; I shall not want for Forge."
expect depends "[needs-lib] order: [dep-lib, patron-lib, a-needs-lib, patron-lib-victim]"
expect depends "[needs-lib] owner: a-needs-lib, psalm owner: dep-lib, String owner: none"
expect depends "[needs-lib] icons: dep-lib assets/psalm.png (3594 bytes), patron-lib null"
expect depends "patron-lib.jar: icon = \"nope.png\", but the jar has no such file. Faceless, then."
expect depends "[needs-lib] dep-lib is a library: true, launched: true, client: true"
expect depends "[patron] launched before transform: false"
expect depends "jumpFromGround"
expect depends "<- a-needs-lib"
expect depends "[patron] jump, on behalf of a-needs-lib"
expect depends "[patron] refused: 'patron-lib' may only patch on behalf of mods that depend on it, and 'patron-lib-victim' doesn't"

run_with too-old "$T/needs-new-lib.jar" "$T/dep-lib.jar"
expect_code too-old 1
expect too-old "Some mods came without what they need:"
expect too-old "needs-new-lib needs dep-lib >= 2.0, but dep-lib 1.2.0 is here. Update it."
expect too-old "needs-new-lib needs miracle >= 99, but miracle 1.55.1 is here. Update it."

run_with ghost-dep "$T/needs-ghost.jar"
expect_code ghost-dep 1
expect ghost-dep "needs-ghost needs holy-grail, which is not in the mods folder."
expect ghost-dep "needs-ghost needs miracle-toolchain, which is not in the mods folder. It's the MiracleToolChain library"

# --- grafts: a mod's interface on a game class, its get/set pairs as fields ------------------------
run_with graft "$T/graft-mod.jar"
expect_code graft 0
expect graft "[graft-mod] jumps=2 tag=hero far=1099511627776 height=1.25 seen=false entity=true via Entity"
expect graft "<graft>                      graft             <- graft-mod  [+ Jumps: jumps int, tag String, far long, height double, seen boolean]"
expect graft "[FakeMinecraft] done"
expect_not graft "Gameplay:"                                         # grafting adds, it changes no rule

JAVA_OPTS="-Dgraft.bad=prefix" run_with graft-prefix "$T/graft-bad.jar"
expect_code graft-prefix 1
expect graft-prefix "mod 'graft-bad', graft test.graftbad.GraftBad\$NoPrefix: jumps()I has to be named graft_bad\$<something>"
JAVA_OPTS="-Dgraft.bad=accessor" run_with graft-accessor "$T/graft-bad.jar"
expect_code graft-accessor 1
expect graft-accessor "is neither a getter (T graft_bad\$add()) nor a setter (void graft_bad\$add(T)); only those become fields"
JAVA_OPTS="-Dgraft.bad=mismatch" run_with graft-mismatch "$T/graft-bad.jar"
expect_code graft-mismatch 1
expect graft-mismatch "graft_bad\$size's getter is int and its setter takes long: one field has one type"
JAVA_OPTS="-Dgraft.bad=extends" run_with graft-extends "$T/graft-bad.jar"
expect_code graft-extends 1
expect graft-extends "a graft can't extend other interfaces (java.lang.Runnable)"
JAVA_OPTS="-Dgraft.bad=twice" run_with graft-twice "$T/graft-bad.jar"
expect_code graft-twice 1
expect graft-twice "mod 'graft-bad' grafts GraftBad.Fine onto net.minecraft.world.entity.Entity, and so does 'graft-bad': once is enough"

# --- operations as calls (since 1.48): a - b, -x, a load's value ---------------------------------------------
run_with scale "$T/scale-mod.jar"
expect_code scale 0
expect scale "[scale] before the sum"
expect scale "[scale] weigh 2001, lean 20"                              # (10 - 5) = 5, loaded as 500; 500 * 3 + 500 * 1; + 1 = 2001
expect scale "modifyResult      <- scale-mod  [load of net]"
expect scale "wrap              <- scale-mod  [operation * of ints]"
expect scale "[replaces negation - of ints]"
for bad in bits type operator; do
    JAVA_OPTS="-Dscale.bad=$bad" run_with "scale-$bad" "$T/scale-mod.jar"
    expect "scale-$bad" "IllegalArgumentException"
done
expect scale-operator "the operator **: + - * / % << >> >>> & | ^"
JAVA_OPTS="-Dscale.bad=encore" run_with scale-encore "$T/scale-mod.jar"
expect_code scale-encore 0
expect scale-encore "operation - of ints #3"

# --- hooks at calls: before, after, the nth, intercepting --------------------------------------------
run_with callsite "$T/callsite-mod.jar"
expect_code callsite 0
expect callsite "[callsite] between print and println, cancel=false"
expect callsite " jumps"
expect callsite "[FakeMinecraft] score=42"
expect callsite "[callsite] before nobody's score, self=null"
expect callsite "[FakeMinecraft] ticks=1"
expect callsite "[callsite] damage is about to be told: 10.0 from zombie"
expect callsite "[FakeMinecraft] BOOM"
expect callsite "[callsite] after the BOOM"
expect callsite "[callsite] title asks a Player for its name"
expect callsite "[FakeMinecraft] title=vanilla/Steve"
expect_not callsite "[callsite] never"
expect callsite "hooks net.minecraft.client.main.Main#main @CALL net.minecraft.world.entity.player.Player.explode()V #5, but that method never makes that call that many times"
expect callsite "@CALL net.minecraft.world.entity.player.Player.getScore()I #1 <- callsite-mod"
expect callsite "intercept@CALL java.io.PrintStream.println(Ljava/lang/String;)V <- callsite-mod  [reads only]"
expect callsite "[callsite] after println, going on"                    # interceptAfterCall
expect callsite "intercept@AFTER_CALL java.io.PrintStream.println(Ljava/lang/String;)V <- callsite-mod"
# in the order the game makes the calls: the intercept between print and println, the hook before the second getScore only
out="$(grep "between print and println\|\[FakeMinecraft\] score=42\|before nobody's score\|nobody score=0" <<< "$out" | tr '\n' '|')"
expect callsite-order "[callsite] between print and println, cancel=false|[FakeMinecraft] score=42|[callsite] before nobody's score, self=null|[FakeMinecraft] nobody score=0|"

# wraps of any number of values written as lambdas (1.55: the loader left them relinked as the fixed
# shapes' and the first use failed with a ClassCastException)
run_with many "$T/many-mod.jar"
expect_code many 0
expect many "[many] damage wrapped: 3 values, 10.0 from zombie"
expect many "[many] move wrapped: [2, 0.5, false, x]"
expect many "[FakeMinecraft] Steve takes 3.0 damage from zombie"          # the wrapper changed a value and called on
expect many "[FakeMinecraft] moved=5.0"                                   # and doubled what the call returned
expect_not many "ClassCastException"
expect_not many "NO MIRACLE"
JAVA_OPTS="-Dcallsite.cancel=true" run_with callsite-cancel "$T/callsite-mod.jar"
expect_code callsite-cancel 0
expect callsite-cancel "[callsite] between print and println, cancel=true"
expect_not callsite-cancel " jumps"
expect callsite-cancel "[FakeMinecraft] ticks=0"                        # cancelled before ticks++
expect_not callsite-cancel "[callsite] after println"

JAVA_OPTS="-Dcallsite.cancelAfter=true" run_with callsite-cancel-after "$T/callsite-mod.jar"
expect_code callsite-cancel-after 0
expect callsite-cancel-after " jumps"                                  # the println made, then cancelled
expect callsite-cancel-after "[callsite] after println, cancelling"
expect callsite-cancel-after "[FakeMinecraft] ticks=0"

# --- wraps: stacked, void, by strings, private and super calls, around a redirect; modifyArg/Result -------
run_with wrap "$T/wrap-mod.jar"
expect_code wrap 0
expect wrap "Steve jumps!"
expect wrap "[wrap] outer, around Steve"
expect wrap "[FakeMinecraft] jumpPower=2.84"                           # (0.42 + 1) * 2: the first wrap is outermost
expect wrap "[FakeMinecraft] score=421"                                # 42 * 10 + 1: outermost changes the result last
expect wrap "[FakeMinecraft] nobody score=1"
expect wrap "[FakeMinecraft] Steve takes 30.0 damage from creeper"
expect wrap "[FakeMinecraft] title=[modded]/STEVE"                     # around a redirect, and by strings
expect wrap "[FakeMinecraft] secret=psst!..."                          # a private call
expect wrap "[FakeMinecraft] describe=player, (entity)"                # a super call
expect wrap "main                         wrap              <- wrap-mod  [net.minecraft.world.entity.player.Player.getJumpPower()F]"
expect wrap "main                         modifyArg 1       <- wrap-mod  [net.minecraft.world.entity.player.Player.damage(FLjava/lang/String;)V]"
expect wrap "has a wrap of net.minecraft.world.entity.player.Player.getScore()I in net.minecraft.world.entity.player.Player#title, but that method never makes that call"
expect wrap "Gameplay: wrap-mod (Player#describe, Player#jumpFromGround, Player#secret, Player#title)"
out="$(cat "$ROOT/build/test-runs/wrap/miracle.lock")"
expect wrap-lock "net.minecraft.client.main.Main#main modifyResult [net.minecraft.world.entity.player.Player.getScore()I] x2"
expect wrap-lock "net.minecraft.world.entity.player.Player#describe wrap [super net.minecraft.world.entity.Entity.describe()Ljava/lang/String;]"

JAVA_OPTS="-Dwrap.skip=true" run_with wrap-skip "$T/wrap-mod.jar"
expect_code wrap-skip 0
expect_not wrap-skip " jumps"
expect wrap-skip "[FakeMinecraft] ticks=1"                            # skipped the println, not the method

JAVA_OPTS="-Dwrap.bad=void" run_with wrap-void "$T/wrap-mod.jar"
expect_code wrap-void 1
expect wrap-void "net.minecraft.world.entity.player.Player.explode()V returns nothing: wrap it with wrapVoid"
JAVA_OPTS="-Dwrap.bad=arg" run_with wrap-arg "$T/wrap-mod.jar"
expect_code wrap-arg 1
expect wrap-arg "takes 2 argument(s), counted from 0 without the receiver: there's no argument 2"
JAVA_OPTS="-Dwrap.bad=shape" run_with wrap-shape "$T/wrap-mod.jar"
expect_code wrap-shape 1
expect wrap-shape "the wrapper's original is a Call0, but the call takes 1 value(s), its receiver first: it's a Redirect.Call1"

# --- stores and lambdas as calls (1.25): hooks around a local's store, a method reference changed -------
JAVA_OPTS="-Dwrap.store=true" run_with wrap-store "$T/wrap-mod.jar"
expect_code wrap-store 0
expect wrap-store "[wrap] before the note's store, total 106"              # total changed after its own store, before this one
expect wrap-store "[FakeMinecraft] pantry=x107"                         # total, 6 when stored, then 106, + 1
expect wrap-store "[FakeMinecraft] shown=<42>"
expect wrap-store "modifyResult      <- wrap-mod  [lambda java.lang.String::valueOf]"

# --- wrapped news (1.24): every one, and the first one's argument --------------------------------------
JAVA_OPTS="-Dwrap.new=true" run_with wrap-new "$T/wrap-mod.jar"
expect_code wrap-new 0
expect wrap-new "[FakeMinecraft] player created: 'Stevey' as a Player"    # the first new's argument, inside the wrap; self in a constructor
expect wrap-new "[wrap] made Stevey"
expect wrap-new "[wrap] made Ghost"                                        # the second: no modifyArg there
expect wrap-new "[FakeMinecraft] nobody score=42"                         # a Ghost has a name
expect wrap-new "main                         wrap              <- wrap-mod  [new net.minecraft.world.entity.player.Player(Ljava/lang/String;)]"

# --- constants as calls (1.24): ldc, bipush, iconst, a string; one never loaded ----------------------
JAVA_OPTS="-Dwrap.constant=true" run_with wrap-constant "$T/wrap-mod.jar"
expect_code wrap-constant 0
expect wrap-constant "[FakeMinecraft] jumpPower=0.84"
expect wrap-constant "[FakeMinecraft] score=43"
expect wrap-constant "[FakeMinecraft] nobody score=-1"
expect wrap-constant "title=vanilla+/Steve"
expect wrap-constant "modifyResult      <- wrap-mod  [constant 0.42:F]"
expect wrap-constant "has a modifyResult of constant 7:J in net.minecraft.world.entity.player.Player#title()Ljava/lang/String;, but that method never loads that constant"

# --- whole methods wrapped (1.24): nested, around the hooks inside, void, static ------------------------
JAVA_OPTS="-Dwrap.whole=true" run_with wrap-whole "$T/wrap-mod.jar"
expect_code wrap-whole 0
expect wrap-whole "[whole] outer, around Steve"
expect wrap-whole "[FakeMinecraft] score=480"                          # ((42 + 5) + 1) * 10: the hook is inside, the first wrapper outermost
expect wrap-whole "[FakeMinecraft] nobody score=60"                    # ((0 + 5) + 1) * 10
expect wrap-whole "[FakeMinecraft] ticks=2"                            # the body called twice
expect wrap-whole "title=<vanilla>/Steve"                              # a static method
expect wrap-whole "getScore()I                  wrapMethod        <- wrap-mod  [the whole method]"
out="$(cat "$ROOT/build/test-runs/wrap-whole/miracle.lock")"
expect wrap-whole-lock "net.minecraft.world.entity.player.Player#getScore()I wrapMethod [the whole method] x2"
JAVA_OPTS="-Dwrap.whole=true -Dwrap.bad=ctor" run_with wrap-whole-ctor "$T/wrap-mod.jar"
expect_code wrap-whole-ctor 1
expect wrap-whole-ctor "a constructor or a static initializer can't be wrapped whole"
JAVA_OPTS="-Dwrap.whole=true -Dwrap.bad=nodesc" run_with wrap-whole-nodesc "$T/wrap-mod.jar"
expect_code wrap-whole-nodesc 1
expect wrap-whole-nodesc "a whole method is one method: name its descriptor too"
JAVA_OPTS="-Dwrap.whole=true -Dwrap.bad=missing" run_with wrap-whole-missing "$T/wrap-mod.jar"
expect_code wrap-whole-missing 0
expect wrap-whole-missing "wraps net.minecraft.world.entity.player.Player#fly(I)V whole, but no such method with a body exists"

# --- limbs: a graft reaching into the class's own fields and methods, private and static ones too ------
run_with limb "$T/limb-mod.jar"
expect_code limb 0
expect limb "[limb] ticks=1 name=Steve whisper=hi... both=Steve/1"
expect limb "[limb] ticks now 100"
expect limb "[limb] describe=player, entity as an entity=entity"      # a super limb: past the class's own override (1.24)
expect limb "[+ LimbMod.Ancestor: super limb describe()Ljava/lang/String;]"
expect limb "[FakeMinecraft] ticks=100"                               # a static field, set through a limb
expect limb "the field is final: a limb reads it, not sets it (unless it says @Henshin). A dead limb: it throws if pulled."
expect limb "limb-mod's limb LimbMod.Reach.limb_mod\$mana reaches for net.minecraft.world.entity.player.Player#mana, but the class has no such field. A dead limb: it throws if pulled. Wrong game version?"
expect limb "[limb] limb-mod's limb LimbMod.Reach.limb_mod\$mana is dead: net.minecraft.world.entity.player.Player#mana: the class has no such field"
expect limb "[limb] limb-mod's limb LimbMod.Reach.limb_mod\$shout is dead: net.minecraft.world.entity.player.Player#whisper(Ljava/lang/String;I)Ljava/lang/String;: its whisper takes or returns something else"
expect limb "<- limb-mod  [+ LimbMod.Reach: limb ticks int, limb name String, limb mana int, limb whisper(Ljava/lang/String;)Ljava/lang/String;"
out="$(cat "$ROOT/build/test-runs/limb/miracle.lock")"
expect limb-lock "net.minecraft.world.entity.player.Player graft [test.limb.LimbMod\$Reach: 0 field(s), 5 limb(s)]"
JAVA_OPTS="-Dlimb.bad=elsewhere" run_with limb-elsewhere "$T/limb-mod.jar"
expect_code limb-elsewhere 1
expect limb-elsewhere "the limb limb_mod\$ticks2 reaches into net.minecraft.world.entity.player.Player, but the graft goes on net.minecraft.world.entity.Entity"
JAVA_OPTS="-Dlimb.bad=twice" run_with limb-twice "$T/limb-mod.jar"
expect_code limb-twice 1
expect limb-twice "a limb reaches for a field, a method or a super method: say which, once"
JAVA_OPTS="-Dlimb.bad=format" run_with limb-format "$T/limb-mod.jar"
expect_code limb-format 1
expect limb-format "a limb is \"<class>#<member>\", like \"net.minecraft.world.entity.LivingEntity#noJumpDelay\", not \"ticks\""

# --- locals: read by name or by type and number, in scope at a call or a return -------------------------
run_with locals "$T/locals-mod.jar"
expect_code locals 0
expect locals "[locals] in scope: [amount: int, before: int, after: int, note: String]"
expect locals "[locals] amount=5 before=15 after=20 note=Steve heals 5"
expect locals "has 2 local(s) of type int here: say which with local(type, n), n counted from 0 in the order they're declared"
expect locals "has no local 'ratio' here. In scope: amount: int, before: int, after: int, note: String"
expect locals "[locals] ratio=1.0"                                     # only inside its block
expect locals "[locals] at return: [amount: int, before: int, after: int, note: String], returns 20"
expect locals "Player#move(JDZC)D: no locals here (asked for result). Either the method has no local variable table, or RGCT didn't see this hook read locals"
expect locals "[FakeMinecraft] healed=20"
expect locals "[locals] deep: before=15"                               # read six helper calls down (1.50)
out="$(grep "\[locals\] amount=\|Steve heals 5:\|\[locals\] ratio\|full, ratio" <<< "$out" | tr '\n' '|')"
expect locals-order "[locals] amount=5 before=15 after=20 note=Steve heals 5|[FakeMinecraft] Steve heals 5: 15 -> 20|[locals] ratio=1.0|[FakeMinecraft] full, ratio 1.0|"

# --- setting locals (1.17): in hooks before a call, in wraps through original.here(), (value, here) changes --
JAVA_OPTS="-Dlocals.set=true" run_with locals-set "$T/locals-mod.jar"
expect_code locals-set 0
expect locals-set "[FakeMinecraft] Steve heals 5: 7 -> 20"            # set before Math.min: the string shows it
expect locals-set "[FakeMinecraft] healed=19"                         # set before println: the method goes on with it
expect_not locals-set "full, ratio"
expect locals-set "'amount' is a parameter: set it with setArg"
expect locals-set "local 'before' is int, can't hold java.lang.String"
expect locals-set "can't set a local here: at a return, the locals are about to vanish"
expect locals-set "intercept@CALL java.lang.Math.min(II)I <- locals-mod  [changes locals]"
expect locals-set "Gameplay: locals-mod (Player#heal)"
JAVA_OPTS="-Dlocals.wrap=true" run_with locals-wrap "$T/locals-mod.jar"
expect_code locals-wrap 0
expect locals-wrap "[locals] wrap min, locals [amount: int, before: int], before=15"
expect locals-wrap "[FakeMinecraft] Steve heals 5: 3 -> 17 (amount 5)"  # the wrap set before = 3; modifyResult read it: 20 - 3
expect locals-wrap "[FakeMinecraft] healed=17"
JAVA_OPTS="-Dlocals.blind=true" run_with locals-blind "$T/locals-mod.jar"
expect_code locals-blind 0
expect locals-blind "can't set a local here: RGCT didn't see a hook here set locals: call setLocal in the hook itself, or in a method of its own class"
expect locals-blind "[FakeMinecraft] healed=20"

# --- fields: harvest (reads) and sow (writes) go wherever a call goes --------------------------------------
run_with fields "$T/fields-mod.jar"
expect_code fields 0
expect fields "[FakeMinecraft] hp=11"                                 # reads 20+1, writes max(6, 10), reads 10+1
expect fields "[fields] sowing, locals [dmg: int]"
expect fields "[fields] about to harvest health the second time"
expect fields "hurt                         modifyResult      <- fields-mod  [harvest net.minecraft.world.entity.player.Player.health:I]"
expect fields "hurt                         modifyArg 0       <- fields-mod  [sow net.minecraft.world.entity.player.Player.health:I]"
expect fields "@CALL harvest net.minecraft.world.entity.player.Player.health:I #1 <- fields-mod"
expect fields "has a modifyResult of harvest net.minecraft.world.entity.player.Player.health:I in net.minecraft.world.entity.player.Player#title, but that method never makes that call"
out="$(cat "$ROOT/build/test-runs/fields/miracle.lock")"
expect fields-lock "net.minecraft.world.entity.player.Player#hurt modifyArg 0 [sow net.minecraft.world.entity.player.Player.health:I]"
JAVA_OPTS="-Dfields.scarecrow=true" run_with fields-scarecrow "$T/fields-mod.jar"
expect_code fields-scarecrow 0
expect fields-scarecrow "[fields] a scarecrow: ticks stays"
expect fields-scarecrow "[FakeMinecraft] ticks=0"                     # a static field's write, swallowed
JAVA_OPTS="-Dfields.redirect=true" run_with fields-redirect "$T/fields-mod.jar"
expect_code fields-redirect 0
expect fields-redirect "[FakeMinecraft] title=vanilla/Alex"
JAVA_OPTS="-Dfields.bad=type" run_with fields-type "$T/fields-mod.jar"
expect_code fields-type 1
expect fields-type "the field net.minecraft.world.entity.player.Player.health needs its type, e.g. \"I\""
JAVA_OPTS="-Dfields.bad=void" run_with fields-void "$T/fields-mod.jar"
expect_code fields-void 1
expect fields-void "sow net.minecraft.world.entity.player.Player.health:I returns nothing: wrap it with wrapVoid"

# --- replaceBody: a method's body one call, compiled in (since 1.41) ---------------------------------------
run_with body "$T/body-mod.jar"
expect_code body 0
expect body "[FakeMinecraft] jumpPower=1.8399999"                         # the graft's body on the object, a hook around it (+1)
expect body "[FakeMinecraft] motd=bodied"                                 # a static body
expect body "[FakeMinecraft] title=bodied/Steve"                          # and the game's own calls get it
expect body "getJumpPower()F              replaceBody       <- body-mod  [test.body.Body.body_mod\$jumpPower]"
body_code="$("${JAVA_HOME:+$JAVA_HOME/bin/}javap" -c -p "$ROOT/build/test-runs/body/dump/net/minecraft/world/entity/player/Player.class" 2>&1)"
out="$body_code"
expect body-javap "invokeinterface #"                                     # no hook between: the call itself
expect body-javap "InterfaceMethod test/body/Body.body_mod\$jumpPower:()F"
expect body-javap "Method test/body/BodyMod.motd:()Ljava/lang/String;"
run_with body "$T/body-mod.jar"
expect body "[FakeMinecraft] Steve heals 5: 15 -> 525"                    # a wrap compiled in: the call's values, then heal's argument
expect body "heal(I)I                     wrap              <- body-mod  [java.lang.Math.min(II)I, compiled in as test.body.Body.body_mod\$min]"
out="$("${JAVA_HOME:+$JAVA_HOME/bin/}javap" -c -p "$ROOT/build/test-runs/body/dump/net/minecraft/world/entity/player/Player.class" 2>&1)"
expect body-javap "InterfaceMethod test/body/Body.body_mod\$min:(III)I"
JAVA_OPTS=-Dbody.bad=stacked run_with body-stacked "$T/body-mod.jar"
expect_code body-stacked 0
expect body-stacked "[FakeMinecraft] Steve heals 5: 15 -> 7025"          # with another layer on the call: its wrapper stands for it
JAVA_OPTS=-Dbody.bad=twice run_with body-twice "$T/body-mod.jar"
expect_code body-twice 1
expect body-twice "both replace its body, at one priority (0). Only one body can be the method's."
JAVA_OPTS=-Dbody.bad=higher run_with body-higher "$T/body-mod.jar"
expect_code body-higher 0
expect body-higher "[FakeMinecraft] motd=bodied again"                    # the higher priority's body
expect body-higher "'body-mod''s body loses to 'body-mod''s, of a higher priority (5)"
JAVA_OPTS=-Dbody.bad=kinds run_with body-kinds "$T/body-mod.jar"
expect_code body-kinds 1
expect body-kinds "doesn't take the method's arguments and give what it returns"
JAVA_OPTS=-Dbody.bad=nodesc run_with body-nodesc "$T/body-mod.jar"
expect_code body-nodesc 1
expect body-nodesc "needs the method's descriptor: one body for one method"
JAVA_OPTS=-Dbody.bad=ctor run_with body-ctor "$T/body-mod.jar"
expect_code body-ctor 1
expect body-ctor "a constructor's body isn't replaced (it makes the object)"

# --- encore: one time of a call or a field, for everything that takes a call ----------------------------
run_with encore "$T/encore-mod.jar"
expect_code encore 0
expect encore "[FakeMinecraft] Steve heals 5: 15 -> 20 (the performance itself)"   # wrap of encore(0)
expect encore "[encore] before the first encore"                                  # atCall of encore(1)
expect encore "[encore] the second: [FakeMinecraft] full, ratio 1.0"              # redirect of encore(1)
expect encore "[FakeMinecraft] hp=105"                                            # modifyResult of the field's encore(1)
expect encore "redirect          <- encore-mod  [replaces java.io.PrintStream.println(Ljava/lang/String;)V #1]"
expect encore "has a wrap of java.io.PrintStream.println(Ljava/lang/String;)V #5 in net.minecraft.world.entity.player.Player#heal, but that method never makes that call that many times"
out="$(cat "$ROOT/build/test-runs/encore/miracle.lock")"
expect encore-lock "net.minecraft.world.entity.player.Player#hurt modifyResult [harvest net.minecraft.world.entity.player.Player.health:I #1]"
JAVA_OPTS="-Dencore.bad=negative" run_with encore-negative "$T/encore-mod.jar"
expect_code encore-negative 1
expect encore-negative "encore(-1): the performance itself is encore(0)"
JAVA_OPTS="-Dencore.bad=twice" run_with encore-twice "$T/encore-mod.jar"
expect_code encore-twice 1
expect encore-twice "this call already is encore(1)"
JAVA_OPTS="-Dencore.bad=nth" run_with encore-nth "$T/encore-mod.jar"
expect_code encore-nth 1
expect encore-nth "the call is encore(1) and the nth is 0: say it once"
JAVA_OPTS="-Dencore.bad=conflict" run_with encore-conflict "$T/encore-mod.jar"
expect_code encore-conflict 1
expect encore-conflict "both redirect the call to java.io.PrintStream.println(Ljava/lang/String;)V"

# --- ab ovo: where a graft's field starts; henshin: a limb setting a final field --------------------------
run_with ovo "$T/ovo-mod.jar"
expect_code ovo 0
expect ovo "[ovo] the egg hatches"
expect ovo "[ovo] lives=3 log=[hatched] plain=0"
expect ovo "[ovo] lives now 2"
expect ovo "[FakeMinecraft] title=vanilla/Alex"                     # the final name, transformed and set
expect ovo "[+ OvoMod.Nest: lives int (ab ovo), log List (ab ovo), plain int, limb name String (henshin!)]"
expect ovo "[ovo] nomen: ovo_mod\$hearts=7 public=true"                # a graft's field by its own name (1.23)
expect ovo "[ovo] waves from"                                        # an interface implemented by name (1.23)
expect ovo "[+ OvoMod.Named: heartsSoFar int (nomen ovo_mod\$hearts)]"
out="$(cat "$ROOT/build/test-runs/ovo/miracle.lock")"
expect ovo-lock "net.minecraft.world.entity.player.Player graft [test.ovo.OvoMod\$Nest: 3 field(s), 1 limb(s), henshin]"
expect ovo-lock "net.minecraft.world.entity.player.Player sesame [implements test.ovo.OvoMod\$Waves]"
JAVA_OPTS="-Dovo.bad=nomen" run_with ovo-nomen "$T/ovo-mod.jar"
expect_code ovo-nomen 1
expect ovo-nomen "names its field hearts (@Nomen): it has to be named ovo_mod\$<something> too"
JAVA_OPTS="-Dovo.bad=type" run_with ovo-type "$T/ovo-mod.jar"
expect_code ovo-type 1
expect ovo-type "the egg ovo_mod\$startX()J (@AbOvo) returns long, but ovo_mod\$x is int"
JAVA_OPTS="-Dovo.bad=name" run_with ovo-name "$T/ovo-mod.jar"
expect_code ovo-name 1
expect ovo-name "is for ovo_mod\$nothing, which isn't a field of the graft"
JAVA_OPTS="-Dovo.bad=henshin" run_with ovo-henshin "$T/ovo-mod.jar"
expect_code ovo-henshin 1
expect ovo-henshin "ovo_mod\$y says henshin (@Henshin), but only a limb's setter of a field can transform it"

# --- exhume (OPWGB's reader): what of a Fabric mod would come back, and what's missing ---------------------
FIX="$ROOT/build/test-mods/fabric-fixture.jar"
out="$("${MIRACLE[@]}" exhume --detail --game "$ROOT/build/fake-minecraft.jar" "$FIX" 2>&1)"; code=$?
expect_code exhume 0
expect exhume "fixture 1.0.0 (fabric-fixture.jar), for Minecraft 26.3"
expect exhume "7 mixin(s): 19 translate, 2 with a caveat, 12 not yet"
expect exhume "ok    @Shadow field health: limb (field)"
expect exhume "ok    @Shadow field ticks: the target's static field, reached directly (opened by sesame if need be)"
expect exhume "ok    @Inject@HEAD cancellable fixture\$jump [jumpFromGround]: interceptHead"
expect exhume "ok    @Inject@TAIL fixture\$hurt [hurt]: interceptReturn (one return each)"
expect exhume "redirect(Rgct.call(\"net.minecraft.world.entity.player.Player\", \"motd\", \"()Ljava/lang/String;\")), one mod per call"
expect exhume "wrap(Rgct.harvest(\"net.minecraft.world.entity.player.Player\", \"health\", \"I\").encore(1))"
expect exhume "ok    @Inject@INVOKE fixture\$afterPrint [heal]: interceptAfterCall(Rgct.call(\"java.io.PrintStream\", \"println\""
expect exhume "NOT   @ModifyVariable@JUMP fixture\$var [heal]: a local changed at @At(\"JUMP\")"
expect exhume "NOT   @Inject@HEAD fixture\$missing [nothingLikeThis]: the game's net.minecraft.world.entity.player.Player has no nothingLikeThis"
expect exhume "ok*   @Inject@HEAD fixture\$optional [fromAnotherVersion]: optional (require = 0)"
expect exhume "ok    implements [test/fabric/Duck]: graft: the target implements test.fabric.Duck"
expect exhume "NOT   @ModifyConstant fixture\$cast [grip]: the class constant java.lang.String is a cast's there, which Mixin's @ModifyConstant refuses too (InvalidInjectionException)"
expect exhume "NOT   @ModifyVariable@NEW fixture\$offNew [heal]: a local changed some instructions off a new (shift BY)"
expect exhume "ok    method fixture\$bonus: graft method"                                        # a method the mixin adds:
expect exhume "NOT   @Inject@INVOKE fixture\$inBonus [fixture\$bonus]: an injection into fixture\$bonus, which a mixin adds: only an @Inject at HEAD, RETURN or TAIL, without locals, yet"
expect exhume "NOT   @Inject@HEAD fixture\$notHere [fixture\$elsewhere]: the game's net.minecraft.world.entity.player.Player has no fixture\$elsewhere: another version's mixin?"   # added to Main, not to the player
expect exhume "test.fabric.mixin.MainMixin (client) -> net.minecraft.client.main.Main"
expect exhume "ok    mixin config plugin test.fabric.mixin.Plugin: run when the mod loads, choosing which mixins apply"
expect exhume "Mixin itself: 1 class(es), OPWGB's own: IMixinConfigPlugin"
expect exhume "ok    access widener fixture.accesswidener: sesame: the game's classes and members opened as they load"
expect exhume "Fabric API: event 1: Miracle Embroidery's"
expect exhume "needs mods: sodium"
expect exhume "verdict: not yet: the translator, RGCT or OPWGB's stand-ins need what's above"
# what translating refuses, exhume says too (the translator's own problems, put where they are)
expect exhume "NOT   @Inject@INVOKE +@Local fixture\$noSuchLocal [heal]: @Local int #4: not one such there. In scope: amount: int, before: int, after: int, note: String"
expect exhume "NOT   @Inject@INVOKE +locals fixture\$tour [tour]: captures local 1 as String, where the game has #3: Iterator"   # the loop's iterator, unnamed: #slot
expect exhume "NOT   @ModifyConstant +@Local fixture\$quota [quota]: @Local at a constant"
expect exhume "NOT   @Shadow method restock: abstract method restock without @Accessor or @Invoker"     # an interface mixin's shadow the target hasn't
# what RGCT refuses of the plan, put to it when translating (since 1.40): said here, not when the game starts
expect exhume "NOT   @ModifyArg@INVOKE fixture\$notStatic [<init>()V]: before the constructor's net.minecraft.world.level.Crock this(...) or super(...) the object isn't made yet, so the handler must be static"
expect exhume "NOT   @WrapMethod fixture\$wholeCrock [<init>(Ljava/lang/String;)V]: RGCT refuses what it became: mod 'fixture', wrapMethod of net.minecraft.world.level.Crock#<init>: a constructor or a static initializer can't be wrapped whole"
expect exhume "ok    @Inject@CTOR_HEAD fixture\$preBody [<init>(Ljava/lang/String;I)V]: interceptCall at where the constructor's body starts, past its field initialisers, by its line numbers, as Mixin finds it"   # (1.44)
EX_FIXTURE="$out"
out="$("${MIRACLE[@]}" exhume --detail --game "$ROOT/build/fake-minecraft.jar" "$ROOT/build/test-mods/fabric-shelf.jar" 2>&1)"; code=$?
expect exhume-shelf "26 mixin(s): 136 translate, 6 with a caveat, 0 not yet"
# CTOR_HEAD with enforce=PRE_BODY (1.44): where Mixin finds the body by the line numbers; @WrapMethod with @Share; an
# @Invoker named as the class's own private method, merged over it as Mixin does
expect exhume-shelf "ok    @Inject@CTOR_HEAD shelfmod\$preBody [<init>(Ljava/lang/String;)V]: interceptCall at where the constructor's body starts, past its field initialisers, by its line numbers, as Mixin finds it (the point RGCT names there)"
expect exhume-shelf "ok    @Inject@CTOR_HEAD shelfmod\$preBodyThis [<init>()V]: interceptCall at where the constructor's body starts"
expect exhume-shelf "ok    @WrapMethod shelfmod\$first [fill]: wrapMethod, its body as original"
expect exhume-shelf "ok*   @Invoker secret [secret]: limb, named as the class's own method: it takes that one's place, as Mixin merges it, and calls itself: a StackOverflowError when called, as under Mixin"
expect exhume-shelf "ok*   @Invoker count [count]: limb, named as the class's own method: it takes that one's place, as Mixin merges it, and calls itself"   # public (1.46)
expect exhume-shelf "ok*   @ModifyVariable@FIELD shelfmod\$stash [stash]: intercept at the point -1 instructions off Rgct.sow(\"net.minecraft.world.level.Till\", \"drawer\", \"Ljava/lang/String;\"), as RGCT names it there (a call, a field, a store, a load), setting it"
# Mixin's CTOR_HEAD (ImmediatelyFast's MixinFontTexture, since 1.43): after super(...)/this(...) in a constructor, else the head
expect exhume-shelf "ok    @Inject@CTOR_HEAD shelfmod\$headStart [<init>(Ljava/lang/String;I)V]: interceptAfterCall(Rgct.constructorCall(...)): after the constructor's super(...) or this(...), or the last of its class's made in it"
expect exhume-shelf "ok    @Inject@CTOR_HEAD shelfmod\$copyHead [copy]: interceptHead: not a constructor, so its head"
expect exhume-shelf "ok    @ModifyArg@INVOKE damson [<init>()V]: modifyArg(Rgct.constructorCall(\"net.minecraft.world.level.Crock\", \"(Ljava/lang/String;I)V\") or a new's Rgct.construct("
expect exhume-shelf "Mixin itself: 6 class(es), OPWGB's own"                                    # opwgb.jar's, not a list of them
expect exhume-shelf "verdict: translates, and needs nothing but OPWGB"
expect exhume-shelf "ok    @Inject@INVOKE +locals pantry\$touring [tour]: interceptCall("
expect exhume-shelf "ok    @ModifyExpressionValue@CONSTANT +@Local pantry\$quota [quota]: modifyResult(Rgct.constant(7:I)), locals by name"
expect exhume-shelf "ok    @Shadow method lambda\$report\$0: limb (method)"
expect exhume-shelf "ok    method label: graft method, and the class's own (@Own), as Mixin merges it: it overrides what the target inherits"
EX_SHELF="$out"
out="$("${MIRACLE[@]}" opwgb "$ROOT/build/fake-minecraft.jar" 2>&1)"; code=$?
expect exhume-not-fabric "has no fabric.mod.json: not a Fabric mod"

# --- lacuna: the Fabric API that mods use and Miracle Embroidery hasn't got ---------------------------------
# A made-up Fabric API module (api/: what the mods compile against) and an Embroidery with less of it;
# lacunamod uses what's there and what isn't, and carries lacunanest, which uses a missing field.
# A made-up game (game/: Cloth, Velvet) that the module injects interfaces into (FabricCloth by its
# fabric.mod.json, FabricVelvet by its class tweaker); loom/ is the game as Loom shows it to mods.
LAC="$ROOT/build/lacuna" && LSRC="$ROOT/test-fixtures/lacuna"
rm -rf "$LAC" && mkdir -p "$LAC/the-game"
"$JAVAC_BIN" -d "$LAC/game" $(find "$LSRC/game" -name '*.java') > /dev/null
"$JARTOOL" cfM "$LAC/the-game/game.jar" -C "$LAC/game" .
for part in api embroidery; do
    "$JAVAC_BIN" -d "$LAC/$part" -cp "$LAC/game" $(find "$LSRC/$part" -name '*.java') > /dev/null
done
cp -r "$LSRC/embroidery/META-INF" "$LAC/embroidery/"
"$JAVAC_BIN" -d "$LAC/loom" -cp "$LAC/api" $(find "$LSRC/loom" -name '*.java') > /dev/null
for part in nest mod clean; do
    "$JAVAC_BIN" -d "$LAC/$part" -cp "$LAC/loom:$LAC/api" $(find "$LSRC/$part" -name '*.java') > /dev/null
    cp "$LSRC/$part/fabric.mod.json" "$LAC/$part/"
done
mkdir -p "$LAC/mod/META-INF/jars"
"$JARTOOL" cfM "$LAC/mod/META-INF/jars/lacunanest-1.0.0.jar" -C "$LAC/nest" .
"$JARTOOL" cfM "$LAC/lacunamod.jar" -C "$LAC/mod" .
"$JARTOOL" cfM "$LAC/lacunaclean.jar" -C "$LAC/clean" .
"$JARTOOL" cfM "$LAC/embroidery.jar" -C "$LAC/embroidery" .
cp "$LSRC/api/fabric.mod.json" "$LSRC/api/fabric-lacuna-v1.classtweaker" "$LAC/api/"
"$JARTOOL" cfM "$LAC/fabric-lacuna-v1.jar" -C "$LAC/api" .
gap() { out="$("${MIRACLE[@]}" "$@" 2>&1)"; code=$?; }
gap lacuna --embroidery "$LAC/embroidery.jar" "$LAC/lacunamod.jar" "$LAC/lacunaclean.jar" "$LAC/fabric-lacuna-v1.jar"
expect_code lacuna 1
expect lacuna "Skipped: fabric-lacuna-v1.jar (Fabric API's own)"
expect lacuna "lacuna/v1: 2 class(es) and 5 member(s) missing"
expect lacuna "  class  net.fabricmc.fabric.api.lacuna.v1.Seam  (lacunamod)"                 # named only by a lambda
expect lacuna "  class  net.fabricmc.fabric.api.lacuna.v1.Unstitched  (lacunamod)"
expect lacuna "  field  net.fabricmc.fabric.api.lacuna.v1.Needle.fray:I  (lacunanest (in lacunamod))"
expect lacuna "  method net.fabricmc.fabric.api.lacuna.v1.Needle.tear()V  (lacunamod)"
expect lacuna "  method net.minecraft.lacuna.Cloth.pleat(I)I (FabricCloth, injected)  (lacunamod)"      # through the game's class
expect lacuna "  method net.minecraft.lacuna.Cloth.tuck()V (FabricCloth, injected)  (lacunamod)"       # through the mod's own subclass
expect lacuna "  method net.minecraft.lacuna.Velvet.nap()V (FabricVelvet, injected)  (lacunamod)"     # the class tweaker's; Embroidery hasn't it
expect lacuna "2 mod(s): 2 class(es) of Fabric API missing, and 2 member(s) missing of 1 class(es) Embroidery has, and 3 method(s) missing that Fabric API injects into 2 game class(es); 1 mod(s) need nothing more"
expect lacuna "(Not checked against the game: Fabric API's injected methods are matched on the class named"
expect_not lacuna "knot"                                                                   # an interface's default is there
expect_not lacuna "toString"                                                               # and Object's methods
expect_not lacuna "sew"
expect_not lacuna "eye"
expect_not lacuna "hem"                                                                    # Embroidery injects it
expect_not lacuna "weft"                                                                   # the game's own
expect_not lacuna "fold"                                                                   # through Velvet: unseen without the game
expect_not lacuna "drape"                                                                  # Embroidery's Spool's game supertype: trusted
code="$(grep -c '^  ' <<< "$out")"
expect_code lacuna-lines 7                                                                 # those seven, nothing else
# with the game: Velvet's supertype walked to Cloth, and Embroidery's Spool's (Cloth, with what Embroidery injects)
gap lacuna --embroidery "$LAC/embroidery.jar" --game "$LAC/the-game/game.jar" "$LAC/lacunamod.jar" "$LAC/fabric-lacuna-v1.jar"
expect_code lacuna-game 1
expect lacuna-game "lacuna/v1: 2 class(es) and 7 member(s) missing"
expect lacuna-game "  method net.fabricmc.fabric.api.lacuna.v1.Spool.drape()V  (lacunamod)"
expect lacuna-game "  method net.minecraft.lacuna.Cloth.fold()V (FabricCloth, injected)  (lacunamod)"         # through Velvet
expect lacuna-game "  method net.minecraft.lacuna.Cloth.pleat(I)I (FabricCloth, injected)  (lacunamod)"
expect lacuna-game "  method net.minecraft.lacuna.Cloth.tuck()V (FabricCloth, injected)  (lacunamod)"
expect lacuna-game "  method net.minecraft.lacuna.Velvet.nap()V (FabricVelvet, injected)  (lacunamod)"
expect lacuna-game "1 mod(s): 2 class(es) of Fabric API missing, and 3 member(s) missing of 2 class(es) Embroidery has, and 4 method(s) missing that Fabric API injects into 2 game class(es); 0 mod(s) need nothing more"
expect_not lacuna-game "hem"                                                               # through Velvet and Spool too
expect_not lacuna-game "weft"
expect_not lacuna-game "Not checked against the game"
code="$(grep -c '^  ' <<< "$out")"
expect_code lacuna-game-lines 9
gap lacuna --embroidery "$LAC/embroidery.jar" --game "$LAC/the-game/game.jar" "$LAC/lacunaclean.jar"
expect_code lacuna-game-clean 0
# without the module named, the shipped table alone: it knows nothing of the made-up game
gap lacuna --embroidery "$LAC/embroidery.jar" "$LAC/lacunamod.jar"
expect_not lacuna-no-module ", injected)"
expect lacuna-no-module "2 member(s) missing of 1 class(es) Embroidery has; 0 mod(s) need nothing more"
gap gap --detail --embroidery "$LAC/embroidery.jar" "$LAC"
expect_code lacuna-detail 1
expect lacuna-detail "         lacunamod: test.lacuna.Tailor"
expect lacuna-detail "         lacunanest (in lacunamod): test.lacuna.nest.Apprentice"
expect lacuna-detail "Skipped: embroidery.jar (Fabric API's own), fabric-lacuna-v1.jar (Fabric API's own)"   # a folder: its jars
expect lacuna-detail "2 mod(s): 2 class(es) of Fabric API missing"
out="$(cd "$LAC" && MIRACLE_EMBROIDERY_JAR="$LAC/embroidery.jar" "${MIRACLE[@]}" lacuna lacunaclean.jar 2>&1)"; code=$?
expect_code lacuna-clean 0
expect lacuna-clean "1 mod(s): Miracle Embroidery has all of Fabric API they use"
if [ -f "$ROOT/build/miracle-embroidery.jar" ]; then      # built only when a real Minecraft jar is around
    gap lacuna "$LAC/lacunaclean.jar"                    # the Embroidery next to miracle.jar: no lacuna/v1 there
    expect_code lacuna-default 1
    expect lacuna-default "  class  net.fabricmc.fabric.api.lacuna.v1.Needle  (lacunaclean)"
fi
gap help
expect lacuna-help "miracle lacuna <fabric mod jar|folder>...  (gap)"
gap lacuna --embroidery "$LAC/embroidery.jar"
expect_code lacuna-usage 2
expect lacuna-usage "HERESY: lacuna in what? Name Fabric mods' jars, or a folder of them"
expect lacuna-usage "usage: miracle lacuna [--detail] [--embroidery miracle-embroidery.jar] [--minecraft 26.4.1 | --game client.jar] <fabric mod jar or folder>..."
gap lacuna --bogus "$LAC/lacunamod.jar"
expect_code lacuna-option 2
expect lacuna-option "HERESY: lacuna doesn't know --bogus"
gap lacuna "$LAC/lacunamod.jar" --embroidery
expect_code lacuna-no-jar 2
expect lacuna-no-jar "HERESY: --embroidery needs a jar"
gap lacuna --embroidery "$LAC/embroidery.jar" "$LAC/nothing-here.jar"
expect_code lacuna-missing 2
expect lacuna-missing "HERESY: $LAC/nothing-here.jar isn't there"
gap lacuna --embroidery "$LAC/no-embroidery.jar" "$LAC/lacunamod.jar"
expect_code lacuna-no-embroidery 2
expect lacuna-no-embroidery "HERESY: Miracle Embroidery isn't at $LAC/no-embroidery.jar"
gap lacuna --embroidery "$LAC/embroidery.jar" --game "$LAC/no-game.jar" "$LAC/lacunamod.jar"
expect_code lacuna-no-game 2
expect lacuna-no-game "HERESY: the game isn't at $LAC/no-game.jar"
gap lacuna --embroidery "$LAC/embroidery.jar" --game "$LAC/the-game/game.jar" --minecraft 26.4.1 "$LAC/lacunamod.jar"
expect_code lacuna-two-games 2
expect lacuna-two-games "HERESY: --minecraft or --game: one game, not two"
gap lacuna "$LAC/lacunamod.jar" --game
expect_code lacuna-game-no-jar 2
expect lacuna-game-no-jar "HERESY: --game needs a jar"

# --- OPWGB: Fabric mods, translated once and run through RGCT -----------------------------------------------
run_with opwgb-shelf "$ROOT/build/opwgb.jar" "$T/fabric-shelf.jar"
expect_code opwgb-shelf 0
expect opwgb-shelf "OPWGB: translating fabric-shelf.jar (once; then it waits in"
expect opwgb-shelf "Shelf Mod (shelfmod 2.0.0)"
expect opwgb-shelf "[shelfmod] plugin loaded for test.shelf.off: shelf true, lithium false"     # a config plugin, asking Mixin's service
expect opwgb-shelf "[shelfmod] plugin: OffMixin needs shelfmod >=2.1 <3: false"   # (1.46) a mixin's own annotation read through Mixin's service and
expect opwgb-shelf "[shelfmod] plugin: OnMixin needs shelfmod 2.0.x: true"         # Annotations, the versions by VersionPredicate (conditional-mixin's way)
expect opwgb-shelf "[shelfmod] predicates: 2.0.x on 2.0.5: true 1 2.0-[ 2.1-); ~1.2.3 on 1.3.0: false 1 1.2.3[ 1.3-); ^1.2.3 on 2.0.0-beta.1: false 1 1.2.3[ 2-); >=1.2 <2 on 1.9.9: true 2 1.2[ 2); * on x: true 0 null( null);"   # as Fabric Loader 0.20.1 reads them
expect opwgb-shelf "sound()Ljava/lang/String;    replaceBody       <- shelfmod  [test.shelf.mixin.ShelfMixin\$Opwgb.shelfmod\$ShelfMixin\$sound]"   # an @Overwrite compiled in (1.41)
expect opwgb-shelf "[java.lang.String.valueOf(I)Ljava/lang/String; #1, compiled in as test.shelf.mixin.PantryMixin\$Opwgb.shelfmod\$PantryMixin\$pantry\$tin]"   # a @Redirect too
expect_not opwgb-shelf "new java.lang.StringBuilder(), compiled in"                 # a new stays wrapped
expect opwgb-shelf "[OPWGB] shelfmod: 26 mixin(s) applied, 1 left out by the mod's own config (OffMixin), 9 thing(s) of the game opened for it (its access widener, what its mixins reach)"
expect opwgb-shelf "harvest net.minecraft.world.level.Shelf.items[]:Ljava/lang/String;"         # @At(args = "array=get")
expect opwgb-shelf "limb owner String (henshin!)"                                               # @Accessor @Mutable
expect opwgb-shelf "field\$ShelfMixin\$reads int (ab ovo)"                                                  # @Unique with a first value
expect_not opwgb-shelf "OnMixin.Opwgb"                                                          # only static handlers: no graft
expect opwgb-shelf "[shelfmod] initialized: config in config, loaded: true/false, version 2.0.0, names: net.minecraft.world.level.Shelf"
expect opwgb-shelf "[shelfmod] preLaunch, before main"                                            # a preLaunch entrypoint, a method's
expect opwgb-shelf "[shelfmod] metadata: by [Someone, Someone Else], https://example.invalid/shelf, [MIT], colors oak/dark, shelves 3"
expect opwgb-shelf "[shelfmod] greeted by its own entrypoint"                                     # getEntrypoints of the mod's own key
expect opwgb-shelf "[shelfmod] modmenu entrypoint of shelfmod: a NobodyCalls"                     # another mod's key: made when asked
expect opwgb-shelf "[shelfmod] versions compare: true"
expect opwgb-shelf "[shelfmod] a shelf for bob, reads start at 100"                             # @Inject at a constructor's TAIL
expect opwgb-shelf "[shelfmod] accessor: weight 5, owner rob, duck 100"                         # accessor, invoker, duck interface
expect opwgb-shelf "[shelfmod] static accessors: made 41, brand acme, a Pantry"                  # static @Accessor/@Invoker, constructor invoker
expect opwgb-shelf "[shelfmod] widened: brand acme, secret honeyhoney (mutable)"                 # the access widener: public, not final; reveal() wrapped whole
expect opwgb-shelf "intercept@AFTER_CALL net.minecraft.world.level.Pantry.add(II)I"              # shift = AFTER
expect opwgb-shelf "[shelfmod] pantry: after add, n 4, seen 12, open:2, made 42, brand acme, 2 doors, pantry over cupboard"   # @Share, inherited, static @Shadows, a super call
expect opwgb-shelf "super limb label()Ljava/lang/String;"
expect opwgb-shelf "[FakeMinecraft] pantry=y1232 count=[figs4/4/2] secret=jam!jam!"              # @ModifyVariable, @Local, LocalRef, old-style capture, constants (x3, +2), @ModifyArgs (x10); @WrapMethod around them; LOAD in a constructor
expect opwgb-shelf "stock(I)Ljava/lang/String;   modifyResult      <- shelfmod  [constant 1:I]"      # @ModifyConstant
expect opwgb-shelf "[FakeMinecraft] pantry bag=FIGS~! box=crate:box"                               # @At("NEW"): wrapped, redirected; @ModifyReceiver
expect opwgb-shelf "[shelfmod] twin: a Shelf labelled"                                            # one mixin, two targets,
expect opwgb-shelf "[shelfmod] twin: a Pantry labelled"                                           # a field each (EntityCulling's case)
expect opwgb-shelf "[shelfmod] pantry: add's result kept, total 32"                              # INVOKE_ASSIGN: after the store
expect opwgb-shelf "[shelfmod] pantry: before the room's sum, n 3"                               # MixinExtras expressions: before a sum,
expect opwgb-shelf "[FakeMinecraft] pantry shelf=jar1107<#3>"                                      # @(a field) in it, after a store, a lambda; @ModifyVariable at STORE, LOAD
expect opwgb-shelf "[FakeMinecraft] pantry jars=7/16 lids=21"                                    # method = "*": every method with the call, or the constant
expect opwgb-shelf "[FakeMinecraft] pantry tag=fancy plain stamp=stamped"                         # interfaces' defaults overridden and called as super: the game's, the mod's
expect opwgb-shelf "[shelfmod] pantry: a list about to be made"                                  # @Inject at a NEW: before its constructor's call,
expect opwgb-shelf "[FakeMinecraft] pantry crate=list made"                                      # and after it (shift AFTER), cancelled
expect opwgb-shelf "[FakeMinecraft] pantry tins=1|t230"                                          # slices: a call and a constant, only in their part of the method
expect opwgb-shelf "[FakeMinecraft] pantry pail=pail picked"                                     # shift = BY: 3 past the call, after the store, the local read
expect opwgb-shelf "[FakeMinecraft] pantry sort=labelled jjjjj"                                  # comparisons changed: != null (jumped on ==), a loop's <
expect opwgb-shelf "[FakeMinecraft] larder=64/164 larder:cupboard 64/164 buttery"     # the class's own (@Own): past an interface's default (Level.getMinY)
expect opwgb-shelf "own floor()I, own label()Ljava/lang/String;]"                                # and a superclass's (rideTick), a subclass's still its own; top an overwrite, not calling itself
expect opwgb-shelf "[FakeMinecraft] pantry loud=FANCY PLAIN"                                    # a mixin into the game's interface: the graft its superinterface
# class constants: an instanceof the handler's test (boolean, or a class the object is tested against, null no instance), a
# class literal changed; a local changed before the new it's made into; injections into what a mixin adds, its own and another's
expect opwgb-shelf "[FakeMinecraft] pantry sniff=int/Integer tally 1!,other/Integer tally 2! loose=true/false parcel=[w106/106]"
# Lithium's last: a capture past a for-each's unnamed iterator (#3, from the frames), a @Local at a constant,
# an interface mixin's shadows (an abstract method, a lambda's private one) called from its overwrite
expect opwgb-shelf "[FakeMinecraft] pantry tour=<4>hall[5>attic quota=613 report=audited stock 6/3 life 20 #4plain5!"
# a constructor's this(...) at INVOKE, as Mixin takes it (Lithium's CompoundTagMixin, EntityCollisionContextMixin): its
# arguments changed (plum 1 -> damson 10), an injection after it (sealed), and the same constructor's call by a new (copy: 3 -> 6)
expect opwgb-shelf "[FakeMinecraft] crock=damson/10/- fig/3/sealed:3 copy=fig+/6/-"
# CTOR_HEAD: right after super(...), the field initialisers and the body not run yet (null/null); with enforce=POST_DELEGATE
# after this(...), the object made by it (fig/3); in copy, its head; then the new crock copy makes
# Fabric Loader's own mods, as Fabric makes them (Jade names a vanilla block's mod by the game's: "Minecraft"); the fake game has no version
expect opwgb-shelf "[shelfmod] built in: Minecraft unknown (builtin, ''), java true/true, Fabric Loader 0.20.1 (fabric, 'The base mod loader.', by [FabricMC], [Apache-2.0]), listed 3, game rooted true"
# a wrap of a call of thirteen values with a local beside them (RGCT's wraps go to 16 since 1.43; ImmediatelyFast's map atlas)
expect opwgb-shelf "[shelfmod] wrapped of thirteen: fig:map@7 0,0..128,128 uv 0.25,0.5..0.75,1.0 -1/8/false"
# method = "*" takes the constructor too, as Mixin does (since 1.43), and no static method for a handler that isn't static:
# ImmediatelyFast's font atlas, its size cached at CTOR_HEAD and every 256 of FontTexture changed to it
expect opwgb-shelf "[shelfmod] kiln: size 512, limit 512, standard 256"
expect opwgb-shelf "[shelfmod] constructor heads: [head:null/null/fig, post:fig/3, copy-head:fig, head:null/null/fig+]"
# CTOR_HEAD three ways (1.44), each line as Fabric's Mixin 0.17.5 has it with a probe mod of the same Pot: DEFAULT and
# POST_DELEGATE before the field initialisers (null/0), PRE_BODY after them, by the line numbers (init-a/5), before the body;
# after this(...) PRE_BODY is right after it; and DEFAULT after the constructor's own new Pot("inner"), the last <init> of its class
expect opwgb-shelf "[shelfmod] pot(String): [default:null/0/null, post:null/0/null, pre-body:init-a/5/null, body:init-a/5/null]"
expect opwgb-shelf "[shelfmod] pot(): [default:null/0/null, post:null/0/null, pre-body:init-a/5/null, body:init-a/5/null, pre-body-this:dflt, after-this:dflt]"
expect opwgb-shelf "[shelfmod] pot(int): [default:null/0/null, post:null/0/null, pre-body:init-a/5/null, body:init-a/5/null, post-int:x3, default:null/0/null, post:null/0/null, pre-body:init-a/5/null, body:init-a/5/null, default-int:x3, made:inner]"
# @WrapMethod with @Share (1.44), as under Fabric: the wrapper declared last outermost; a share the wrapper makes seen by
# the inner one and the injections, each call of the original (k); one only the body has, fresh each call (b)
expect opwgb-shelf "[shelfmod] fill: filled:x+filled:x2|k=10100 [second:k=0, first:k=100,w=null, head:k=101,w=first,b=0, body:x, return:k=1010,b=7, head:k=1010,w=first,b=0, body:x2, return:k=10100,b=7, first-after:k=10100,w=first]"
expect opwgb-shelf "[shelfmod] depth: 2 [depth-head:2,d=20, depth-body:2, depth-head:1,d=10, depth-body:1, depth-head:0,d=0, depth-body:0, depth-wrap:0,d=1, depth-wrap:1,d=11, depth-wrap:2,d=21]"
# an @Invoker named as the class's own private method (1.44): merged over it, so it calls itself, as under Fabric
expect opwgb-shelf "RGCT: shelfmod's graft SafeAccess on net.minecraft.world.level.Safe has a limb secret()Ljava/lang/String; named like the class's own method: it takes its place"
expect opwgb-shelf "[shelfmod] invoker: StackOverflowError"
expect opwgb-shelf "[shelfmod] safe opened: StackOverflowError"
expect opwgb-shelf "[shelfmod] public invoker: StackOverflowError"          # (1.46) an @Invoker named as the class's own public method:
expect opwgb-shelf "[shelfmod] till: StackOverflowError"                    # merged over it as Mixin does (a probe on Fabric says the same)
expect opwgb-shelf "[shelfmod] till: drawer COIN of COIN"                  # (1.46) @ModifyVariable one before a field's store (shift BY): as on Fabric
expect opwgb-shelf "RGCT: shelfmod's graft TillAccess on net.minecraft.world.level.Till has a limb count()Ljava/lang/String; named like the class's own method: it takes its place"
expect opwgb-shelf "<init>(Ljava/lang/String;I)V intercept@AFTER_CALL this(...) or super(...) of net.minecraft.world.level.Cupboard() #0 <- shelfmod"
expect opwgb-shelf "[shelfmod] crock duck: seen ducked, copy fig+/6/-"        # a duck answered by a class mixin's @Accessor, @Invoker
expect opwgb-shelf "[shelfmod] a pantry is kept: kept"                       # a mixin with only an interface of the mod's
expect opwgb-shelf "[shelfmod] a pantry is bare: true"                       # a mixin with nothing at all, still the target's (1.42)
expect opwgb-shelf "[shelfmod] shelved: 12+"                                 # a value changed before a field's store (1.42)
expect opwgb-shelf "[shelfmod] ASM: written by Written"                      # ASM in OPWGB's jar, as Fabric's loader gives it (1.42)
expect opwgb-shelf "[shelfmod] churn: churned butter, poured 2 of cream, not butter, poured into a jug"   # (1.44)
expect_not opwgb-shelf "ChurnMixin.Opwgb on net.minecraft.world.level.Churn needs"  # an abstract mixin's interface, two left to nobody (Iris): Mixin says nothing
expect_not opwgb-shelf "in net.minecraft.world.level.Churn#pour"              # pour*: the overload without the call passed over, as Mixin does
expect opwgb-shelf "[shelfmod] brand: fabric/fabric"                         # a Fabric mod hears Fabric's brand (1.42)
expect opwgb-shelf "[FakeMinecraft] brand=miracle/miracle"                   # the rest hear MiracleLoader's
expect opwgb-shelf "[FakeMinecraft] 640x360 copyright at 2,320"             # a line more under it
expect opwgb-shelf "[FakeMinecraft] 640x360 text 2,330 #ffffffff: Minecraft 26.0"
expect opwgb-shelf "[FakeMinecraft] 640x360 text 2,340 #ffffffff: MiracleLoader $(sed -n 's/.*VERSION = "\(.*\)";/\1/p' "$ROOT/loader/src/io/github/hronosin/miracle/MiracleMain.java")"
expect opwgb-shelf "[FakeMinecraft] 640x360 text 2,350 #ffffffff: FabricMC via OPWGB"   # the title screen says so, a line of its own
expect opwgb-shelf "getClientModName()Ljava/lang/String; replaceBody       <- miracle  [io.github.hronosin.miracle.Branding.brand]"
expect opwgb-shelf "[shelfmod] sizes: crock 3/3, shelf 5"                      # one accessor in two accessor mixins; its name on two classes
expect opwgb-shelf "field\$a_LidMixin\$shelf\$lids int"                                 # two mixins of one simple name, a field of one
expect opwgb-shelf "field\$b_LidMixin\$shelf\$lids int"                                 # name each: two fields, the package tells them
expect opwgb-shelf "<init>()V                    modifyArg 0       <- shelfmod  [this(...) or super(...) of net.minecraft.world.level.Crock(Ljava/lang/String;I)]"
expect opwgb-shelf "<init>()V                    modifyArg 1       <- shelfmod  [this(...) or super(...) of net.minecraft.world.level.Crock(Ljava/lang/String;I)]"
expect opwgb-shelf "<init>(Ljava/lang/String;)V  intercept@AFTER_CALL this(...) or super(...) of net.minecraft.world.level.Crock(Ljava/lang/String;I) <- shelfmod"
expect opwgb-shelf "copy()Lnet/minecraft/world/level/Crock; modifyArg 1       <- shelfmod  [new net.minecraft.world.level.Crock(Ljava/lang/String;I)]"
expect opwgb-shelf "<graft>                      graft             <- shelfmod  [+ StockedMixin: limb stock()I, limb lambda\$report\$0(I)Ljava/lang/String;]"
expect_not opwgb-shelf "has a default method report"                                          # the overwrite's handler: its own name
agree agree-shelf "$EX_SHELF" "$out"
expect opwgb-shelf "sniff(Ljava/lang/Object;)Ljava/lang/String; wrap              <- shelfmod  [instanceof java.lang.Integer #0]"
expect opwgb-shelf "sniff(Ljava/lang/Object;)Ljava/lang/String; modifyResult      <- shelfmod  [constant java/lang/Number:Ljava/lang/Class; #0]"
expect opwgb-shelf "parcel(I)Ljava/lang/String;  intercept@CALL allocate java.lang.StringBuilder(Ljava/lang/String;) <- shelfmod"
expect opwgb-shelf "shelfmod\$TallyMixin\$tally()Ljava/lang/String; intercept@HEAD    <- shelfmod"
expect opwgb-shelf "shelfmod\$TallyMixin\$tally()Ljava/lang/String; intercept@RETURN  <- shelfmod"
expect opwgb-shelf "shelf(I)Ljava/lang/String;   intercept@CALL load of room #0 <- shelfmod"
expect opwgb-shelf "shelf(I)Ljava/lang/String;   intercept@AFTER_CALL store to room #0 <- shelfmod"     # the store, as RGCT names it
expect opwgb-shelf "stock(I)Ljava/lang/String;   intercept@AFTER_CALL store to total #1 <- shelfmod"    # INVOKE_ASSIGN: the second store to total
expect opwgb-shelf "count(Ljava/lang/String;)Ljava/lang/String; wrapMethod        <- shelfmod  [the whole method]"
# array element redirect, cancellable @Inject, @WrapOperation with a lambda, implicit overwrite, static @ModifyArg,
# static @Redirect then @ModifyReturnValue
expect opwgb-shelf "[FakeMinecraft] shelf=apple#0@alex,cake#2@alex weight=600 label=shelf of [alex+alex] sound=squeak x102 biggest=30 shout=ALEX4!"
expect_not opwgb-shelf "SPOILED"                                                                # left out by its plugin
expect_not opwgb-shelf "is called through a method handle"                                         # each handler a class of its own (1.50)
rerun opwgb-shelf
expect_code opwgb-shelf-again 0
expect_not opwgb-shelf-again "OPWGB: translating"                                               # translated once
expect opwgb-shelf-again "sound=squeak x102 biggest=30 shout=ALEX4!"
# (1.50) another loader, the same jars: the loader's RGCT judges what translates, so it's translated again
cp "$ROOT/build/miracle-loader.jar" "$ROOT/build/loader-other.jar"
(cd "$ROOT/build/test-runs/opwgb-shelf" && echo "another build" > other-build.txt && "$JARTOOL" uf "$ROOT/build/loader-other.jar" other-build.txt)
out="$(cd "$ROOT/build/test-runs/opwgb-shelf" && "$JAVA" -cp "$ROOT/build/loader-other.jar:$ROOT/build/fake-minecraft.jar" \
    io.github.hronosin.miracle.MiracleMain --username Steve 2>&1)"; code=$?
expect_code opwgb-shelf-other-loader 0
expect opwgb-shelf-other-loader "OPWGB: translating fabric-shelf"
expect opwgb-shelf-other-loader "sound=squeak x102 biggest=30 shout=ALEX4!"
out="$(ls "$ROOT/build/test-runs/opwgb-shelf/.miracle/translated")"
expect_not opwgb-shelf-no-parts ".part"

# What Iris and Sodium Extra ask of Mixin (1.43), each on the game's rack or jam: an enum mixin's constant (extend-enum),
# a call and a method of ten values, the value returned with the method's argument, an injection at a super call, at a
# field only written, a first value made with the object, an accessor named like the class's own method, a setter of a
# final field a class tweaker made mutable; and a mixin into another Fabric mod's class, with that mod there or not
out="$("${MIRACLE[@]}" exhume --detail --game "$ROOT/build/fake-minecraft.jar" "$T/fabric-rack.jar" 2>&1)"; code=$?
expect exhume-rack "8 mixin(s): 22 translate, 4 with a caveat, 0 not yet"
# (1.46) into a lambda of the target at a call named owner.name(desc), as Mixin's MemberInfo reads it (More Culling's
# ModelManager_cullShapeMixin); an anonymous class of the mixin reaching its members (More Culling's sodium mixin's emitter)
expect exhume-rack "ok    @ModifyArg@INVOKE +@Local rackmod\$pegged [lambda\$pegs\$0]: modifyArg(Rgct.call(\"net.minecraft.world.level.Rack\", \"box\", \"(Ljava/lang/String;I)Ljava/lang/String;\"), 0), locals by name"
expect_not exhume-rack "an inner class of"
# a mixin into another mod's class, that mod not given (1.44): left out, said as Mixin says it; a @Pseudo one silently
expect exhume-rack "ok*   target [test/shelf/Ledger]: not here (another mod's class, that mod not given): left out, with Mixin's warning, as under Fabric"
expect exhume-rack "ok    target [test/shelf/Ledger]: not here (another mod's class, that mod not given): @Pseudo, so left out without a word, as Mixin does"
expect exhume-rack "ok    enum constant RACKMOD_QUINCE: enumConstant: added to the enum as it loads, made in its static initializer with its constructor (Ljava/lang/String;II)V"
expect exhume-rack "enum constants added (extend-enum), made by the mod's enum mixins"
expect exhume-rack "ok    @Inject@FIELD rackmod\$filling [fill]: interceptCall(Rgct.harvest+sow("
# (1.46) Indigo's insides, reached by a mod that asks for fabric-renderer-indigo (More Culling): left as they are
out="$("${MIRACLE[@]}" exhume --detail "$T/fabric-indigo.jar" 2>&1)"; code=$?
expect exhume-indigo "ok*   Fabric API fabric-renderer-indigo: Indigo's insides (MutableQuadViewImpl): reached only where the mod is told fabric-renderer-indigo is there, which it isn't (Embroidery's Applique is the renderer): left as they are, as on Fabric without Indigo"
expect exhume-indigo "verdict: translates; runs once Miracle Embroidery covers the Fabric API it calls"
run_with opwgb-rack "$ROOT/build/opwgb.jar" "$T/fabric-rack.jar"
expect_code opwgb-rack 0
expect opwgb-rack "[rackmod] jam: RACKMOD_QUINCE #2 sweet 9, 3 jams, last RACKMOD_QUINCE, plum still 0"   # the enum's constant, last
expect opwgb-rack "[rackmod] rack: total 145, [woven19], width 306, rack/cupboard, filled"   # ten values: a call's, a method's; captured argument
expect opwgb-rack "[rackmod] after the cupboard's label"                     # at super.label()
expect opwgb-rack "[rackmod] filling 4 slots"                                # @At("FIELD") at a write, no opcode said
expect opwgb-rack "[rackmod] rack access: bea, peg a peg"                    # the accessor over the class's getMaker; the setter of a final field
expect opwgb-rack "[rackmod] rack hangs: coat@4 x8, pegs ASH3/3,ELM3/3"      # (1.46) an inner class through the graft: a @Shadow, its own field and method; the lambda's argument
expect opwgb-rack "[rackmod] no ledger: ClassNotFoundException"              # the shelf mod isn't there: its class neither
expect opwgb-rack "[rackmod] the buttery says buttery, a Buttery with floor -1"   # (1.55) a mixin whose constructor only throws (Architectury's MixinLightningBolt)
expect_not opwgb-rack "does more than give its fields"
expect opwgb-rack "[rackmod] rack hook: hook(6.0,11.0)"                     # (1.55.1) a @ModifyArgs at a new (Third Person's at new Vec2)
expect opwgb-rack "[rackmod] kin of buttery"                              # (1.55) an abstract method an interface below gives as a default
expect_not opwgb-rack "from an interface it extends"
expect opwgb-rack "[OPWGB] rackmod: 5 mixin(s) applied"
# a mixin into a class of a mod that isn't here (1.44): Mixin's warning, as under Fabric (Loader 0.20.1, Mixin 0.17.5: a
# config of a mod of Fabric Loader before 0.19.4), its accessor not grafted onto a class that isn't there; a @Pseudo one silent
expect opwgb-rack "[OPWGB/WARN] @Mixin target test.shelf.Ledger was not found rack.mixins.json:LedgerMixin from mod rackmod"
expect opwgb-rack "[OPWGB/WARN] @Mixin target test.shelf.Ledger was not found rack.mixins.json:LedgerAccess from mod rackmod"
expect_not opwgb-rack "LedgerPseudo"
expect_not opwgb-rack "this game has no such class"
cp "$T/fabric-shelf.jar" "$ROOT/build/test-runs/opwgb-rack/mods/"
rerun opwgb-rack
expect_code opwgb-rack-ledger 0
expect opwgb-rack-ledger "OPWGB: translating fabric-rack.jar"                # made again: a class it missed is here now
expect opwgb-rack-ledger "[rackmod] ledger: ledger:3 (audited), entries 3"  # into the shelf mod's class, and its field read
expect opwgb-rack-ledger "[OPWGB] rackmod: 8 mixin(s) applied"
expect opwgb-rack-ledger "[rackmod] pseudo: the ledger counted"                   # the @Pseudo one, its target here
expect_not opwgb-rack-ledger "was not found"
rerun opwgb-rack
expect_not opwgb-rack-again "OPWGB: translating"                             # and then kept
expect opwgb-rack-again "[rackmod] ledger: ledger:3 (audited), entries 3"

# the same rack, of Fabric Loader 0.19.4 on (1.44): its required config's mixin into a class that isn't here stops the game,
# as under Fabric (Mixin's compatibility 0.17.4 on: an error, "Mixin prepare ... failed"), unless that mod is given too
STRICT="$ROOT/build/strict-src"
rm -rf "$STRICT" && mkdir -p "$STRICT/rack"
(cd "$STRICT/rack" && "$JARTOOL" xf "$ROOT/$T/fabric-rack.jar")
sed -i 's/"fabricloader": ">=0.16"/"fabricloader": ">=0.19.4"/' "$STRICT/rack/fabric.mod.json"
(cd "$STRICT/rack" && "$JARTOOL" cfM "$STRICT/fabric-rack-strict.jar" .)
run_with opwgb-rack-strict "$ROOT/build/opwgb.jar" "$STRICT/fabric-rack-strict.jar"
expect_code opwgb-rack-strict 1
expect opwgb-rack-strict "[OPWGB/ERROR] @Mixin target test.shelf.Ledger was not found rack.mixins.json:LedgerMixin from mod rackmod"
expect opwgb-rack-strict "Mixin prepare for mod rackmod failed preparing LedgerMixin in rack.mixins.json: InvalidMixinException"
expect_not opwgb-rack-strict "[rackmod] rack:"
cp "$T/fabric-shelf.jar" "$ROOT/build/test-runs/opwgb-rack-strict/mods/"
rerun opwgb-rack-strict
expect_code opwgb-rack-strict-ledger 0
expect opwgb-rack-strict-ledger "[rackmod] ledger: ledger:3 (audited), entries 3"
out="$("${MIRACLE[@]}" exhume --detail --game "$ROOT/build/fake-minecraft.jar" "$STRICT/fabric-rack-strict.jar" 2>&1)"; code=$?
expect exhume-rack-strict "ok*   target [test/shelf/Ledger]: not here (another mod's class, that mod not given): left out, and the game stops, as under Fabric"

# exhume of several jars, or a mods folder (1.44): a mixin into another mod's class is judged against that mod's
out="$("${MIRACLE[@]}" exhume --detail --game "$ROOT/build/fake-minecraft.jar" "$T/fabric-rack.jar" "$T/fabric-shelf.jar" 2>&1)"; code=$?
expect_code exhume-rack-shelf 0
expect exhume-rack-shelf "8 mixin(s): 24 translate, 2 with a caveat, 0 not yet"
expect exhume-rack-shelf "ok    @Accessor getEntries [entries]: limb"
expect exhume-rack-shelf "ok    @Inject@HEAD rackmod\$counted [total]: interceptHead"
expect_not exhume-rack-shelf "not here"
rm -rf "$STRICT/mods" && mkdir -p "$STRICT/mods" && cp "$T/fabric-rack.jar" "$T/fabric-shelf.jar" "$STRICT/mods/"
out="$("${MIRACLE[@]}" exhume --game "$ROOT/build/fake-minecraft.jar" "$STRICT/mods" 2>&1)"; code=$?
expect exhume-mods-folder "rackmod 1.0.0 (fabric-rack.jar)"
expect exhume-mods-folder "shelfmod 2.0.0 (fabric-shelf.jar)"
expect exhume-mods-folder "8 mixin(s): 24 translate, 2 with a caveat, 0 not yet"

# jar-in-jar: a Fabric mod carrying a Fabric mod and a plain library, let out as Fabric Loader would
NEST="$ROOT/build/nest-src"
rm -rf "$NEST" && mkdir -p "$NEST/outer/META-INF/jars" "$NEST/lib"
cp "$T/fabric-shelf.jar" "$NEST/outer/META-INF/jars/fabric-shelf-2.0.0.jar"
(cd "$NEST/lib" && "$JARTOOL" xf "$ROOT/$T/dep-lib.jar" && rm -f miracle.mod.toml && "$JARTOOL" cfM "$NEST/outer/META-INF/jars/plain-lib-1.2.jar" .)
printf '{"schemaVersion": 1, "id": "nestmod", "version": "1.0.0", "name": "Nest Mod", "jars": [{"file": "META-INF/jars/fabric-shelf-2.0.0.jar"}, {"file": "META-INF/jars/plain-lib-1.2.jar"}]}' \
    > "$NEST/outer/fabric.mod.json"
(cd "$NEST/outer" && "$JARTOOL" cfM "$NEST/fabric-nest.jar" .)
run_with opwgb-nested "$ROOT/build/opwgb.jar" "$NEST/fabric-nest.jar" "$T/fabric-portrait.jar"
expect_code opwgb-nested 0
expect opwgb-nested "OPWGB: translating fabric-nest.jar"
expect opwgb-nested "OPWGB: translating shelfmod-"                                             # the Fabric mod inside, translated too
expect opwgb-nested "Nest Mod (nestmod 1.0.0)"
expect opwgb-nested "Shelf Mod (shelfmod 2.0.0)"
expect opwgb-nested "plain-lib (plain-lib 1.2), a library"                                       # the plain one: a library mod as it is
expect opwgb-nested "[FakeMinecraft] pantry=y1232 count=[figs4/4/2] secret=jam!jam!"
expect opwgb-nested "[portrait] carried: [plain-lib in nestmod, shelfmod in nestmod]"                # Fabric's getContainingMod (1.47)
run_with opwgb-nested-twice "$ROOT/build/opwgb.jar" "$NEST/fabric-nest.jar" "$T/fabric-shelf.jar" "$T/fabric-portrait.jar"
expect_code opwgb-nested-twice 0
expect_not opwgb-nested-twice "OPWGB: translating shelfmod-"                                   # mods/ has it: not the one inside
expect opwgb-nested-twice "Shelf Mod (shelfmod 2.0.0)"
expect opwgb-nested-twice "[portrait] carried: [plain-lib in nestmod]"                             # mods/'s own: carried by none

# a nested jar whose id climbs out of the cache stays inside its jar (1.30): its id names a file
rm -rf "$NEST/evil" "$NEST/climb" && mkdir -p "$NEST/evil" "$NEST/climb/META-INF/jars"
printf '{"schemaVersion": 1, "id": "../../../../escaped", "version": "1.0.0"}' > "$NEST/evil/fabric.mod.json"
(cd "$NEST/evil" && "$JARTOOL" cfM "$NEST/climb/META-INF/jars/evil-1.0.jar" .)
printf '{"schemaVersion": 1, "id": "climber", "version": "1.0.0", "name": "Climber", "jars": [{"file": "META-INF/jars/evil-1.0.jar"}]}' \
    > "$NEST/climb/fabric.mod.json"
(cd "$NEST/climb" && "$JARTOOL" cfM "$NEST/fabric-climb.jar" .)
run_with opwgb-climb "$ROOT/build/opwgb.jar" "$NEST/fabric-climb.jar"
expect opwgb-climb "Climber (climber 1.0.0)"
out="$(find "$ROOT/build" -name 'escaped-*' 2>/dev/null)"
expect_not opwgb-climb "escaped-"                                                               # nowhere at all

# Expressions over operations, negations, casts, instanceof and choices; a mixin that extends another of the mod's (its
# override calling super); a selector by pattern; FIELD without an opcode, reads and writes counted together; Mixin's
# service and environment, asked by the mod (1.48: Controlify's, DynamicCrosshair's and Debugify's cases)
out="$("${MIRACLE[@]}" exhume --detail --game "$ROOT/build/fake-minecraft.jar" "$T/fabric-sums.jar" 2>&1)"; code=$?
expect_code exhume-sums 0
expect exhume-sums "2 mixin(s): 14 translate, 1 with a caveat, 0 not yet"
expect exhume-sums "sums\$lighter [weigh]: modifyResult(Rgct.operation(\"-\", \"I\").encore(0))"
expect exhume-sums "sums\$negated [lean]: modifyResult(Rgct.negation(\"I\").encore(0))"
expect exhume-sums "sums\$text [kind]: wrap(Rgct.instanceOf(\"java.lang.String\").encore(0))"
expect exhume-sums "sums\$levers [name=/^lever/]: interceptReturn"
run_with opwgb-sums "$ROOT/build/opwgb.jar" "$T/fabric-sums.jar"
expect_code opwgb-sums 0
expect opwgb-sums "[OPWGB] sums: 2 mixin(s) applied"
expect opwgb-sums "[sums] weigh 1051"                                   # (10 - 4 - 1) * (3 + 7) + 1000 + 1
expect opwgb-sums "[sums] lean 7 70"
expect opwgb-sums "[sums] kind text, text, number 42"
expect opwgb-sums "[sums] before the third touch of pan"
out="$(grep -c "third touch" <<< "$out") time(s)|$out"
expect opwgb-sums "1 time(s)|"
expect opwgb-sums "[sums] levers left! right!"                          # a pattern takes every method it matches, not the first
expect opwgb-sums "[sums] marks: zero 5 scratched; scale over zero 5 scratched"
expect opwgb-sums "[sums] service Knot/Fabric finds it: true, environment true"
# a jar inside anywhere fabric.mod.json's "jars" says, not only META-INF/jars (Controlify's META-INF/embeddedJars); one it
# doesn't list stays inside, as under Fabric
rm -rf "$NEST/else" && mkdir -p "$NEST/else/META-INF/embeddedJars" "$NEST/else/META-INF/jars"
cp "$T/fabric-sums.jar" "$NEST/else/META-INF/embeddedJars/sums.jar"
cp "$T/fabric-shelf.jar" "$NEST/else/META-INF/jars/unlisted.jar"
printf '{"schemaVersion": 1, "id": "elsemod", "version": "1.0.0", "jars": [{"file": "META-INF/embeddedJars/sums.jar"}]}' \
    > "$NEST/else/fabric.mod.json"
(cd "$NEST/else" && "$JARTOOL" cfM "$NEST/fabric-else.jar" .)
run_with opwgb-else "$ROOT/build/opwgb.jar" "$NEST/fabric-else.jar"
expect_code opwgb-else 0
expect opwgb-else "[sums] weigh 1051"
expect_not opwgb-else "Shelf Mod (shelfmod"

# Language adapters (1.46): a mod's entrypoints made by the adapter another mod brings ("languageAdapters"), as Fabric
# Language Kotlin's "kotlin" makes Zoomify's. lingo is such a module (KotlinAdapter's ways, javap of FLK 1.14.4, in Java);
# kotlish a mod shaped as kotlinc makes one, hand-written in Java and checked against FLK's, Zoomify's, Veinminer's and
# Inventory Profiles Next's javap: an object (INSTANCE), its method and property, a class, top-level functions, $default
out="$("${MIRACLE[@]}" exhume --detail --game "$ROOT/build/fake-minecraft.jar" "$T/fabric-kotlish.jar" "$T/fabric-lingo.jar" 2>&1)"; code=$?
expect_code exhume-kotlish 0
expect exhume-kotlish "language adapter lingo: lingo's (here)"
expect exhume-kotlish "Fabric Loader: 4 class(es), OPWGB's own: LanguageAdapter, LanguageAdapterException, ModContainer, ModMetadata"
# a mixin of two constructors (kotlinc's second, with a DefaultConstructorMarker): Mixin's first with line numbers starts the fields
expect exhume-kotlish "1 mixin(s): 4 translate, 2 with a caveat, 0 not yet"
# an expression read back through a dup a jump's stack lands on (Controlify's case): read, not a crash
expect exhume-kotlish "ok    @ModifyExpressionValue@MIXINEXTRAS:EXPRESSION kotlish\$doubled [brew]: modifyResult(Rgct.call(\"java.lang.Math\", \"max\", \"(II)I\").encore(0))"
out="$("${MIRACLE[@]}" exhume --game "$ROOT/build/fake-minecraft.jar" "$T/fabric-kotlish.jar" 2>&1)"; code=$?
expect exhume-kotlish-alone "language adapter lingo: no mod given brings it (\"languageAdapters\"): without one, the game stops, as under Fabric (\"Could not find adapter\")"
run_with opwgb-kotlish "$ROOT/build/opwgb.jar" "$T/fabric-kotlish.jar" "$T/fabric-lingo.jar"
expect_code opwgb-kotlish 0
expect opwgb-kotlish "[lingo] adapter made"                                                      # once, from lingo's fabric.mod.json
expect opwgb-kotlish "[lingo] kotlish: test.kotlish.KotlishKt::early as PreLaunchEntrypoint"      # the adapter's create, the type asked
expect opwgb-kotlish "[kotlish] preLaunch: a top-level function, through the adapter's default"   # LanguageAdapter.getDefault()
expect opwgb-kotlish "[lingo] kotlish: test.kotlish.KotlishMod as ModInitializer"                 # a class: made
expect opwgb-kotlish "[kotlish] main: koko! proof 105061, batch 3"                               # $default; the expression; the first constructor's 3
expect opwgb-kotlish "[lingo] kotlish: test.kotlish.KotlishBoot::greet as Runnable, an object"
expect opwgb-kotlish "[kotlish] greeted by the object's method"
expect opwgb-kotlish "[kotlish] greeted by the object's property"
expect opwgb-kotlish "[kotlish] a top-level function, Fabric's default adapter"                  # no "adapter": the default, untouched
expect opwgb-kotlish "[kotlish] containers asked as Object: 1 (test.kotlish.KotlishKt::plain), taken: Cannot proxy method test.kotlish.KotlishKt::plain to non-interface type java.lang.Object!"   # made when taken (libIPN's case)
expect opwgb-kotlish "[kotlish] client entrypoint asked again: test.kotlish.KotlishBoot the object true"
expect opwgb-kotlish "[kotlish] client: the object's own INSTANCE true"                         # an object is its INSTANCE, not a new one
expect_not opwgb-kotlish "[lingo] kotlish: test.kotlish.KotlishKt::plain"
out="made $(grep -c "\[lingo\] adapter made" <<< "$out") time(s)"
expect opwgb-kotlish-once "made 1 time(s)"
run_with opwgb-kotlish-alone "$ROOT/build/opwgb.jar" "$T/fabric-kotlish.jar"
expect_code opwgb-kotlish-alone 1
expect opwgb-kotlish-alone "Could not find adapter 'lingo' (mod kotlish!): no mod here brings it"     # Fabric's words: the game stops
expect_not opwgb-kotlish-alone "[kotlish] preLaunch"
# an adapter only an entrypoint nobody asks for names: the game still stops, before it starts, as Fabric checks them all
LINGO="$ROOT/build/lingo-src"
rm -rf "$LINGO" && mkdir -p "$LINGO/ghost"
printf '{"schemaVersion": 1, "id": "ghostly", "version": "1.0.0", "entrypoints": {"modmenu": [{"value": "x.Nowhere", "adapter": "nowhere"}]}}' \
    > "$LINGO/ghost/fabric.mod.json"
(cd "$LINGO/ghost" && "$JARTOOL" cfM "$LINGO/fabric-ghostly.jar" .)
run_with opwgb-ghostly "$ROOT/build/opwgb.jar" "$LINGO/fabric-ghostly.jar"
expect_code opwgb-ghostly 1
expect opwgb-ghostly "Could not find adapter 'nowhere' (mod ghostly!)"
expect_not opwgb-ghostly "[FakeMinecraft] done"

# --- (1.47) what a mod shows of itself: Fabric's metadata carried over; a MiracleLoader mod's, as Fabric mods see it ---------
run_with opwgb-portrait "$ROOT/build/opwgb.jar" "$T/fabric-portrait.jar" "$T/saint-mod.jar" "$T/relic-mod.jar"
expect_code opwgb-portrait 0
expect opwgb-portrait "Portrait \"Mod\" (portrait 1.0.0-beta.2+build.7)"
# the translation's miracle.mod.toml, exactly: quotes, a CRLF, a tab, a backslash and unicode escaped or kept, a bell dropped;
# a nameless contributor, an email and an IRC address left out; sources as source; the license array joined; icon sizes kept
PORTRAIT_TOML="$(cd "$ROOT/build/test-runs/opwgb-portrait/.miracle/translated" && "$JARTOOL" xf fabric-portrait-*.jar miracle.mod.toml && cat miracle.mod.toml && rm miracle.mod.toml)"
PORTRAIT_WANT='# Translated from fabric.mod.json by OPWGB 1: Old Problems Will Go Back
id = "portrait"
name = "Portrait \"Mod\""
version = "1.0.0-beta.2+build.7"
authors = ["Ann", "Bob \"B\""]
entrypoint = "io.github.hronosin.miracle.opwgb.run.Translated"
depends = ["opwgb"]
icon = { 16 = "assets/portrait/16.png", 128 = "assets/portrait/128.png" }
description = "Says \"cheese\".\nLine two\twith a tab, a backslash \\ and ünïcødé ✓ 🎨"
contributors = ["Cleo", "Dan"]
license = "MIT, Apache-2.0"
links = { homepage = "https://example.invalid/portrait", source = "https://github.invalid/portrait", issues = "https://github.invalid/portrait/issues", discord = "https://discord.invalid/x", wiki = "http://wiki.invalid/portrait", "odd key" = "https://odd.invalid" }'
if [ "$PORTRAIT_TOML" = "$PORTRAIT_WANT" ]; then pass=$((pass + 1)); else fail=$((fail + 1))
    echo "FAIL [opwgb-portrait-toml]: the translated miracle.mod.toml differs:"; diff <(echo "$PORTRAIT_WANT") <(echo "$PORTRAIT_TOML"); fi
# a MiracleLoader mod, as Fabric mods (Mod Menu) see it: its miracle.mod.toml's description, contributors (with roles), links
# (source as sources; discord and wiki also as Mod Menu's links), license, icons by size (rooted in its jar), a library's badge
expect opwgb-portrait "[portrait] saint-mod: miracle 'Saint \"Mod\"' 3.1.4-beta.2, 'Shows itself.\nSecond line: «ünïcødé» ✓', by [Ann, Bob], with [Cleo (artist), Dan, Eve (translator (fr))], contact {blog=https://blog.invalid/saint, discord=https://discord.invalid/saint, homepage=https://example.invalid/saint, issues=https://example.invalid/saint/issues, sources=https://example.invalid/saint/src}, license [MIT], icon 16 assets/saint/16.png, 32 assets/saint/64.png, 128 assets/saint/128.png, 512 assets/saint/128.png, there true, env UNIVERSAL, custom {modmenu={badges=[library], links={modmenu.discord=https://discord.invalid/saint, Blog=https://blog.invalid/saint}}}"
expect opwgb-portrait "[portrait] relic-mod: miracle 'Relic Mod' 0.9, 'Kept under glass.', by [Zed], with [Yan (keeper)], contact {wiki=https://wiki.invalid/relic}, license [LGPL-3.0-only], icon 16 assets/relic/64.png, 32 assets/relic/64.png, 128 assets/relic/64.png, 512 assets/relic/64.png, there true, env UNIVERSAL, custom {modmenu={links={modmenu.wiki=https://wiki.invalid/relic}}}"   # the fun names
# a translated mod: its fabric.mod.json, as before (a nameless contributor left out)
expect opwgb-portrait "[portrait] portrait: fabric 'Portrait \"Mod\"' 1.0.0-beta.2+build.7, 'Says \"cheese\".\r\nLine two\twith a tab, a backslash \ and ünïcødé ✓ 🎨"
expect opwgb-portrait ", by [Ann, Bob \"B\" {email=bob@example.invalid}], with [Cleo, Dan {homepage=https://dan.invalid}], contact {discord=https://discord.invalid/x, email=team@example.invalid, homepage=https://example.invalid/portrait, irc=irc://irc.example.invalid/portrait, issues=https://github.invalid/portrait/issues, odd key=https://odd.invalid, sources=https://github.invalid/portrait, wiki=http://wiki.invalid/portrait}, license [MIT, Apache-2.0], icon 16 assets/portrait/16.png, 32 assets/portrait/128.png, 128 assets/portrait/128.png, 512 assets/portrait/128.png, there true, env UNIVERSAL"
# Fabric Loader's own three: unchanged (1.43)
expect opwgb-portrait "[portrait] minecraft: builtin 'Minecraft' <version>, '', by [], with [], contact {}, license [], icon 16 -, 32 -, 128 -, 512 -, env UNIVERSAL"
expect opwgb-portrait "[portrait] java: builtin '<java.vm.name>' <version>, '', by [], with [], contact {}, license [], icon 16 -, 32 -, 128 -, 512 -, env UNIVERSAL"
expect opwgb-portrait "[portrait] fabricloader: fabric 'Fabric Loader' 0.20.1, 'The base mod loader.', by [FabricMC], with [], contact {homepage=https://fabricmc.net, irc=ircs://irc.esper.net:6697/fabric, issues=https://github.com/FabricMC/fabric-loader/issues, sources=https://github.com/FabricMC/fabric-loader}, license [Apache-2.0], icon 16 assets/fabricloader/icon.png"
expect opwgb-portrait "[portrait] all mods: [fabricloader, java, minecraft, opwgb, portrait, relic-mod, saint-mod]"
# Fabric Loader's icon in OPWGB's jar: our own scroll (1.47.2), a 32x32 PNG where Fabric keeps its own
portrait_out="$out"
out="$(unzip -p "$ROOT/build/opwgb.jar" assets/fabricloader/icon.png 2>/dev/null | head -c 24 | od -An -tx1 | tr -d ' \n')"; code=0
expect opwgb-loader-icon "89504e470d0a1a0a0000000d4948445200000020"
out="$portrait_out"
expect opwgb-portrait "[portrait] carried: []"
# kept, then made again when OPWGB changes
rerun opwgb-portrait
expect_not opwgb-portrait-again "OPWGB: translating"
expect opwgb-portrait-again "[portrait] saint-mod: miracle 'Saint \"Mod\"' 3.1.4-beta.2"
PORTRAIT_OPWGB="$ROOT/build/test-runs/opwgb-portrait-other"
rm -rf "$PORTRAIT_OPWGB" && mkdir -p "$PORTRAIT_OPWGB" && cp "$ROOT/build/opwgb.jar" "$PORTRAIT_OPWGB/" && echo changed > "$PORTRAIT_OPWGB/changed.txt" \
    && (cd "$PORTRAIT_OPWGB" && "$JARTOOL" uf opwgb.jar changed.txt) && cp "$PORTRAIT_OPWGB/opwgb.jar" "$ROOT/build/test-runs/opwgb-portrait/mods/opwgb.jar"
rerun opwgb-portrait
expect opwgb-portrait-new-opwgb "OPWGB: translating fabric-portrait.jar (once"
expect opwgb-portrait-new-opwgb "[portrait] relic-mod: miracle 'Relic Mod' 0.9"

run_with opwgb-missing "$T/fabric-shelf.jar"
expect_code opwgb-missing 0
expect opwgb-missing "fabric-shelf.jar is a Fabric mod. MiracleLoader runs it through OPWGB (Old Problems Will Go Back): put opwgb.jar in mods/ too"
expect opwgb-missing "shelf=apple,cake weight=10 label=shelf of alex sound=creak"
expect_not opwgb-missing "has no miracle.mod.toml"

run_with opwgb-refused "$ROOT/build/opwgb.jar" "$T/fabric-fixture.jar"
expect_code opwgb-refused 1
expect opwgb-refused "A Fabric mod can't come back yet (OPWGB's translator can't do everything they ask)"
expect opwgb-refused "fabric-fixture.jar, for:"
expect opwgb-refused "it needs Fabric API (event), which is Miracle Embroidery's to bring: put miracle-embroidery.jar into mods/ too"
expect opwgb-refused "PlayerMixin: @ModifyVariable@JUMP fixture\$var: a local changed at @At(\"JUMP\")"
expect opwgb-refused "PlayerMixin: @Inject fixture\$noSuchLocal: @Local int #4: not one such there. In scope: amount: int, before: int, after: int, note: String"
expect opwgb-refused "PlayerMixin: @ModifyConstant fixture\$cast: the class constant java.lang.String is a cast's there, which Mixin's @ModifyConstant refuses too (InvalidInjectionException)"
expect opwgb-refused "PlayerMixin: @Inject@HEAD fixture\$notHere: the game's net.minecraft.world.entity.player.Player has no fixture\$elsewhere: another version's mixin?"
expect_not opwgb-refused "PlayerMixin: @Inject fixture\$inBonus"                                 # said once, by the reader
expect_not opwgb-refused "PlayerMixin: @ModifyVariable fixture\$offNew"
expect opwgb-refused "PantryMixin: @Inject fixture\$tour: captures local 1 as String, where the game has #3: Iterator"
expect opwgb-refused "PantryMixin: @ModifyConstant +@Local fixture\$quota: @Local at a constant"
expect opwgb-refused "StockedMixin: abstract method restock without @Accessor or @Invoker"
expect_not opwgb-refused "fixture\$preBody"                                                  # PRE_BODY translates (1.44)
expect opwgb-refused "CrockArgMixin: @ModifyArg fixture\$notStatic: before the constructor's net.minecraft.world.level.Crock this(...) or super(...) the object isn't made yet, so the handler must be static, as Mixin says too (InvalidInjectionException)"
expect opwgb-refused "CrockMixin: @WrapMethod fixture\$wholeCrock: RGCT refuses what it became: mod 'fixture', wrapMethod of net.minecraft.world.level.Crock#<init>: a constructor or a static initializer can't be wrapped whole"
agree agree-fixture "$EX_FIXTURE" "$out"
expect_not opwgb-refused "access widener"
expect_not opwgb-refused "PlayerMixin: @Inject fixture\$missing: the game's"                    # said once, by the reader                                                     # opened by sesame now
rerun opwgb-refused
expect_code opwgb-refused-again 1
expect_not opwgb-refused-again "OPWGB: translating"                                             # the reasons are kept too
expect opwgb-refused-again "PlayerMixin: @ModifyVariable@JUMP fixture\$var: a local changed at @At(\"JUMP\")"

# --- channels: a library's stable and experimental versions --------------------------------------
run_with chan-stable "$T/chan-user.jar" "$T/chan-lib.jar"
expect_code chan-stable 0
expect chan-stable "[chan-user] steady light, experimental lamp: false, me: false"
expect_not chan-stable "is experimental"

run_with chan-x "$T/chan-user.jar" "$T/chan-bold.jar" "$T/chan-lib-x.jar"
expect_code chan-x 0
expect chan-x "Channel Lamp (chan-lib 1.1.0, experimental), a library"
expect chan-x "chan-lib is experimental: new things, real bugs, and no promises about what isn't in its stable channel yet."
expect chan-x "[chan-user] steady light, experimental lamp: true, me: false"
expect chan-x "[chan-bold] flickering light (may change)"

run_with chan-wrong "$T/chan-bold.jar" "$T/chan-lib.jar"
expect_code chan-wrong 1
expect chan-wrong "chan-bold needs chan-lib (experimental) >= 1.1, but the stable chan-lib is here: it uses what only the experimental one has yet. Swap in chan-lib-experimental-*.jar (it has all the stable one has)."

run_with chan-both "$T/chan-user.jar" "$T/chan-lib.jar" "$T/chan-lib-x.jar"
expect_code chan-both 1
expect chan-both "Both channels of 'chan-lib' are here: chan-lib-x.jar and chan-lib.jar. Keep one: the experimental one has everything the stable one has."

run_with chan-weird "$T/chan-weird.jar"
expect_code chan-weird 1
expect chan-weird "chan-weird.jar: miracle.mod.toml, channel = \"nightly\": a library comes as \"stable\" (the default) or \"experimental\""

# --- apocrypha: what Java took away, back as a library -----------------------------------------
run_with apocrypha "$T/old-bind-mod.jar" "build/apocrypha/apocrypha-bind.jar"
expect_code apocrypha 0
expect apocrypha "Apocrypha: The Book of Binding (apocrypha-bind 0.1.0), a library"
expect apocrypha "[old-bind] base64: VGhlIExvcmQgaXMgbXkgc2hlcGhlcmQ="
expect apocrypha "[old-bind] back: The Lord is my shepherd"
expect apocrypha "[old-bind] hex: CAFE0BAB0E, back: 5 bytes"
expect apocrypha "[old-bind] numbers: 42 3.50 INF true 1000"
expect apocrypha "[old-bind] Java 11 came out on 2018-09-25Z, year 2018"
expect apocrypha "[old-bind] odd hex: refused"
expect apocrypha "[old-bind] DatatypeConverter is from: apocrypha-bind"

run_with apocrypha-missing "$T/old-bind-mod.jar"
expect_code apocrypha-missing 1
expect apocrypha-missing "old-bind-mod needs apocrypha-bind >= 0.1, which is not in the mods folder. It's a book of Apocrypha: something Java took away, back as a library (apocrypha-bind-*.jar)."

run_with imposter "$T/imposter-mod.jar"
expect_code imposter 1
expect imposter "the id 'miracle' belongs to the loader itself."

run_with cycle "$T/cycle-a.jar" "$T/cycle-b.jar"
expect_code cycle 1
expect cycle "These mods depend on each other in a circle: cycle-a -> cycle-b -> cycle-a."

# --- provides: a mod's other ids (since 1.49) ---------------------------------------------------
run_with provides "$T/old-friend.jar" "$T/new-name.jar" "$T/dep-lib.jar"
expect_code provides 0
expect provides "[old-friend] order: [z-new-name, dep-lib, a-old-friend]"
expect provides "[old-friend] old-name is z-new-name, dep-lib is dep-lib, loaded true false, I need [z-new-name, dep-lib]"
run_with provides-none "$T/old-friend.jar" "$T/dep-lib.jar"
expect provides-none "a-old-friend needs old-name >= 1.5, which is not in the mods folder."
# (1.50) two mods providing one id: said, the first answers; a mod needing what it provides itself: said so
lib_jar() {   # lib_jar <id> <toml lines...>: a library jar with that miracle.mod.toml
    local id="$1"; shift; rm -rf "build/libjar/$id" && mkdir -p "build/libjar/$id"
    printf 'id = "%s"\nlibrary = true\n' "$id" > "build/libjar/$id/miracle.mod.toml"
    printf '%s\n' "$@" >> "build/libjar/$id/miracle.mod.toml"
    "$JARTOOL" cfM "build/libjar/$id.jar" -C "build/libjar/$id" .
}
lib_jar stand-a 'provides = ["shared-name"]'
lib_jar stand-b 'provides = ["shared-name"]'
run_with provides-twice build/libjar/stand-a.jar build/libjar/stand-b.jar
expect_code provides-twice 0
expect provides-twice "stand-a and stand-b both provide 'shared-name': stand-a answers to it (the first by id)."
lib_jar self-stand 'provides = ["other-self"]' 'depends = ["other-self"]'
run_with provides-self build/libjar/self-stand.jar
expect_code provides-self 1
expect provides-self "self-stand depends on other-self, which it provides itself: it depends on itself."

# --- namespaces: two mods with a class of the same full name (since 1.51) -----------------------
NS="$ROOT/build/ns" && rm -rf "$NS" && mkdir -p "$NS/friend"
"$JAVAC_BIN" -d "$NS/friend" -cp "$ROOT/build/miracle-loader.jar:$T/ns-mine.jar" test-fixtures/ns-friend/test/nsfriend/Friend.java
cp test-fixtures/ns-friend/miracle.mod.toml "$NS/friend/"
"$JARTOOL" cfM "$NS/ns-friend.jar" -C "$NS/friend" .
ns_toml() {   # ns_toml <mod> <out.jar> <namespace, or nothing>: the mod with that namespace instead
    cp "$T/$1.jar" "$NS/$2" && mkdir -p "$NS/toml"
    { grep -v '^namespace' "tests/$1/miracle.mod.toml"; [ -z "$3" ] || printf 'namespace = "%s"\n' "$3"; } > "$NS/toml/miracle.mod.toml"
    "$JARTOOL" uf "$NS/$2" -C "$NS/toml" miracle.mod.toml
}
run_with ns-alone "$T/ns-mine.jar"                                       # nobody to clash with: nothing moves
expect_code ns-alone 0
expect ns-alone "[ns-mine] record: java.util.List<legacy.LegacyClient[]>, mine, with a neighbour"
expect_not ns-alone "Namespaces:"
for how in "" 1; do
    AGENT="$how" run_with "ns-both$how" "$T/ns-mine.jar" "$T/ns-genius.jar" "$NS/ns-friend.jar"
    expect_code "ns-both$how" 0
    expect "ns-both$how" "Namespaces: ns-mine and ns-genius each have their own legacy.LegacyClient. ns-mine's live in hronosin::legacy::client#old#fork-by_someone, so both work."
    expect "ns-both$how" "[ns-genius] the genius's"
    expect "ns-both$how" "[ns-mine] mine, with a neighbour; a note beside the class"
    expect "ns-both$how" "[ns-mine] by its name: mine, with a neighbour"
    expect "ns-both$how" "[ns-mine] a service: mine, with a neighbour"
    expect "ns-both$how" "[ns-mine] record: java.util.List<ns.hronosin.legacy.client.\$old.\$fork\$2d\$by_someone.legacy.LegacyClient[]>, mine, with a neighbour"
    expect "ns-both$how" "[ns-mine] whose: ns-mine"
    expect "ns-both$how" "[ns-friend] mine, with a neighbour"            # it finds the class where it went
done
ns_toml ns-mine mine-none.jar ""
run_with ns-none "$NS/mine-none.jar" "$T/ns-genius.jar"                  # nobody has one: said at the start, by name
expect ns-none "Two mods have a class of the same name: ns-genius.jar and mine-none.jar each bring their own legacy.LegacyClient. Both get ns-genius's, so ns-mine may break."
cp "$T/ns-genius.jar" "$NS/twin.jar" && mkdir -p "$NS/toml"
printf 'id = "ns-twin"\nentrypoint = "test.nsgenius.Genius"\n' > "$NS/toml/miracle.mod.toml"
"$JARTOOL" uf "$NS/twin.jar" -C "$NS/toml" miracle.mod.toml
run_with ns-same "$T/ns-genius.jar" "$NS/twin.jar"                       # the very same class twice is no clash
expect_code ns-same 0
expect_not ns-same "Two mods have a class"
printf 'id = "ns-third"\nlibrary = true\nnamespace = "hronosin::legacy::client#old#fork-by_someone"\n' > "$NS/toml/miracle.mod.toml"
mkdir -p "$NS/third/legacy" && printf 'package legacy; public class LegacyClient { int third; }' > "$NS/third/LegacyClient.java"
"$JAVAC_BIN" -d "$NS/third" "$NS/third/LegacyClient.java" && cp "$NS/toml/miracle.mod.toml" "$NS/third/"
"$JARTOOL" cfM "$NS/third.jar" -C "$NS/third" .
run_with ns-crowd "$T/ns-mine.jar" "$T/ns-genius.jar" "$NS/third.jar"    # two in one namespace: that's what tags are for
expect_code ns-crowd 1
expect ns-crowd "ns-mine.jar and third.jar both live in the namespace hronosin::legacy::client#old#fork-by_someone, each with its own legacy.LegacyClient. One of them needs a tag of its own"
ns_toml ns-mine mine-bad.jar "Hronosin::legacy"
run_with ns-bad "$NS/mine-bad.jar"
expect_code ns-bad 1
expect ns-bad "namespace = \"Hronosin::legacy\": 'Hronosin' must be a-z, 0-9 or '_', starting with a letter."
ns_toml ns-mine mine-badtag.jar "hronosin#"
run_with ns-badtag "$NS/mine-badtag.jar"
expect ns-badtag "the tag '' must be a word"
expect_not provides-self "in a circle"

# --- entangles: soft dependencies -------------------------------------------------------------
run_with entangles "$T/entangler.jar" "$T/z-partner.jar" "$T/y-old.jar" "$T/w-needy.jar"
expect_code entangles 0
expect entangles "[entangler] order: [z-partner, a-entangler, w-needy, y-old]"
expect entangles "[entangler] entangled: [z-partner], z-partner's: [], nobody's: []"
expect entangles "Entangler (a-entangler 0.1.0), entangled with z-partner"
expect entangles "a-entangler entangles y-old >= 2.0, but y-old 1.0.0 is here: not entangled with it."
expect entangles "a-entangler entangles w-needy, but w-needy already needs a-entangler (directly or through others)"
expect_not entangles "absent-mod"
run_with entangles-alone "$T/entangler.jar"
expect_code entangles-alone 0
expect entangles-alone "[entangler] entangled: [], z-partner's: [], nobody's: []"
run_with self-tangle "$T/self-tangle.jar"
expect_code self-tangle 1
expect self-tangle "self-tangle entangles itself."

# --- reach: what mods name outside the game; the raw graphics rule -------------------------------
run_with reach "$T/nosy-mod.jar"
expect_code reach 0
expect reach "Reach: nosy-mod starts processes, uses the network, can end the game itself (System.exit, halt). (miracle zandatsu shows where.)"
expect reach "[nosy] launched"
expect_not reach "writes, moves or deletes files"
run_with rawgl "$T/raw-gl.jar"
expect_code rawgl 0
expect rawgl "raw-gl calls OpenGL directly (org.lwjgl.opengl.GL11.glFinish in org.test.rawgl.RawGl)"
expect rawgl "This game is set to OpenGL, so it can work here; on the other backend it won't."
expect rawgl "Graphics: OpenGL (no options.txt yet; this version has OpenGL only)"
expect rawgl "[raw-gl] launched"
JAVA_OPTS="-Dmiracle.rawGraphics=refuse" run_with rawgl-refuse "$T/raw-gl.jar" "$T/nosy-mod.jar"
expect_code rawgl-refuse 1
expect rawgl-refuse "These mods call OpenGL or Vulkan directly, and -Dmiracle.rawGraphics=refuse:"
expect rawgl-refuse "raw-gl (org.lwjgl.opengl.GL11.glFinish in org.test.rawgl.RawGl)"
expect_not rawgl-refuse "[raw-gl] launched"
JAVA_OPTS="-Dmiracle.rawGraphics=allow" run_with rawgl-allow "$T/raw-gl.jar"
expect_code rawgl-allow 0
expect_not rawgl-allow "calls OpenGL directly ("
JAVA_OPTS="-Dmiracle.rawGraphics=maybe" run_with rawgl-bad "$T/raw-gl.jar"
expect_code rawgl-bad 1
expect rawgl-bad "-Dmiracle.rawGraphics=maybe: that's warn, refuse or allow."
run_with reach-quiet "$T/dep-lib.jar"
expect_not reach-quiet "Reach:"

# --- miracle.lock: pinned patches, diffs, strictness --------------------------------------------
# run_in <dir> <mod jars...>: like run_with, but keeps the folder (and its miracle.lock) between runs.
run_in() {
    local dir="$1"; shift
    rm -rf "$dir/mods" && mkdir -p "$dir/mods"
    for j in "$@"; do cp "$j" "$dir/mods/"; done
    # shellcheck disable=SC2086
    out="$(cd "$dir" && "$JAVA" ${JAVA_OPTS:-} -cp "$ROOT/build/miracle-loader.jar:$ROOT/build/fake-minecraft.jar" \
        io.github.hronosin.miracle.MiracleMain --username Steve 2>&1)"
    code=$?
}

# graphics backend: the player's word, or the game's own options.txt; Vulkan only from 26.2
GB="$ROOT/build/test-runs/backend" && rm -rf "$GB" && mkdir -p "$GB"
printf 'version:4786\npreferredGraphicsBackend:"vulkan"\nfov:0.0\n' > "$GB/options.txt"
JAVA_OPTS="-Dmiracle.gameVersion=26.3" run_in "$GB" "$T/raw-gl.jar" "$T/nosy-mod.jar"
expect_code backend-vulkan 0
expect backend-vulkan "Graphics: Vulkan (options.txt)"
expect backend-vulkan "[nosy] backend: vulkan"
expect backend-vulkan "This game is set to Vulkan: it won't work here."
JAVA_OPTS="-Dmiracle.gameVersion=26.3 -Dmiracle.backend=opengl" run_in "$GB" "$T/nosy-mod.jar"
expect backend-said "Graphics: OpenGL (-Dmiracle.backend)"
expect backend-said "[nosy] backend: opengl"
printf 'preferredGraphicsBackend:"default"\n' > "$GB/options.txt"
JAVA_OPTS="-Dmiracle.gameVersion=26.3" run_in "$GB" "$T/raw-gl.jar" "$T/nosy-mod.jar"
expect backend-default "Graphics: the game's own pick at start (OpenGL or Vulkan) (options.txt)"
expect backend-default "[nosy] backend: default"
expect backend-default "If the game picks Vulkan at start, it won't work."
printf 'preferredGraphicsBackend:"vulkan"\n' > "$GB/options.txt"
JAVA_OPTS="-Dmiracle.gameVersion=26.1.2" run_in "$GB" "$T/nosy-mod.jar"
expect backend-old "Graphics: OpenGL (options.txt; this version has OpenGL only)"
JAVA_OPTS="-Dmiracle.backend=metal" run_in "$GB" "$T/nosy-mod.jar"
expect_code backend-bad 1
expect backend-bad "-Dmiracle.backend=metal: that's auto (the game's own setting), opengl or vulkan."
LOCK_DIR="$ROOT/build/test-runs/lock"
rm -rf "$LOCK_DIR"
run_in "$LOCK_DIR" "$M/hello-mod.jar"
expect_code lock-first 0
expect lock-first "miracle.lock: pinned what 1 mod(s) patch"
lock="$(cat "$LOCK_DIR/miracle.lock" 2>/dev/null)"
out="$lock"
expect lock-file "mod hello-mod 0.1.0"
expect lock-file "  net.minecraft.world.entity.player.Player#jumpFromGround @HEAD [observes]"
run_in "$LOCK_DIR" "$M/hello-mod.jar"
expect lock-same "miracle.lock: every mod patches exactly what it did when pinned."
run_in "$LOCK_DIR" "$M/hello-mod.jar" "$M/chaos-mod.jar"
expect_code lock-diff 0
expect lock-diff "miracle.lock: what the mods patch has changed since it was pinned:"
expect lock-diff "chaos-mod 0.1.0 (new)"
expect lock-diff "  + net.minecraft.world.entity.player.Player raw [whole class]"
expect lock-diff "miracle.lock: pinned the new state."
JAVA_OPTS=-Dmiracle.lock=strict run_in "$LOCK_DIR" "$M/hello-mod.jar"
expect_code lock-strict 1
expect lock-strict "chaos-mod 0.1.0 (gone)"
expect lock-strict "miracle.lock is strict (-Dmiracle.lock=strict), so nothing starts"
out="$(cat "$LOCK_DIR/miracle.lock")"
expect lock-strict-keeps "mod chaos-mod 0.1.0"
# (1.50) a lock checked out with \r\n (git on Windows): still the same game, so strict still refuses
sed -i 's/$/\r/' "$LOCK_DIR/miracle.lock"
JAVA_OPTS=-Dmiracle.lock=strict run_in "$LOCK_DIR" "$M/hello-mod.jar"
expect_code lock-crlf-strict 1
expect lock-crlf-strict "chaos-mod 0.1.0 (gone)"
expect_not lock-crlf-strict "Other game, other names"
JAVA_OPTS=-Dmiracle.lock=off run_in "$LOCK_DIR" "$M/hello-mod.jar"
expect_code lock-off 0
expect_not lock-off "miracle.lock:"
JAVA_OPTS=-Dmiracle.lock=maybe run_in "$LOCK_DIR" "$M/hello-mod.jar"
expect_code lock-bad-mode 1
expect lock-bad-mode "-Dmiracle.lock=maybe: that's not a mode. update, strict or off."

# --- the same games with MiracleLoader as a Java agent -------------------------------------
# (AGENT=1 ./test.sh runs every game test this way.)
AGENT=1 run_with agent-hello "$M/hello-mod.jar" "$M/chaos-mod.jar"
expect_code agent-hello 0
expect agent-hello "praying for a miracle, as a Java agent"
expect agent-hello "[hello-mod] hop, bytecode patch for Steve"
expect agent-hello "Handing over to the game's own main. Amen."
AGENT=1 GAME_JAR="$OBF" run_with agent-obf "$BAKED/hello-mod.jar"
expect_code agent-obf 0
expect agent-obf "uses its variant baked for"
expect agent-obf "[hello-mod] constructor done, self is a Player: true"
AGENT=1 run_with agent-badtype "$T/badtype-mod.jar"
expect_code agent-badtype 1
expect agent-badtype "NO MIRACLE OCCURRED"
expect agent-badtype "thrown by a hook of mod 'badtype-mod'"
if [ -n "$OLD_JAVA" ]; then
    out="$("$OLD_JAVA" -javaagent:"$ROOT/build/miracle-loader.jar" -cp "$ROOT/build/fake-minecraft.jar" \
        net.minecraft.client.main.Main 2>&1)"; code=$?
    expect_code agent-old-java 1
    expect agent-old-java "MiracleLoader (as a Java agent) needs Java 25 or newer"
fi

# --- genesis --horizon --------------------------------------------------------------------------
cli genesis event-test --horizon
expect_code genesis-horizon 0
out="$(cat "$CLI_HOME/event-test/miracle.mod.toml")"
expect genesis-horizon 'depends = ["miracle-toolchain>='
expect genesis-horizon '"event-horizon>='
cli genesis stoic --ascetic --horizon
expect_code genesis-horizon-ascetic 1
expect genesis-horizon-ascetic "an ascetic doesn't cross event horizons"

# --- Event Horizon's self-test (math, shapes, scheduler: no game needed) ------------------------
if [ -f build/event-horizon.jar ]; then
    out="$("$JAVA" -cp build/miracle-loader.jar:build/miracle-toolchain.jar:build/event-horizon.jar \
        io.github.hronosin.miracle.horizon.SelfTest 2>&1)"; code=$?
    expect_code horizon-selftest 0
    expect horizon-selftest "failed"
    expect_not horizon-selftest "FAIL:"
    expect horizon-selftest "Ties: Penrose selftest:tie_insist: settled by insist: 'b' insists on 3.0; 'a' sets 2.0, 'c' sets 4.0 only set."
    expect horizon-selftest "Ties: Penrose selftest:tie_judged: settled by the player: 'left' sets 2.0, 'right' sets 3.0; the player picked 'right'"
    out="$("$JAVA" -cp build/miracle-loader.jar:build/miracle-toolchain.jar:build/event-horizon-experimental.jar \
        io.github.hronosin.miracle.horizon.SelfTest 2>&1)"; code=$?
    expect_code horizon-x-selftest 0
    expect horizon-x-selftest "failed"
    expect_not horizon-x-selftest "FAIL:"
    # Singularity.clear and ray with no entity to ignore: the game's CollisionContext.of refuses null (1.47.1)
    out="$(cd "$ROOT/build" && unzip -o -q event-horizon.jar 'io/github/hronosin/miracle/horizon/Singularity.class' -d sing-check \
        && javap -c -p -cp sing-check io.github.hronosin.miracle.horizon.Singularity 2>&1)"; code=$?
    expect_code horizon-ray-null 0
    expect horizon-ray-null "CollisionContext.empty:()"
    expect horizon-ray-null "BlockPos.immutable:()"
    # Event Horizon 1.2 (MiracleLoader 1.50.0): its edges, by the self-test's group 'edges'
    out="$("$JAVA" -cp build/miracle-loader.jar:build/miracle-toolchain.jar:build/event-horizon.jar \
        io.github.hronosin.miracle.horizon.SelfTest 2>&1)"; code=$?
    expect horizon-edges "selftest:edges_power: a formula of event-horizon threw java.lang.StackOverflowError"
    expect horizon-edges "selftest:edges_power: its adds and factors together make no number"
    expect horizon-edges "a client task failed and was cancelled: java.lang.AssertionError"
    # ... and where the game is: asking never loads chunks, wide shapes skip the sections, nebulae
    # skip collisions in the air, a client leaving a world ends what was its, a boost failing at its
    # start ends alone, a player's timed post effects go before the player is saved
    out="$(cd "$ROOT/build" && rm -rf eh-check && unzip -o -q event-horizon.jar 'io/github/hronosin/miracle/horizon/*.class' -d eh-check \
        && cd eh-check && for c in Singularity NebulaParticle IgnitionClient 'Accretion$Boost'; do
            javap -c -p -cp . "io.github.hronosin.miracle.horizon.$c" || exit 1; done \
        && javap -v -p -cp . io.github.hronosin.miracle.horizon.Ignition 2>&1)"; code=$?
    expect_code horizon-game-edges 0
    expect horizon-game-edges "net/minecraft/world/level/Level.hasChunk:(II)Z"
    expect horizon-game-edges "net/minecraft/world/level/Level.isLoaded:(Lnet/minecraft/core/BlockPos;)Z"
    expect horizon-game-edges "net/minecraft/server/level/ServerLevel.getAllEntities:()Ljava/lang/Iterable;"
    expect horizon-game-edges "io/github/hronosin/miracle/horizon/NebulaAir.clear:"
    expect horizon-game-edges "io/github/hronosin/miracle/horizon/LensingClient.left:()V"
    expect horizon-game-edges "io/github/hronosin/miracle/horizon/NebulaClient.left:()V"
    expect horizon-game-edges "io/github/hronosin/miracle/horizon/Redshift.reset:()V"
    expect horizon-game-edges "Method dropped:(Ljava/lang/Throwable;)V"
    expect horizon-game-edges "LensingGame.left:(Lnet/minecraft/server/level/ServerPlayer;)V"
    # Lensing against every vanilla shader, when a classic and a 26.3 client are in the real cache
    CORPUS="${MIRACLE_HOME:-$HOME/.cache/miracle}/minecraft/versions"
    if [ -f "$CORPUS/26.2/client.jar" ] && [ -f "$CORPUS/26.3/client.jar" ]; then
        out="$("$JAVA" -cp build/miracle-loader.jar:build/miracle-toolchain.jar:build/event-horizon.jar \
            io.github.hronosin.miracle.horizon.SelfTest "$CORPUS/26.2/client.jar" "$CORPUS/26.3/client.jar" 2>&1)"; code=$?
        expect_code horizon-corpus 0
        expect horizon-corpus " 0 failed"
        expect_not horizon-corpus "FAIL:"
    fi
fi

# --- scriptorium: IDE files, when Minecraft 26.3 is in the real cache ------------------------
REAL_CACHE="${MIRACLE_HOME:-$HOME/.cache/miracle}"
if [ -f "$REAL_CACHE/minecraft/versions/26.3/client.jar" ]; then
    IDE="$ROOT/build/test-ide"
    rm -rf "$IDE" && mkdir -p "$IDE"
    (cd "$IDE" && "${MIRACLE[@]}" genesis scribe-test --minecraft 26.3 > /dev/null 2>&1)
    mkdir -p "$IDE/scribe-test/fallback/1.21.11/src"
    out="$(cd "$IDE/scribe-test" && "${MIRACLE[@]}" scriptorium 2>&1)"; code=$?
    expect_code scriptorium 0
    expect scriptorium "The scriptorium is ready for"
    expect scriptorium "fallbacks are modules of their own: 1.21.11"
    out="$(cat "$IDE/scribe-test/.idea/scribe-test.iml" "$IDE/scribe-test/.classpath" "$IDE/scribe-test/.idea/runConfigurations/Pray_client.xml" \
        "$IDE/scribe-test/.gitignore" 2>&1)"
    expect scriptorium-iml 'miracle-toolchain-sources.jar!/'
    expect scriptorium-classpath 'kind="lib" path="'
    expect scriptorium-run '<option name="PROGRAM_PARAMETERS" value="pray client" />'
    expect scriptorium-ignore ".idea/"
    # The class path it writes is the one that compiles the mod.
    cp="$(sed -n 's/.*kind="lib" path="\([^"]*\)".*/\1/p' "$IDE/scribe-test/.classpath" | paste -sd:)"
    if "$JAVAC_BIN" -d "$IDE/out" -cp "$cp" $(find "$IDE/scribe-test/src" -name '*.java') > /dev/null 2>&1; then
        pass=$((pass + 1)); else fail=$((fail + 1)); echo "FAIL [scriptorium-compiles]"; fi
else
    echo "(scriptorium tests skipped: no Minecraft 26.3 in $REAL_CACHE)"
fi

# --- Miracle Embroidery's self-test: events, phases, what it says Fabric API injects and opens ----------
if [ -f build/miracle-embroidery.jar ] && [ -f "$REAL_CACHE/minecraft/versions/26.3/client.jar" ]; then
    mccp="$("${MIRACLE[@]}" classpath 26.3 2>/dev/null | tail -1)"
    out="$("$JAVA" -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
    code=$?
    expect_code embroidery-selftest 0
    expect embroidery-selftest " 0 failed"
    expect embroidery-selftest "ok    phases ordered later fall in place"
    expect embroidery-selftest "ok    each injected interface stood in for has only Fabric API's methods"
    expect embroidery-selftest "ok    a square on each face faces out of it (lit as that face)"
    expect embroidery-selftest "ok    a transform saying false drops the quad; popped, it's gone"
    expect embroidery-selftest "ok    a mesh keeps copies of what was emitted into it, cleared or not"
    expect embroidery-selftest "ok    orderings are kept: among mods', and before the game's"
    expect embroidery-selftest "ok    content registries: every public member is Fabric API's own, signature and all"
    expect embroidery-selftest "ok    content registries: all of Fabric's is here"
    expect embroidery-selftest "ok    weather: nulls are refused as Fabric refuses them"
    expect embroidery-selftest "ok    weather: a word with no mods discovered is refused, saying so, a family's first word included"
    expect embroidery-selftest "ok    flammable: a null tag is refused by name, as a null block"
    expect embroidery-selftest "ok    tools: a null tag, or into a null block or a wet state, is refused before anyone is asked"
    expect embroidery-selftest "ok    content registries: nothing more, nothing less (79 members)"
    expect embroidery-selftest "ok    lifecycle events: every public member is Fabric API's own, signature and all"
    expect embroidery-selftest "ok    lifecycle events: all of Fabric's is here"
    expect embroidery-selftest "ok    lifecycle events: nothing more, nothing less (90 members)"
    expect embroidery-selftest "ok    Event and EventFactory: nothing more, nothing less (42 members)"
    expect embroidery-selftest "ok    interaction events: nothing more, nothing less (58 members)"
    # every stand-in against Fabric API's jar (test-fixtures/fabric-api-members.txt), and how much of each module is here
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1's reference read: 34 modules, 645 classes, 3036 members"
    expect embroidery-selftest "ok    every public class of ours under net/fabricmc/fabric/api/ is Fabric API's (497 classes, 2 classes or members known otherwise)"
    expect embroidery-selftest "ok    every public or protected member of theirs is Fabric API's own, signature and all (2574 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-api-base: 69 of 82 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-api-lookup-api-v1: whole (50 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-block-api-v1: 6 of 33 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-block-getter-api-v2: 4 of 4 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-command-api-v2: 18 of 22 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-content-registries-v0: 19 of 37 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-convention-tags-v2: whole (668 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-entity-events-v1: 58 of 68 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-events-interaction-v0: whole (54 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-item-api-v1: whole (114 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-lifecycle-events-v1: whole (80 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-loot-api-v3: whole (28 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-message-api-v1: whole (63 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-model-loading-api-v1: 48 of 104 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-networking-api-v1: 133 of 210 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-creative-tab-api-v1: whole (44 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-tag-api-v1: 4 of 5 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-key-mapping-api-v1: 13 of 13 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-resource-conditions-api-v1: 38 of 38 members"
    expect embroidery-selftest "ok    conditions: each read from JSON holds or not as Fabric's, a list meaning all of them"
    expect embroidery-selftest "ok    conditions: an unknown one can't be read, and the file it's in is loaded"
    expect embroidery-selftest "ok    key contexts: which conflict with which, asked from either side"
    expect embroidery-selftest "ok    login: a channel has one receiver, the first, until it's taken off"
    expect embroidery-selftest "ok    login: a copy is its own, a slice the same bytes"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-permission-api-v1: whole (57 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-data-attachment-api-v1: whole (35 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-renderer-api-v1: 241 of 252 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-recipe-api-v1: 15 of 35 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-rendering-v1: 90 of 189 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-rendering-fluids-v1: whole (9 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-resource-loader-v1: 36 of 49 members"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-screen-api-v1: whole (63 members)"
    expect embroidery-selftest "ok    Fabric API 0.170.0+26.4.1, fabric-transfer-api-v1: whole (340 members)"
    # screens' keyboard and mouse, messages, recipe sync (since Embroidery 0.16): shapes and behaviour, as Fabric's
    expect embroidery-selftest "ok    screens' keyboard and mouse events: every public member is Fabric API's own, signature and all"
    expect embroidery-selftest "ok    screens' keyboard and mouse events: all of Fabric's is here"
    expect embroidery-selftest "ok    screens' keyboard and mouse events: nothing more, nothing less (42 members)"
    expect embroidery-selftest "ok    a null screen has no events (Fabric's message)"
    expect embroidery-selftest "ok    a screen never initialized is just asked (no events of its own yet)"
    expect embroidery-selftest "ok    a key: allowed, then before, the screen, after; the screen's answer stands"
    expect embroidery-selftest "ok    the getters give the screen's own events"
    expect embroidery-selftest "ok    a no consumes the key: the next isn't asked, nor the screen, nor before or after; true"
    expect embroidery-selftest "ok    typing and releasing have events of their own"
    expect embroidery-selftest "ok    after a click: each told whether it's consumed so far; one saying it consumed it makes it so"
    expect embroidery-selftest "ok    a scroll: its amounts asked about, the screen's consuming told after"
    expect embroidery-selftest "ok    a drag refused is consumed unseen; one allowed reaches the screen"
    expect embroidery-selftest "ok    a release refused: true, nobody else told"
    expect embroidery-selftest "ok    another screen's events are its own"
    # the screens' drawing and widgets (fabric-screen-api-v1 whole): each moment where Fabric's mixins have it, read off the game's code as RGCT leaves it
    expect embroidery-selftest "ok    a null screen has no screen events, nor widgets, font or game (Fabric's message)"
    expect embroidery-selftest "ok    a screen never initialized, and the game's none, are drawn without events"
    expect embroidery-selftest "ok    a frame: before (its listeners in order), after the background, after the foreground, after; each told its screen"
    expect embroidery-selftest "ok    another screen's drawing is its own"
    expect embroidery-selftest "ok    a container screen's foreground isn't told by the screen's drawing, only inside its own (Fabric's ScreenMixin skips it)"
    expect embroidery-selftest "ok    the getters give the screen's own drawing events"
    expect embroidery-selftest "ok    initialized again (resized), a screen's events are new: the old listeners hear nothing"
    expect embroidery-selftest "ok    Minecraft 26.3, before and after: around the Gui's drawing of its screen, the call itself wrapped (Fabric's GuiMixin)"
    expect embroidery-selftest "ok    Minecraft 26.3, inside the screen's drawing: after the background, after the foreground, nothing at its head or its end (Fabric's ScreenMixin)"
    expect embroidery-selftest "ok    Minecraft 26.3, the loading overlay draws the screen behind it with no before or after (as on Fabric)"
    expect embroidery-selftest "ok    Minecraft 26.3, a container screen: after the foreground again, after its contents, before the carried item (Fabric's AbstractContainerScreenMixin)"
    expect embroidery-selftest "ok    Minecraft 26.3, a recipe book screen: after the foreground again, after the book (Fabric's AbstractRecipeBookScreenMixin)"
    expect embroidery-selftest "ok    a screen made without a game has none, nor a font (Fabric reads the screen's own)"
    expect embroidery-selftest "ok    the screen's widgets are one list until it's initialized again"
    expect embroidery-selftest "ok    added: drawn (after what's drawn and isn't a widget), narrated, listened to; the list has the widgets only"
    expect embroidery-selftest "ok    put at a place: before the widget there, in every list"
    expect embroidery-selftest "ok    one already there moves (not twice)"
    expect embroidery-selftest "ok    set: the old one gives its places up to the new"
    expect embroidery-selftest "ok    removed from every list"
    expect embroidery-selftest "ok    out of range: Fabric's words"
    expect embroidery-selftest "ok    what the screen ticks (where it ticks widgets, 26.4) is left alone for a widget that isn't ticked"
    expect embroidery-selftest "ok    initialized again: a new list (over the same screen's lists)"
    expect embroidery-selftest "ok    message events: every public member is Fabric API's own, signature and all"
    expect embroidery-selftest "ok    message events: all of Fabric's is here"
    expect embroidery-selftest "ok    message events: nothing more, nothing less (63 members)"
    expect embroidery-selftest "ok    a game message: allowed by all, changed in turn, told as changed, shown as changed"
    expect embroidery-selftest "ok    a game message refused: every Allow still asked (Fabric's ALL_TRUE), told it's cancelled, unchanged; not shown"
    expect embroidery-selftest "ok    titles: allowed, changed, told, set as changed; refused, told so, not set; subtitles their own"
    expect embroidery-selftest "ok    a chat message: shown and told, or refused and told it's cancelled"
    expect embroidery-selftest "ok    sending: a command allowed, changed, told, sent as changed; the first no stops the asking (Fabric's STOP_ON_FALSE)"
    expect embroidery-selftest "ok    the server's chat: allowed, told and sent; refused, nobody told, nothing sent"
    expect embroidery-selftest "ok    the server's chat decorator: the content's phase, the default, then the styling's, each on the one before's"
    expect embroidery-selftest "ok    a decorator answering null is refused, named (Fabric's message)"
    expect embroidery-selftest "ok    recipe sync: every public member is Fabric API's own, signature and all"
    expect embroidery-selftest "ok    recipe sync: all of Fabric's is here"
    expect embroidery-selftest "ok    recipe sync: nothing more, nothing less (15 members)"
    expect embroidery-selftest "ok    a null serializer isn't synced (Fabric's message)"
    expect embroidery-selftest "ok    the recipes go in their own phase, fabric:recipe_sync"
    expect embroidery-selftest "ok    synced recipes: by type in the order given, by key, all"
    expect embroidery-selftest "ok    by type and key: only a recipe of that type"
    expect embroidery-selftest "ok    matches: those whose ingredients do; nothing for an empty input"
    expect embroidery-selftest "ok    first match, given a recipe that doesn't match: the first that does"
    expect embroidery-selftest "ok    no recipes synced: none of anything"
    expect embroidery-selftest "ok    an unsynced serializer's recipes aren't read (Fabric's skip)"
    expect embroidery-selftest "ok    the payload as Fabric's writes it: entries, the serializer, how many, each key first"
    expect embroidery-selftest "ok    a synced serializer's recipes read back whole"
    expect embroidery-selftest "ok    the client's answer: the serializers it reads, by id"
    # Fabric's handshake while configuring (c:version, c:register, minecraft:register): byte for byte, each side against a Fabric peer's moves, ours to ours
    expect embroidery-selftest "ok    minecraft:register: the ids in ASCII, a zero byte between"
    expect embroidery-selftest "ok    minecraft:register read back: empty names and what isn't an id skipped (Fabric's addId)"
    expect embroidery-selftest "ok    minecraft:register: a name past 128 characters refused (Fabric's message)"
    expect embroidery-selftest "ok    c:version: a VarInt array, [1] is 01 01"
    expect embroidery-selftest "ok    c:register: the version, the phase, then the channels counted (1, \"play\", [x:y])"
    expect embroidery-selftest "ok    the handshake's ids are c:version and c:register; the ping 0xFAB71C"
    expect embroidery-selftest "ok    the highest version both speak, else -1"
    expect embroidery-selftest "ok    our server: first its configuration channels (sorted), then the ping; the configuration held back"
    expect embroidery-selftest "ok    our server: asked to configure again while it waits, it refuses (Fabric's IllegalStateException)"
    expect embroidery-selftest "ok    our server: the client's channels are its answer: the configuration goes on, once"
    expect embroidery-selftest "ok    our server: the pong after it changes nothing"
    expect embroidery-selftest "ok    our server: the handshake's tasks first, c:version then c:register"
    expect embroidery-selftest "ok    our server: c:version offers [1], and waits for the answer"
    expect embroidery-selftest "ok    our server: the client's version answers it; 1 agreed"
    expect embroidery-selftest "ok    our server: c:register says the play channels it hears"
    expect embroidery-selftest "ok    our server: the client's play channels kept for the game (what canSend asks there)"
    expect embroidery-selftest "ok    our server: a c:register of another version refused (Fabric's message)"
    expect embroidery-selftest "ok    our server: a client speaking no version of ours refused (Fabric's message)"
    expect embroidery-selftest "ok    our server: not one of the handshake's payloads, not ours"
    expect embroidery-selftest "ok    the game's client: its pong lets the configuration go on, without the handshake's tasks"
    expect embroidery-selftest "ok    a client hearing c:version but not c:register: only c:version (Fabric's nesting)"
    expect embroidery-selftest "ok    our client: the server's channels answered with ours, once"
    expect embroidery-selftest "ok    our client: c:register before c:version refused (Fabric's message)"
    expect embroidery-selftest "ok    our client: c:version answered with the highest both speak"
    expect embroidery-selftest "ok    our client: the server's play channels kept, answered with ours"
    expect embroidery-selftest "ok    our client: configuration channels kept, answered with its own"
    expect embroidery-selftest "ok    our client: minecraft:unregister takes a channel away"
    expect embroidery-selftest "ok    our client: a server speaking no version of ours refused (Fabric's message)"
    expect embroidery-selftest "ok    the sync goes as Fabric's asks: the client answers only a server that said it hears the serializers; the server sends only to a client that said it hears the sync"
    expect embroidery-selftest "ok    ours to ours: one configuration, 1 agreed, each side's play channels known to the other, the sync's answer allowed"
    expect embroidery-selftest "ok    in the game, minecraft:register adds to what was heard, minecraft:unregister takes away"
    # lookup and transfer (since Embroidery 0.15): transactions, containers, variants, vessels, lookups, as Fabric's
    expect embroidery-selftest "ok    transactions: a commit keeps what was done (once told, at the end), an abort or a close undoes it"
    expect embroidery-selftest "ok    transactions: what only a nested transaction did, committed, is the outer's to keep or undo (its abort undoes it, nobody told)"
    expect embroidery-selftest "ok    transactions: close callbacks last to first, nested as they close; outer close callbacks after, last to first, while OUTER_CLOSING"
    expect embroidery-selftest "ok    container storage: aborted, every slot is as it was, the same stacks"
    expect embroidery-selftest "ok    container storage: extract takes no more than it's asked; both go slot by slot, in order, as Fabric's combined storage"
    expect embroidery-selftest "ok    item variants: one per item without components; with them, equal by them, never to the plain one"
    expect embroidery-selftest "ok    buckets: a water bucket holds a bucket of water (81000), and drained it's an empty bucket"
    expect embroidery-selftest "ok    shulker boxes: items go into the box's contents, never a shulker box"
    expect embroidery-selftest "ok    item lookups: the same for the same id and classes; the first provider for an item is kept; fallbacks after"
    expect embroidery-selftest "ok    lookups: an id taken with other classes, a null, or nothing to register for is refused in Fabric's words"
    # fluid rendering, blocks' tints, the submit records (since Embroidery 0.16): as Fabric's, at the game's renderer's head
    expect embroidery-selftest "ok    fluid rendering: nothing more, nothing less (9 members)"
    expect embroidery-selftest "ok    a fluid's handler is the default until one is registered (the same for every fluid), and there's no override"
    expect embroidery-selftest "ok    the default handler, on its own, has the game's renderer draw, its head left alone (no handler asked again)"
    expect embroidery-selftest "ok    a handler registered is the fluid's, and its override; another fluid keeps the default"
    expect embroidery-selftest "ok    at the game's renderer's head, the fluid's handler draws (the game's code skipped), and its default is the game's again"
    expect embroidery-selftest "ok    FluidRendering.render: the handler's default is the renderer handed over (told the handler), whose own default is the game's"
    expect embroidery-selftest "ok    once FluidRendering.render returns, a handler's default is the game's again"
    expect embroidery-selftest "ok    registering refuses nulls, in Fabric's words"
    expect embroidery-selftest "ok    a fluid's overlay shows against glass-like blocks and leaves, not stone"
    expect embroidery-selftest "ok    as set, either way"
    expect embroidery-selftest "ok    the fluids' registry is Fabric's shape: final, not to be made"
    expect embroidery-selftest "ok    blocks' tints and the submit records: nothing more, nothing less (36 members)"
    expect embroidery-selftest "ok    a block can't have both, whichever came first, in Fabric's words"
    expect embroidery-selftest "ok    the factory is the block's (any state), none for another"
    expect embroidery-selftest "ok    the game's BlockColors, once made, has what waited (the first one made only)"
    expect embroidery-selftest "ok    after, the game's way goes straight to it; a factory for a block it tints is refused"
    expect embroidery-selftest "ok    the submits are of their own feature types, named as Fabric names them"
    expect embroidery-selftest "ok    a block's submit is as far as the block's middle, an item's as its origin, from the camera"
    # items, convention tags, packet contexts (since Embroidery 0.16)
    expect embroidery-selftest "ok    EventResult: nothing more, nothing less (9 members)"
    expect embroidery-selftest "ok    creator namespace: an item's own; a potion's, tipped arrow's or thrown potion's, its potion's"
    expect embroidery-selftest "ok    creator namespace: an enchanted book with one enchantment, that one's; with two, the book's; an enchanted sword, the sword's"
    expect embroidery-selftest "ok    enchanting by default: at a table only the primary items, elsewhere any it goes on (the game's two questions)"
    expect embroidery-selftest "ok    ALLOW_ENCHANTING: the first listener with a say decides (a stick takes it, an axe doesn't), the next isn't asked"
    expect embroidery-selftest "ok    ALLOW_ENCHANTING: with no say from the first, the next one's (here no), then the item's"
    expect embroidery-selftest "ok    component builder: contains and get see what's set; getOrCreate sets once, getOrDefault too"
    expect embroidery-selftest "ok    component builder: no null values (Fabric's words)"
    expect embroidery-selftest "ok    component builder: getOrEmpty gives the list set (a copy, mutable, set back) or a new one"
    expect embroidery-selftest "ok    properties' extras: an item made with them has its slot and its damage handler, both; another item neither"
    expect embroidery-selftest "ok    properties: itemId is the id set, modelId the model, modifyComponents chains a pass after the item's"
    expect embroidery-selftest "ok    tooltip registry: first, then before the game's line, after it (and what's after that), last, once each: [first, before, UNBREAKABLE, after, after-after, last]"
    expect embroidery-selftest "ok    tooltip registry: outside a tooltip being made, nothing"
    expect embroidery-selftest "ok    enchantments: MODIFY then MODIFY_WITH_LOOKUP, each loaded enchantment with its source and the loader's lookup"
    expect embroidery-selftest "ok    enchantments: one a listener changed is new, the game's with the change (one more damage effect), the rest as it was"
    expect embroidery-selftest "ok    enchantments: one nobody changed stays the very one loaded"
    expect embroidery-selftest "ok    tag names: tag.<registry>.<namespace>.<path>, the game's registries without their namespace, slashes as dots"
    expect embroidery-selftest "ok    tag names: Embroidery's jar names every convention tag in English but the two Fabric's doesn't either (526 tags): [tag.block.c.dyeable.simple, tag.block.c.dyeable.dynamic]"
    expect embroidery-selftest "ok    convention tags: a mod depending on fabric-api or fabric-convention-tags-v2 has them, one on other modules (or suggesting it) doesn't"   # Veinminer's "#c:ores" (since 1.46)
    expect embroidery-selftest "ok    convention tags: their contents come along (c:bosses has the wither and the ender dragon)"
    expect embroidery-selftest "ok    convention tags' data: every entry but Embroidery's own c: tags is optional, so another game version loads it (2243 entries)"
    expect embroidery-selftest "ok    packet contexts: nothing more, nothing less (16 members)"
    expect embroidery-selftest "ok    permissions: the first listener with an answer gives it; the others aren't asked after"
    expect embroidery-selftest "ok    permissions: a command source's context: its name, place, the source itself; system, nobody's"
    expect embroidery-selftest "ok    permissions: a requirement asks an owner, and anyone else gets the fallback"
    expect embroidery-selftest "ok    attachments: set returns what was there; each set is told, the same value too (Fabric's OnAttachedSet)"
    expect embroidery-selftest "ok    attachments: saved under fabric:attachments, by id, in the types' codecs; not the unsaved ones"
    expect embroidery-selftest "ok    attachments: read back, what was saved takes the place of all it had; unknown and unsaved types skipped"
    expect embroidery-selftest "ok    attachments: a new target from an old one gets them all; after a death, only those copied on death"
    expect embroidery-selftest "ok    packet context: one per connection, the same from its listener and its player, holding the connection from the start"
    expect embroidery-selftest "ok    packet context: a value set is there, null removes it, orElse and orElseThrow as Fabric's"
    expect embroidery-selftest "ok    packet context: in scope while running with it, hidden without, none outside"
    expect embroidery-selftest "ok    packet context: a packet coded on a connection's pipeline has the connection's context in scope"
    expect embroidery-selftest "ok    the modules Embroidery says are whole (fabric-api-lookup-api-v1, fabric-convention-tags-v2, fabric-creative-tab-api-v1, fabric-data-attachment-api-v1, fabric-events-interaction-v0, fabric-item-api-v1, fabric-lifecycle-events-v1, fabric-loot-api-v3, fabric-menu-api-v1, fabric-message-api-v1, fabric-permission-api-v1, fabric-rendering-fluids-v1, fabric-screen-api-v1, fabric-transfer-api-v1) are those checked whole"
    expect embroidery-selftest "ok    ADD_SUPPRESSED: an answer that decides early still throws what was kept, the rest not asked"
    expect embroidery-selftest "ok    CHAIN: each listener given what the one before returned, in the parameter of the return type; the value itself if nobody listens"
    expect embroidery-selftest "ok    exceptions: SUPPRESS skips the listener, SUPPRESS_AND_LOG too, ADD_SUPPRESSED throws the first when all are done with the rest added, PROPAGATE at once, and an Error always goes on"
    expect embroidery-selftest "ok    BLOCK_ENTITY_UNLOAD: a pending tag taken out of a chunk is no block entity, and says nothing"
    expect embroidery-selftest "ok    a chunk holder's status forgotten goes by the object itself, the other kept"
    expect embroidery-selftest "ok    ALLOW_LOAD: the first no keeps the entity out, and nobody after is asked"
    expect embroidery-selftest "ok    ALLOW_DEATH: every yes, and the player dies"
    expect embroidery-selftest "ok    ALLOW_DEATH: anything but a player dies as the game says, nobody asked"
    expect embroidery-selftest "ok    CHUNK_UNLOAD: an empty slot let go of says nothing"
    expect embroidery-selftest "ok    EntityLoadData: what's kept of an entity goes by the object itself, never its hashCode (an entity's id, not yet given as it's made)"
    expect embroidery-selftest "ok    EntityLoadData: an entity nobody saw made has no reason and didn't come from disk"
    expect embroidery-selftest "ok    flammable: a block no mod spoke of has the game's odds (planks 5/20, leaves 30/60, TNT 15/100, stone none)"
    expect embroidery-selftest "ok    flammable: an entry is ignite odds, then burn odds, as Fabric's"
    expect embroidery-selftest "ok    flammable: soul fire isn't a fire block, as in Fabric"
    expect embroidery-selftest "ok    tools: a state that isn't the default is refused, naming the call and the state"
    expect embroidery-selftest "ok    tools: no blocks, or a null one, is refused before anyone is asked"
    expect embroidery-selftest "ok    tools: a stripping transform is Fabric's, to the last field (the axe's sound, properties copied)"
    expect embroidery-selftest "ok    tools: tilling and flattening are Fabric's, to the last field (their sounds, never from below, only with air above)"
    expect embroidery-selftest "ok    tools: a predicate's or a provider's null is refused, naming the call"
    expect embroidery-selftest "ok    tools: a good transform with no mods discovered is refused, saying so"
    expect embroidery-selftest "ok    transformer events: where a transformer came from, as Fabric names it (the game's and mods' built in, a datapack's not)"
    expect embroidery-selftest "ok    transformer events: listeners in the order registered, each seeing the list as the one before left it, changing it in place"
    expect embroidery-selftest "ok    transformer events: the invoker is its own object, naming its event, equal only to itself"
    expect embroidery-selftest "ok    events: create's invoker calls each listener in order, and a listener's exception is passed on as it was (Fabric's INVOKE_ALL, PROPAGATE)"
    expect embroidery-selftest "ok    components: mods change them in the order they registered, the later on top"
    expect embroidery-selftest "ok    components: a mod's predicate sees only the items built, in the registry's order"
    expect_not embroidery-selftest "FAIL"
    expect_not embroidery-selftest "[Witness] on:"                         # off unless asked: nothing said
    expect embroidery-selftest "ok    witness: every behavior, every exception handling, an Error and a hand-made invoker: the same listeners in the same order, the same answers, the same exceptions (and those added to them) as without it"
    expect embroidery-selftest "ok    witness: on, each firing is a line, a stopped one saying who stopped it, an exception who threw it"
    expect embroidery-selftest "ok    witness: off, an event's invoker is its factory's own (the empty one too); on, a watcher; on for other events, the factory's own"
    expect embroidery-selftest "ok    witness: a listener's exception comes through as the very same object, said with its listener"
    expect embroidery-selftest "ok    witness: an event is named by the field holding it, and its listeners by the class they were written in"
    expect embroidery-selftest "ok    witness: an event heard more than 3 times a second, not named, is 3 lines and then one saying how often it fired; from then on, so each ten seconds"
    expect embroidery-selftest "ok    witness: named by its field, an event has every firing said, and the others nothing; named by its holder too; off again, nothing"
    # The whole self-test again with the witness on for every event: it changes nothing, and says what fired.
    out="$(MIRACLE_WITNESS=1 "$JAVA" -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
    code=$?
    expect_code embroidery-witness 0
    expect embroidery-witness " 0 failed"
    expect_not embroidery-witness "FAIL"
    expect embroidery-witness "[Witness] on: every event"
    expect embroidery-witness "[Witness] UseBlockCallback.EVENT(null, null, null, null) 0 listeners => Pass"
    expect embroidery-witness "[Witness] ServerEntityEvents.ALLOW_LOAD(null, null, null, true) 2 listeners: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda) -> false; stopped by #0, 1 not asked => false"
    # its plain name, MIRACLE_EVENT_LOG, narrowed to one event: that one said, the rest not
    out="$(MIRACLE_EVENT_LOG=UseBlockCallback "$JAVA" -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
    code=$?
    expect_code embroidery-event-log 0
    expect embroidery-event-log " 0 failed"
    expect embroidery-event-log "[Witness] on: events of UseBlockCallback"
    expect embroidery-event-log "[Witness] UseBlockCallback.EVENT(null, null, null, null) 0 listeners => Pass"
    expect_not embroidery-event-log "[Witness] ServerEntityEvents.ALLOW_LOAD"
    # the properties come before the environment, the plain one too: -Dmiracle.eventLog over MIRACLE_WITNESS=0
    out="$(MIRACLE_WITNESS=0 "$JAVA" -Dmiracle.eventLog=ServerEntityEvents -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
    code=$?
    expect_code embroidery-event-log-property 0
    expect embroidery-event-log-property "[Witness] on: events of ServerEntityEvents"
    expect embroidery-event-log-property "[Witness] ServerEntityEvents.ALLOW_LOAD(null, null, null, true) 2 listeners"
    expect_not embroidery-event-log-property "[Witness] UseBlockCallback.EVENT"
fi
# ... and on 26.4.1: the screens' drawing hooks as baked for it (without the mouse), placed as Fabric API's are there
if [ -f build/miracle-embroidery.jar ] && [ -f "$REAL_CACHE/minecraft/versions/26.4.1/client.jar" ]; then
    mccp="$("${MIRACLE[@]}" classpath 26.4.1 2>/dev/null | tail -1)"
    out="$("$JAVA" -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
    code=$?
    expect_code embroidery-selftest-26.4.1 0
    expect embroidery-selftest-26.4.1 " 0 failed"
    expect embroidery-selftest-26.4.1 "ok    Minecraft 26.4.1, before and after: around the Gui's drawing of its screen, the call itself wrapped (Fabric's GuiMixin)"
    expect embroidery-selftest-26.4.1 "ok    Minecraft 26.4.1, inside the screen's drawing: after the background, after the foreground, nothing at its head or its end (Fabric's ScreenMixin), the drawing without the mouse"
    expect embroidery-selftest-26.4.1 "ok    Minecraft 26.4.1, the loading overlay draws the screen behind it with no before or after (as on Fabric)"
    expect embroidery-selftest-26.4.1 "ok    Minecraft 26.4.1, a container screen: after the foreground again, after its contents, before the carried item (Fabric's AbstractContainerScreenMixin)"
    expect embroidery-selftest-26.4.1 "ok    Minecraft 26.4.1, a recipe book screen: after the foreground again, after the book (Fabric's AbstractRecipeBookScreenMixin)"
    expect embroidery-selftest-26.4.1 "ok    Fabric API 0.170.0+26.4.1, fabric-screen-api-v1: whole (63 members)"
fi
# --- Embroidery: client/rendering/v1 for Architectury (group A) ---
# The level's extraction and render events, model layers, living entities' render layers and
# tooltip components: Fabric API's shapes, what they do, and where the hooks land in the game's
# code as baked for 26.3 and for 26.4.1 (whose LevelRenderer and EntityRenderers differ).
for v in 26.3 26.4.1; do
    if [ -f build/miracle-embroidery.jar ] && [ -f "$REAL_CACHE/minecraft/versions/$v/client.jar" ]; then
        mccp="$("${MIRACLE[@]}" classpath $v 2>/dev/null | tail -1)"
        out="$("$JAVA" -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
        code=$?
        t=embroidery-rendering-$v
        expect_code $t 0
        expect $t " 0 failed"
        expect $t "ok    level events, model and render layers, tooltip components: nothing more, nothing less (51 members)"
        expect $t "ok    LevelRenderEvents' extraction events are LevelExtractionEvents' own (one event each)"
        expect $t "ok    a frame without improved transparency: each event in Fabric's order, the pass told from the main pass's start: [outline true, gizmos, collect posed, before pass sections, start main pass=main, opaque terrain pass=main, solid features pass=main, translucent features pass=main, before translucent terrain pass=main, after translucent terrain pass=main, end main pass=main, after pass pass=main]"
        expect $t "ok    the game's own drawing runs between the events around it, once each"
        expect $t "ok    improved transparency: each stage's terrain and features told with the stage and its own pass (none where the game has none to tell)"
        expect $t "ok    the block outline: one listener saying no and it isn't drawn; every listener still asked (Fabric's ALL_TRUE): [outline true, says no, asked after]"
        expect $t "ok    the next frame forgets the last one's pose stack, sections, pass and stage"
        expect $t "ok    the extraction's end: its context holds the level's render state: [end true]"
        expect $t "ok    a tooltip component: the first listener answering non-null draws it, the rest not asked (Fabric's FIRST_NON_NULL)"
        expect $t "ok    a layer registered twice is refused (Fabric's message)"
        expect $t "ok    the game's layer definitions get each registered one, made then, and each armor piece's"
        expect $t "ok    a living entity's renderer made: told with its type; a layer registered is added to it"
        expect $t "ok    a null layer is refused (Fabric's message)"
        expect $t "ok    Minecraft $v, a mod naming them all: [model layers, render layers, tooltip components, level extraction, level rendering]"
        expect $t "ok    Minecraft $v, the extraction: prepared first thing in LevelExtractor.extract, ended at its return (Fabric's END_EXTRACTION): [HOOK, LevelExtractor.allChanged, HOOK]"
        expect $t "ok    Minecraft $v, the block outline extracted: at each of extractBlockOutline's returns, nothing else (Fabric's AFTER_BLOCK_OUTLINE_EXTRACTION): [HOOK, BlockHitResult.getType, HOOK, HOOK]"
        expect $t "ok    Minecraft $v, submitFeatures: the frame prepared at its head, its pose stack kept as it's made, the gizmos after the block outline, the submits collected at its return (Fabric's BEFORE_GIZMOS, COLLECT_SUBMITS): [HOOK, WRAPPED, LevelRenderer.submitEntities, LevelRenderer.submitBlockOutline, HOOK, LevelRenderer.finalizeGizmoCollection, LevelRenderer.checkPoseStack, HOOK]"
        expect $t "ok    Minecraft $v, the block outline asked before it's submitted, once there is one (Fabric's BEFORE_BLOCK_OUTLINE): [HOOK, BlockOutlineRenderState.pos]"
        expect $t "ok    Minecraft $v, whether the frame has always-on-top gizmos: the mods' too, at its return"
        expect $t "ok    Minecraft $v, the sections to draw kept as either way of preparing them returns them"
        expect $t "ok    Minecraft $v, the main pass: before it's made, and its close wrapped after the classic transparency, before improved transparency's own passes (Fabric's BEFORE_RENDER_PASS, END_MAIN, AFTER_RENDER_PASS): [HOOK, LevelRenderer.executeSolid, LevelRenderer.executeClassicTransparency, WRAPPED, LevelRenderer.executeOit]"
        expect $t "ok    Minecraft $v, executeSolid: the opaque terrain's drawing wrapped, the solid features followed (Fabric's START_MAIN, AFTER_OPAQUE_TERRAIN, AFTER_SOLID_FEATURES): [WRAPPED, FeatureRenderDispatcher\$PreparedFrame.executeSolid, HOOK]"
        expect $t "ok    Minecraft $v, executeClassicTransparency: the translucent features followed, the translucent terrain's drawing wrapped (Fabric's AFTER_TRANSLUCENT_FEATURES, BEFORE and AFTER_TRANSLUCENT_TERRAIN): [FeatureRenderDispatcher\$PreparedFrame.executeTranslucent, HOOK, WRAPPED, FeatureRenderDispatcher\$PreparedFrame.executeTranslucentAfterTerrain]"
        expect $t "ok    Minecraft $v, the game's layer definitions: their map's build wrapped, the mods' put in first (Fabric's LayerDefinitionsMixin)"
        expect $t "ok    Minecraft $v, a tooltip component: asked first thing in ClientTooltipComponent.create (Fabric's ClientTooltipComponentMixin): [HOOK, BundleTooltip.contents]"
        if [ "$v" = 26.3 ]; then
            expect $t "ok    Minecraft 26.3, executeOit: each stage's translucent terrain wrapped, then its features (renderOit): [WRAPPED, OitRenderPassProvider.createRenderPass, WRAPPED]"
            expect $t "ok    Minecraft 26.3, each entity renderer as it's put in the map (its lambda), and the two players' as they're made (Fabric's EntityRenderersMixin): [EntityRendererProvider.create, WRAPPED]"
        else
            expect $t "ok    Minecraft 26.4.1, executeOit: each stage's translucent terrain wrapped, then its features (renderLayers, in the stage's pass): [ChunkSectionLayerGroup.layers, WRAPPED, WRAPPED]"
            expect $t "ok    Minecraft 26.4.1, each entity renderer as it's put in the map (createEntityRenderers), and the two players' as they're made (Fabric's EntityRenderersMixin): [EntityRendererProvider.create, WRAPPED]"
        fi
    fi
done

# --- Embroidery: entity events, loot, entity tracking for Architectury (group C) ---
# Fabric API's ServerLivingEntityEvents, EntitySleepEvents, ServerMobEffectEvents (with FabricMobEffect and
# the command that did it), loot-api-v3 (whole: tables replaced and changed as they load, all told, drops
# changed) and EntityTrackingEvents: Fabric API's shapes, what the hooks' glue does, and where the hooks land
# in the game's code as baked for 26.3 and for 26.4.1; then lacuna finding none of them missing in a mod
# that uses each.
for v in 26.3 26.4.1; do
    if [ -f build/miracle-embroidery.jar ] && [ -f "$REAL_CACHE/minecraft/versions/$v/client.jar" ]; then
        mccp="$("${MIRACLE[@]}" classpath $v 2>/dev/null | tail -1)"
        out="$("$JAVA" -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
        code=$?
        t=embroidery-quilting-$v
        expect_code $t 0
        expect $t " 0 failed"
        expect $t "ok    entity events, loot tables, entity tracking: every public member is Fabric API's own, signature and all"
        expect $t "ok    entity events, loot tables, entity tracking: all of Fabric's is here"
        expect $t "ok    entity events, loot tables, entity tracking: nothing more, nothing less (80 members)"
        expect $t "ok    ALLOW_DAMAGE: every listener asked until one says no, then none (Fabric's STOP_ON_FALSE): [first 2.0, second 2.0, first 9.0]"
        expect $t "ok    ALLOW_DEATH: any living entity's death asked, a player's own listeners among them (ServerPlayerEvents listens): [player 7.0, Zombie 7.0, Zombie 8.0]"
        expect $t "ok    MOB_CONVERSION: told with the old mob, the new one and the conversion's parameters; the new one goes on"
        expect $t "ok    AFTER_DEATH: told"
        expect $t "ok    ALLOW_BED: a block a listener says is a bed is read as one (a red bed), one nobody does as it is: [bed false, bed false]"
        expect $t "ok    ALLOW_SLEEPING: a listener's problem stops the player (Either.left), none lets the game go on"
        expect $t "ok    ALLOW_RESETTING_TIME: asked only of a player asleep long enough; a no keeps the night"
        expect $t "ok    ALLOW_NEARBY_MONSTERS: a listener's answer before the game's, the game's if all pass"
        expect $t "ok    MODIFY_SLEEPING_DIRECTION: each listener given the last one's (Fabric's CHAIN)"
        expect $t "ok    the server's sleeping direction: a bed's facing turned by the listeners; a block with none gives them null, and the player is stopped"
        expect $t "ok    START_SLEEPING: told only if the entity did start"
        expect $t "ok    an effect's context outside any command: not from one, no name"
        expect $t "ok    an effect's context in a command: its first word, the innermost command's, gone when it's done: true effect give effect effect"
        expect $t "ok    an effect's context: gone even when the command throws"
        expect $t "ok    ALLOW_ADD: the listeners first, then the game; a no keeps the effect off, the game not asked: [allow add false, game asked, allow add false]"
        expect $t "ok    BEFORE_ADD, AFTER_ADD: the effect hears first (FabricMobEffect's onEffectAdded, onEffectStarted), then the listeners, with the command: [effect added, before add, effect started, after add effect]"
        expect $t "ok    removeEffect of an effect the entity hasn't: the game's alone, nobody asked"
        expect $t "ok    ALLOW_EARLY_REMOVE, BEFORE_REMOVE: asked first; a no keeps the effect, the game not asked; else the effect and the listeners told, then the game: [allow remove 100, effect removed, before remove 100, game removes, allow remove 9]"
        expect $t "ok    removeAllEffects: each told it's going (the effect itself first), all cleared, the one a listener keeps put back"
        expect $t "ok    AFTER_REMOVE: each effect gone told"
        expect $t "ok    a client's entity: nothing asked nor told, the game's say"
        expect $t "ok    START_TRACKING, STOP_TRACKING: told with the tracked entity and the player"
        expect $t "ok    LootTableSource: built in but for a data pack's"
        expect $t "ok    FabricLootTableBuilder.copyOf: the table's parameter set, pools and random sequence"
        expect $t "ok    FabricLootPoolBuilder.copyOf: the pool's rolls, bonus rolls, entries and condition"
        expect $t "ok    a loot table builder's pools replaced (what modifyPools does)"
        expect $t "ok    REPLACE, MODIFY: the replaced table changed, told as REPLACED; one nobody replaces changed as it came: [replace chest VANILLA, modify chest REPLACED, replace other DATA_PACK, modify other DATA_PACK]"
        expect $t "ok    Minecraft $v, a mod naming them all: [living entities hurt, dying, converted, sleep, mob effects, entity tracking, loot tables loaded, loot tables replaced, changed, loot drops]"
        expect $t "ok    Minecraft $v, hurtServer: the damage asked right before isSleeping() (a no returns false there), each return hooked for after the damage (told at the last, as Fabric's TAIL): [HOOK, return, LivingEntity.isDeadOrDying, HOOK, return, HOOK, return, HOOK, return, LivingEntity.isSleeping, HOOK, return, LivingEntity.isDeadOrDying, HOOK, return]"
        expect $t "ok    Minecraft $v, LivingEntity.die: the death told right before the level hears of it (Fabric's LivingEntityMixin): [return, HOOK, return, Level.broadcastEntityEvent, return]"
        expect $t "ok    Minecraft $v, ServerPlayer.die: the death told at its end (Fabric's ServerPlayerMixin TAIL): [ServerPlayer.getKillCredit, HOOK, return]"
        expect $t "ok    Minecraft $v, Mob.convertTo: the new mob changed on its way into the level (Fabric's MobMixin): [return, return, WRAPPED, return]"
        expect $t "ok    Minecraft $v, startSleeping: the bed's block read the listeners' way, its occupied state set theirs, the start told at each return: [WRAPPED, HOOK, return, HOOK, return, WRAPPED, HOOK, return]"
        expect $t "ok    Minecraft $v, stopSleeping: waking up told first thing: [HOOK, return, LivingEntity.clearSleepingPos, return]"
        expect $t "ok    Minecraft $v, checkBedExists: the listeners' say at its return: [HOOK, return]"
        expect $t "ok    Minecraft $v, waking up (stopSleeping's lambda): the bed's block read, its occupied state set and the stand-up position found the listeners' way: [WRAPPED, WRAPPED, WRAPPED, return]"
        expect $t "ok    Minecraft $v, getBedOrientation: the bed's facing turned by the listeners: [WRAPPED, return]"
        expect $t "ok    Minecraft $v, Player.startSleepInBed: the listeners asked first thing (Fabric's PlayerMixin): [HOOK, return, return, return]"
        expect $t "ok    Minecraft $v, isSleepingLongEnough: the listeners' say at its return: [Player.isSleeping, HOOK, return]"
        expect $t "ok    Minecraft $v, ServerPlayer.startSleepInBed: the facing the listeners', none stopping the player before anything else; the monsters nearby and the spawn point theirs: [WRAPPED, HOOK, return, ServerPlayer.isSleeping, return, return, return, WRAPPED, return, WRAPPED, return, Player.startSleepInBed, return]"
        expect $t "ok    Minecraft $v, canBeAffected: wrapped whole (Fabric's @WrapMethod): [WRAPPED, return]"
        expect $t "ok    Minecraft $v, addEffect: before the effect is added, once the entity can have it: [LivingEntity.canBeAffected, return, HOOK, return, Map.get, LivingEntity.onEffectAdded, return]"
        expect $t "ok    Minecraft $v, forceAddEffect: before the effect is added, right after canBeAffected (Fabric's shift AFTER): [LivingEntity.canBeAffected, HOOK, return, return, Map.put, return]"
        expect $t "ok    Minecraft $v, onEffectAdded: after the effect is added, at its return: [LivingEntity.sendEffectToPassengers, HOOK, return]"
        expect $t "ok    Minecraft $v, removeEffect: wrapped whole (Fabric's @WrapMethod): [WRAPPED, return]"
        expect $t "ok    Minecraft $v, tickEffects: an effect run out told before the iterator lets it go: [HOOK, return, Iterator.remove, LivingEntity.onEffectsRemoved, return]"
        expect $t "ok    Minecraft $v, removeAllEffects: the effects' clearing wrapped: [return, return, WRAPPED, LivingEntity.onEffectsRemoved, return]"
        expect $t "ok    Minecraft $v, onEffectsRemoved: each effect gone told at its returns: [HOOK, return, LivingEntity.refreshDirtyAttributes, HOOK, return]"
        expect $t "ok    Minecraft $v, CommandQueueEntry.execute: wrapped whole, for the command's name: [WRAPPED, return]"
        expect $t "ok    Minecraft $v, brigadier's ContextChain.runExecutable: wrapped whole, for the command's name: [WRAPPED, return]"
        expect $t "ok    Minecraft $v, ServerEntity.addPairing: the tracking's start told at its end, the spawn packet sent: [ServerEntity.sendPairingData, HOOK, return]"
        expect $t "ok    Minecraft $v, ServerEntity.removePairing: the tracking's end told first thing: [HOOK, return, Entity.stopSeenByPlayer, return]"
        expect $t "ok    Minecraft $v, ReloadableServerRegistries.reload: the reloadable registries' loading wrapped (Fabric's ReloadableServerRegistriesMixin): [WRAPPED, CompletableFuture.thenApplyAsync, return]"
        expect $t "ok    Minecraft $v, a registry entry read from a resource: the read wrapped (Fabric's ResourceManagerRegistryLoadTaskMixin): [WRAPPED, return]"
        expect $t "ok    Minecraft $v, LootTable.getRandomItemsRaw: wrapped whole (Fabric's LootTableMixin @WrapMethod): [WRAPPED, return]"
        expect $t "[Miracle/WARN] A listener of io.github.hronosin.miracle.embroidery.SelfTest\$Yes threw an exception, skipping it: java.lang.IllegalStateException: b"
        expect $t "[Miracle/WARN] A listener of io.github.hronosin.miracle.embroidery.SelfTest\$Yes threw an exception, skipping it: java.lang.IllegalStateException: b"
        expect $t "[Miracle/WARN] A listener of io.github.hronosin.miracle.embroidery.SelfTest\$Yes threw an exception, skipping it: java.lang.IllegalStateException: d"
        expect $t "[Miracle/WARN] A listener of io.github.hronosin.miracle.embroidery.SelfTest\$Yes threw an exception, skipping it: java.lang.IllegalStateException: b"
        expect $t "[Miracle/WARN] A listener of io.github.hronosin.miracle.embroidery.SelfTest\$Yes threw an exception, skipping it: java.lang.IllegalStateException: d"
        expect $t "ok    witness: every behavior, every exception handling, an Error and a hand-made invoker: the same listeners in the same order, the same answers, the same exceptions (and those added to them) as without it"
        expect $t "ok    witness: on, each firing is a line, a stopped one saying who stopped it, an exception who threw it"
        expect $t "ok    witness: off, an event's invoker is its factory's own (the empty one too); on, a watcher; on for other events, the factory's own"
        expect $t "ok    witness: a listener's exception comes through as the very same object, said with its listener"
        expect $t "ok    witness: an event is named by the field holding it, and its listeners by the class they were written in"
        expect $t "ok    witness: an event heard more than 3 times a second, not named, is 3 lines and then one saying how often it fired; from then on, so each ten seconds"
        expect $t "ok    witness: named by its field, an event has every firing said, and the others nothing; named by its holder too; off again, nothing"
        expect $t "ok    Fabric API 0.170.0+26.4.1, fabric-entity-events-v1: 58 of 68 members"
        expect $t "ok    Fabric API 0.170.0+26.4.1, fabric-loot-api-v3: whole (28 members)"
        expect $t "ok    Fabric API 0.170.0+26.4.1, fabric-networking-api-v1: 133 of 210 members"
    fi
done
if [ -f build/miracle-embroidery.jar ] && [ -f "$REAL_CACHE/minecraft/versions/26.3/client.jar" ]; then
    QC="$ROOT/build/quilting-lacuna"
    rm -rf "$QC" && mkdir -p "$QC/src/com/example/quilting" "$QC/classes"
    cat > "$QC/src/com/example/quilting/Uses.java" <<'JAVA'
package com.example.quilting;

import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.effect.ServerMobEffectEvents;
import net.fabricmc.fabric.api.loot.v3.FabricLootTableBuilder;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;

public class Uses {
    static void all() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e, s, base, taken, blocked) -> { });
        ServerLivingEntityEvents.MOB_CONVERSION.register((from, to, params) -> { });
        EntitySleepEvents.ALLOW_SLEEPING.register((player, pos) -> null);
        ServerMobEffectEvents.ALLOW_ADD.register((effect, entity, context) -> !context.isFromCommand());
        ServerMobEffectEvents.AFTER_ADD.register((effect, entity, context) -> { });
        ServerMobEffectEvents.ALLOW_EARLY_REMOVE.register((effect, entity, context) -> true);
        LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
            if (source.isBuiltin()) {
                ((FabricLootTableBuilder) builder).modifyPools(pool -> { });
            }
        });
        LootTableEvents.REPLACE.register((key, table, source, registries) -> null);
        EntityTrackingEvents.START_TRACKING.register((entity, player) -> { });
        EntityTrackingEvents.STOP_TRACKING.register((entity, player) -> { });
    }
}
JAVA
    echo '{"schemaVersion": 1, "id": "quilting-uses", "version": "1.0.0", "depends": {"fabric-api": "*"}}' > "$QC/classes/fabric.mod.json"
    mccp="$("${MIRACLE[@]}" classpath 26.3 2>/dev/null | tail -1)"
    "$JAVAC_BIN" -nowarn -d "$QC/classes" -cp "build/miracle-embroidery.jar:$mccp" "$QC/src/com/example/quilting/Uses.java" > /dev/null 2>&1
    "$JARTOOL" cfM "$QC/quilting-uses.jar" -C "$QC/classes" .
    gap lacuna --detail "$QC/quilting-uses.jar"
    expect_code quilting-lacuna 0
    expect quilting-lacuna "1 mod(s): Miracle Embroidery has all of Fabric API they use"
    expect_not quilting-lacuna "entity/event/v1"
    expect_not quilting-lacuna "loot/v3"
    expect_not quilting-lacuna "EntityTrackingEvents"
fi

# --- Embroidery: creativetab, particle, menu for Architectury (group B) ---
# Fabric API's creative tabs (the tabs' contents changed by listeners, the mods' tabs placed on pages), menus opened
# with data (Fabric's open-screen payload) and particle providers (with sprites), as Architectury uses them: the
# self-test of them on 26.3 and on 26.4.1, and lacuna finding none of the three missing in a mod that calls each.
if [ -f build/miracle-embroidery.jar ] && [ -f "$REAL_CACHE/minecraft/versions/26.3/client.jar" ]; then
    for gv in 26.3 26.4.1; do
        [ -f "$REAL_CACHE/minecraft/versions/$gv/client.jar" ] || continue
        mccp="$("${MIRACLE[@]}" classpath "$gv" 2>/dev/null | tail -1)"
        out="$("$JAVA" -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
        code=$?
        expect_code "gussets-selftest-$gv" 0
        expect "gussets-selftest-$gv" " 0 failed"
        expect "gussets-selftest-$gv" "ok    creative tabs: Fabric's builder refuses a tab with no title, as Fabric's"
        expect "gussets-selftest-$gv" "ok    creative tabs: a tab of Fabric's builder has no place until the pages give it one"
        expect "gussets-selftest-$gv" "ok    creative tabs: stacks go in after, before, or last when what they follow isn't there; a tab's own only in it"
        expect "gussets-selftest-$gv" "ok    creative tabs: a stack of two is refused, as Fabric's"
        expect "gussets-selftest-$gv" "ok    creative tabs: one event a tab, the same each time asked"
        expect "gussets-selftest-$gv" "ok    menus: an extended provider is found as itself or in a game's simple provider made of it, a plain one not"
        expect "gussets-selftest-$gv" "ok    menus: opening closes the screen before unless the provider says not to (it closes by default)"
        expect "gussets-selftest-$gv" "ok    menus: the open-screen payload is Fabric's bytes: id, the number as a byte, the title, the data"
        expect "gussets-selftest-$gv" "ok    menus: a payload for a menu nobody registered reads with no data (the client says so, as Fabric's)"
        expect "gussets-selftest-$gv" "ok    particles: a null type is refused"
        expect "gussets-selftest-$gv" "ok    Fabric API 0.170.0+26.4.1, fabric-creative-tab-api-v1: whole (44 members)"
        expect "gussets-selftest-$gv" "ok    Fabric API 0.170.0+26.4.1, fabric-menu-api-v1: whole (7 members)"
        expect "gussets-selftest-$gv" "ok    Fabric API 0.170.0+26.4.1, fabric-particles-v1: 6 of 23 members"
    done
    # a mod calling all three, compiled against Embroidery as a mod is against Fabric API: lacuna has nothing of them missing
    GB="$ROOT/build/gussets-lacuna"
    rm -rf "$GB" && mkdir -p "$GB/src/com/example/gussets" "$GB/classes"
    cat > "$GB/src/com/example/gussets/Uses.java" <<'JAVA'
package com.example.gussets;

import net.fabricmc.fabric.api.client.particle.v1.FabricSpriteSet;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class Uses {
    static Object all(SimpleParticleType type, ExtendedMenuProvider<String> provider, FabricSpriteSet sprites) {
        CreativeModeTab tab = FabricCreativeModeTab.builder().title(Component.literal("t")).build();
        CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((t, out) -> out.insertAfter(new ItemStack(Items.STONE), new ItemStack(Items.DIRT)));
        CreativeModeTabEvents.modifyOutputEvent(null).register(out -> out.getEnabledFeatures());
        ParticleProviderRegistry.getInstance().register(type, set -> (o, level, x, y, z, dx, dy, dz, random) -> null);
        sprites.getSprites();
        sprites.getAtlas();
        provider.getScreenOpeningData(null);
        return new ExtendedMenuType<>((id, inventory, data) -> null, ByteBufCodecs.STRING_UTF8).getStreamCodec() == null ? tab : provider;
    }
}
JAVA
    echo '{"schemaVersion": 1, "id": "gussets-uses", "version": "1.0.0", "depends": {"fabric-api": "*"}}' > "$GB/classes/fabric.mod.json"
    mccp="$("${MIRACLE[@]}" classpath 26.3 2>/dev/null | tail -1)"
    "$JAVAC_BIN" -nowarn -d "$GB/classes" -cp "build/miracle-embroidery.jar:$mccp" "$GB/src/com/example/gussets/Uses.java" > /dev/null 2>&1
    "$JARTOOL" cfM "$GB/gussets-uses.jar" -C "$GB/classes" .
    gap lacuna --detail "$GB/gussets-uses.jar"
    expect_code gussets-lacuna 0
    expect gussets-lacuna "1 mod(s): Miracle Embroidery has all of Fabric API they use"
    expect_not gussets-lacuna "creativetab/v1"
    expect_not gussets-lacuna "client/particle/v1"
    expect_not gussets-lacuna "menu/v1"
fi
# --- Embroidery: biomes, registries, builders, resources for Architectury (group D) ---
# Fabric API's biome modifications, mod registries (their attributes and entry-added events), default attributes and
# entity data serializers, and the old (v0) resource loader standing on v1, as Architectury uses them: the self-test
# of them on 26.3 and on 26.4.1, and lacuna finding none of the four missing in a mod that calls each.
if [ -f build/miracle-embroidery.jar ] && [ -f "$REAL_CACHE/minecraft/versions/26.3/client.jar" ]; then
    for gv in 26.3 26.4.1; do
        [ -f "$REAL_CACHE/minecraft/versions/$gv/client.jar" ] || continue
        mccp="$("${MIRACLE[@]}" classpath "$gv" 2>/dev/null | tail -1)"
        out="$("$JAVA" -cp "build/miracle-loader.jar:build/miracle-toolchain.jar:build/opwgb.jar:build/miracle-embroidery.jar:$mccp" io.github.hronosin.miracle.embroidery.SelfTest 2>&1)"
        code=$?
        expect_code "pleats-selftest-$gv" 0
        expect "pleats-selftest-$gv" " 0 failed"
        expect "pleats-selftest-$gv" "ok    mod packs (Fabric's ModResourcePackCreator): each a pack, opening to its files, always on"   # (1.55.1) REI reaches for it
        expect "pleats-selftest-$gv" "ok    biomes: the phases run additions, removals, replacements, post-processing"
        expect "pleats-selftest-$gv" "ok    biomes: spawns of a MISC entity are refused, as Fabric's"
        expect "pleats-selftest-$gv" "ok    biomes: a modification without a selector or a modifier is refused"
        expect "pleats-selftest-$gv" "ok    biomes: selectors by key pick those named, or all but those"
        expect "pleats-selftest-$gv" "ok    biomes: the game's own biomes are vanilla, another's not"
        expect "pleats-selftest-$gv" "ok    registries: a registry not under the root is refused, as Fabric's"
        expect "pleats-selftest-$gv" "ok    registries: attributes are kept by the registry's key"
        expect "pleats-selftest-$gv" "ok    registries: a registry under the root is taken; its event is one, the same each time asked"
        expect "pleats-selftest-$gv" "ok    registries: a registry not a MappedRegistry has no entry-added event (Fabric's message)"
        expect "pleats-selftest-$gv" "ok    registries: allEntries hears those there and those added; the event has the raw id and the id"
        expect "pleats-selftest-$gv" "ok    entity data serializers: a null id or serializer is refused (Fabric's messages)"
        expect "pleats-selftest-$gv" "ok    resource v0: one helper a pack type, the same each time asked"
        expect "pleats-selftest-$gv" "ok    resource v0: activation types are v1's, enabled by default when DEFAULT_ or ALWAYS_ENABLED"
        expect "pleats-selftest-$gv" "ok    resource v0: the listener keys are v1's"
        expect "pleats-selftest-$gv" "ok    resource v0: a simple listener loads, waits at the barrier, then applies what it loaded"
        expect "pleats-selftest-$gv" "ok    resource v0: a server reload's registries and features are in its shared state, set by the first listener"
        expect "pleats-selftest-$gv" "ok    resource v0: a listener made per reload gets the reload's registries"
        expect "pleats-selftest-$gv" "ok    Fabric API 0.170.0+26.4.1, fabric-biome-api-v1: 105 of 128 members"
        expect "pleats-selftest-$gv" "ok    Fabric API 0.170.0+26.4.1, fabric-object-builder-api-v1: 12 of 57 members"
        expect "pleats-selftest-$gv" "ok    Fabric API 0.170.0+26.4.1, fabric-registry-sync-v0: 20 of 47 members"
        expect "pleats-selftest-$gv" "ok    Fabric API 0.170.0+26.4.1, fabric-resource-loader-v0: 25 of 28 members"
    done
    # a mod calling all four, compiled against Embroidery as a mod is against Fabric API: lacuna has nothing of them missing
    GD="$ROOT/build/pleats-lacuna"
    rm -rf "$GD" && mkdir -p "$GD/src/com/example/pleats" "$GD/classes"
    cat > "$GD/src/com/example/pleats/Uses.java" <<'JAVA'
package com.example.pleats;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityDataRegistry;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.core.MappedRegistry;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.biome.Biomes;

public class Uses {
    static Object all(EntityType<? extends LivingEntity> type) {
        Identifier id = Identifier.fromNamespaceAndPath("uses", "x");
        BiomeModifications.create(id).add(ModificationPhase.ADDITIONS, BiomeSelectors.includeByKey(Biomes.PLAINS),
                (selection, context) -> context.getWeather().setTemperature(selection.hasTag(null) ? 1f : 0f));
        MappedRegistry<String> things = FabricRegistryBuilder.create(String.class, id).attribute(RegistryAttribute.SYNCED).buildAndRegister();
        RegistryEntryAddedCallback.event(things).register((raw, name, value) -> { });
        FabricDefaultAttributeRegistry.register(type, AttributeSupplier.builder());
        FabricEntityDataRegistry.register(id, EntityDataSerializers.INT);
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public Identifier getFabricId() {
                return id;
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
            }
        });
        return things;
    }
}
JAVA
    echo '{"schemaVersion": 1, "id": "pleats-uses", "version": "1.0.0", "depends": {"fabric-api": "*"}}' > "$GD/classes/fabric.mod.json"
    mccp="$("${MIRACLE[@]}" classpath 26.3 2>/dev/null | tail -1)"
    "$JAVAC_BIN" -nowarn -d "$GD/classes" -cp "build/miracle-embroidery.jar:$mccp" "$GD/src/com/example/pleats/Uses.java" > /dev/null 2>&1
    "$JARTOOL" cfM "$GD/pleats-uses.jar" -C "$GD/classes" .
    gap lacuna --detail "$GD/pleats-uses.jar"
    expect_code pleats-lacuna 0
    expect pleats-lacuna "1 mod(s): Miracle Embroidery has all of Fabric API they use"
    expect_not pleats-lacuna "biome/v1"
    expect_not pleats-lacuna "event/registry"
    expect_not pleats-lacuna "object/builder/v1"
    expect_not pleats-lacuna "api.resource."
fi
# --- consecrate: installing into a (fake) Prism Launcher ------------------------------------
PRISM="$ROOT/build/test-prism"
rm -rf "$PRISM" && mkdir -p "$PRISM/instances/Pure 26/minecraft" "$PRISM/instances/fabric-one"
printf '{"components":[{"uid":"net.minecraft","version":"26.3","important":true}],"formatVersion":1}' \
    > "$PRISM/instances/Pure 26/mmc-pack.json"
printf 'InstanceType=OneSix\nname=Pure Twenty-Six\n' > "$PRISM/instances/Pure 26/instance.cfg"
printf '{"components":[{"uid":"net.minecraft","version":"1.21.11"},{"uid":"net.fabricmc.fabric-loader"}]}' \
    > "$PRISM/instances/fabric-one/mmc-pack.json"
cli consecrate --prism "$PRISM" --list
expect consecrate-list "Pure 26   (\"Pure Twenty-Six\")"
# Prism must be closed. Flatpak's Prism runs as "prismrun" (1.50): a stand-in by that name, with the default
# names, is refused; the runs after it name a program nothing has, so a Prism the user has open changes nothing.
mkdir -p "$ROOT/build/test-prismrun" && cp "$(command -v sleep)" "$ROOT/build/test-prismrun/prismrun"
"$ROOT/build/test-prismrun/prismrun" 30 & fake_prism=$!
out="$(cd "$CLI_HOME" && env -u MIRACLE_PRISM_PROCESSES MIRACLE_HOME="$CLI_HOME/cache" "${MIRACLE[@]}" \
    consecrate --prism "$PRISM" "Pure 26" 2>&1)"; code=$?
kill "$fake_prism" 2>/dev/null; wait "$fake_prism" 2>/dev/null
expect_code consecrate-prismrun 1
expect consecrate-prismrun "prismrun $fake_prism"           # this one by its pid: not the user's Prism, if one is open
expect consecrate-prismrun "Close it first: it rewrites mmc-pack.json on exit"
export MIRACLE_PRISM_PROCESSES=miracle-test-no-such-program
cli consecrate --prism "$PRISM" "pure twenty-six" --examples
expect_code consecrate 0
expect consecrate "consecrated in \"Pure 26\" (Minecraft 26.3)"
out="$(cat "$PRISM/instances/Pure 26/patches/io.github.hronosin.miracle.json" "$PRISM/instances/Pure 26/mmc-pack.json" 2>&1;
       ls "$PRISM/instances/Pure 26/libraries" "$PRISM/instances/Pure 26/minecraft/mods" 2>&1)"
expect consecrate-patch '"mainClass": "io.github.hronosin.miracle.Resurrection"'
expect consecrate-pack '"cachedName": "MiracleLoader"'
expect consecrate-pack '"important": true'
expect consecrate-files "miracle-loader-$(sed -n 's/.*VERSION = "\(.*\)";/\1/p' tools/cli/src/io/github/hronosin/miracle/cli/Miracle.java).jar"
expect consecrate-files "title-mod.jar"
cli consecrate --prism "$PRISM" --list
expect consecrate-marked "[consecrated]"
mkdir -p "$PRISM/instances/Old 18/minecraft/mods" && touch "$PRISM/instances/Old 18/minecraft/mods/miracle-toolchain.jar"
printf '{"components":[{"uid":"net.minecraft","version":"1.18.2"}],"formatVersion":1}' > "$PRISM/instances/Old 18/mmc-pack.json"
cli consecrate --prism "$PRISM" "Old 18" --examples
expect_code consecrate-old 0
expect consecrate-old "MiracleToolChain and the example mods run on 1.21.11 and 26.x only, so none were copied"
expect consecrate-old "is there from before: it won't load on 1.18.2, take it out."
out="[$(ls "$PRISM/instances/Old 18/minecraft/mods" | tr '\n' ' ')]"
expect consecrate-old-mods "[miracle-toolchain.jar ]"                # only what was there before
cli consecrate --prism "$PRISM" fabric-one
expect_code consecrate-fabric 1
expect consecrate-fabric "already has net.fabricmc.fabric-loader"
cli consecrate --prism "$PRISM" --uninstall "Pure 26"
expect consecrate-undo "MiracleLoader removed from \"Pure 26\""
# One folder per ls: with two, ls prints their paths, and the checkout's own path may say "miracle".
out="$(cat "$PRISM/instances/Pure 26/mmc-pack.json"; ls "$PRISM/instances/Pure 26/patches"; ls "$PRISM/instances/Pure 26/libraries")"
expect_not consecrate-undo-clean "miracle"

# --- mod cards (1.47): what a mod says about itself, in the log, through Mods, to launchers ------------
CARDS="$ROOT/build/test-cards"
rm -rf "$CARDS" && mkdir -p "$CARDS"
# card <id> <toml lines...>: a library jar with that miracle.mod.toml, and an icon.png
card() {
    local name="$1"; shift
    mkdir -p "$CARDS/$name"
    printf 'id = "%s"\nlibrary = true\n' "$name" > "$CARDS/$name/miracle.mod.toml"
    printf '%s\n' "$@" >> "$CARDS/$name/miracle.mod.toml"
    cp docs/icon.png "$CARDS/$name/icon.png"
    "$JARTOOL" cfM "$CARDS/$name.jar" -C "$CARDS/$name" .
}
size() { wc -c < "$1" | tr -d ' '; }

run_with cards "$T/card-mod.jar" "$T/dep-lib.jar"
expect_code cards 0
expect cards "  - Card Mod (card-mod 1.0.0), by Hronosin: Says who it is, all of it: what it does, who helped, where it lives..."
expect cards "      with Ann Scribe (the idea), Bo, Cy"                       # "Cy:  ": an empty role is none
expect cards "  - Dependency Library (dep-lib 1.2.0), a library"
expect_not cards "Dependency Library (dep-lib 1.2.0), a library,"                 # no authors, no description: nothing more
expect cards "card-mod.jar: miracle.mod.toml, links.discord = \"discord.gg/card\" isn't an http(s) address. Dropped."
expect cards "card-mod.jar: icon.64 = \"nope.png\", but the jar has no such file. Faceless, then."
expect cards "[card] description: Says who it is, all of it: what it does, who helped, where it lives, and how it looks in every size it comes in."
expect cards "[card] contributors: [Ann Scribe (the idea), Bo, Cy] roles: [the idea, null, null]"
expect cards "[card] license: MIT, links: {homepage=https://example.org/card, issue tracker=https://example.org/card/issues}"
expect cards "[card] icons: {16=card16.png, 128=card128.png}, icon: card128.png"   # "/card128.png": the slash dropped
expect cards "[card] icon(1)=card16.png icon(16)=card16.png icon(17)=card128.png icon(4096)=card128.png"
expect cards "[card] bytes: 16 -> $(size tests/card-mod/resources/card16.png), 200 -> 3594, plain -> 3594, banner banner.png -> $(size tests/card-mod/resources/banner.png)"
expect cards "[card] color: #d4af37"
expect cards "[card] dep-lib: description='' contributors=[] license=null links={} icons={} banner=null color=null icon(16)=assets/psalm.png -> 3594"
expect cards "[card] old record: description='' contributors=[] links={} icon(16)=null bytes=null banner=null"

# The fun names: gospel, apostles, relics
card gospel-mod 'name = "Gospel"' 'version = "2.0"' 'authors = ["Hronosin"]' 'gospel = "Told by its fun name.\nAnd a second line."' \
    'apostles = ["Ann Scribe: the idea"]' 'relics = { homepage = "ftp://example.org", source = "https://example.org/src" }' \
    'icon = { 32 = "icon.png", 256 = "/icon.png" }' 'banner = "no-banner.png"' 'license = "CC0-1.0"'
run_with cards-fun "$CARDS/gospel-mod.jar"
expect_code cards-fun 0
expect cards-fun "  - Gospel (gospel-mod 2.0), a library, by Hronosin: Told by its fun name..."
expect cards-fun "      with Ann Scribe (the idea)"
expect cards-fun "gospel-mod.jar: miracle.mod.toml, relics.homepage = \"ftp://example.org\" isn't an http(s) address. Dropped."
expect cards-fun "gospel-mod.jar: banner = \"no-banner.png\", but the jar has no such file. Faceless, then."

card long-card 'description = "A description that goes on and on, far past what one line of a log should hold, because some authors write essays."'
run_with cards-long "$CARDS/long-card.jar"
expect cards-long "  - long-card (long-card 0.0.0), a library: A description that goes on and on, far past what one line of a log..."

# Both names of one key, wrong types, bad colours and sizes: refused, naming the jar and the key
for pair in 'description gospel "x"' 'contributors apostles ["x"]' 'links relics { a = "https://x.org" }'; do
    read -r boring fun value <<< "$pair"
    card "both-$boring" "$boring = $value" "$fun = $value"
    run_with "cards-both-$boring" "$CARDS/both-$boring.jar"
    expect_code "cards-both-$boring" 1
    expect "cards-both-$boring" "both-$boring.jar: miracle.mod.toml has both $boring and $fun: they are one key ($fun is $boring's other name). Keep one."
done
card bad-color 'color = "gold"'
run_with cards-color "$CARDS/bad-color.jar"
expect_code cards-color 1
expect cards-color "bad-color.jar: miracle.mod.toml, color = \"gold\": a colour is \"#rrggbb\", like \"#d4af37\""
card short-color 'color = "#fff"'
run_with cards-color-short "$CARDS/short-color.jar"
expect_code cards-color-short 1
expect cards-color-short "short-color.jar: miracle.mod.toml, color = \"#fff\": a colour is \"#rrggbb\""
card bad-size 'icon = { big = "icon.png" }'
run_with cards-size "$CARDS/bad-size.jar"
expect_code cards-size 1
expect cards-size "bad-size.jar: miracle.mod.toml, icon = { big = ... }: sizes are pixels, { 16 = \"icon16.png\", 128 = \"icon.png\" }"
card bad-type 'description = ["a", "list"]'
run_with cards-type "$CARDS/bad-type.jar"
expect_code cards-type 1
expect cards-type "bad-type.jar: miracle.mod.toml, description: a string, description = \"...\""
card bad-links 'links = "https://example.org"'
run_with cards-links "$CARDS/bad-links.jar"
expect_code cards-links 1
expect cards-links "bad-links.jar: miracle.mod.toml, links: an inline table, { homepage = \"https://...\" }"
card nameless 'contributors = [": the idea"]'
run_with cards-nameless "$CARDS/nameless.jar"
expect_code cards-nameless 1
expect cards-nameless "nameless.jar: miracle.mod.toml, contributors = [..., \": the idea\"]: a contributor needs a name"
# Inline tables: one line, strings only, keys once
card open-table 'links = { homepage = "https://example.org"'
run_with cards-open "$CARDS/open-table.jar"
expect_code cards-open 1
expect cards-open "open-table.jar: broken miracle.mod.toml, line 3: unterminated inline table: tables stay on one line"
card number-table 'links = { homepage = 1 }'
run_with cards-number "$CARDS/number-table.jar"
expect cards-number "number-table.jar: broken miracle.mod.toml, line 3: inline tables may only contain strings ('homepage')"
card twice-table 'links = { a = "https://a.org", a = "https://b.org" }'
run_with cards-twice "$CARDS/twice-table.jar"
expect cards-twice "twice-table.jar: broken miracle.mod.toml, line 3: duplicate key 'a' in inline table"

# What other parts of MiracleLoader write into miracle.mod.toml (OPWGB's translations, its own and Embroidery's
# files): numeric and quoted keys in inline tables, escapes, raw Unicode
card escape-card 'name = "Esc \"Quoted\" \\ Back"' 'version = "1.0"' 'authors = ["Zoë ✨"]' \
    'description = "Tab\there, a \"quote\", a back\\slash, and ünïcödé 🐉.\nSecond line."' \
    'contributors = ["Ann 🎨: art, \"mostly\""]' \
    'links = { "odd key" = "https://example.org/ödd", homepage = "https://example.org" }' \
    'icon = { 16 = "icon.png", 128 = "/icon.png" }'
run_with cards-escape "$CARDS/escape-card.jar"
expect_code cards-escape 0
expect cards-escape "  - Esc \"Quoted\" \\ Back (escape-card 1.0), a library, by Zoë ✨: Tab$(printf '\t')here, a \"quote\", a back\\slash, and ünïcödé 🐉..."
expect cards-escape "      with Ann 🎨 (art, \"mostly\")"
cli mod "$CARDS/escape-card.jar"
expect hagiography-escape "  Links        odd key   https://example.org/ödd"
expect hagiography-escape "  Icon         icon.png  (128x128)"

# (1.50) the rest of TOML a mod's file is likely to use: arrays over lines, 'literal' and """multi-line""" strings,
# \u escapes, [links] as a section or links.homepage as dotted keys, a byte order mark (Notepad's)
out="$("$JAVA" -cp "$ROOT/build/miracle-loader.jar" test-fixtures/MiniTomlCheck.java 2>&1)"; code=$?
expect_code minitoml 0
expect minitoml "MiniToml: all fine"
mkdir -p "$CARDS/wide-card" && printf '\xef\xbb\xbfid = "wide-card"\nlibrary = true\nauthors = [\n  "Ann",  # first\n  "Bo",\n]\ndescription = """\nTwo lines \\\n   in one."""\n[links]\nhomepage = '"'"'https://example.org/wide'"'"'\n' \
    > "$CARDS/wide-card/miracle.mod.toml"
"$JARTOOL" cfM "$CARDS/wide-card.jar" -C "$CARDS/wide-card" .
run_with cards-wide "$CARDS/wide-card.jar"
expect_code cards-wide 0
expect cards-wide "  - wide-card (wide-card 0.0.0), a library, by Ann, Bo: Two lines in one."
cli mod "$CARDS/wide-card.jar"
expect hagiography-wide "https://example.org/wide"

# --- the launchers' mirror: mcmod.info, as Prism Launcher reads it (test-fixtures/PrismModInfo.java) ------
prism_info() { out="$("$JAVA" test-fixtures/PrismModInfo.java "$@" 2>&1)"; code=$?; }
prism_info "$M/hello-mod.jar" "$T/card-mod.jar" build/apocrypha/apocrypha-bind.jar "$CARDS/gospel-mod.jar"
expect prism-mirror "hello-mod.jar: file=mcmod.info loader=Forge valid=true id=hello-mod name=Hello Mod version=0.1.0 homeurl= authors=[Hronosin] icon=null description=The smallest mod there is: a few patches on the fake game that say hello in the log, built with javac and jar."
expect prism-mirror "card-mod.jar: file=mcmod.info loader=Forge valid=true id=card-mod name=Card Mod version=1.0.0 homeurl=https://example.org/card authors=[Hronosin] icon=card128.png icon-png=128x128 description=Says who it is, all of it:"
expect prism-mirror "apocrypha-bind.jar: file=mcmod.info loader=Forge valid=true id=apocrypha-bind name=Apocrypha: The Book of Binding version=0.1.0"
expect prism-mirror "gospel-mod.jar: file=none valid=false"          # made by jar, not by a build: no mirror
# the mirror of escapes and raw Unicode, written by the loader's ModCard (what bake and the build call), read as Prism does
cat > "$CARDS/Mirror.java" <<'JAVA'
public class Mirror {
    public static void main(String[] a) throws Exception {
        io.github.hronosin.miracle.ModCard.mirror(java.nio.file.Path.of(a[0]), null, w -> { });
    }
}
JAVA
"$JAVA" -cp build/miracle-loader.jar "$CARDS/Mirror.java" "$CARDS/escape-card"
"$JARTOOL" cfM "$CARDS/escape-mirrored.jar" -C "$CARDS/escape-card" .
prism_info "$CARDS/escape-mirrored.jar"
expect prism-escape "escape-mirrored.jar: file=mcmod.info loader=Forge valid=true id=escape-card name=Esc \"Quoted\" \\ Back version=1.0 homeurl=https://example.org authors=[Zoë ✨] icon=icon.png icon-png=128x128 description=Tab$(printf '\t')here, a \"quote\", a back\\slash, and ünïcödé 🐉."
expect prism-escape "Second line."
# Every mod jar the build makes carries one, and it says what its miracle.mod.toml says
MIRRORS="$ROOT/build/test-mirrors"
rm -rf "$MIRRORS" && mkdir -p "$MIRRORS"
for jar in build/*.jar "$M"/*.jar build/apocrypha/*.jar; do
    "$JARTOOL" tf "$jar" | grep -qx 'miracle.mod.toml' || continue
    name="$(basename "$jar" .jar)"
    mkdir -p "$MIRRORS/$name" && (cd "$MIRRORS/$name" && "$JARTOOL" xf "$ROOT/$jar" miracle.mod.toml)
    id="$(sed -n 's/^id = "\(.*\)"/\1/p' "$MIRRORS/$name/miracle.mod.toml")"
    version="$(sed -n 's/^version = "\(.*\)"/\1/p' "$MIRRORS/$name/miracle.mod.toml")"
    prism_info "$jar"
    expect "prism-mirror-$name" "$name.jar: file=mcmod.info loader=Forge valid=true id=$id name="
    expect "prism-mirror-$name" " version=$version homeurl="
    if grep -q '^icon' "$MIRRORS/$name/miracle.mod.toml"; then
        side=128; [ "$name" = opwgb ] && side=256      # Hronosin's drawing (1.48), as he drew it
        expect "prism-mirror-$name" " icon-png=${side}x$side "
    fi
done
if [ -f build/hallelujah.jar ]; then
    prism_info build/hallelujah.jar build/miracle-toolchain.jar
    expect prism-hallelujah "hallelujah.jar: file=mcmod.info loader=Forge valid=true id=hallelujah name=Hallelujah version=1.1.1 homeurl=https://github.com/Hronosin/MiracleLoader authors=[Hronosin] icon=icon.png icon-png=128x128 description=Holy water, heretics, an altar and a reliquary"
    expect prism-toolchain "miracle-toolchain.jar: file=mcmod.info loader=Forge valid=true id=miracle-toolchain name=MiracleToolChain"
    (cd "$MIRRORS" && "$JARTOOL" xf "$ROOT/build/hallelujah.jar" mcmod.info) && out="$(cat "$MIRRORS/mcmod.info")"
    expect hallelujah-mcmod '"mcversion": "'
    expect hallelujah-mcmod '"logoFile": "icon.png"'                     # the largest of the icon table
    expect_not hallelujah-mcmod '"credits"'                                # no contributors, no credits
fi
(cd "$MIRRORS" && rm -f mcmod.info && "$JARTOOL" xf "$ROOT/$T/card-mod.jar" mcmod.info) && out="$(cat "$MIRRORS/mcmod.info")"
expect card-mcmod '"credits": "Ann Scribe (the idea), Bo, Cy"'
expect card-mcmod '"url": "https://example.org/card"'
expect_not card-mcmod '"mcversion"'                                       # the fake game has no version to name

# --- litany (mods) and hagiography (mod): ours and other loaders' mods, as a table and as a card ------------
LIT="$ROOT/build/test-litany"
rm -rf "$LIT" && mkdir -p "$LIT/mods" "$LIT/src"
cp "$T/card-mod.jar" "$T/dep-lib.jar" "$T/fabric-fixture.jar" "$CARDS/bad-color.jar" "$LIT/mods/"
mkdir -p "$LIT/src/quilt" "$LIT/src/forge/META-INF" "$LIT/src/neo/META-INF" "$LIT/src/old" "$LIT/src/none"
printf '{"schema_version":1,"quilt_loader":{"group":"org.test","id":"quilted","version":"3.1.4","metadata":{"name":"Quilted","description":"A Quilt mod.","contributors":{"Ann Scribe":"Owner","Bo":"Artist"},"license":"MIT","contact":{"sources":"https://example.org/q"}}}}' > "$LIT/src/quilt/quilt.mod.json"
cat > "$LIT/src/forge/META-INF/mods.toml" <<'TOML'
modLoader = "javafml"
license = "ARR"
[[mods]]
modId = "forged"
version = "${file.jarVersion}"
displayName = "Forged"
authors = "Ann Scribe, Bo"
description = '''
Hammered on an anvil.
Twice.
'''
[[dependencies.forged]]
modId = "forge"
TOML
printf 'Manifest-Version: 1.0\nImplementation-Version: 7.7.7\n' > "$LIT/src/forge.mf"
printf 'modLoader = "javafml"\nlicense = "MIT"\n[[mods]]\nmodId = "neoed"\nversion = "1.0"\ndisplayName = "Neoed"\ndescription = "New forge."\n' > "$LIT/src/neo/META-INF/neoforge.mods.toml"
printf '{"modListVersion": 2, "modList": [{"modid": "mod_oldie", "name": "Oldie", "version": "1.7.10", "description": "From 2014.", "authorList": ["Ann Scribe"], "url": "example.org"}]}' > "$LIT/src/old/mcmod.info"
printf 'nothing' > "$LIT/src/none/readme.txt"
for d in quilt neo old none; do "$JARTOOL" cfM "$LIT/mods/$d.jar" -C "$LIT/src/$d" .; done
"$JARTOOL" cfm "$LIT/mods/forge.jar" "$LIT/src/forge.mf" -C "$LIT/src/forge" .
COLUMNS=100 cli mods "$LIT"
expect_code litany 0
expect litany "Mods in $LIT/mods (9)"
expect litany "  NAME                            VERSION  ID         LOADER         BY"
expect litany "  bad-color                       ?        bad-color  MiracleLoader"
expect litany "      bad-color.jar: miracle.mod.toml, color = \"gold\": a colour is \"#rrggbb\", like \"#d4af37\""
expect litany "  Card Mod                        1.0.0    card-mod   MiracleLoader  Hronosin"
expect litany "      Says who it is, all of it: what it does, who helped, where it lives, and how it"
expect litany "      ! card-mod.jar: miracle.mod.toml, links.discord = \"discord.gg/card\" isn't an http(s) address. Dropped."
expect litany "      ! card-mod.jar: icon.64 = \"nope.png\", but the jar has no such file. Faceless, then."
expect litany "  Dependency Library              1.2.0    dep-lib    MiracleLoader"
expect litany "  OPWGB's test mod, Fabric-style  1.0.0    fixture    Fabric"
expect litany "  Forged                          7.7.7    forged     Forge          Ann Scribe, Bo"
expect litany "      Hammered on an anvil..."
expect litany "  Neoed                           1.0      neoed      NeoForge"
expect litany "      New forge."
expect litany "  none                            ?        none       ?"
expect litany "      says nothing about itself: no file any loader reads (none)"
expect litany "  Oldie                           1.7.10   oldie      Forge (old)    Ann Scribe"
expect litany "      From 2014."
expect litany "  Quilted                         3.1.4    quilted    Quilt          Ann Scribe"
expect_not litany "$(printf '\033')"                                        # not a terminal: no colour
lit_out="$out"
COLUMNS=100 cli litany "$LIT/mods"
[ "$out" = "$lit_out" ] && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [litany-alias]: litany and mods differ"; }
cli mod card-mod --in "$LIT"
expect_code hagiography 0
expect hagiography "Card Mod  1.0.0"
expect hagiography "  card-mod  MiracleLoader (miracle.mod.toml, card-mod.jar)"
expect hagiography "  Contributors Ann Scribe (the idea), Bo, Cy"
expect hagiography "  License      MIT"
expect hagiography "  Links        homepage       https://example.org/card"
expect hagiography "               issue tracker  https://example.org/card/issues"
expect hagiography "  Icon         card128.png  (128x128)"
expect hagiography "  Banner       banner.png  (128x32)"
expect hagiography "  Colour       #d4af37"
expect hagiography "  Launchers    read its mcmod.info (Prism, MultiMC, ATLauncher)"
expect hagiography "  ! card-mod.jar: miracle.mod.toml, links.discord = \"discord.gg/card\" isn't an http(s) address. Dropped."
hag_out="$out"
cli hagiography card-mod --in "$LIT"
[ "$out" = "$hag_out" ] && pass=$((pass + 1)) || { fail=$((fail + 1)); echo "FAIL [hagiography-alias]: hagiography and mod differ"; }
cli mod "$LIT/mods/quilt.jar"
expect hagiography-quilt "  quilted  Quilt (quilt.mod.json, quilt.jar)"
expect hagiography-quilt "  Contributors Bo (Artist)"
expect hagiography-quilt "  Links        source  https://example.org/q"
cli mod "$CARDS/gospel-mod.jar"
expect hagiography-fun "  Launchers    see only the file name: no mcmod.info (miracle bake makes one)"
cli mod nope --in "$LIT"
expect_code hagiography-none 1
expect hagiography-none "HERESY: no mod with the id 'nope' in $LIT/mods"
if [ -n "${PRISM:-}" ] && [ -d "$PRISM/instances/Pure 26" ]; then
    cli mods --prism "$PRISM" "Pure 26"
    expect litany-prism "Mods in $PRISM/instances/Pure 26/minecraft/mods"
    expect litany-prism "  Title Mod "
fi

cli zandatsu "$ROOT/$T/card-mod.jar"
expect zandatsu-faces "  Faces:      16: card16.png, 128: card128.png, 64: nope.png (missing from the jar!)"

# genesis leaves the card's keys and the mirror's switch where an author finds them
out="$(cat "$CLI_HOME/holy-hops/miracle.mod.toml" "$CLI_HOME/holy-hops/miracle.project.toml")"
expect genesis-card '# description = "One short sentence: what it does."'
expect genesis-card '# links = { homepage = "https://...", source = "https://...", issues = "https://..." }'
expect genesis-card '# launcher_mirror = false'

# bake writes the mirror too (when Minecraft 26.3 is in the real cache)
if [ -f "$REAL_CACHE/minecraft/versions/26.3/client.jar" ]; then
    BK="$ROOT/build/test-card-bake"
    rm -rf "$BK" && mkdir -p "$BK"
    (cd "$BK" && "${MIRACLE[@]}" genesis card-bake --ascetic --minecraft 26.3 > /dev/null 2>&1)
    sed -i 's/^targets = .*/targets = ["26.3"]/' "$BK/card-bake/miracle.project.toml"
    printf 'description = "Baked with a card."\nrelics = { homepage = "https://example.org/bake" }\napostles = ["Ann Scribe: the idea"]\n' >> "$BK/card-bake/miracle.mod.toml"
    bake() { out="$(cd "$BK/card-bake" && "${MIRACLE[@]}" "$@" 2>&1)"; code=$?; }
    bake bake
    expect_code card-bake 0
    prism_info "$BK/card-bake/build/card-bake-0.1.0.jar"
    expect card-bake-prism "card-bake-0.1.0.jar: file=mcmod.info loader=Forge valid=true id=card-bake name=Card Bake version=0.1.0 homeurl=https://example.org/bake"
    expect card-bake-prism "description=Baked with a card."
    mkdir -p "$BK/card-bake/resources" && printf '[{"modid": "card-bake", "version": "9.9"}]' > "$BK/card-bake/resources/mcmod.info"
    bake build
    expect card-bake-own "WARNING: resources/mcmod.info doesn't say version \"0.1.0\", as miracle.mod.toml does"
    prism_info "$BK/card-bake/build/card-bake-0.1.0.jar"
    expect card-bake-own "version=9.9 "                                    # the mod's own stays
    rm "$BK/card-bake/resources/mcmod.info"
    for off in launcher_mirror reflection; do
        printf '%s = false\n' "$off" >> "$BK/card-bake/miracle.project.toml"
        bake bake
        expect_code "card-bake-$off" 0
        prism_info "$BK/card-bake/build/card-bake-0.1.0.jar"
        expect "card-bake-$off" "file=none valid=false"
        sed -i "/^$off = /d" "$BK/card-bake/miracle.project.toml"
    done
    printf 'launcher_mirror = false\nreflection = true\n' >> "$BK/card-bake/miracle.project.toml"
    bake bake
    expect_code card-bake-both 1
    expect card-bake-both "HERESY: miracle.project.toml has both launcher_mirror and reflection: they are one key (reflection is launcher_mirror's other name). Keep one."
    printf 'color = "red"\n' >> "$BK/card-bake/miracle.mod.toml"
    sed -i '/^reflection = /d' "$BK/card-bake/miracle.project.toml"
    bake bake
    expect_code card-bake-color 1
    expect card-bake-color "HERESY: miracle.mod.toml, color = \"red\": a colour is \"#rrggbb\""
else
    echo "(card bake tests skipped: no Minecraft 26.3 in $REAL_CACHE)"
fi

echo
echo "passed: $pass, failed: $fail"
[ "$fail" -eq 0 ]
