package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.toolchain.Glossolalia;
import io.github.hronosin.miracle.toolchain.Glossolalia.Expression;
import io.github.hronosin.miracle.toolchain.Glossolalia.Frame;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Bedrock's particle effects ({@code "particle_effect"}, what Snowstorm in Blockbench exports),
 * read and played out: an {@link Emitter} that says how many particles to make each tick and
 * where, and {@link Particle}s that move, age and change how they look. Pure: no game classes, so
 * the self-test plays effects without a game; the game side ({@code NebulaClient}) moves the
 * particles through blocks and draws them. Units are Bedrock's: blocks, seconds, degrees.
 *
 * <p>What it reads, and what it doesn't, is in SPEC 9.15; whatever it skips goes in {@code notes}.
 */
final class Snowstorm {

    /** A tick of the game, in seconds. */
    static final double DT = 0.05;

    /**
     * The most particles one emitter keeps alive. The game itself keeps 16384 of a kind; a file
     * (a server's pack can bring one) asking for two billion at once gets this many, not a frozen game.
     */
    static final int MOST_ALIVE = 8192;

    enum Material { ALPHA, BLEND, ADD }

    enum Rate { INSTANT, STEADY, NONE }

    enum Life { ONCE, LOOPING, EXPRESSION }

    enum Shape { POINT, SPHERE, BOX, DISC, CUSTOM, ENTITY_AABB }

    enum Direction { OUTWARDS, INWARDS, VECTOR }

    /**
     * {@code facing_camera_mode}: facing the camera ({@code XYZ}; {@code Y} turning about Y only),
     * along the particle's direction ({@code DIRECTION_X}/{@code _Y}/{@code _Z}: that local axis
     * along it; {@code LOOKAT_DIRECTION}: Y along it, turned about it to face the camera), or in
     * the emitter's planes ({@code EMITTER_XY}/{@code _XZ}/{@code _YZ}).
     */
    enum Facing { XYZ, Y, DIRECTION_X, DIRECTION_Y, DIRECTION_Z, LOOKAT_DIRECTION, EMITTER_XY, EMITTER_XZ, EMITTER_YZ }

    enum Tint { NONE, RGBA, GRADIENT }

    enum CurveType { LINEAR, BEZIER, CATMULL_ROM, BEZIER_CHAIN }

    /**
     * What an event does, in this order: its {@code expression}, its {@code particle_effect}
     * (after {@code pre_effect_expression}, whose variables the new effect is given by name), its
     * {@code sound_effect}, its {@code log}, then its {@code sequence} in order, then one of its
     * {@code randomize} by weight.
     */
    static final class Event {
        String effect;
        String effectType = "emitter";
        Glossolalia.Assigning pre;
        String sound;
        Expression expression;
        String log;
        List<Event> sequence = List.of();
        List<Event> randomize = List.of();
        double[] weights = new double[0];
    }

    /**
     * Where an effect's events go (the game, or the self-test), each from whoever fired it: an
     * emitter where it stands, a particle where it is, moving as it moves.
     */
    interface Sink {
        Sink NONE = new Sink() {
            @Override
            public void effect(String id, String type, Map<String, Double> given, double[] velocity) {
            }

            @Override
            public void sound(String id) {
            }

            @Override
            public void log(String text) {
            }
        };

        /** {@code type}: emitter, emitter_bound, particle or particle_with_velocity; velocity in blocks a second, or null. */
        void effect(String id, String type, Map<String, Double> given, double[] velocity);

        void sound(String id);

        void log(String text);
    }

    /** {@code variable.<name> = curve(input / range)}, worked out before the expressions that may read it. */
    record Curve(int slot, CurveType type, Expression input, Expression range, double[] nodes,
                 double[] times, double[] leftValues, double[] rightValues, double[] leftSlopes, double[] rightSlopes) {
    }

    /** One effect, read once per resource reload. Fields are what the file said, or Bedrock's defaults. */
    static final class Effect {
        final String id;
        /** {@code description.identifier}, by which other effects' events may name this one. */
        String identifier;
        final List<String> notes = new ArrayList<>();
        final Glossolalia.Names names = new Glossolalia.Names();
        Material material = Material.BLEND;
        /** {@code ns:path} in the particle atlas, from {@code textures/particle/path}; null if not there. */
        String texture;

        int emitterAge;
        int emitterLifetime;
        final int[] emitterRandom = new int[4];
        int particleAge;
        int particleLifetime;
        final int[] particleRandom = new int[4];
        /** Slots the emitter owns: particles see them as the emitter has them. */
        int[] emitterSlots = new int[0];
        final List<Curve> curves = new ArrayList<>();

        Expression emitterCreation;
        Expression emitterUpdate;
        Rate rate = Rate.NONE;
        Expression instantCount;
        Expression steadyRate;
        Expression steadyMax;
        Life life = Life.LOOPING;
        Expression activeTime;
        Expression sleepTime;
        Expression activation;
        Expression emitterExpiration;
        Shape shape = Shape.POINT;
        Expression[] offset;
        Expression radius;
        Expression[] halfSize;
        Expression[] planeNormal;
        boolean surfaceOnly;
        Direction direction = Direction.OUTWARDS;
        Expression[] directionVector;

        Expression speed;
        Expression[] velocity;
        Expression spin;
        Expression spinRate;
        Expression particleUpdate;
        Expression particleRender;
        Expression maxLifetime;
        Expression particleExpiration;
        List<String> expireIn = List.of();
        List<String> expireNotIn = List.of();
        double[] killPlane;
        Expression[] acceleration;
        Expression drag;
        Expression rotationAcceleration;
        Expression rotationDrag;
        Expression[] relativePosition;
        Expression parametricRotation;
        Expression collides;
        double collisionDrag;
        double restitution;
        double collisionRadius = 0.1;
        boolean expireOnContact;

        Expression[] size;
        Facing facing = Facing.XYZ;
        /** The billboard's {@code direction}: custom, or (null) from the velocity, above this speed. */
        Expression[] customDirection;
        double minSpeed = 0.01;
        Expression[] parametricDirection;
        double textureWidth = 1;
        double textureHeight = 1;
        Expression[] uv;
        Expression[] uvSize;
        Expression[] flipBase;
        double[] flipSize;
        double[] flipStep;
        Expression flipFps;
        Expression flipMaxFrame;
        boolean flipStretch;
        boolean flipLoop;
        Tint tint = Tint.NONE;
        Expression[] rgba;
        Expression interpolant;
        double[] gradientTimes;
        double[][] gradientColors;
        boolean lit;

        /** {@code emitter_local_space}: particles move, turn and start moving with what the emitter follows. */
        boolean localPosition;
        boolean localRotation;
        boolean localVelocity;

        final Map<String, Event> events = new java.util.LinkedHashMap<>();
        final java.util.Set<String> missingEvents = new java.util.TreeSet<>();
        List<String> emitterCreated = List.of();
        List<String> emitterExpired = List.of();
        double[] emitterTimes = new double[0];
        List<List<String>> emitterTimeline = List.of();
        double[] travelAt = new double[0];
        List<List<String>> travelEvents = List.of();
        double[] travelEvery = new double[0];
        List<List<String>> travelEveryEvents = List.of();
        List<String> particleCreated = List.of();
        List<String> particleExpired = List.of();
        double[] particleTimes = new double[0];
        List<List<String>> particleTimeline = List.of();
        double[] collisionMinSpeed = new double[0];
        List<String> collisionEvents = List.of();

        Effect(String id) {
            this.id = id;
        }

        int slots() {
            return names.count();
        }

        @Override
        public String toString() {
            return "nebula " + id;
        }
    }

    private Snowstorm() {
    }

