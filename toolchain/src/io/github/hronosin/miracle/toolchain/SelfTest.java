package io.github.hronosin.miracle.toolchain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The parts of the library that need no game: scrolls, the wire format, the Inquisition, key
 * names. Run by test.sh:
 * {@code java -cp miracle-loader.jar:miracle-toolchain.jar io.github.hronosin.miracle.toolchain.SelfTest}.
 * One line per check; exits 1 if any failed.
 */
final class SelfTest {

    private static int passed;
    private static int failed;

    private SelfTest() {
    }

    public static void main(String[] args) throws java.io.IOException {
        if (args.length == 2 && args[0].equals("--geometry")) {
            // test.sh: does a geometry file read, and what's in it?
            Clay.Model m = Clay.read(java.nio.file.Files.readString(java.nio.file.Path.of(args[1])));
            List<String> names = new ArrayList<>();
            java.util.ArrayDeque<Clay.Part> todo = new java.util.ArrayDeque<>(m.parts());
            while (!todo.isEmpty()) {
                Clay.Part p = todo.poll();
                names.add(p.name());
                todo.addAll(p.children());
            }
            System.out.println("geometry " + m.textureWidth() + "x" + m.textureHeight() + ": " + String.join(", ", names));
            return;
        }
        Scroll s = new Scroll().writeString("amen").writeInt(-3).writeLong(Long.MAX_VALUE).writeDouble(1.5)
                .writeBoolean(true).writeBytes(new byte[] {1, 2, 3});
        Scroll r = Scroll.read(s.bytes());
        check("scroll round trip", r.readString().equals("amen") && r.readInt() == -3 && r.readLong() == Long.MAX_VALUE
                && r.readDouble() == 1.5 && r.readBoolean() && Arrays.equals(r.readBytes(), new byte[] {1, 2, 3})
                && !r.hasMore());
        check("scroll shows itself", s.toString().equals("[string \"amen\", int -3, long 9223372036854775807, double 1.5,"
                + " boolean true, 3 bytes]"));
        Scroll wrong = Scroll.read(new Scroll().writeString("x").bytes());
        check("scroll refuses reading out of order", throwsWith(wrong::readInt, "Expected an int at this point of the scroll, found a string"));
        check("scroll refuses reading past the end", throwsWith(() -> Scroll.read(new byte[0]).readInt(), "the scroll ends here"));
        check("scroll refuses lying lengths", throwsWith(() -> Scroll.read(new byte[] {'S', 100, 'a'}).readString(),
                "claims 100 bytes"));
        check("a written scroll can't be read", throwsWith(() -> new Scroll().readInt(), "still being written"));

        check("channel hash is FNV-1a", Telepathy.hash("") == 0x811C9DC5 && Telepathy.hash("a") == 0xE40C292C);

        long[] seq = {0};
        List<byte[]> messages = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            messages.add(Litany.frame(Telepathy.hash("test:ch" + i), new Scroll().writeInt(i).bytes()));
        }
        List<byte[]> one = Litany.batches(messages, seq, 32_000);
        Litany.Batch b = Litany.parse(one.getFirst());
        check("a tick's messages travel as one batch", one.size() == 1 && b.seq() == 1 && b.messages().size() == 5
                && Scroll.read(b.messages().get(3).body()).readInt() == 3);
        check("names never cross the wire", !new String(one.getFirst(), java.nio.charset.StandardCharsets.ISO_8859_1)
                .contains("test:ch"));
        List<byte[]> split = Litany.batches(messages, seq, 16 + 2 * messages.getFirst().length);
        check("big ticks split, numbering on", split.size() == 3 && Litany.parse(split.get(2)).seq() == 4);
        byte[] batch = one.getFirst();
        check("garbage is refused", throwsWith(() -> Litany.parse("hello".getBytes()), "not a Telepathy batch"));
        check("truncated batches are refused", throwsWith(() -> Litany.parse(Arrays.copyOf(batch, batch.length - 1)), "claims"));
        byte[] longer = Arrays.copyOf(batch, batch.length + 2);
        check("stray bytes are refused", throwsWith(() -> Litany.parse(longer), "stray bytes"));

        Inquisition inq = new Inquisition();
        check("an honest rhythm is fine", inq.examine(1, 10, 4).isEmpty() && inq.examine(2, 11, 4).isEmpty()
                && inq.examine(3, 11, 4).isEmpty());
        check("a replayed batch is heresy", inq.examine(3, 12, 4).getFirst().contains("where #4 was due"));
        check("a skipped number is heresy", inq.examine(9, 13, 4).getFirst().contains("batch #9 where #4 was due"));
        check("a forged number doesn't derail the honest count", inq.examine(4, 14, 4).isEmpty());
        // 1.50: a client catching up after a hitch (ten ticks in a few milliseconds), or a network that
        // held packets back, sends more than 4 in one tick and is honest; a sustained flood is not.
        Inquisition hitch = new Inquisition();
        boolean calm = true;
        for (int i = 1; i <= 12; i++) {
            calm &= hitch.examine(i, 7, 4).isEmpty();
        }
        check("a hitch's catch-up in one tick isn't heresy (1.50)", calm);
        Inquisition flood = new Inquisition();
        List<String> last = List.of();
        int firstSin = 0;
        for (int i = 1; i <= 200 && firstSin == 0; i++) {
            last = flood.examine(i, 7 + i / 10, 4);   // ten a tick, for twenty ticks
            firstSin = last.isEmpty() ? 0 : i;
        }
        check("a flood is heresy, after a second's allowance", firstSin > 80 && firstSin < 160 && last.size() == 1
                && last.getFirst().contains("more than 4 batches a tick for a second"));
        Inquisition steady = new Inquisition();
        boolean steadyCalm = true;
        for (int i = 1; i <= 2000; i++) {
            steadyCalm &= steady.examine(i, i / 4, 4).isEmpty();   // four a tick, for 500 ticks
        }
        check("four a tick for ever is honest", steadyCalm);

