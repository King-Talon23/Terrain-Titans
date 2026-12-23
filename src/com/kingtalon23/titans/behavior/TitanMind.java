package com.kingtalon23.titans.behavior;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class TitanMind {
    public enum Want {
        WANDER("wander"),
        REST("rest"),
        FUSS("fuss"),
        LOOK("look"),
        SEARCH("search"),
        WARN("warn"),
        OFF("get it off itself"),
        HURT("hurt it"),
        FLEE("get away");
        public final String word;

        Want(String word) {
            this.word = word;
        }

        boolean calm() {
            return this == WANDER || this == REST || this == FUSS;
        }
    }

    public enum Feeling {
        CURIOUS,
        WARY,
        ANGRY,
        AFRAID,
        TIRED
    }

    static JsonObject rules = new JsonObject();

    public static void load() {
        try (InputStream in = TitanMind.class.getResourceAsStream("/titans/mind.json")) {
            if (in == null) {
                TitanEngine.log("mind.json missing from the jar; built-in numbers");
                return;
            }
            rules =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
        } catch (Exception e) {
            TitanEngine.log("mind.json failed to load (" + e + "); built-in numbers");
        }
    }

    public static double n(String group, String name, double d) {
        return rules.has(group) ? MoveLibrary.num(rules.getAsJsonObject(group), name, d) : d;
    }

    public static boolean on() {
        return MoveLibrary.num(rules, "on", 1) > 0;
    }

    public record Temper(
            double bold, double patient, double clever, double spiteful, double restless) {
        static Temper of(Random r) {
            return new Temper(one(r), one(r), one(r), one(r), one(r));
        }

        private static double one(Random r) {
            double u = r.nextDouble();
            return KinematicRig.clamp(0.5 + (u - 0.5) * (0.7 + 0.6 * Math.abs(2 * u - 1)), 0, 1);
        }

        @Override
        public String toString() {
            return String.format(
                    Locale.ROOT,
                    "bold %.2f, patient %.2f, clever %.2f, spiteful %.2f, restless %.2f",
                    bold,
                    patient,
                    clever,
                    spiteful,
                    restless);
        }
    }

    public enum Touch {
        NONE,
        TIED,
        ON,
        IN
    }

    public record Sight(
            Object id,
            String name,
            Vector3d at,
            double far,
            boolean seen,
            boolean felt,
            double speed,
            boolean sneaks,
            boolean armed,
            boolean creative,
            Touch touch) {
        public Sight(
                Object id,
                String name,
                Vector3d at,
                double far,
                boolean seen,
                boolean felt,
                double speed,
                boolean sneaks,
                boolean armed,
                boolean creative) {
            this(
                    id,
                    name,
                    at,
                    far,
                    seen,
                    felt,
                    speed,
                    sneaks,
                    armed,
                    creative,
                    felt ? Touch.ON : Touch.NONE);
        }

        boolean feels() {
            return felt || touch != Touch.NONE;
        }
    }

    public static final class Known {
        public final Object id;
        public String name;
        public final Vector3d at = new Vector3d(), way = new Vector3d();
        double far, since = 99, notice, novel = 1, used, speed, harm, wariness;
        Touch touch = Touch.NONE;
        double borne, heldAt = -99;
        Touch how = Touch.NONE;
        boolean aware, seen, felt, sneaks, armed, creative;
        double first = -99, begun = -1, from, let = -99, letFar, keep;
        final Vector3d letAt = new Vector3d();
        boolean fought;
        public int warned, looked;
        double warnedAt = -99, pulls = -99;
        boolean lost;
        public double hurt = -99;

        Known(Object id) {
            this.id = id;
            keep = n("sight", "loses", 1.5);
        }

        public boolean here() {
            return aware && since < keep;
        }
    }

    public final Temper temper;
    private final double s;
    private final Random rng;
    public Consumer<String> log = t -> {};
    private final Map<Feeling, Double> feel = new EnumMap<>(Feeling.class);
    private final Map<Object, Known> known = new LinkedHashMap<>();
    double time;
    private double quietSince = -99, next;
    private double grudge;
    private double newsAt = -99, choseAt;
    private boolean over;
    private double roam, sit, fidget, roamAfter, sitAfter, fidgetAfter;
    public Want want = Want.WANDER;
    @Nullable public Known about;
    double held;
    String why = "";
    public boolean forced;
    public java.util.function.Function<Want, String> words = w -> w.word;
    public java.util.function.Supplier<String> idles = () -> "has stood about";
    public boolean striking;
    public boolean preys;
    public boolean mayHurt = true;
    public boolean mild;
    public boolean shy;
    public double timid = Double.NaN;
    @Nullable private Want told;
    private double toldUntil;

    public void told(@Nullable Want w, double seconds) {
        told = w;
        toldUntil = time + seconds;
        if (w != null) {
            want = w;
            about = null;
            held = 0;
            over = false;
            next = 0;
            log.accept(words.apply(w) + " (told to)");
        }
    }

    boolean ordered() {
        return told != null && time < toldUntil && unhurt() > 10;
    }

    public double since(double then) {
        return time - then;
    }

    public double unhurt() {
        double t = 1e9;
        for (Known k : known.values()) t = Math.min(t, time - k.hurt);
        return t;
    }

    @Nullable private Vector3d sound;
    private double soundAt = -99;
    private String soundOf = "";

    public TitanMind(double scale, long seed) {
        s = scale;
        rng = new Random(seed * 7919 + 13);
        temper = Temper.of(rng);
        for (Feeling f : Feeling.values()) feel.put(f, 0.0);
        roamAfter = gap("wander") * 0.3;
        sitAfter = gap("rest") * 0.6;
        fidgetAfter = gap("fuss") * 0.5;
    }

    private double gap(String what) {
        double lazy = what.equals("rest") ? temper.restless : 1 - temper.restless;
        return KinematicRig.lerp(
                        n(what, "gapFrom", 15),
                        n(what, "gapTo", 50),
                        KinematicRig.clamp(lazy + 0.3 * (rng.nextDouble() - 0.5), 0, 1))
                * (0.75 + 0.5 * rng.nextDouble());
    }

    public double get(Feeling f) {
        return feel.get(f);
    }

    public void set(Feeling f, double x) {
        feel.put(f, KinematicRig.clamp(x, 0, 1));
    }

    private void add(Feeling f, double x) {
        set(f, get(f) + x);
    }

    double calm() {
        return 1
                - Math.max(
                        Math.max(get(Feeling.CURIOUS), get(Feeling.WARY)),
                        Math.max(get(Feeling.ANGRY), get(Feeling.AFRAID)));
    }

    public Collection<Known> known() {
        return known.values();
    }

    @Nullable
    public Known known(Object id) {
        return known.get(id);
    }

    public void sense(double dt, List<Sight> all) {
        for (Known k : known.values()) {
            if (!striking || k != about || preys) k.since += dt;
            k.keep =
                    fresh(k)
                            ? n("sight", "losesHurt", 8)
                            : want == Want.HURT && k == about
                                    ? n("sight", "losesFight", 4)
                                    : n("sight", "loses", 1.5);
            if (preys) k.keep = HearingSensor.loses();
            k.seen = k.felt = false;
            k.touch = Touch.NONE;
        }
        for (Sight g : all) {
            boolean had = known.containsKey(g.id);
            if (!g.seen && !g.feels() && !had) continue;
            Known k = known.computeIfAbsent(g.id, Known::new);
            k.name = g.name;
            k.creative = g.creative;
            if (g.touch != Touch.NONE && k.borne <= 0) newsAt = time;
            if (g.touch != Touch.NONE) {
                k.heldAt = time;
                k.how = g.touch;
            }
            k.touch = g.touch;
            k.borne = g.touch == Touch.NONE ? Math.max(0, k.borne - 0.5 * dt) : k.borne + dt;
            if (g.seen || g.feels()) {
                if (k.aware && k.since > n("curious", "forgets", 240)) {
                    k.novel = 1;
                    k.warned = 0;
                    k.used *= 0.5;
                }
                double range =
                        g.sneaks
                                ? n("sight", "sneaks", 28)
                                : g.speed > 1 ? n("sight", "walks", 110) : n("sight", "stands", 80);
                double takes =
                        KinematicRig.lerp(
                                        n("sight", "soonest", 0.5),
                                        n("sight", "latest", 3),
                                        KinematicRig.clamp(g.far / (range * Math.sqrt(s)), 0, 1))
                                * (g.sneaks ? 1.6 : 1)
                                * KinematicRig.lerp(1.25, 0.75, temper.clever);
                k.notice = g.feels() ? 1 : Math.min(1, k.notice + dt / takes);
                if (k.notice >= 1 && !k.aware) {
                    k.aware = true;
                    newsAt = time;
                    log.accept(String.format("notices %s, %.0f blocks away", k.name, g.far));
                }
                if (k.aware && k.since > n("think", "holds", 4.5)) newsAt = time;
                if (k.at.lengthSquared() > 0 && g.speed > 0.5)
                    k.way.lerp(new Vector3d(g.at).sub(k.at), 0.5);
                k.at.set(g.at);
                k.far = g.far;
                k.speed = g.speed;
                k.sneaks = g.sneaks;
                k.armed = g.armed;
                k.seen = g.seen;
                k.felt = g.felt;
                k.since = 0;
                k.lost = false;
                k.looked = 0;
            } else if (!k.aware) k.notice = Math.max(0, k.notice - 0.3 * dt);
        }
        known.values().removeIf(k -> k.since > 900 || !k.aware && k.notice <= 0);
    }

    public void gone(Object id) {
        known.remove(id);
        if (about != null && about.id == id) about = null;
    }

    public void heard(@Nullable Object id, String what, Vector3d at) {
        Known k = id == null ? null : known.get(id);
        if (k != null && k.here()) return;
        if (time - soundAt > 4) {
            add(Feeling.CURIOUS, 0.35);
            log.accept("hears " + what);
        }
        sound = new Vector3d(at);
        soundAt = time;
        soundOf = what;
        if (k != null && k.aware) {
            k.at.set(at);
            k.looked = 0;
        }
    }

    public void touched(Object id, String name, Vector3d at, double far) {
        Known k = known.computeIfAbsent(id, Known::new);
        k.name = name;
        k.notice = 1;
        if (!k.aware) {
            k.aware = true;
            newsAt = time;
            log.accept(String.format("notices %s by their blow, %.0f blocks away", name, far));
        } else if (!k.here()) newsAt = time;
        if (!k.seen) {
            k.at.set(at);
            k.far = far;
        }
        k.keep = n("sight", "losesHurt", 8);
        k.since = 0;
        k.lost = false;
        k.looked = 0;
    }

    private boolean fresh(Known k) {
        return time - k.hurt < n("angry", "minds", 30);
    }

    private boolean minds(Known k) {
        return k.touch != Touch.NONE && !bears(k) && !mild || fresh(k);
    }

    private boolean bears(Known k) {
        return k.creative && k.borne >= n("off", "creative", 12);
    }

    private boolean clings(Known k) {
        if (bears(k) || mild && !fresh(k) || k.creative && k.how == Touch.TIED) return false;
        return k.touch != Touch.NONE
                || want == Want.OFF && k == about && time - k.heldAt < n("off", "after", 2.5);
    }

    public void hit(@Nullable Object id, double strength, boolean creative) {
        double much =
                n("angry", "hit", 0.3)
                        * (0.2 + 0.8 * KinematicRig.clamp(strength, 0, 1))
                        * KinematicRig.lerp(1.35, 0.65, temper.patient);
        Known k = id == null ? null : known.get(id);
        if (time - (k == null ? quietSince : k.hurt) > 10) newsAt = time;
        quietSince = time;
        if (!creative) grudge = Math.min(1, grudge + n("angry", "grudgeHit", 0.04) * strength);
        if (k != null) {
            k.hurt = time;
            k.let = -99;
            k.harm += strength + 0.1;
            k.novel = Math.max(k.novel, 0.5);
            k.used = 0;
        }
        add(Feeling.CURIOUS, 0.4);
        add(Feeling.WARY, 0.3);
        if (shy)
            add(
                    Feeling.AFRAID,
                    n("afraid", "shyHit", 2)
                            * much
                            * (Double.isNaN(timid) ? 1.4 - temper.bold : timid));
        if (creative)
            set(
                    Feeling.ANGRY,
                    Math.max(
                            get(Feeling.ANGRY),
                            Math.min(n("angry", "creativeMost", 0.42), get(Feeling.ANGRY) + much)));
        else add(Feeling.ANGRY, much);
    }

    public void lostLimb() {
        quietSince = newsAt = time;
        grudge = Math.min(1, grudge + n("angry", "grudgeLimb", 0.6));
        add(Feeling.ANGRY, n("angry", "limb", 0.3) * (0.6 + 0.8 * temper.spiteful));
        add(Feeling.AFRAID, n("afraid", "limb", 0.3) * (1.4 - temper.bold));
    }

    public void heartOpen() {
        newsAt = time;
        add(Feeling.AFRAID, n("afraid", "heart", 0.35) * (1.4 - temper.bold));
    }

    public void blow() {
        add(Feeling.TIRED, n("tired", "blow", 0.045));
    }

    public void missed() {
        add(
                Feeling.ANGRY,
                n("angry", "missed", 0.05) * KinematicRig.lerp(1.5, 0.4, temper.patient));
    }

    public void spent(double tired, double angry) {
        add(Feeling.TIRED, tired);
        add(Feeling.ANGRY, -angry);
    }

    public boolean turns() {
        List<Known> l = new ArrayList<>();
        for (Known k : known.values())
            if (k != about && k.aware && k.here() && !k.creative) l.add(k);
        if (l.isEmpty()) return false;
        about = l.get(rng.nextInt(l.size()));
        about.pulls = time + 8;
        return true;
    }

    public void soothe() {
        grudge = 0;
        for (Feeling f : Feeling.values()) set(f, 0);
    }

    public boolean breaksOff(String gesture, boolean fights, boolean startled, boolean inFight) {
        if (gesture.equals("touch"))
            return fights && !inFight && get(Feeling.ANGRY) > n("fight", "rage", 0.75);
        return fights || startled && want.calm();
    }

    public void avenged() {
        set(Feeling.ANGRY, 0.4 * get(Feeling.ANGRY));
        grudge *= 0.4;
    }

    public void landed() {
        add(Feeling.ANGRY, -n("angry", "landed", 0.08));
    }

    void done(Want w) {
        switch (w) {
            case WANDER -> {
                roam = 0;
                roamAfter = gap("wander");
            }
            case REST -> {
                sit = 0;
                sitAfter = gap("rest");
            }
            case FUSS -> {
                fidget = 0;
                fidgetAfter = gap("fuss");
            }
            case SEARCH -> {
                if (about != null) about.lost = false;
                sound = null;
            }
            default -> {}
        }
        if (w == told) told = null;
        if (w == want) {
            next = 0;
            over = true;
        }
    }

    public void warned() {
        if (about != null) {
            if (about.warned++ == 0) about.first = time;
            about.warnedAt = time;
        }
    }

    private boolean close(Known k) {
        return near(k) > n("warn", "close", 0.55) && !k.creative && mayHurt;
    }

    double patience() {
        return KinematicRig.lerp(
                n("warn", "bold", 4),
                n("warn", "patient", 12),
                KinematicRig.clamp(0.5 + 0.6 * (temper.patient - temper.bold), 0, 1));
    }

    double patienceLeft() {
        return about == null || about.warned == 0 || !close(about)
                ? 1e9
                : about.first + most(about) - time;
    }

    private double most(Known k) {
        return k.warned < 2 && temper.bold < 0.6 ? n("warn", "patient", 12) : patience();
    }

    public boolean decided() {
        return next <= 0;
    }

    double line() {
        return n("near", "far", 46) * s
                - n("warn", "close", 0.55) * (n("near", "far", 46) - n("near", "close", 14)) * s;
    }

    void judge() {
        Known k = about;
        if (k == null || want != Want.WARN || !k.here()) return;
        if (k.begun < 0) {
            k.begun = time;
            k.from = k.far;
        }
        k.from = Math.min(k.from, k.far);
        if (k.warned == 0 && time - k.begun > n("warn", "waits", 6)) {
            k.warned = 1;
            k.first = time - 2;
        }
        boolean minds = minds(k);
        if (!minds && k.far > k.from + Math.max(4 * s, 0.3 * k.from)) {
            lets(k, "they back off");
            k.novel = Math.max(k.novel, 0.5);
            return;
        }
        if (!close(k)) {
            k.first = time;
            if (!minds
                    && k.warned >= (temper.spiteful + 1 - temper.patient > 1 ? 2 : 1)
                    && time - k.warnedAt > 5)
                lets(k, k.creative ? "nothing ever comes of them" : "they keep off and do nothing");
        } else if (k.warned > 0 && time - k.first >= most(k)) {
            set(
                    Feeling.ANGRY,
                    Math.max(
                            get(Feeling.ANGRY),
                            n("wants", "fights", 0.5) + 0.1 + 0.1 * temper.bold));
            k.fought = true;
            quietSince = time;
            next = 0;
            k.begun = -1;
            log.accept(
                    String.format(
                            "has warned %s enough: %d times, %.0f s",
                            k.name, k.warned, time - k.first));
            k.warned = 0;
        }
    }

    boolean enough(Known k, String why) {
        if (!mayHurt || k.creative || !k.here()) return false;
        set(
                Feeling.ANGRY,
                Math.max(get(Feeling.ANGRY), n("wants", "fights", 0.5) + 0.1 + 0.1 * temper.bold));
        k.fought = true;
        k.let = -99;
        quietSince = time;
        next = 0;
        k.begun = -1;
        k.warned = 0;
        log.accept("has had enough of " + k.name + ": " + why);
        return true;
    }

    void goesOn() {
        quietSince = time;
    }

    public void leaves(Object id) {
        set(Feeling.ANGRY, Math.min(0.15, get(Feeling.ANGRY)));
        Known k = known.get(id);
        if (k != null && time >= k.let) {
            k.hurt = Math.min(k.hurt, time - 35);
            lets(k, "they are where somebody lives");
        }
    }

    private void lets(Known k, String why) {
        log.accept("lets " + k.name + " be: " + why + String.format(", %.0f blocks", k.far));
        k.let = time + n("warn", "leaves", 60);
        k.letFar = k.far;
        k.letAt.set(k.at);
        k.used = Math.max(k.used, 0.8);
        k.warned = 0;
        k.begun = -1;
        k.fought = false;
        if (!why.startsWith("they back")) k.novel = Math.min(k.novel, 0.25);
        next = 0;
        newsAt = time;
    }

    public final Vector3d me = new Vector3d();

    public boolean bothers(double x, double z) {
        double near = n("wander", "letBe", 25) * s, past = n("wander", "passes", 14) * s;
        for (Known k : known.values()) {
            if (!k.here() || time >= k.let || k.speed > 0.5) continue;
            double dx = x - me.x,
                    dz = z - me.z,
                    t =
                            KinematicRig.clamp(
                                    ((k.at.x - me.x) * dx + (k.at.z - me.z) * dz)
                                            / Math.max(1e-6, dx * dx + dz * dz),
                                    0,
                                    1);
            if (Math.hypot(k.at.x - x, k.at.z - z) < near
                    || Math.hypot(me.x + dx * t - k.at.x, me.z + dz * t - k.at.z)
                            < Math.min(past, Math.hypot(k.at.x - me.x, k.at.z - me.z) - s))
                return true;
        }
        return false;
    }

    private boolean lives(Known k) {
        if (minds(k)) {
            k.let = -99;
            return false;
        }
        if (time < k.let
                && k.far < k.letFar - Math.max(5 * s, 0.25 * k.letFar)
                && Math.hypot(me.x - k.letAt.x, me.z - k.letAt.z) - k.far
                        > Math.max(5 * s, 0.25 * k.letFar)) {
            k.let = -99;
            k.used = Math.min(k.used, 0.3);
            newsAt = time;
            log.accept(k.name + " comes closer again");
        }
        return time < k.let;
    }

    private double near(Known k) {
        return KinematicRig.clamp(
                1
                        - (k.far - n("near", "close", 14) * s)
                                / ((n("near", "far", 46) - n("near", "close", 14)) * s),
                0,
                1);
    }

    public boolean think(double dt, double moving) {
        time += dt;
        held += dt;
        double curious = 0, wary = 0;
        boolean close = false, rider = false, tied = false;
        for (Known k : known.values()) {
            if (!k.aware) continue;
            if (!k.here()) {
                if (!k.lost
                        && k.since < k.keep + 3
                        && k.looked == 0
                        && (preys || k.wariness > 0.35 || k.harm > 0)) k.lost = true;
                if (k.since > n("search", "seconds", 45)) k.lost = false;
                k.wariness = Math.max(0, k.wariness - 0.02 * dt);
                continue;
            }
            double near = near(k), fast = KinematicRig.clamp((k.speed - 5) / 8, 0, 1);
            k.novel =
                    Math.max(
                            0,
                            k.novel
                                    - dt
                                            / KinematicRig.lerp(
                                                    n("curious", "boredFrom", 9),
                                                    n("curious", "boredTo", 24),
                                                    temper.clever)
                                            * (want == Want.LOOK && about == k ? 1 : 0.35));
            if (fast > 0 && near > 0.2) k.novel = Math.min(1, Math.max(k.novel, 0.35 * fast));
            if (near > 0.3 && k.harm == 0)
                k.used = Math.min(1, k.used + dt / n("wary", "usedTo", 240));
            double w =
                    minds(k)
                            ? 0.8
                            : near * (1.2 - 0.55 * temper.bold)
                                    + (near > 0
                                            ? (k.armed ? n("wary", "armed", 0.12) : 0)
                                                    + n("wary", "fast", 0.1) * fast
                                            : 0);
            k.wariness =
                    KinematicRig.clamp(
                            w * (1 - 0.75 * k.used)
                                    + Math.min(0.4, 0.15 * k.harm) * (near > 0 ? 1 : 0.4),
                            0,
                            1);
            curious = Math.max(curious, k.novel);
            wary = Math.max(wary, k.wariness);
            if (!k.creative) {
                rider |= k.felt;
                tied |= k.touch == Touch.TIED;
            }
            if (preys && mayHurt && !k.creative && k.seen) {
                quietSince = time;
                add(
                        Feeling.ANGRY,
                        n("ground", k.speed > 4 ? "calls" : "draws", k.speed > 4 ? 0.12 : 0.05)
                                * dt);
            }
            close |= k.fought && near > 0.55 && want == Want.HURT;
        }
        double c = get(Feeling.CURIOUS), w = get(Feeling.WARY);
        set(
                Feeling.CURIOUS,
                curious > c
                        ? Math.min(curious, c + n("curious", "up", 0.55) * dt)
                        : Math.max(curious, c - n("curious", "down", 0.1) * dt));
        set(
                Feeling.WARY,
                wary > w
                        ? Math.min(wary, w + n("wary", "up", 0.14) * (wary > 0.8 ? 1.6 : 1) * dt)
                        : Math.max(wary, w - n("wary", "down", 0.05) * dt));
        if ((rider || tied) && !mild) {
            quietSince = time;
            add(
                    Feeling.ANGRY,
                    n("angry", rider ? "rider" : "tied", 0.05)
                            * KinematicRig.lerp(1.5, 0.6, temper.patient)
                            * dt);
        } else if (!close
                && time - quietSince > (preys ? n("ground", "quiet", 5) : n("angry", "quiet", 8)))
            add(
                    Feeling.ANGRY,
                    -(preys ? n("ground", "calms", 0.05) : n("angry", "down", 0.022))
                            * KinematicRig.lerp(1.5, 0.5, temper.spiteful)
                            * (want == Want.HURT
                                            && about != null
                                            && about.here()
                                            && near(about) > 0.2
                                    ? 0.35
                                    : 1)
                            * dt);
        if (!shy || unhurt() > n("afraid", "shyKeeps", 45))
            add(
                    Feeling.AFRAID,
                    -n("afraid", "down", 0.02) * KinematicRig.lerp(0.7, 1.5, temper.bold) * dt);
        add(
                Feeling.TIRED,
                (moving > 1.2
                                ? n("tired", "runs", 0.02)
                                : moving > 0.3
                                        ? n("tired", "walks", 0.0025)
                                        : want == Want.REST
                                                ? -n("tired", "rests", 0.05)
                                                : -n("tired", "down", 0.008))
                        * dt);
        grudge =
                Math.max(
                        0,
                        grudge
                                - dt
                                        / (n("angry", "grudge", 300)
                                                * KinematicRig.lerp(0.7, 1.3, temper.spiteful)));
        set(
                Feeling.ANGRY,
                Math.max(
                        get(Feeling.ANGRY),
                        n("angry", "grudgeAngry", 0.27) * Math.min(1, 1.5 * grudge)));
        set(
                Feeling.WARY,
                Math.max(
                        get(Feeling.WARY),
                        n("angry", "grudgeWary", 0.65) * Math.min(1, 1.5 * grudge)));
        if (want != Want.WANDER) roam += dt;
        if (want != Want.REST) sit += dt * (1 + 2 * get(Feeling.TIRED));
        if (want != Want.FUSS) fidget += dt;
        if ((next -= dt) > 0) return false;
        next = n("think", "every", 0.25);
        return choose();
    }

    private static final double FIGHTS = 0.95;

    private record Wish(Want want, double much, @Nullable Known about, String why) {}

    private boolean choose() {
        List<Wish> l = new ArrayList<>();
        if (told != null && time < toldUntil && unhurt() > 10)
            l.add(new Wish(told, 9, null, "told to"));
        double curious = get(Feeling.CURIOUS),
                wary = get(Feeling.WARY),
                angry = get(Feeling.ANGRY),
                afraid = get(Feeling.AFRAID),
                tired = get(Feeling.TIRED);
        Known clings = null, foe = null, stranger = null, threat = null, warns = null, lost = null;
        for (Known k : known.values()) {
            if (!k.aware) continue;
            if (k.lost
                    && time >= k.let
                    && k.looked < n("search", "spots", 3)
                    && (lost == null || k.since < lost.since)) lost = k;
            if (!k.here()) continue;
            if (clings(k)
                    && (clings == null
                            || clings.creative && !k.creative
                            || clings.creative == k.creative && k.how.compareTo(clings.how) > 0))
                clings = k;
            if (!k.creative && (foe == null || blame(k) > blame(foe))) foe = k;
            if (stranger == null || k.novel > stranger.novel) stranger = k;
            if (!lives(k) && (!mild || fresh(k)) && (warns == null || k.wariness > warns.wariness))
                warns = k;
            if (threat == null || k.wariness > threat.wariness) threat = k;
        }
        if (mayHurt
                && foe != null
                && (forced
                        || angry
                                > (want == Want.HURT || foe.fought && want == Want.SEARCH
                                        ? n("wants", "calms", 0.28)
                                        : n("wants", "fights", 0.5))))
            l.add(
                    new Wish(
                            Want.HURT,
                            FIGHTS + 0.5 * (forced ? 1 : angry),
                            foe,
                            forced ? "told to fight" : String.format("angry %.2f", angry)));
        if (clings != null && !forced)
            l.add(
                    new Wish(
                            Want.OFF,
                            n("off", "much", 0.92),
                            clings,
                            (clings.how == Touch.IN
                                            ? "inside it"
                                            : clings.how == Touch.ON ? "on it" : "pulls at it")
                                    + String.format(" for %.0f s", clings.borne)));
        if (threat != null
                && !forced
                && afraid
                        > n("wants", "flees", 0.72)
                                - (want == Want.FLEE ? 0.25 : 0)
                                + 0.2 * temper.bold
                && afraid > 0.8 * angry)
            l.add(
                    new Wish(
                            Want.FLEE,
                            0.9 + 0.6 * afraid,
                            threat,
                            String.format("afraid %.2f", afraid)));
        if (warns != null
                && warns.wariness > 0.8 * n("wants", "eases", 0.3)
                && !foughtNow(warns)
                && wary
                        > (want == Want.WARN
                                ? n("wants", "eases", 0.3)
                                : n("wants", "warns", 0.45) + 0.15 * warns.used))
            l.add(new Wish(Want.WARN, 0.5 + 0.4 * wary, warns, String.format("wary %.2f", wary)));
        if (lost != null)
            l.add(
                    new Wish(
                            Want.SEARCH,
                            0.45 + 0.3 * Math.max(angry, lost.wariness),
                            lost,
                            "lost sight of them"));
        else if (sound != null && time - soundAt < 12)
            l.add(new Wish(Want.SEARCH, 0.3 + 0.3 * curious, null, "heard " + soundOf));
        if (stranger != null
                && curious > (want == Want.LOOK ? 0.12 : n("wants", "looks", 0.3))
                && stranger.novel > 0.02)
            l.add(
                    new Wish(
                            Want.LOOK,
                            0.28 + 0.3 * curious,
                            stranger,
                            String.format("curious %.2f", curious)));
        l.add(
                new Wish(
                        Want.WANDER,
                        0.08 + 0.12 * Math.min(1.5, roam / roamAfter) * (1 - 0.6 * tired),
                        null,
                        String.format("calm %.2f, %s for %.0f s", calm(), idles.get(), roam)));
        double tense = 1 - 0.85 * KinematicRig.clamp(1.5 * grudge, 0, 1);
        l.add(
                new Wish(
                        Want.REST,
                        tense * 0.1 * Math.min(1.5, sit / sitAfter)
                                + tense * 0.3 * Math.max(0, tired - 0.5),
                        null,
                        String.format("calm %.2f, tired %.2f", calm(), tired)));
        l.add(
                new Wish(
                        Want.FUSS,
                        tense * 0.11 * Math.min(1.5, fidget / fidgetAfter),
                        null,
                        String.format("calm %.2f, restless %.2f", calm(), temper.restless)));
        Wish best = null;
        for (Wish x : l) {
            double much =
                    x.much
                            + (x.want == want
                                    ? over
                                            ? 0
                                            : x.want.calm()
                                                    ? 0.25
                                                    : held < n("think", "hold", 1.5) ? 0.15 : 0.04
                                    : 0);
            if (best == null || much > best.much) best = new Wish(x.want, much, x.about, x.why);
        }
        if (best.want != want
                && !want.calm()
                && !over
                && best.want != Want.HURT
                && best.want != Want.FLEE
                && newsAt <= choseAt
                && time - choseAt < n("think", "holds", 4.5)) return false;
        why = best.why;
        if (best.want == want) {
            boolean other = best.about != about && best.about != null && held > 2;
            if (other || about == null) about = best.about;
            if (over) {
                over = false;
                held = 0;
            }
            return false;
        }
        if (held < n("think", "least", 1)) return false;
        if (want == Want.HURT && best.want != Want.SEARCH && about != null && about.fought) {
            about.fought = false;
            if (about.here() && !minds(about)) {
                lets(about, "had enough of it");
                if (best.want == Want.WARN && best.about == about) return choose();
            }
        }
        if (best.want == Want.HURT && best.about != null) best.about.fought = true;
        want = best.want;
        about = best.about;
        held = 0;
        over = false;
        choseAt = time;
        log.accept(
                words.apply(want)
                        + " ("
                        + best.why
                        + (about == null
                                ? ""
                                : String.format(
                                        ", %.0f blocks, %s %s",
                                        about.far,
                                        about.felt ? "feels" : about.seen ? "sees" : "thinks of",
                                        about.name))
                        + ")");
        return true;
    }

    private boolean foughtNow(Known k) {
        return mayHurt && k.fought && get(Feeling.ANGRY) > n("wants", "calms", 0.28);
    }

    private double blame(Known k) {
        return (k.pulls > time ? 1 : 0)
                + (k.felt ? 0.6 : k.touch == Touch.TIED ? 0.3 : 0)
                + 0.25 * Math.min(6, k.harm)
                + near(k)
                + 0.5 / (1 + k.far / (30 * s))
                + (want == Want.HURT && k == about ? 0.35 : 0);
    }

    @Nullable
    Vector3d spot(int i) {
        Vector3d from = about != null ? about.at : sound;
        if (from == null || i >= (about != null ? n("search", "spots", 3) : 1)) return null;
        if (about != null) about.looked = i;
        if (i == 0) return new Vector3d(from);
        Vector3d way =
                about == null || about.way.lengthSquared() < 1e-4
                        ? new Vector3d(rng.nextDouble() - 0.5, 0, rng.nextDouble() - 0.5)
                        : new Vector3d(about.way.x, 0, about.way.z);
        if (way.lengthSquared() < 1e-6) way.set(1, 0, 0);
        way.normalize((18 + 14 * i) * s).rotateY((rng.nextDouble() - 0.5) * 1.6);
        return new Vector3d(from).add(way);
    }

    public String status() {
        StringBuilder b =
                new StringBuilder(
                        String.format(
                                Locale.ROOT,
                                "wants to %s for %.0f s: %s | calm %.2f",
                                words.apply(want),
                                held,
                                why,
                                calm()));
        for (Feeling f : Feeling.values())
            b.append(
                    String.format(
                            Locale.ROOT, ", %s %.2f", f.name().toLowerCase(Locale.ROOT), get(f)));
        b.append(String.format(Locale.ROOT, ", grudge %.2f", grudge)).append(" | ").append(temper);
        for (Known k : known.values())
            b.append(
                    String.format(
                            Locale.ROOT,
                            " | %s: %s, %.0f blocks, new %.2f, used to them %.2f, harm %.1f, warned"
                                    + " %d times%s",
                            k.name,
                            !k.aware
                                    ? String.format("half noticed %.1f", k.notice)
                                    : k.felt
                                            ? "felt"
                                            : k.seen
                                                    ? "seen"
                                                    : String.format(
                                                            "last known %.0f s ago", k.since),
                            k.far,
                            k.novel,
                            k.used,
                            k.harm,
                            k.warned,
                            k.lost ? ", lost" : ""));
        return b.toString();
    }
}