    // --- reading ---------------------------------------------------------------------------------

    /** Reads an effect file for {@code id} ({@code ns:path}). Throws with a readable reason if it isn't one. */
    static Effect read(String id, String json) {
        Object root = Glossolalia.json(json);
        if (!(get(root, "particle_effect") instanceof Map<?, ?> fx)) {
            throw new IllegalArgumentException("no \"particle_effect\" in it (a Bedrock particle file, from Snowstorm?)");
        }
        Effect e = new Effect(id);
        String ns = id.substring(0, id.indexOf(':'));
        e.identifier = get(fx, "description", "identifier") instanceof String ident ? ident : id;
        Object material = get(fx, "description", "basic_render_parameters", "material");
        e.material = switch (String.valueOf(material)) {
            case "particles_add" -> Material.ADD;
            case "particles_alpha", "particles_opaque" -> Material.ALPHA;
            case "particles_blend", "null" -> Material.BLEND;      // none given: blended
            default -> {
                e.notes.add("material " + material + " isn't one of particles_alpha, _blend, _add, _opaque: drawn as particles_blend");
                yield Material.BLEND;
            }
        };
        Object texture = get(fx, "description", "basic_render_parameters", "texture");
        if (texture instanceof String t) {
            String path = t.endsWith(".png") ? t.substring(0, t.length() - 4) : t;
            if (path.startsWith("textures/particle/")) {
                e.texture = ns + ":" + path.substring("textures/particle/".length());
            } else {
                e.notes.add("texture " + t + " isn't in textures/particle/, where the game's particle atlas looks: "
                        + "move it to assets/" + ns + "/textures/particle/");
            }
        } else {
            e.notes.add("no texture in description.basic_render_parameters");
        }

        // The variables every effect has, given their slots first.
        e.emitterAge = e.names.slot("variable.emitter_age");
        e.emitterLifetime = e.names.slot("variable.emitter_lifetime");
        e.particleAge = e.names.slot("variable.particle_age");
        e.particleLifetime = e.names.slot("variable.particle_lifetime");
        for (int i = 0; i < 4; i++) {
            e.emitterRandom[i] = e.names.slot("variable.emitter_random_" + (i + 1));
            e.particleRandom[i] = e.names.slot("variable.particle_random_" + (i + 1));
        }

        Map<?, ?> c = get(fx, "components") instanceof Map<?, ?> m ? m : Map.of();
        if (get(fx, "events") instanceof Map<?, ?> evs) {
            for (var ev : evs.entrySet()) {
                e.events.put(String.valueOf(ev.getKey()), event(e, ev.getValue(), "event " + ev.getKey()));
            }
        }
        Map<?, ?> local = map(c, "minecraft:emitter_local_space");
        if (local != null) {
            e.localPosition = Boolean.TRUE.equals(local.get("position"));
            e.localRotation = e.localPosition && Boolean.TRUE.equals(local.get("rotation"));
            e.localVelocity = Boolean.TRUE.equals(local.get("velocity"));
        }

        // Emitter: expressions first, so what they assign is known to be the emitter's.
        Map<?, ?> init = map(c, "minecraft:emitter_initialization");
        if (init != null) {
            e.emitterCreation = expr(e, init.get("creation_expression"), "emitter creation_expression", 0);
            e.emitterUpdate = expr(e, init.get("per_update_expression"), "emitter per_update_expression", 0);
        }
        Map<?, ?> lifeOnce = map(c, "minecraft:emitter_lifetime_once");
        Map<?, ?> lifeLoop = map(c, "minecraft:emitter_lifetime_looping");
        Map<?, ?> lifeExpr = map(c, "minecraft:emitter_lifetime_expression");
        if (lifeOnce != null) {
            e.life = Life.ONCE;
            e.activeTime = expr(e, lifeOnce.get("active_time"), "emitter_lifetime_once.active_time", 10);
        } else if (lifeExpr != null) {
            e.life = Life.EXPRESSION;
            e.activation = expr(e, lifeExpr.get("activation_expression"), "emitter_lifetime_expression.activation_expression", 1);
            e.emitterExpiration = expr(e, lifeExpr.get("expiration_expression"), "emitter_lifetime_expression.expiration_expression", 0);
        } else {
            e.life = Life.LOOPING;
            Map<?, ?> l = lifeLoop != null ? lifeLoop : Map.of();
            e.activeTime = expr(e, l.get("active_time"), "emitter_lifetime_looping.active_time", 10);
            e.sleepTime = expr(e, l.get("sleep_time"), "emitter_lifetime_looping.sleep_time", 0);
        }
        Map<?, ?> instant = map(c, "minecraft:emitter_rate_instant");
        Map<?, ?> steady = map(c, "minecraft:emitter_rate_steady");
        if (instant != null) {
            e.rate = Rate.INSTANT;
            e.instantCount = expr(e, instant.get("num_particles"), "emitter_rate_instant.num_particles", 10);
        } else if (steady != null) {
            e.rate = Rate.STEADY;
            e.steadyRate = expr(e, steady.get("spawn_rate"), "emitter_rate_steady.spawn_rate", 1);
            e.steadyMax = expr(e, steady.get("max_particles"), "emitter_rate_steady.max_particles", 50);
        } else if (map(c, "minecraft:emitter_rate_manual") != null) {
            e.rate = Rate.NONE;      // made one by one, by other effects' "particle" events
        } else {
            e.notes.add("no emitter rate (emitter_rate_instant or _steady): nothing comes out");
        }
        readShape(e, c);
        Map<?, ?> emitterEvents = map(c, "minecraft:emitter_lifetime_events");
        if (emitterEvents != null) {
            e.emitterCreated = names(e, emitterEvents.get("creation_event"));
            e.emitterExpired = names(e, emitterEvents.get("expiration_event"));
            List<Object[]> timeline = keyed(e, emitterEvents.get("timeline"), "emitter_lifetime_events.timeline");
            e.emitterTimes = timeline.stream().mapToDouble(k -> (double) k[0]).toArray();
            e.emitterTimeline = timeline.stream().map(k -> names(e, k[1])).toList();
            List<Object[]> travel = keyed(e, emitterEvents.get("travel_distance_events"), "emitter_lifetime_events.travel_distance_events");
            e.travelAt = travel.stream().mapToDouble(k -> (double) k[0]).toArray();
            e.travelEvents = travel.stream().map(k -> names(e, k[1])).toList();
            if (emitterEvents.get("looping_travel_distance_events") instanceof List<?> loops) {
                List<double[]> every = new ArrayList<>();
                List<List<String>> what = new ArrayList<>();
                for (Object o : loops) {
                    if (o instanceof Map<?, ?> l && num(l.get("distance"), 0) > 0) {
                        every.add(new double[]{num(l.get("distance"), 0)});
                        what.add(names(e, l.get("effects")));
                    }
                }
                e.travelEvery = every.stream().mapToDouble(d -> d[0]).toArray();
                e.travelEveryEvents = List.copyOf(what);
            }
        }
        // What the emitter's expressions and its own events assign is the emitter's.
        java.util.Set<Integer> owned = new java.util.LinkedHashSet<>(e.names.assigned());
        List<String> fired = new ArrayList<>(e.emitterCreated);
        fired.addAll(e.emitterExpired);
        e.emitterTimeline.forEach(fired::addAll);
        e.travelEvents.forEach(fired::addAll);
        e.travelEveryEvents.forEach(fired::addAll);
        for (String name : fired) {
            if (e.events.get(name) != null) {
                assigns(e.events.get(name), owned);
            }
        }
        e.emitterSlots = owned.stream().mapToInt(Integer::intValue).toArray();

        // Particles.
        Object speed = c.get("minecraft:particle_initial_speed");
        if (speed instanceof List<?>) {
            e.velocity = vec(e, speed, "particle_initial_speed", 3, 0);
        } else {
            e.speed = expr(e, speed, "particle_initial_speed", 0);
        }
        Map<?, ?> spin = map(c, "minecraft:particle_initial_spin");
        if (spin != null) {
            e.spin = expr(e, spin.get("rotation"), "particle_initial_spin.rotation", 0);
            e.spinRate = expr(e, spin.get("rotation_rate"), "particle_initial_spin.rotation_rate", 0);
        }
        Map<?, ?> pInit = map(c, "minecraft:particle_initialization");
        if (pInit != null) {
            e.particleUpdate = expr(e, pInit.get("per_update_expression"), "particle per_update_expression", 0);
            e.particleRender = expr(e, pInit.get("per_render_expression"), "particle per_render_expression", 0);
        }
        Map<?, ?> life = map(c, "minecraft:particle_lifetime_expression");
        e.maxLifetime = expr(e, life == null ? null : life.get("max_lifetime"), "particle_lifetime_expression.max_lifetime", 1);
        if (life != null && life.get("expiration_expression") != null) {
            e.particleExpiration = expr(e, life.get("expiration_expression"), "particle_lifetime_expression.expiration_expression", 0);
        }
        e.expireIn = blocks(c.get("minecraft:particle_expire_if_in_blocks"));
        e.expireNotIn = blocks(c.get("minecraft:particle_expire_if_not_in_blocks"));
        if (c.get("minecraft:particle_kill_plane") instanceof List<?> plane && plane.size() == 4) {
            e.killPlane = new double[4];
            for (int i = 0; i < 4; i++) {
                e.killPlane[i] = num(plane.get(i), 0);
            }
        }
        Map<?, ?> dynamic = map(c, "minecraft:particle_motion_dynamic");
        if (dynamic != null) {
            e.acceleration = vec(e, dynamic.get("linear_acceleration"), "particle_motion_dynamic.linear_acceleration", 3, 0);
            e.drag = expr(e, dynamic.get("linear_drag_coefficient"), "particle_motion_dynamic.linear_drag_coefficient", 0);
            e.rotationAcceleration = expr(e, dynamic.get("rotation_acceleration"), "particle_motion_dynamic.rotation_acceleration", 0);
            e.rotationDrag = expr(e, dynamic.get("rotation_drag_coefficient"), "particle_motion_dynamic.rotation_drag_coefficient", 0);
        }
        Map<?, ?> parametric = map(c, "minecraft:particle_motion_parametric");
        if (parametric != null) {
            if (parametric.get("relative_position") != null) {
                e.relativePosition = vec(e, parametric.get("relative_position"), "particle_motion_parametric.relative_position", 3, 0);
            }
            if (parametric.get("rotation") != null) {
                e.parametricRotation = expr(e, parametric.get("rotation"), "particle_motion_parametric.rotation", 0);
            }
            if (parametric.get("direction") != null) {
                e.parametricDirection = vec(e, parametric.get("direction"), "particle_motion_parametric.direction", 3, 0);
            }
        }
        Map<?, ?> collision = map(c, "minecraft:particle_motion_collision");
        if (collision != null) {
            e.collides = expr(e, collision.get("enabled"), "particle_motion_collision.enabled", 1);
            e.collisionDrag = num(collision.get("collision_drag"), 0);
            e.restitution = num(collision.get("coefficient_of_restitution"), 0);
            e.collisionRadius = Math.max(0.01, num(collision.get("collision_radius"), 0.1));
            e.expireOnContact = Boolean.TRUE.equals(collision.get("expire_on_contact"));
            Object ce = collision.get("events");
            List<?> list = ce instanceof List<?> l ? l : ce instanceof Map<?, ?> one ? List.of(one) : List.of();
            List<String> evs = new ArrayList<>();
            List<Double> speeds = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m && m.get("event") != null) {
                    evs.addAll(names(e, m.get("event")));
                    while (speeds.size() < evs.size()) {
                        speeds.add(num(m.get("min_speed"), 2));
                    }
                }
            }
            e.collisionEvents = List.copyOf(evs);
            e.collisionMinSpeed = speeds.stream().mapToDouble(Double::doubleValue).toArray();
        }
        readLooks(e, c);
        e.lit = c.containsKey("minecraft:particle_appearance_lighting");
        Map<?, ?> particleEvents = map(c, "minecraft:particle_lifetime_events");
        if (particleEvents != null) {
            e.particleCreated = names(e, particleEvents.get("creation_event"));
            e.particleExpired = names(e, particleEvents.get("expiration_event"));
            List<Object[]> timeline = keyed(e, particleEvents.get("timeline"), "particle_lifetime_events.timeline");
            e.particleTimes = timeline.stream().mapToDouble(k -> (double) k[0]).toArray();
            e.particleTimeline = timeline.stream().map(k -> names(e, k[1])).toList();
        }
        readCurves(e, fx);

        for (String key : c.keySet().stream().map(String::valueOf).toList()) {
            if (!KNOWN.contains(key)) {
                e.notes.add(key + " isn't supported yet: ignored");
            }
        }
        for (String missing : e.missingEvents) {
            e.notes.add("event " + missing + " is named but isn't in \"events\": nothing happens");
        }
        return e;
    }

    private static final Set<String> KNOWN = Set.of(
            "minecraft:emitter_initialization", "minecraft:emitter_lifetime_once", "minecraft:emitter_lifetime_looping",
            "minecraft:emitter_lifetime_expression", "minecraft:emitter_rate_instant", "minecraft:emitter_rate_steady",
            "minecraft:emitter_rate_manual", "minecraft:emitter_shape_point", "minecraft:emitter_shape_sphere",
            "minecraft:emitter_shape_box", "minecraft:emitter_shape_disc", "minecraft:emitter_shape_custom",
            "minecraft:emitter_shape_entity_aabb", "minecraft:particle_initial_speed", "minecraft:particle_initial_spin",
            "minecraft:particle_initialization", "minecraft:particle_lifetime_expression",
            "minecraft:particle_expire_if_in_blocks", "minecraft:particle_expire_if_not_in_blocks",
            "minecraft:particle_kill_plane", "minecraft:particle_motion_dynamic", "minecraft:particle_motion_parametric",
            "minecraft:particle_motion_collision", "minecraft:particle_appearance_billboard",
            "minecraft:particle_appearance_tinting", "minecraft:particle_appearance_lighting",
            "minecraft:emitter_local_space", "minecraft:emitter_lifetime_events", "minecraft:particle_lifetime_events");

    private static void readShape(Effect e, Map<?, ?> c) {
        Map<?, ?> s;
        if ((s = map(c, "minecraft:emitter_shape_sphere")) != null) {
            e.shape = Shape.SPHERE;
            e.radius = expr(e, s.get("radius"), "emitter_shape_sphere.radius", 1);
        } else if ((s = map(c, "minecraft:emitter_shape_box")) != null) {
            e.shape = Shape.BOX;
            e.halfSize = vec(e, s.get("half_dimensions"), "emitter_shape_box.half_dimensions", 3, 0);
        } else if ((s = map(c, "minecraft:emitter_shape_disc")) != null) {
            e.shape = Shape.DISC;
            e.radius = expr(e, s.get("radius"), "emitter_shape_disc.radius", 1);
            Object n = s.get("plane_normal");
            e.planeNormal = n instanceof List<?> ? vec(e, n, "emitter_shape_disc.plane_normal", 3, 0)
                    : "x".equals(n) ? consts(1, 0, 0) : "z".equals(n) ? consts(0, 0, 1) : consts(0, 1, 0);
        } else if ((s = map(c, "minecraft:emitter_shape_custom")) != null) {
            e.shape = Shape.CUSTOM;
        } else if ((s = map(c, "minecraft:emitter_shape_entity_aabb")) != null) {
            e.shape = Shape.ENTITY_AABB;      // the box of what it follows; a point if it follows nothing
        } else {
            s = map(c, "minecraft:emitter_shape_point");
            e.shape = Shape.POINT;
            if (s == null) {
                s = Map.of();
            }
        }
        e.offset = vec(e, s.get("offset"), "emitter shape offset", 3, 0);
        e.surfaceOnly = Boolean.TRUE.equals(s.get("surface_only"));
        Object dir = s.get("direction");
        if (dir instanceof List<?>) {
            e.direction = Direction.VECTOR;
            e.directionVector = vec(e, dir, "emitter shape direction", 3, 0);
        } else {
            e.direction = "inwards".equals(dir) ? Direction.INWARDS : Direction.OUTWARDS;
        }
    }

    private static void readLooks(Effect e, Map<?, ?> c) {
        Map<?, ?> b = map(c, "minecraft:particle_appearance_billboard");
        if (b == null) {
            e.notes.add("no particle_appearance_billboard: nothing to draw");
            e.size = consts(0, 0);
        } else {
            e.size = vec(e, b.get("size"), "particle_appearance_billboard.size", 2, 0.1);
            String mode = String.valueOf(b.get("facing_camera_mode"));
            e.facing = switch (mode) {
                case "rotate_y", "lookat_y" -> Facing.Y;
                case "direction_x" -> Facing.DIRECTION_X;
                case "direction_y" -> Facing.DIRECTION_Y;
                case "direction_z" -> Facing.DIRECTION_Z;
                case "lookat_direction" -> Facing.LOOKAT_DIRECTION;
                case "emitter_transform_xy" -> Facing.EMITTER_XY;
                case "emitter_transform_xz" -> Facing.EMITTER_XZ;
                case "emitter_transform_yz" -> Facing.EMITTER_YZ;
                case "rotate_xyz", "lookat_xyz", "null" -> Facing.XYZ;
                default -> {
                    e.notes.add("facing_camera_mode " + mode + " isn't one Bedrock has: faces the camera");
                    yield Facing.XYZ;
                }
            };
            if (b.get("direction") instanceof Map<?, ?> d) {
                if ("custom".equals(d.get("mode"))) {
                    e.customDirection = vec(e, d.get("custom_direction"), "billboard custom_direction", 3, 0);
                }
                e.minSpeed = num(d.get("min_speed_threshold"), 0.01);
            }
            Object uv = b.get("uv");
            if (uv instanceof Map<?, ?> u) {
                e.textureWidth = Math.max(1e-9, num(u.get("texture_width"), 1));
                e.textureHeight = Math.max(1e-9, num(u.get("texture_height"), 1));
                if (u.get("flipbook") instanceof Map<?, ?> f) {
                    e.flipBase = vec(e, f.get("base_UV"), "flipbook.base_UV", 2, 0);
                    e.flipSize = nums(f.get("size_UV"), 2, 1);
                    e.flipStep = nums(f.get("step_UV"), 2, 0);
                    e.flipFps = expr(e, f.get("frames_per_second"), "flipbook.frames_per_second", 8);
                    e.flipMaxFrame = expr(e, f.get("max_frame"), "flipbook.max_frame", 1);
                    e.flipStretch = Boolean.TRUE.equals(f.get("stretch_to_lifetime"));
                    e.flipLoop = Boolean.TRUE.equals(f.get("loop"));
                } else {
                    e.uv = vec(e, u.get("uv"), "billboard uv", 2, 0);
                    e.uvSize = u.get("uv_size") == null ? consts(e.textureWidth, e.textureHeight)
                            : vec(e, u.get("uv_size"), "billboard uv_size", 2, 1);
                }
            }
        }
        Map<?, ?> t = map(c, "minecraft:particle_appearance_tinting");
        if (t != null) {
            Object color = t.get("color");
            if (color instanceof Map<?, ?> g) {
                e.tint = Tint.GRADIENT;
                e.interpolant = expr(e, g.get("interpolant"), "tinting interpolant", 0);
                List<double[]> keys = new ArrayList<>();
                if (g.get("gradient") instanceof Map<?, ?> stops) {
                    for (var s : stops.entrySet()) {
                        double[] rgba = color(s.getValue(), e, "tinting gradient");
                        try {
                            keys.add(new double[]{Double.parseDouble(String.valueOf(s.getKey())), rgba[0], rgba[1], rgba[2], rgba[3]});
                        } catch (NumberFormatException x) {
                            e.notes.add("tinting gradient key " + s.getKey() + " isn't a number: skipped");
                        }
                    }
                } else if (g.get("gradient") instanceof List<?> stops) {
                    for (int i = 0; i < stops.size(); i++) {
                        double[] rgba = color(stops.get(i), e, "tinting gradient");
                        keys.add(new double[]{stops.size() == 1 ? 0 : i / (double) (stops.size() - 1), rgba[0], rgba[1], rgba[2], rgba[3]});
                    }
                }
                keys.sort((x, y) -> Double.compare(x[0], y[0]));
                if (keys.isEmpty()) {
                    keys.add(new double[]{0, 1, 1, 1, 1});
                }
                e.gradientTimes = keys.stream().mapToDouble(k -> k[0]).toArray();
                e.gradientColors = keys.stream().map(k -> new double[]{k[1], k[2], k[3], k[4]}).toArray(double[][]::new);
            } else if (color instanceof List<?>) {
                e.tint = Tint.RGBA;
                e.rgba = vec(e, color, "tinting color", 4, 1);
            } else if (color instanceof String) {
                e.tint = Tint.RGBA;
                double[] rgba = color(color, e, "tinting color");
                e.rgba = consts(rgba[0], rgba[1], rgba[2], rgba[3]);
            }
        }
    }

    private static void readCurves(Effect e, Map<?, ?> fx) {
        if (!(fx.get("curves") instanceof Map<?, ?> curves)) {
            return;
        }
        for (var entry : curves.entrySet()) {
            String name = String.valueOf(entry.getKey());
            if (!(entry.getValue() instanceof Map<?, ?> cv)) {
                continue;
            }
            String where = "curve " + name;
            CurveType type = switch (String.valueOf(cv.get("type"))) {
                case "bezier" -> CurveType.BEZIER;
                case "catmull_rom" -> CurveType.CATMULL_ROM;
                case "bezier_chain" -> CurveType.BEZIER_CHAIN;
                default -> CurveType.LINEAR;
            };
            Expression input = expr(e, cv.get("input"), where + " input", 0);
            Expression range = expr(e, cv.get("horizontal_range"), where + " horizontal_range", 1);
            int slot = e.names.slot(name);
            if (type == CurveType.BEZIER_CHAIN) {
                if (!(cv.get("nodes") instanceof Map<?, ?> nodes) || nodes.isEmpty()) {
                    e.notes.add(where + ": a bezier_chain needs nodes {time: {value, slope}}: skipped");
                    continue;
                }
                List<double[]> keys = new ArrayList<>();
                for (var n : nodes.entrySet()) {
                    Map<?, ?> k = n.getValue() instanceof Map<?, ?> m ? m : Map.of();
                    double value = num(k.get("value"), 0);
                    double slope = num(k.get("slope"), 0);
                    try {
                        keys.add(new double[]{Double.parseDouble(String.valueOf(n.getKey())),
                                num(k.get("left_value"), value), num(k.get("right_value"), value),
                                num(k.get("left_slope"), slope), num(k.get("right_slope"), slope)});
                    } catch (NumberFormatException x) {
                        e.notes.add(where + ": node " + n.getKey() + " isn't a number: skipped");
                    }
                }
                keys.sort((x, y) -> Double.compare(x[0], y[0]));
                e.curves.add(new Curve(slot, type, input, range, null,
                        keys.stream().mapToDouble(k -> k[0]).toArray(), keys.stream().mapToDouble(k -> k[1]).toArray(),
                        keys.stream().mapToDouble(k -> k[2]).toArray(), keys.stream().mapToDouble(k -> k[3]).toArray(),
                        keys.stream().mapToDouble(k -> k[4]).toArray()));
                continue;
            }
            double[] nodes = cv.get("nodes") instanceof List<?> l ? l.stream().mapToDouble(v -> num(v, 0)).toArray() : new double[0];
            int need = type == CurveType.BEZIER ? 4 : type == CurveType.CATMULL_ROM ? 4 : 2;
            if (type == CurveType.BEZIER ? nodes.length != 4 : nodes.length < need) {
                e.notes.add(where + ": a " + type.name().toLowerCase(Locale.ROOT) + " curve needs "
                        + (type == CurveType.BEZIER ? "exactly 4" : "at least " + need) + " nodes: skipped");
                continue;
            }
            e.curves.add(new Curve(slot, type, input, range, nodes, null, null, null, null, null));
        }
    }

    private static Event event(Effect e, Object o, String where) {
        Event ev = new Event();
        if (!(o instanceof Map<?, ?> m)) {
            e.notes.add(where + " isn't an object: does nothing");
            return ev;
        }
        if (m.get("particle_effect") instanceof Map<?, ?> pe) {
            ev.effect = pe.get("effect") == null ? null : String.valueOf(pe.get("effect"));
            ev.effectType = pe.get("type") == null ? "emitter" : String.valueOf(pe.get("type"));
            if (!Set.of("emitter", "emitter_bound", "particle", "particle_with_velocity").contains(ev.effectType)) {
                e.notes.add(where + ": particle_effect type " + ev.effectType + " isn't emitter, emitter_bound, particle"
                        + " or particle_with_velocity: played as emitter");
                ev.effectType = "emitter";
            }
            if (pe.get("pre_effect_expression") != null) {
                ev.pre = Glossolalia.parseAssigning(pe.get("pre_effect_expression"), where + " pre_effect_expression", e.notes, e.names);
            }
        }
        if (m.get("sound_effect") instanceof Map<?, ?> se && se.get("event_name") != null) {
            ev.sound = String.valueOf(se.get("event_name"));
        }
        if (m.get("expression") != null) {
            ev.expression = Glossolalia.parse(m.get("expression"), where + " expression", e.notes, e.names);
        }
        if (m.get("log") != null) {
            ev.log = String.valueOf(m.get("log"));
        }
        if (m.get("sequence") instanceof List<?> l) {
            ev.sequence = l.stream().map(x -> event(e, x, where + " sequence")).toList();
        }
        if (m.get("randomize") instanceof List<?> l) {
            ev.randomize = l.stream().map(x -> event(e, x, where + " randomize")).toList();
            ev.weights = l.stream().mapToDouble(x -> x instanceof Map<?, ?> w ? Math.max(0, num(w.get("weight"), 1)) : 1).toArray();
        }
        return ev;
    }

    /** Slots an event (and what's inside it) assigns to. */
    private static void assigns(Event ev, java.util.Set<Integer> into) {
        if (ev.pre != null) {
            into.addAll(ev.pre.assigns());
        }
        ev.sequence.forEach(x -> assigns(x, into));
        ev.randomize.forEach(x -> assigns(x, into));
    }

    /** Event names: one, or a list; each checked against the effect's events. */
    private static List<String> names(Effect e, Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            l.forEach(x -> out.add(String.valueOf(x)));
        } else if (o != null) {
            out.add(String.valueOf(o));
        }
        for (String n : out) {
            if (!e.events.containsKey(n)) {
                e.missingEvents.add(n);
            }
        }
        return List.copyOf(out);
    }

    /** {@code {"0.5": ..., "1": ...}} as [key, value] sorted by key. */
    private static List<Object[]> keyed(Effect e, Object o, String where) {
        List<Object[]> out = new ArrayList<>();
        if (o instanceof Map<?, ?> m) {
            for (var k : m.entrySet()) {
                try {
                    out.add(new Object[]{Double.parseDouble(String.valueOf(k.getKey())), k.getValue()});
                } catch (NumberFormatException x) {
                    e.notes.add(where + ": " + k.getKey() + " isn't a number: skipped");
                }
            }
        }
        out.sort((a, b) -> Double.compare((double) a[0], (double) b[0]));
        return out;
    }

    /** Runs the named events, in the frame of whoever fired them. */
    static void fire(Effect fx, List<String> names, Frame f, double[] velocity, Sink sink, Random random) {
        for (String n : names) {
            Event ev = fx.events.get(n);
            if (ev != null) {
                run(fx, ev, f, velocity, sink, random);
            }
        }
    }

    private static void run(Effect fx, Event ev, Frame f, double[] velocity, Sink sink, Random random) {
        if (ev.expression != null) {
            ev.expression.eval(f);
        }
        if (ev.effect != null) {
            Map<String, Double> given = Map.of();
            if (ev.pre != null) {
                ev.pre.expression().eval(f);
                given = new java.util.LinkedHashMap<>();
                for (int slot : ev.pre.assigns()) {
                    given.put(fx.names.name(slot), f.get(slot));
                }
            }
            sink.effect(ev.effect, ev.effectType, given, velocity == null ? null : velocity.clone());
        }
        if (ev.sound != null) {
            sink.sound(ev.sound);
        }
        if (ev.log != null) {
            sink.log(ev.log);
        }
        for (Event x : ev.sequence) {
            run(fx, x, f, velocity, sink, random);
        }
        if (!ev.randomize.isEmpty()) {
            double total = 0;
            for (double w : ev.weights) {
                total += w;
            }
            double pick = random.nextDouble() * total;
            for (int i = 0; i < ev.randomize.size(); i++) {
                pick -= ev.weights[i];
                if (pick < 0 || i == ev.randomize.size() - 1) {
                    run(fx, ev.randomize.get(i), f, velocity, sink, random);
                    break;
                }
            }
        }
    }

    /** The events whose times lie in (from, to]: a timeline crossed this tick. */
    private static void timeline(Effect fx, double[] times, List<List<String>> events, double from, double to,
                                 Frame f, double[] velocity, Sink sink, Random random) {
        for (int i = 0; i < times.length; i++) {
            if (times[i] > from && times[i] <= to) {
                fire(fx, events.get(i), f, velocity, sink, random);
            }
        }
    }

    // --- playing ---------------------------------------------------------------------------------

    /** Sets every curve's variable in {@code f}, from what {@code f} holds now. */
    static void curves(Effect e, Frame f) {
        for (Curve c : e.curves) {
            double range = c.range().eval(f);
            double x = c.input().eval(f) / (range == 0 ? 1 : range);
            f.set(c.slot(), curve(c, x));
        }
    }

    /** A curve's value at {@code x}, 0 to 1 across its horizontal range (clamped). */
    static double curve(Curve c, double x) {
        if (c.type() == CurveType.BEZIER_CHAIN) {
            double[] t = c.times();
            if (x <= t[0]) {
                return c.rightValues()[0];
            }
            int last = t.length - 1;
            if (x >= t[last]) {
                return c.leftValues()[last];
            }
            int i = 0;
            while (t[i + 1] < x) {
                i++;
            }
            double span = t[i + 1] - t[i];
            double u = span <= 0 ? 0 : (x - t[i]) / span;
            double p0 = c.rightValues()[i];
            double p3 = c.leftValues()[i + 1];
            double p1 = p0 + c.rightSlopes()[i] * span / 3;
            double p2 = p3 - c.leftSlopes()[i + 1] * span / 3;
            return bezier(p0, p1, p2, p3, u);
        }
        double[] n = c.nodes();
        x = Math.max(0, Math.min(1, x));
        return switch (c.type()) {
            case BEZIER -> bezier(n[0], n[1], n[2], n[3], x);
            case CATMULL_ROM -> {
                // The first and last nodes only steer: the curve runs from n[1] to n[n-2].
                int segments = n.length - 3;
                double pos = x * segments;
                int i = Math.min((int) Math.floor(pos), segments - 1);
                double u = pos - i;
                double p0 = n[i];
                double p1 = n[i + 1];
                double p2 = n[i + 2];
                double p3 = n[i + 3];
                double u2 = u * u;
                double u3 = u2 * u;
                yield 0.5 * (2 * p1 + (-p0 + p2) * u + (2 * p0 - 5 * p1 + 4 * p2 - p3) * u2 + (-p0 + 3 * p1 - 3 * p2 + p3) * u3);
            }
            default -> {
                int segments = n.length - 1;
                double pos = x * segments;
                int i = Math.min((int) Math.floor(pos), segments - 1);
                yield n[i] + (n[i + 1] - n[i]) * (pos - i);
            }
        };
    }

    private static double bezier(double p0, double p1, double p2, double p3, double t) {
        double u = 1 - t;
        return u * u * u * p0 + 3 * u * u * t * p1 + 3 * u * t * t * p2 + t * t * t * p3;
    }

    /**
     * One emitter, standing at a point. {@link #tick} says how many particles to make this tick;
     * {@link #spawn} makes one, relative to where the emitter stands.
     */
    static final class Emitter {
        final Effect fx;
        final Frame frame;
        final Random random;
        /** The most seconds a looping or expression emitter lives, nobody else being there to stop it. */
        final double lasting;
        double age;
        boolean done;
        int alive;
        private double debt;
        private boolean wasActive;
        private double cycleStart;
        private double active;
        private double sleep;

        /** Where its events go; set before the first tick (the game's emitter, the self-test). */
        Sink sink = Sink.NONE;
        /** The box of what it follows, relative to where it stands (min x, y, z, max x, y, z); null if it follows nothing. */
        double[] box;
        /** Blocks it has moved, for travel_distance_events. */
        double travelled;
        private double[] nextEvery;
        private double cycleAgeFired = -1;
        private boolean ended;

        Emitter(Effect fx, Random random, double lasting) {
            this(fx, random, lasting, Sink.NONE, Map.of());
        }

        /** {@code given}: variables by name, from the event that made it ({@code pre_effect_expression}). */
        Emitter(Effect fx, Random random, double lasting, Sink sink, Map<String, Double> given) {
            this.fx = fx;
            this.random = random;
            this.lasting = lasting;
            this.sink = sink;
            this.frame = new Frame(fx.slots());
            for (int r : fx.emitterRandom) {
                frame.set(r, random.nextDouble());
            }
            for (var g : given.entrySet()) {
                int slot = fx.names.find(g.getKey());
                if (slot >= 0) {
                    frame.set(slot, g.getValue());
                }
            }
            if (fx.emitterCreation != null) {
                curves(fx, frame);
                fx.emitterCreation.eval(frame);
            }
            if (fx.life != Life.EXPRESSION) {
                active = fx.activeTime.eval(frame);
                sleep = fx.life == Life.LOOPING ? Math.max(0, fx.sleepTime.eval(frame)) : 0;
            }
            frame.set(fx.emitterLifetime, fx.life == Life.EXPRESSION ? 0 : active);
            nextEvery = fx.travelEvery.clone();
            fire(fx, fx.emitterCreated, frame, null, sink, random);
        }

        /** Done now: what follows it is gone, or it's told to stop. Its expiration events, once. */
        void end() {
            done = true;
            if (!ended) {
                ended = true;
                fire(fx, fx.emitterExpired, frame, null, sink, random);
            }
        }

        /** It moved {@code distance} blocks (following something): travel_distance_events. */
        void moved(double distance) {
            if (done || distance <= 0) {
                return;
            }
            double before = travelled;
            travelled += distance;
            timeline(fx, fx.travelAt, fx.travelEvents, before, travelled, frame, null, sink, random);
            for (int i = 0; i < nextEvery.length; i++) {
                double every = fx.travelEvery[i];
                while (travelled >= nextEvery[i]) {
                    fire(fx, fx.travelEveryEvents.get(i), frame, null, sink, random);
                    nextEvery[i] += every;
                }
            }
        }

        /** One tick: the emitter's own expressions, then how many particles to make now. */
        int tick() {
            if (done) {
                return 0;
            }
            frame.set(fx.emitterAge, age - cycleStart);
            curves(fx, frame);
            if (fx.emitterUpdate != null) {
                fx.emitterUpdate.eval(frame);
            }
            boolean on;
            boolean ending = false;
            double into = age - cycleStart;
            switch (fx.life) {
                case ONCE -> {
                    on = age < active;
                    ending = !on;
                }
                case LOOPING -> {
                    if (into >= active + sleep && active + sleep > 0) {
                        cycleStart = age;
                        into = 0;
                        cycleAgeFired = -1;
                        for (int r : fx.emitterRandom) {
                            frame.set(r, random.nextDouble());
                        }
                        active = fx.activeTime.eval(frame);
                        sleep = Math.max(0, fx.sleepTime.eval(frame));
                        frame.set(fx.emitterLifetime, active);
                        frame.set(fx.emitterAge, 0);
                        wasActive = false;
                    }
                    on = into < active;
                }
                default -> {
                    ending = fx.emitterExpiration.eval(frame) != 0;
                    on = !ending && fx.activation.eval(frame) != 0;
                }
            }
            timeline(fx, fx.emitterTimes, fx.emitterTimeline, cycleAgeFired, into, frame, null, sink, random);
            cycleAgeFired = into;
            if (ending) {
                end();
            }
            int n = 0;
            if (on) {
                if (fx.rate == Rate.INSTANT && !wasActive) {
                    n = (int) Math.max(0, Math.round(fx.instantCount.eval(frame)));
                } else if (fx.rate == Rate.STEADY) {
                    debt += Math.max(0, fx.steadyRate.eval(frame)) * DT;
                    n = (int) debt;
                    debt -= n;
                    debt = Math.min(debt, MOST_ALIVE);   // a rate of 1e300 mustn't owe forever
                    int room = (int) Math.max(0, Math.round(fx.steadyMax.eval(frame))) - alive;
                    n = Math.max(0, Math.min(n, room));
                }
            }
            wasActive = on;
            age += DT;
            if (fx.life != Life.ONCE && age >= lasting) {
                end();
            }
            return Math.max(0, Math.min(n, MOST_ALIVE - alive));
        }

        /** A new particle, where the shape puts it (relative to the emitter) and moving as the file says. */
        Particle spawn() {
            Particle p = new Particle(this);
            Frame f = p.frame;
            double[] off = eval(fx.offset, f);
            double[] at = new double[3];
            double[] out;
            switch (fx.shape) {
                case SPHERE -> {
                    double r = fx.radius.eval(f);
                    out = unit(random);
                    double d = fx.surfaceOnly ? r : r * Math.cbrt(random.nextDouble());
                    at = new double[]{out[0] * d, out[1] * d, out[2] * d};
                }
                case BOX -> {
                    double[] h = eval(fx.halfSize, f);
                    for (int i = 0; i < 3; i++) {
                        at[i] = (random.nextDouble() * 2 - 1) * h[i];
                    }
                    if (fx.surfaceOnly) {
                        int face = random.nextInt(3);
                        at[face] = random.nextBoolean() ? h[face] : -h[face];
                    }
                    out = normalized(at, random);
                }
                case DISC -> {
                    double r = fx.radius.eval(f);
                    double[] n = normalized(eval(fx.planeNormal, f), null);
                    if (n[0] == 0 && n[1] == 0 && n[2] == 0) {
                        n = new double[]{0, 1, 0};
                    }
                    double[] a = Math.abs(n[1]) < 0.9 ? cross(n, new double[]{0, 1, 0}) : cross(n, new double[]{1, 0, 0});
                    a = normalized(a, null);
                    double[] b = cross(n, a);
                    double angle = random.nextDouble() * Math.PI * 2;
                    double d = fx.surfaceOnly ? r : r * Math.sqrt(random.nextDouble());
                    for (int i = 0; i < 3; i++) {
                        at[i] = (a[i] * Math.cos(angle) + b[i] * Math.sin(angle)) * d;
                    }
                    out = normalized(at, random);
                }
                case ENTITY_AABB -> {
                    if (box == null) {
                        out = unit(random);       // following nothing: a point
                        break;
                    }
                    double[] c = new double[3];
                    for (int i = 0; i < 3; i++) {
                        c[i] = (box[i] + box[i + 3]) / 2;
                        double h = (box[i + 3] - box[i]) / 2;
                        at[i] = c[i] + (random.nextDouble() * 2 - 1) * h;
                    }
                    if (fx.surfaceOnly) {
                        int face = random.nextInt(3);
                        at[face] = random.nextBoolean() ? box[face + 3] : box[face];
                    }
                    out = normalized(new double[]{at[0] - c[0], at[1] - c[1], at[2] - c[2]}, random);
                }
                default -> out = unit(random);   // a point (or custom): no "outward" but any way
            }
            for (int i = 0; i < 3; i++) {
                p.x[i] = off[i] + at[i];
            }
            double[] dir = switch (fx.direction) {
                case INWARDS -> new double[]{-out[0], -out[1], -out[2]};
                case VECTOR -> normalized(eval(fx.directionVector, f), null);
                default -> out;
            };
            if (fx.velocity != null) {
                p.v = eval(fx.velocity, f);
            } else {
                double s = fx.speed.eval(f);
                p.v = new double[]{dir[0] * s, dir[1] * s, dir[2] * s};
            }
            if (fx.spin != null) {
                p.rotation = fx.spin.eval(f);
                p.rotationRate = fx.spinRate.eval(f);
            }
            p.start = p.x.clone();
            if (fx.killPlane != null) {
                p.side = Math.signum(plane(fx.killPlane, p.x));
            }
            p.looks();
            alive++;
            return p;
        }
    }

    /**
     * One particle of an effect. Positions are relative to where its emitter stood; speeds in
     * blocks a second. {@link #tick} moves it by its own rules and says how far it wants to go;
     * the game moves it (through blocks or not) and reports back with {@link #moved}.
     */
    static final class Particle {
        final Effect fx;
        final Emitter emitter;
        final Frame frame;
        double age;
        double lifetime;
        boolean dead;
        double[] x = new double[3];
        double[] v = new double[3];
        double[] start;
        double side;
        double rotation;
        double rotationRate;
        /** This tick: how far to go (blocks), whether through blocks, and how it looks now. */
        double[] step = new double[3];
        boolean collides;
        double size;
        /** Not square: the long side is its width ({@code wide}) or its height, and it's turned {@code tilt} radians about it. */
        boolean wide = true;
        double tilt;
        /** Where it points, for the facing modes along a direction (its velocity unless the file says). */
        double[] direction = {0, 1, 0};
        double u0;
        double v0;
        double u1;
        double v1;
        double r = 1;
        double g = 1;
        double b = 1;
        double a = 1;
        private boolean counted = true;

        Particle(Emitter e) {
            this.fx = e.fx;
            this.emitter = e;
            this.frame = new Frame(fx.slots());
            seeEmitter();
            for (int s : fx.particleRandom) {
                frame.set(s, e.random.nextDouble());
            }
            frame.set(fx.particleAge, 0);
            curves(fx, frame);
            lifetime = Math.max(DT, fx.maxLifetime.eval(frame));
            frame.set(fx.particleLifetime, lifetime);
        }

        /** Where its events go; set before {@link #created}. */
        Sink sink = Sink.NONE;

        /** It's in the world now: its creation events. */
        void created() {
            Snowstorm.fire(fx, fx.particleCreated, frame, v, sink, emitter.random);
        }

        private void seeEmitter() {
            for (int s : fx.emitterSlots) {
                frame.set(s, emitter.frame.get(s));
            }
            frame.set(fx.emitterAge, emitter.frame.get(fx.emitterAge));
            frame.set(fx.emitterLifetime, emitter.frame.get(fx.emitterLifetime));
            for (int s : fx.emitterRandom) {
                frame.set(s, emitter.frame.get(s));
            }
        }

        /** One tick (1/20 s). False once it's gone. */
        boolean tick() {
            if (dead) {
                return false;
            }
            double before = age;
            age += DT;
            seeEmitter();
            frame.set(fx.particleAge, age);
            curves(fx, frame);
            if (fx.particleUpdate != null) {
                fx.particleUpdate.eval(frame);
            }
            timeline(fx, fx.particleTimes, fx.particleTimeline, before, age, frame, v, sink, emitter.random);
            if (age >= lifetime || (fx.particleExpiration != null && fx.particleExpiration.eval(frame) != 0)) {
                return die();
            }
            if (fx.relativePosition != null) {
                double[] to = eval(fx.relativePosition, frame);     // relative to the emitter, as Bedrock has it
                for (int i = 0; i < 3; i++) {
                    step[i] = to[i] - x[i];
                    v[i] = step[i] / DT;                            // its velocity, for its direction and events
                }
                collides = false;
            } else {
                if (fx.acceleration != null) {
                    double[] acc = eval(fx.acceleration, frame);
                    double drag = fx.drag.eval(frame);
                    for (int i = 0; i < 3; i++) {
                        v[i] += (acc[i] - drag * v[i]) * DT;
                    }
                    double rotAcc = fx.rotationAcceleration.eval(frame);
                    double rotDrag = fx.rotationDrag.eval(frame);
                    rotationRate += (rotAcc - rotDrag * rotationRate) * DT;
                }
                for (int i = 0; i < 3; i++) {
                    step[i] = v[i] * DT;
                }
                collides = fx.collides != null && fx.collides.eval(frame) != 0;
            }
            rotation = fx.parametricRotation != null ? fx.parametricRotation.eval(frame) : rotation + rotationRate * DT;
            looks();
            return true;
        }

        /**
         * Where the game put it after this tick's step, and on which axes a block stopped it.
         * False once that killed it (a kill plane crossed, contact with {@code expire_on_contact}).
         */
        boolean moved(double[] at, boolean[] stopped) {
            x = at;
            boolean hit = false;
            double[] into = v.clone();       // as it went into the block, for collision events
            double hitSpeed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
            for (int i = 0; i < 3; i++) {
                if (stopped[i]) {
                    hit = true;
                    v[i] = -v[i] * fx.restitution;
                }
            }
            if (hit) {
                for (int i = 0; i < fx.collisionEvents.size(); i++) {
                    if (hitSpeed >= fx.collisionMinSpeed[i]) {
                        Snowstorm.fire(fx, List.of(fx.collisionEvents.get(i)), frame, into, sink, emitter.random);
                    }
                }
                if (fx.expireOnContact) {
                    return die();
                }
                double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
                if (speed > 0 && fx.collisionDrag > 0) {
                    double k = Math.max(0, speed - fx.collisionDrag * DT) / speed;
                    for (int i = 0; i < 3; i++) {
                        v[i] *= k;
                    }
                }
            }
            if (fx.killPlane != null && side != 0 && Math.signum(plane(fx.killPlane, x)) != side) {
                return die();
            }
            return true;
        }

        /** Gone: its expiration events, once. */
        boolean die() {
            if (!dead) {
                dead = true;
                Snowstorm.fire(fx, fx.particleExpired, frame, v, sink, emitter.random);
            }
            if (counted) {
                counted = false;
                emitter.alive--;
            }
            return false;
        }

        /** Size, picture and colour for now. */
        void looks() {
            if (fx.particleRender != null) {
                fx.particleRender.eval(frame);
            }
            double[] s = eval(fx.size, frame);
            double sw = Math.abs(s[0]);
            double sh = Math.abs(s[1]);
            size = Math.max(sw, sh);
            // Not square: a square of the larger side, turned about that side so the other looks as long.
            wide = sw >= sh;
            tilt = size <= 0 ? 0 : Math.acos(Math.min(sw, sh) / size);
            if (fx.customDirection != null) {
                direction = eval(fx.customDirection, frame);
            } else if (fx.parametricDirection != null) {
                direction = eval(fx.parametricDirection, frame);
            } else if (v[0] * v[0] + v[1] * v[1] + v[2] * v[2] > fx.minSpeed * fx.minSpeed) {
                direction = v.clone();
            }
            double w = fx.textureWidth;
            double h = fx.textureHeight;
            double[] uv;
            double[] uvSize;
            if (fx.flipBase != null) {
                int max = (int) Math.max(1, Math.round(fx.flipMaxFrame.eval(frame)));
                int frameNo = fx.flipStretch ? (int) Math.floor(age / lifetime * max)
                        : (int) Math.floor(age * fx.flipFps.eval(frame));
                frameNo = fx.flipLoop ? Math.floorMod(frameNo, max) : Math.max(0, Math.min(frameNo, max - 1));
                double[] base = eval(fx.flipBase, frame);
                uv = new double[]{base[0] + fx.flipStep[0] * frameNo, base[1] + fx.flipStep[1] * frameNo};
                uvSize = fx.flipSize;
            } else if (fx.uv != null) {
                uv = eval(fx.uv, frame);
                uvSize = eval(fx.uvSize, frame);
            } else {
                uv = new double[]{0, 0};
                uvSize = new double[]{w, h};
            }
            u0 = uv[0] / w;
            v0 = uv[1] / h;
            u1 = (uv[0] + uvSize[0]) / w;
            v1 = (uv[1] + uvSize[1]) / h;
            switch (fx.tint) {
                case RGBA -> {
                    double[] c = eval(fx.rgba, frame);
                    r = c[0];
                    g = c[1];
                    b = c[2];
                    a = c[3];
                }
                case GRADIENT -> {
                    double[] c = gradient(fx.gradientTimes, fx.gradientColors, fx.interpolant.eval(frame));
                    r = c[0];
                    g = c[1];
                    b = c[2];
                    a = c[3];
                }
                default -> {
                }
            }
            r = clamp01(r);
            g = clamp01(g);
            b = clamp01(b);
            a = clamp01(a);
        }
    }

    /** The colour at {@code t} between the stops around it. */
    static double[] gradient(double[] times, double[][] colors, double t) {
        if (t <= times[0]) {
            return colors[0];
        }
        int last = times.length - 1;
        if (t >= times[last]) {
            return colors[last];
        }
        int i = 0;
        while (times[i + 1] < t) {
            i++;
        }
        double span = times[i + 1] - times[i];
        double k = span <= 0 ? 0 : (t - times[i]) / span;
        double[] out = new double[4];
        for (int c = 0; c < 4; c++) {
            out[c] = colors[i][c] + (colors[i + 1][c] - colors[i][c]) * k;
        }
        return out;
    }

    // --- small things ----------------------------------------------------------------------------

    private static double plane(double[] p, double[] x) {
        return p[0] * x[0] + p[1] * x[1] + p[2] * x[2] + p[3];
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    private static double[] unit(Random random) {
        double z = random.nextDouble() * 2 - 1;
        double a = random.nextDouble() * Math.PI * 2;
        double r = Math.sqrt(1 - z * z);
        return new double[]{r * Math.cos(a), z, r * Math.sin(a)};
    }

    /** {@code v} made 1 long; a zero vector stays zero, or (with a random) becomes any direction. */
    private static double[] normalized(double[] v, Random random) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (l < 1e-12) {
            return random == null ? new double[]{0, 0, 0} : unit(random);
        }
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] eval(Expression[] v, Frame f) {
        double[] out = new double[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = v[i].eval(f);
        }
        return out;
    }

    private static Object get(Object root, String... path) {
        Object o = root;
        for (String p : path) {
            if (!(o instanceof Map<?, ?> m)) {
                return null;
            }
            o = m.get(p);
        }
        return o;
    }

    private static Map<?, ?> map(Map<?, ?> c, String key) {
        return c.get(key) instanceof Map<?, ?> m ? m : null;
    }

    private static double num(Object o, double fallback) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        if (o instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }

    private static double[] nums(Object o, int n, double fallback) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            out[i] = o instanceof List<?> l && i < l.size() ? num(l.get(i), fallback) : fallback;
        }
        return out;
    }

    private static Expression expr(Effect e, Object value, String where, double fallback) {
        return value == null ? Glossolalia.constant(fallback) : Glossolalia.parse(value, where, e.notes, e.names);
    }

    /** {@code [a, b, c]} as expressions, or one value for all of them. */
    private static Expression[] vec(Effect e, Object value, String where, int n, double fallback) {
        Expression[] out = new Expression[n];
        for (int i = 0; i < n; i++) {
            Object part = value instanceof List<?> l ? (i < l.size() ? l.get(i) : null) : value;
            out[i] = expr(e, part, where, fallback);
        }
        return out;
    }

    private static Expression[] consts(double... v) {
        Expression[] out = new Expression[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = Glossolalia.constant(v[i]);
        }
        return out;
    }

    private static List<String> blocks(Object o) {
        if (!(o instanceof List<?> l)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object b : l) {
            String id = b instanceof Map<?, ?> m ? String.valueOf(m.get("name")) : String.valueOf(b);
            out.add(id.contains(":") ? id : "minecraft:" + id);
        }
        return List.copyOf(out);
    }

    /** {@code "#RRGGBB"}, {@code "#AARRGGBB"} or {@code [r, g, b(, a)]} (0 to 1) as r, g, b, a. */
    private static double[] color(Object o, Effect e, String where) {
        if (o instanceof String s && s.startsWith("#") && (s.length() == 7 || s.length() == 9)) {
            try {
                long v = Long.parseLong(s.substring(1), 16);
                double a = s.length() == 9 ? ((v >> 24) & 0xFF) / 255.0 : 1;
                return new double[]{((v >> 16) & 0xFF) / 255.0, ((v >> 8) & 0xFF) / 255.0, (v & 0xFF) / 255.0, a};
            } catch (NumberFormatException x) {
                // falls through to the note
            }
        }
        if (o instanceof List<?> l) {
            double[] out = {1, 1, 1, 1};
            for (int i = 0; i < Math.min(4, l.size()); i++) {
                out[i] = num(l.get(i), 1);
            }
            return out;
        }
        e.notes.add(where + ": " + o + " isn't a colour (#RRGGBB, #AARRGGBB or [r, g, b, a]): white");
        return new double[]{1, 1, 1, 1};
    }
}