        // The client's pace: two batches a tick by the clock, whatever its ticks do.
        Litany.Pace pace = new Litany.Pace(2);
        int burst = 0;
        long t0 = 1_000_000_000L;
        for (int i = 0; i < 10; i++) {           // ten ticks in a millisecond: a hitch's catch-up
            int n = Math.min(pace.allowed(t0 + i * 100_000L), 1);
            pace.spend(n);
            burst += n;
        }
        int afterTick = pace.allowed(t0 + 50_000_000L + 1_000_000L);
        check("a client's catch-up goes as two batches, not ten (1.50)", burst == 2 && afterTick == 2);

        // Big messages: pieces, and a Mosaic that glues them, within its limit.
        byte[] bigBody = new byte[100_000];
        for (int i = 0; i < bigBody.length; i++) {
            bigBody[i] = (byte) (i * 7 + (i >> 9));
        }
        byte[] bigFramed = Litany.frame(Telepathy.hash("test:big"), bigBody);
        List<byte[]> pieces = Litany.pieces(bigFramed, 32_000);
        boolean fit = pieces.stream().allMatch(p -> p.length <= 32_000 - 16);
        List<byte[]> pieceBatches = Litany.batches(new ArrayList<>(pieces), new long[] {0}, 32_000);
        Litany.Mosaic mosaic = new Litany.Mosaic(1 << 20);
        byte[] glued = null;
        int fed = 0;
        for (byte[] pb : pieceBatches) {
            for (Litany.Message m : Litany.parse(pb).messages()) {
                fed++;
                byte[] whole = m.hash() == Litany.PIECE ? mosaic.add(m.body()) : null;
                glued = whole != null ? whole : glued;
            }
        }
        Litany.Message whole = glued == null ? null : Litany.parseOne(glued);
        check("a big message goes in pieces that each fit a packet, and comes back whole (1.50)", fit && pieces.size() == 4
                && pieceBatches.size() == 4 && fed == 4 && whole != null && whole.hash() == Telepathy.hash("test:big")
                && Arrays.equals(whole.body(), bigBody) && mosaic.holding() == 0);
        check("a small message isn't cut", Litany.pieces(Litany.frame(1, new byte[10]), 32_000).size() == 1);
        check("pieces claiming more than the limit are refused before anything is kept",
                throwsWith(() -> new Litany.Mosaic(50_000).add(pieceBody(Litany.pieces(bigFramed, 32_000).getFirst())),
                        "above the limit of 50000"));
        Litany.Mosaic liar = new Litany.Mosaic(1 << 20);
        liar.add(pieceBody(pieces.get(0)));
        check("pieces of more than was claimed are refused", throwsWith(() -> {
            liar.add(pieceBody(pieces.get(1)));
            liar.add(pieceBody(pieces.get(2)));
            liar.add(pieceBody(pieces.get(2)));   // one too many: past what was claimed
            liar.add(pieceBody(pieces.get(3)));
        }, "more than the") && liar.holding() == 0);
        check("a piece out of nowhere is refused", throwsWith(() -> new Litany.Mosaic(1 << 20).add(pieceBody(pieces.get(2))),
                "never began"));
        Litany.Mosaic twice = new Litany.Mosaic(1 << 20);
        twice.add(pieceBody(pieces.get(0)));
        check("a second message mid-first is refused", throwsWith(() -> twice.add(pieceBody(pieces.get(0))), "before the last one ended"));
        check("a piece's channel isn't a mod's", throwsWith(() -> Telepathy.channel("miracle:piece"), "the library's own"));

        // The server's outboxes (1.50): nobody, players who left, a send that throws.
        Postbox<String> box = new Postbox<>(32_000);
        List<String> sentTo = new ArrayList<>();
        List<String> failedFor = new ArrayList<>();
        java.util.Set<String> there = new java.util.HashSet<>(List.of("ann", "bob", "cid"));
        boolean nobody = !box.post(null, List.of(Litany.frame(1, new byte[3]))) && !box.post(null, Litany.frame(1, new byte[3]));
        box.post("ann", List.of(Litany.frame(1, new byte[3])));
        box.post("bob", List.of(Litany.frame(1, new byte[3])));
        box.post("cid", List.of(Litany.frame(1, new byte[3])));
        box.post("dan", List.of(Litany.frame(1, new byte[3])));   // left before the tick ended
        int n = box.drain(there::contains, (p, bytes) -> {
            if (p.equals("bob")) {
                throw new IllegalStateException("bob's connection broke");
            }
            sentTo.add(p);
        }, (p, ex) -> failedFor.add(p + ": " + ex.getMessage()));
        check("nobody (null) gets nothing, and the caller knows (1.50)", nobody);
        check("a player who left is skipped and forgotten, the rest get theirs (1.50)", n == 2
                && new java.util.HashSet<>(sentTo).equals(java.util.Set.of("ann", "cid")));
        check("one player's failed send is theirs alone, and reported (1.50)", failedFor.equals(List.of("bob: bob's connection broke")));
        box.post("ann", List.of(Litany.frame(1, new byte[3])));
        box.forget("ann");
        int afterLeave = box.drain(p -> true, (p, bytes) -> sentTo.add("late " + p), (p, ex) -> { });
        check("a player's outbox goes when they leave (1.50)", afterLeave == 0 && box.size() == 1);   // cid's, empty
        box.clear();
        check("the server's stop empties every outbox", box.size() == 0);

        check("key names", Gestures.keyName("g").equals("key.keyboard.g") && Gestures.keyName("F6").equals("key.keyboard.f6")
                && Gestures.keyName("KP_5").equals("key.keyboard.keypad.5") && Gestures.keyName("left alt").equals("key.keyboard.left.alt")
                && Gestures.keyName("NONE").equals("key.keyboard.unknown") && Gestures.keyName("GRAVE").equals("key.keyboard.grave.accent")
                && Gestures.keyName("key.mouse.middle").equals("key.mouse.middle"));
        check("unknown keys are refused", throwsWith(() -> Gestures.keyName("ANY"), "isn't a key this library knows"));

        // Communion: the manifest and the judgement.
        Communion.Manifest server = manifest(7, 3, "miracle-toolchain 0.3.0 bound", "hallelujah 0.3.0 bound",
                "smite-only 1.0", "shared 2.0 bound");
        Communion.Manifest back = Communion.Manifest.read(server.bytes());
        check("communion manifest round trip", back.equals(server));
        check("communion refuses garbage", throwsWith(() -> Communion.Manifest.read(new Scroll().writeInt(1).bytes()),
                "not a communion manifest"));
        check("same bound mods, same creations: welcome", Communion.judge(server,
                manifest(7, 3, "miracle-toolchain 0.3.0 bound", "hallelujah 0.3.0 bound", "shared 2.0 bound",
                        "minimap 4.2")).isEmpty());
        List<String> sins = Communion.judge(server,
                manifest(7, 3, "miracle-toolchain 0.3.0 bound", "shared 1.9 bound", "chaos 0.1 bound"));
        check("a missing mod is named", sins.contains("Missing: hallelujah 0.3.0"));
        check("a different version is named", sins.contains("Different version: shared (yours 1.9, the server's 2.0)"));
        check("a mod the server lacks is named", sins.contains("The server doesn't have: chaos 0.1 (remove it to join)"));
        check("one-sided mods are nobody's business", sins.size() == 3);
        check("same mods, different creations", Communion.judge(server,
                manifest(8, 4, "miracle-toolchain 0.3.0 bound", "hallelujah 0.3.0 bound", "shared 2.0 bound"))
                .getFirst().startsWith("Same mods, different creations: 4 new things in your game, 3 on the server"));
        check("the refusal says it all", Communion.refusal(sins).startsWith("Communion refused.")
                && Communion.refusal(sins).contains("\n  Missing: hallelujah 0.3.0"));
        check("strangers get the list to install", Communion.strangerRefusal(server).contains("hallelujah 0.3.0")
                && !Communion.strangerRefusal(server).contains("smite-only"));
        String crossroads = Crossroads.message(new java.util.LinkedHashMap<>(java.util.Map.of("super-jump",
                List.of("LivingEntity#getJumpPower"))));
        check("before Multiplayer, the mods that change play are named", crossroads.contains("how it looks: super-jump.")
                && crossroads.contains("multiplayer_warning = false"));
        String alone = Communion.faithlessNote(server);
        check("on a server without communion, the player is told who plays alone",
                alone.contains("play alone here: hallelujah, shared.") && !alone.contains("miracle-toolchain"));
        // communes_since: the newer side says which older versions it still plays with.
        Communion.Manifest ranged = manifest(7, 3, "miracle-toolchain 0.3.0 bound", "shared 2.0 bound since=1.5");
        check("a range survives the wire", Communion.Manifest.read(ranged.bytes()).equals(ranged));
        byte[] old = new Scroll().writeInt(Communion.MAGIC).writeString("0.3.0").writeInt(1)
                .writeString("shared").writeString("1.9").writeBoolean(true).writeLong(7).writeInt(3).bytes();
        check("a 1.5 manifest (no ranges) still reads", Communion.Manifest.read(old).mods().getFirst().since() == null);
        check("an older client in the server's range: welcome", Communion.judge(ranged,
                manifest(7, 3, "miracle-toolchain 0.3.0 bound", "shared 1.5 bound")).isEmpty());
        check("too old for the server's range: named, with the range", Communion.judge(ranged,
                manifest(7, 3, "miracle-toolchain 0.3.0 bound", "shared 1.4 bound")).equals(List.of(
                "Different version: shared (yours 1.4, the server's 2.0, which plays with 1.5 and newer)")));
        check("a newer client's range covers an older server", Communion.judge(
                manifest(7, 3, "miracle-toolchain 0.3.0 bound", "shared 2.0 bound"),
                manifest(7, 3, "miracle-toolchain 0.3.0 bound", "shared 2.1 bound since=2.0")).isEmpty());
        check("an older side's range says nothing about newer versions", Communion.judge(
                manifest(7, 3, "miracle-toolchain 0.3.0 bound", "shared 2.0 bound since=1.0"),
                manifest(7, 3, "miracle-toolchain 0.3.0 bound", "shared 2.1 bound")).size() == 1);
        check("creation fingerprints follow order", Communion.fingerprint(List.of("item a:b", "item a:c"))
                != Communion.fingerprint(List.of("item a:c", "item a:b")));

        // the omens of the day: once when time passes the mark, never when it's turned back
        check("dawn when the day rolls over", Hours.passed(23990, 24010, 0) && !Hours.passed(Long.MIN_VALUE, 24010, 0));
        check("noon once, on the tick it's reached", Hours.passed(5999, 6000, 6000) && !Hours.passed(6000, 6001, 6000));
        check("time turned back fires nothing", !Hours.passed(30000, 1000, 6000) && !Hours.passed(1000, 1000, 6000));
        check("a long jump fires once", Hours.passed(1000, 100000, 18000) && !Hours.passed(13000, 17999, 18000));

        // Bedrock geometry -> Java model parts: a zombie's head and right arm, in both editions' numbers.
        Clay.Model zombie = Clay.read("""
                {"format_version": "1.12.0", "minecraft:geometry": [{
                  "description": {"identifier": "geometry.test", "texture_width": 64, "texture_height": 32},
                  "bones": [
                    {"name": "body", "pivot": [0, 24, 0], "cubes": [{"origin": [-4, 12, -2], "size": [8, 12, 4], "uv": [16, 16]}]},
                    {"name": "head", "parent": "body", "pivot": [0, 24, 0],
                     "cubes": [{"origin": [-4, 24, -4], "size": [8, 8, 8], "uv": [0, 0]}]},
                    {"name": "rightArm", "parent": "body", "pivot": [-5, 22, 0], "rotation": [-90, 0, 0],
                     "cubes": [{"origin": [-8, 12, -2], "size": [4, 12, 4], "uv": [40, 16], "mirror": true}]},
                    {"name": "horn", "parent": "head", "pivot": [0, 32, 0],
                     "cubes": [{"origin": [-1, 32, -1], "size": [2, 4, 2], "uv": [56, 0], "pivot": [0, 32, 0], "rotation": [0, 0, 30]}]}
                  ]}]}
                """);
        Clay.Part body = zombie.parts().getFirst();
        Clay.Part zHead = body.children().get(0);
        Clay.Part zArm = body.children().get(1);
        Clay.Box headBox = zHead.boxes().getFirst();
        Clay.Box armBox = zArm.boxes().getFirst();
        check("geometry: texture size and one top-level bone", zombie.textureWidth() == 64 && zombie.textureHeight() == 32
                && zombie.parts().size() == 1 && body.name().equals("body") && body.y() == 0);
        check("geometry: the head box is vanilla's (-4, -8, -4)", zHead.name().equals("head") && headBox.x() == -4
                && headBox.y() == -8 && headBox.z() == -4 && headBox.w() == 8 && zHead.x() == 0 && zHead.y() == 0);
        check("geometry: the arm hangs at vanilla's (-5, 2, 0), box (-3, -2, -2)", zArm.x() == -5 && zArm.y() == 2
                && armBox.x() == -3 && armBox.y() == -2 && armBox.z() == -2 && armBox.u() == 40 && armBox.v() == 16
                && armBox.mirror());
        check("geometry: rotations carry over as they are", Math.abs(zArm.xRot() - (float) Math.toRadians(-90)) < 1e-5);
        Clay.Part horn = zHead.children().getFirst();
        check("geometry: a rotated cube becomes a part of its own", horn.boxes().isEmpty() && horn.children().size() == 1
                && horn.children().getFirst().name().equals("horn_r1")
                && Math.abs(horn.children().getFirst().zRot() - (float) Math.toRadians(30)) < 1e-5
                && horn.children().getFirst().boxes().getFirst().y() == -4);
        check("geometry: not a geometry file", throwsWith(() -> Clay.read("{\"hello\": 1}"), "no \"minecraft:geometry\""));
        check("geometry: broken JSON names the line", throwsWith(() -> Clay.read("{\n\"a\": [1, 2,\n}"), "line 3"));

        // Bedrock animations: keyframes, jumps, curves and Molang.
        List<String> animNotes = new ArrayList<>();
        java.util.Map<String, Liturgy.Rite> rites = Liturgy.read("""
                {"format_version": "1.8.0", "animations": {
                  "animation.test.walk": {"loop": true, "animation_length": 1.0, "bones": {
                    "leg": {"rotation": {"0.0": [30, 0, 0], "0.5": [-30, 0, 0], "1.0": [30, 0, 0]}},
                    "arm": {"rotation": {"0.0": [0, 0, 0], "0.5": {"pre": [10, 0, 0], "post": [90, 0, 0]}, "1.0": [0, 0, 0]}},
                    "tail": {"rotation": ["math.sin(query.anim_time * 360) * 10", 0, "q.anim_time > 0.5 ? 5 : -5"],
                             "scale": 2},
                    "body": {"position": {"0.0": [0, 0, 0], "0.5": {"post": [0, 4, 0], "lerp_mode": "catmullrom"},
                                          "1.0": [0, 0, 0]}}
                  }},
                  "animation.test.death": {"loop": "hold_on_last_frame", "bones": {
                    "head": {"position": {"0.0": [0, 0, 0], "2.0": [0, -8, 0]}}}},
                  "animation.test.odd": {"bones": {"x": {"rotation": ["variable.foo + math.nope(1)", "v.bar", 0]}}}
                }}
                """, animNotes);
        Liturgy.Scene scene = new Liturgy.Scene(0.125, 0, 0, 0, 0, 0);
        Liturgy.Rite walkRite = rites.get("animation.test.walk");
        double[] leg = Liturgy.sample(walkRite.bones().get("leg").rotation(), 0.25, scene);
        check("animation: linear keyframes", walkRite.kind().equals("walk") && Math.abs(leg[0]) < 1e-9
                && Math.abs(Liturgy.sample(walkRite.bones().get("leg").rotation(), 0.75, scene)[0]) < 1e-9);
        check("animation: pre and post jump at a keyframe",
                Math.abs(Liturgy.sample(walkRite.bones().get("arm").rotation(), 0.4999, scene)[0] - 10) < 0.01
                && Math.abs(Liturgy.sample(walkRite.bones().get("arm").rotation(), 0.5, scene)[0] - 90) < 1e-9);
        double[] tail = Liturgy.sample(walkRite.bones().get("tail").rotation(), 0.125, scene);
        check("animation: Molang, in degrees", Math.abs(tail[0] - Math.sin(Math.toRadians(45)) * 10) < 1e-9 && tail[2] == -5);
        check("animation: one number scales all three",
                java.util.Arrays.equals(Liturgy.sample(walkRite.bones().get("tail").scale(), 0, scene), new double[]{2, 2, 2}));
        double curve = Liturgy.sample(walkRite.bones().get("body").position(), 0.25, scene)[1];
        check("animation: catmullrom curves (not the straight line's 2.0)", curve > 2.0 && curve < 4.0);
        Liturgy.Rite deathRite = rites.get("animation.test.death");
        check("animation: length from the last keyframe, held at the end", deathRite.length() == 2.0
                && deathRite.at(5) == 2.0 && walkRite.at(1.25) == 0.25);
        check("animation: unknown Molang is 0, and said", animNotes.size() == 1 && animNotes.getFirst().contains("math.nope"));

        // Molang with variables and statements, custom queries.
        Liturgy.Lexicon lex = new Liturgy.Lexicon(List.of("is_angry"));
        List<String> mNotes = new ArrayList<>();
        Liturgy.Molang counter = Liturgy.Molang.of("v.count = v.count + 1; t.twice = v.count * 2; return t.twice + q.is_angry;",
                "test", mNotes, lex);
        Liturgy.Molang readCount = Liturgy.Molang.of("variable.count", "test", mNotes, lex);
        Liturgy.Scene ms = new Liturgy.Scene();
        ms.custom = new double[]{10};
        double first = counter.eval(ms);
        double second = counter.eval(ms);
        check("molang: statements, variables kept, return", first == 12 && second == 14 && readCount.eval(ms) == 2 && mNotes.isEmpty());
        check("molang: a lone assignment is worth its value", Liturgy.Molang.of("v.x = 3", "test", mNotes, lex).eval(ms) == 3
                && Liturgy.Molang.of("v.x == 3 ? 7 : 0", "test", mNotes, lex).eval(ms) == 7);
        check("molang: queries a model asks about", Liturgy.Molang.of("q.is_on_ground && !query.is_in_water", "test", mNotes, lex)
                .eval(ms) == 0 && mNotes.isEmpty());
        java.util.function.ToDoubleFunction<String> m = text -> Liturgy.Molang.of(text, "test", mNotes, lex).eval(ms);
        check("molang: inverse trigonometry in degrees", Math.abs(m.applyAsDouble("math.asin(1)") - 90) < 1e-9
                && Math.abs(m.applyAsDouble("math.atan2(1, 1)") - 45) < 1e-9 && Math.abs(m.applyAsDouble("math.acos(0)") - 90) < 1e-9);
        check("molang: hermite_blend, min_angle, lerprotate", m.applyAsDouble("math.hermite_blend(0.5)") == 0.5
                && m.applyAsDouble("math.min_angle(270)") == -90 && Math.abs(m.applyAsDouble("math.lerprotate(170, -170, 0.5)") + 180) < 1e-9);
        boolean dice = true;
        for (int k = 0; k < 200; k++) {
            double ri = m.applyAsDouble("math.random_integer(1, 3)");
            double d = m.applyAsDouble("math.die_roll_integer(2, 1, 6)");
            dice &= ri >= 1 && ri <= 3 && ri == Math.rint(ri) && d >= 2 && d <= 12 && d == Math.rint(d);
        }
        check("molang: random_integer and die rolls stay in range", dice && mNotes.isEmpty());
        Glossolalia.Names names = new Glossolalia.Names();
        Glossolalia.Expression set = Glossolalia.parse("v.a = 2; v.b = v.a * 3", "t", mNotes, names);
        Glossolalia.Expression read = Glossolalia.parse("variable.b + v.c", "t", mNotes, names);
        Glossolalia.Frame frame = new Glossolalia.Frame(names.count());
        frame.set(names.slot("v.c"), 1);
        set.eval(frame);
        check("glossolalia: slots, frames, what's assigned", read.eval(frame) == 7 && names.assigned().size() == 2
                && names.assigned().contains(names.slot("variable.a")) && !names.assigned().contains(names.slot("v.c")));

        // Animation controllers: states, transitions, blending, on_entry, rites from code.
        List<String> cNotes = new ArrayList<>();
        Liturgy.Lexicon clex = new Liturgy.Lexicon(List.of("is_angry"));
        java.util.Map<String, Liturgy.Rite> crites = Liturgy.read("""
                {"animations": {
                  "animation.t.idle": {"loop": true, "animation_length": 2, "bones": {"a": {"rotation": [1, 0, 0]}}},
                  "animation.t.walk": {"loop": true, "animation_length": 1, "bones": {"a": {"rotation": [2, 0, 0]}}},
                  "animation.t.rage": {"loop": true, "animation_length": 1, "bones": {"a": {"rotation": [3, 0, 0]}}},
                  "animation.t.roar": {"animation_length": 0.5, "bones": {"a": {"rotation": [4, 0, 0]}}}
                }}""", cNotes, clex);
        List<Choir.Controller> choir = Choir.read("""
                {"format_version": "1.10.0", "animation_controllers": {
                  "controller.animation.t.move": {"initial_state": "default", "states": {
                    "default": {"animations": ["idle"], "transitions": [{"walking": "q.is_moving"}], "blend_transition": 0.2},
                    "walking": {"animations": [{"walk": "q.ground_speed"}], "transitions": [{"default": "!q.is_moving"}],
                                "blend_transition": 0.2, "on_entry": ["v.steps = v.steps + 1;"]}}},
                  "controller.animation.t.mood": {"states": {
                    "default": {"transitions": [{"angry": "q.is_angry"}]},
                    "angry": {"animations": ["animation.t.rage"], "transitions": [{"default": "!q.is_angry"}],
                              "sound_effects": [{"effect": "grr"}]}}}
                }}""", cNotes, clex);
        Choir.Soul soul = new Choir.Soul(choir.size());
        soul.scene.custom = new double[1];
        List<Choir.Voice> v0 = Choir.step(choir, crites, soul, 1.0, cNotes);
        check("controller: starts in its initial state", soul.state(0).equals("default") && soul.state(1).equals("default")
                && v0.size() == 1 && v0.getFirst().rite().kind().equals("idle") && v0.getFirst().weight() == 1);
        soul.scene.moving = 1;
        soul.scene.groundSpeed = 0.5;
        List<Choir.Voice> v1 = Choir.step(choir, crites, soul, 1.1, cNotes);
        check("controller: moves on a condition, runs on_entry", soul.state(0).equals("walking")
                && Liturgy.Molang.of("v.steps", "t", cNotes, clex).eval(soul.scene) == 1);
        check("controller: crossfades at the move (new at 0, old at 1) with weights",
                v1.stream().anyMatch(v -> v.rite().kind().equals("walk") && v.weight() == 0) == false
                && v1.stream().anyMatch(v -> v.rite().kind().equals("idle") && v.weight() == 1));
        List<Choir.Voice> v2 = Choir.step(choir, crites, soul, 1.2, cNotes);
        double walkW = v2.stream().filter(v -> v.rite().kind().equals("walk")).mapToDouble(Choir.Voice::weight).sum();
        double idleW = v2.stream().filter(v -> v.rite().kind().equals("idle")).mapToDouble(Choir.Voice::weight).sum();
        check("controller: halfway through the blend", Math.abs(walkW - 0.25) < 1e-9 && Math.abs(idleW - 0.5) < 1e-9);
        List<Choir.Voice> v3 = Choir.step(choir, crites, soul, 2.0, cNotes);
        check("controller: blend done, walk only, its time from entry", v3.size() == 1
                && Math.abs(v3.getFirst().seconds() - 0.9) < 1e-9 && v3.getFirst().weight() == 0.5);
        soul.scene.custom[0] = 1;
        Choir.step(choir, crites, soul, 2.1, cNotes);
        check("controller: a mod's own query moves another controller", soul.state(1).equals("angry"));
        soul.play(Choir.find(crites, "roar"), 2.1);
        List<Choir.Voice> v4 = Choir.step(choir, crites, soul, 2.3, cNotes);
        check("rites: played on top, from when they were asked", v4.stream().anyMatch(v -> v.rite().kind().equals("roar")
                && Math.abs(v.seconds() - 0.2) < 1e-9) && v4.stream().anyMatch(v -> v.rite().kind().equals("rage")));
        Choir.step(choir, crites, soul, 2.7, cNotes);
        check("rites: a one-shot ends by itself", !soul.playing(Choir.find(crites, "roar")));
        soul.play(Choir.find(crites, "rage"), 3);
        soul.stop(Choir.find(crites, "rage"));
        check("rites: stop", !soul.playing(Choir.find(crites, "rage")));
        check("controller: what it can't do is said", cNotes.size() == 1 && cNotes.getFirst().contains("sound_effects"));
        check("controller: names by last part or in full", Choir.find(crites, "animation.t.walk") == Choir.find(crites, "WALK"));

        // 1.30's hardening: what a server's pack or a client's packet can't do to us
        check("json: nesting past the limit is an error, not a stack overflow",
                throwsWith(() -> Clay.Json.parse("[".repeat(100_000)), "deep"));
        check("json: deep enough for any real file", Clay.Json.parse("[".repeat(500) + "]".repeat(500)) instanceof List<?>);
        List<String> deepNotes = new ArrayList<>();
        Liturgy.Molang deep = Liturgy.Molang.of("(".repeat(50_000) + "1" + ")".repeat(50_000), "test", deepNotes);
        check("molang: nesting past the limit is noted and worth 0", deep.eval(null) == 0 && deepNotes.size() == 1
                && deepNotes.getFirst().contains("deep"));
        List<String> longNotes = new ArrayList<>();
        Liturgy.Molang chain = Liturgy.Molang.of("1" + "+1".repeat(100_000), "test", longNotes);
        check("molang: a chain of a hundred thousand is refused, not evaluated a hundred thousand deep",
                chain.eval(null) == 0 && longNotes.size() == 1 && longNotes.getFirst().contains("operands"));
        check("molang: ordinary expressions still read", Liturgy.Molang.of("((1 + 2) * -(-3))", "test", new ArrayList<>()).eval(null) == 9);
        check("communion: a client's words come printable, one line, short",
                Communion.Manifest.word("mod\n[Server] op granted\u001b[31m\u00a7c" + "x".repeat(200))
                        .equals("mod?[Server] op granted?[31m?c" + "x".repeat(34)));
        Scroll big = new Scroll().writeLong(1L << 40);
        byte[] bigBytes = big.bytes();
        bigBytes[0] = 'I'; // the long's bytes, tagged as an int
        check("scroll: an int that doesn't fit is an error, not a quiet wrap", throwsWith(() -> Scroll.read(bigBytes).readInt(), "too big"));

        // Sacraments' books: a mod's last word, the first mod id when mods disagree, reported once
        List<String> heard = new ArrayList<>();
        Ledger<Integer> fuel = new Ledger<>("fuel", heard::add);
        fuel.say("zeal", "peat", 800);
        fuel.say("amen", "peat", 1200);
        fuel.say("amen", "peat", 1600);
        fuel.say("amen", "moss", 100);
        fuel.say("zeal", "moss", 100);
        java.util.Map<Object, Integer> fuels = fuel.standing(java.util.function.Function.identity());
        check("sacraments: a mod's last word, the first id's when they disagree", fuels.get("peat") == 1600 && fuels.get("moss") == 100);
        fuel.standing(java.util.function.Function.identity());
        check("sacraments: a disagreement is reported once, naming both", heard.size() == 1
                && heard.getFirst().startsWith("amen and zeal disagree on the fuel of peat: 1600 and 800"));
        Ledger<Integer> again = new Ledger<>("fuel", said -> { });
        again.say("zeal", "peat", 800);
        again.say("amen", "peat", 1600);
        check("sacraments: load order doesn't matter", again.standing(java.util.function.Function.identity()).get("peat") == 1600);
        Ledger<Integer> same = new Ledger<>("fuel", heard::add);
        same.say("a", "relic", 5);
        same.say("b", "item", 7);
        check("sacraments: two names for one thing are one thing", same.standing(t -> "item").get("item") == 5 && heard.size() == 2);
        check("blessings: what Prophecy reads of a tie's words (1.45): suggest and insist, at a priority like set",
                Blessings.Op.byMethod("suggest") == Blessings.Op.SUGGEST && Blessings.Op.byMethod("insist") == Blessings.Op.INSIST
                        && Blessings.Op.SUGGEST.decides() && Blessings.Op.INSIST.decides() && Blessings.Op.SET.decides()
                        && !Blessings.Op.ADD.decides() && !Blessings.Op.CLAMP.decides());
        check("blessings: each value's merge is neutral: damage as two blows in the frames, the rest by the dice",
                Blessings.Value.JUMP_POWER.merge == io.github.hronosin.miracle.api.Ties.Merge.DICE
                        && Blessings.Value.MOVEMENT_SPEED.merge == io.github.hronosin.miracle.api.Ties.Merge.DICE
                        && Blessings.Value.FALL_DAMAGE.merge == io.github.hronosin.miracle.api.Ties.Merge.HURT
                        && Blessings.Value.DAMAGE_TAKEN.merge == io.github.hronosin.miracle.api.Ties.Merge.HURT);
        check("sacraments: what Prophecy reads", Sacrament.byMethod("strip") == Sacrament.TOOLS
                && Sacrament.byMethod("flammable") == Sacrament.FIRE && Sacrament.byMethod("standing") == null);
        check("sacraments: every method's sacrament, and nothing else's (Vicar.prepare's names)",
                Sacrament.byMethod("fuel") == Sacrament.FUEL && Sacrament.byMethod("compost") == Sacrament.COMPOST
                        && Sacrament.byMethod("till") == Sacrament.TOOLS && Sacrament.byMethod("flatten") == Sacrament.TOOLS
                        && Sacrament.byMethod("wax") == Sacrament.TOOLS && Sacrament.byMethod("Fuel") == null
                        && Sacrament.byMethod("") == null && Sacrament.byMethod("oxidize") == null && Sacrament.byMethod("fuelOf") == null);
        check("sacraments: weathering is a sacrament of its own (its hooks aren't the tools')",
                Sacrament.byMethod("weather") == Sacrament.WEATHER && Sacrament.byMethod("weathered") == null
                        && Sacrament.values().length == 5);
        check("sacraments: the game's own transforms go through the tools' hook (Vicar.transform)",
                Sacrament.byMethod("transform") == Sacrament.TOOLS && Sacrament.byMethod("transforms") == null);
        long before = Rubrics.extrasVersion();
        Rubrics.said("zeal", "hoe", "z1");
        Rubrics.said("amen", "hoe", "a1");
        Rubrics.said("zeal", "hoe", "z2");
        Rubrics.said("amen", "shovel", "a-shovel");
        Rubrics.said("amen", "hoe", "a2");
        check("sacraments: libraries' transforms go by tool, then by mod id, each mod's in the order given (not as they came)",
                Rubrics.extras("hoe").equals(List.of("a1", "a2", "z1", "z2")) && Rubrics.extras("shovel").equals(List.of("a-shovel"))
                        && Rubrics.extras("axe").isEmpty() && Rubrics.extrasVersion() == before + 5);
        check("sacraments: a transform for anything but an axe, a hoe or a shovel is refused, saying so",
                refusal(() -> Rubrics.extra("amen", "pickaxe", new Object())).equals("Vicar.transform(\"pickaxe\", ...): axe, hoe or shovel")
                        && refusal(() -> Rubrics.extra("amen", "Axe", new Object())).equals("Vicar.transform(\"Axe\", ...): axe, hoe or shovel"));

        // 1.31: a mod's later word, whichever of its names it used; words taken back
        List<String> said = new ArrayList<>();
        Ledger<Integer> late = new Ledger<>("fuel", said::add);
        late.say("amen", "relic", 100);
        late.say("amen", "item", 200);
        late.say("amen", "relic", 300);
        check("sacraments: a mod's later word stands, by whichever of two names it came",
                late.standing(t -> "item").get("item") == 300 && said.isEmpty());
        late.say("amen", "item", 400);
        check("sacraments: and the next later one", late.standing(t -> "item").get("item") == 400 && said.isEmpty());
        Ledger<Integer> taken = new Ledger<>("fuel", said::add);
        taken.say("amen", "peat", 1600);
        taken.say("zeal", "peat", 800);
        check("sacraments: before it's taken back, the first id's", taken.standing(t -> t).get("peat") == 1600 && said.size() == 1);
        taken.unsay("amen", "peat");
        check("sacraments: a word taken back leaves the others' standing", taken.standing(t -> t).get("peat") == 800);
        taken.unsay("zeal", "peat");
        check("sacraments: all taken back, nothing stands, and the book is empty again",
                !taken.standing(t -> t).containsKey("peat") && taken.isEmpty());
        taken.unsay("zeal", "peat");
        taken.unsay("nobody", "nothing");
        check("sacraments: taking back what wasn't said changes nothing", taken.isEmpty() && taken.standing(t -> t).isEmpty());
        taken.say("amen", "peat", 1);
        java.util.Map<Object, Integer> cached = taken.standing(t -> t);
        check("sacraments: what stands is kept until a word changes it", taken.standing(t -> t) == cached);
        taken.unsay("zeal", "peat");
        check("sacraments: a word taken back that wasn't there keeps it", taken.standing(t -> t) == cached);
        taken.unsay("amen", "peat");
        check("sacraments: one that was, renews it", taken.standing(t -> t) != cached && taken.standing(t -> t).isEmpty());
        check("sacraments: a word of no mod, or on nothing, is refused",
                throwsWith(() -> taken.say(null, "peat", 1), "no mod") && throwsWith(() -> taken.say("amen", null, 1), "of null"));
        Ledger<Integer> unknown = new Ledger<>("fuel", said::add);
        unknown.say("amen", "ghost", 5);
        unknown.say("amen", "peat", 7);
        check("sacraments: a thing the game doesn't have is left out, the rest stands",
                unknown.standing(t -> t.equals("ghost") ? null : t).equals(java.util.Map.of("peat", 7)));
        Ledger<Integer> dropped = new Ledger<>("fuel", said::add);
        dropped.say("amen", "a", 5);
        dropped.say("amen", "b", 6);
        check("sacraments: a later word whose value is dropped leaves the mod with none, not its earlier one",
                !dropped.standing(t -> "x", v -> v == 6 ? null : v).containsKey("x"));

        // the same words in 300 orders, mods and names mixed: one outcome, to the last report
        java.util.Random shuffle = new java.util.Random(31);
        java.util.Map<Object, Integer> outcome = null;
        java.util.Set<String> firstHeard = null;
        boolean same300 = true;
        for (int round = 0; round < 300; round++) {
            List<String> mods = new ArrayList<>(List.of("amen", "zeal", "faith", "hope", "charity"));
            java.util.Collections.shuffle(mods, shuffle);
            java.util.Set<String> h = new java.util.TreeSet<>();
            Ledger<Integer> l = new Ledger<>("fuel", h::add);
            for (String who : mods) {
                // each mod's own words keep their order: the later one is the one meant
                l.say(who, "peat", who.length() * 100);
                l.say(who, "moss", 50);
                l.say(who, "relic:" + who, 7);
                l.say(who, "peat", who.length() * 100 + 1);
            }
            java.util.Map<Object, Integer> st = l.standing(t -> t.toString().startsWith("relic:") ? "relic" : t);
            if (outcome == null) {
                outcome = st;
                firstHeard = h;
            } else if (!outcome.equals(st) || !firstHeard.equals(h)) {
                same300 = false;
            }
        }
        check("sacraments: 300 load orders, one outcome and the same reports", same300
                && outcome.get("peat") == 401 && outcome.get("moss") == 50 && outcome.get("relic") == 7 && firstHeard.size() == 2
                && firstHeard.iterator().next().startsWith("amen and charity disagree on the fuel of peat: 401 and 701")
                && firstHeard.stream().anyMatch(line -> line.startsWith("amen and faith disagree on the fuel of peat: 401 and 501")));

        // 1.32: words on groups (tags): "#logs" holds oak and birch, "#wood" holds oak
        java.util.Map<String, java.util.Set<String>> tags = java.util.Map.of("#logs", java.util.Set.of("oak", "birch"),
                "#wood", java.util.Set.of("oak"));
        int[] asked = {0};
        java.util.function.BiPredicate<Object, Object> holds = (g, k) -> {
            asked[0]++;
            return tags.getOrDefault(g, java.util.Set.of()).contains(k);
        };
        java.util.function.Function<Object, Object> id = t -> t;
        List<String> quarrels = new ArrayList<>();
        java.util.function.Supplier<Ledger<Integer>> book = () -> new Ledger<>("fuel", quarrels::add, t -> t.toString().startsWith("#"));
        Ledger<Integer> g1 = book.get();
        g1.say("amen", "#logs", 300);
        check("tags: a word on a tag is a word on everything in it, and nothing else",
                g1.of("oak", id, v -> v, holds) == 300 && g1.of("birch", id, v -> v, holds) == 300 && g1.of("stone", id, v -> v, holds) == null);
        check("tags: a book with a word on a tag knows it; what stands of things leaves tags out",
                g1.hasGroups() && g1.standing(id).isEmpty() && !book.get().hasGroups());
        Ledger<Integer> g2 = book.get();
        g2.say("amen", "oak", 100);
        g2.say("amen", "#logs", 300);
        check("tags: a mod's word on the thing beats its later word on a tag",
                g2.of("oak", id, v -> v, holds) == 100 && g2.of("birch", id, v -> v, holds) == 300);
        Ledger<Integer> g3 = book.get();
        g3.say("amen", "#logs", 300);
        g3.say("amen", "#wood", 200);
        check("tags: of two tags holding a thing, a mod's later word counts", g3.of("oak", id, v -> v, holds) == 200
                && g3.of("birch", id, v -> v, holds) == 300);
        g3.say("amen", "#logs", 400);
        check("tags: and said again, the again", g3.of("oak", id, v -> v, holds) == 400);
        Ledger<Integer> g4 = book.get();
        g4.say("zeal", "oak", 100);
        g4.say("amen", "#logs", 300);
        check("tags: between mods the first by id stands, its word on a tag or not", g4.of("oak", id, v -> v, holds) == 300
                && quarrels.size() == 1 && quarrels.getFirst().startsWith("amen and zeal disagree on the fuel of oak: 300 and 100"));
        g4.of("oak", id, v -> v, holds);
        g4.of("oak", id, v -> v, holds);
        check("tags: a disagreement asked about again is still reported once", quarrels.size() == 1);
        g4.unsay("amen", "#logs");
        check("tags: a word on a tag taken back, the other's stands", g4.of("oak", id, v -> v, holds) == 100
                && g4.of("birch", id, v -> v, holds) == null);
        Ledger<Integer> g5 = book.get();
        g5.say("amen", "oak", 1);
        g5.say("amen", "#logs", 300);
        asked[0] = 0;
        g5.of("oak", id, v -> v, holds);
        check("tags: who's in a tag isn't asked when nobody's word on it could count", asked[0] == 0);
        g5.of("birch", id, v -> v, holds);
        check("tags: and is, when it could", asked[0] == 1);
        Ledger<Integer> g6 = book.get();
        g6.say("amen", "ghost", 1);
        g6.say("amen", "#logs", 300);
        check("tags: a word on the thing that resolves to nothing still beats the tag",
                g6.of("ghost", t -> t, v -> v == 1 ? null : v, holds) == null);
        Ledger<Integer> g7 = book.get();
        g7.say("amen", "#logs", 300);
        java.util.Map<String, java.util.Set<String>> later = new java.util.HashMap<>(tags);
        java.util.function.BiPredicate<Object, Object> now = (g, k) -> later.getOrDefault(g, java.util.Set.of()).contains(k);
        check("tags: who's in it is asked each time", g7.of("birch", id, v -> v, now) == 300);
        later.put("#logs", java.util.Set.of("oak"));
        check("tags: so a datapack taking birch out of the tag takes it out of the word", g7.of("birch", id, v -> v, now) == null
                && g7.of("oak", id, v -> v, now) == 300);
        java.util.Random tagShuffle = new java.util.Random(32);
        Integer[] seen = null;
        boolean sameTags = true;
        for (int round = 0; round < 300; round++) {
            List<String[]> words = new ArrayList<>(List.of(new String[]{"zeal", "oak", "1"}, new String[]{"amen", "#logs", "2"},
                    new String[]{"hope", "#wood", "3"}, new String[]{"hope", "birch", "4"}, new String[]{"faith", "#logs", "5"}));
            java.util.Collections.shuffle(words, tagShuffle);
            Ledger<Integer> l = new Ledger<>("fuel", x -> { }, t -> t.toString().startsWith("#"));
            for (String[] w : words) {
                l.say(w[0], w[1], Integer.parseInt(w[2]));
            }
            Integer[] got = {l.of("oak", id, v -> v, holds), l.of("birch", id, v -> v, holds), l.of("stone", id, v -> v, holds)};
            if (seen == null) {
                seen = got;
            } else if (!java.util.Arrays.equals(seen, got)) {
                sameTags = false;
            }
        }
        check("tags: 300 load orders of words on tags and things, one outcome", sameTags
                && seen[0] == 2 && seen[1] == 2 && seen[2] == null);

        // state machines (the Rosary): no game needed
        RosaryChecks.run(SelfTest::check, SelfTest::throwsWith);
        SelfTestSacristy.run(SelfTest::check);   // mod data on the disk, and attachments' rules

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed != 0) {
            // an uncaught throw ends the JVM with 1; no System.exit, so the jar's label stays honest
            throw new AssertionError(failed + " check(s) failed");
        }
    }

    /** "id version [bound]" per mod. */
    private static Communion.Manifest manifest(long hash, int creations, String... mods) {
        List<Communion.Manifest.Entry> entries = new ArrayList<>();
        for (String m : mods) {
            String[] p = m.split(" ");
            String since = p.length > 3 && p[3].startsWith("since=") ? p[3].substring("since=".length()) : null;
            entries.add(new Communion.Manifest.Entry(p[0], p[1], p.length > 2 && p[2].equals("bound"), since));
        }
        return new Communion.Manifest("0.3.0", entries, hash, creations);
    }

    /** What {@code r} refused with: its message, or "" if it took it. */
    private static String refusal(Runnable r) {
        try {
            r.run();
            return "";
        } catch (IllegalArgumentException e) {
            return String.valueOf(e.getMessage());
        }
    }

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    /** A framed piece's body: what the Mosaic takes. */
    private static byte[] pieceBody(byte[] framedPiece) {
        return Litany.parseOne(framedPiece).body();
    }

    static boolean throwsWith(Runnable r, String needle) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return e.getMessage() != null && e.getMessage().contains(needle);
        }
    }
}
