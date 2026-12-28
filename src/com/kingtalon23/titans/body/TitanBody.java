package com.kingtalon23.titans.body;

import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;
import com.kingtalon23.titans.world.BaseProtectionRules;

import org.joml.Vector3d;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.annotation.Nullable;

public abstract class TitanBody {
    public final TitanShape shape;
    public final double scale;
    public final Bone root, head;

    final double cadenceScale() {
        return Math.pow(Math.max(0.1, scale), 0.70);
    }

    final double speedScale() {
        return Math.pow(Math.max(0.1, scale), 0.30);
    }

    final double inertiaScale() {
        return Math.pow(Math.max(0.1, scale), -0.75);
    }

    public CombatLearning learn;
    public Consumer<String> log = s -> {};

    public final Vector3d goal = new Vector3d(), look = new Vector3d();
    public boolean hasGoal, hasLook, moving;
    public boolean carries;
    public boolean sprint;
    double stopAt, slack;
    public double faceWithin = 35;
    public double brisk = 1;
    public double waited;
    public double low, leanIn;
    public double recoilTimer, recoilScale = 1.0;
    final Vector3d knockVel = new Vector3d();
    final Vector3d knockPush = new Vector3d();
    public final ImpactReflexController reflex;
    public boolean started;

    public void applyCollisionImpulse(Vector3d sep, Vector3d deltaVel, double stagger) {
        if (sep != null) {
            knockPush.x += sep.x;
            knockPush.z += sep.z;
        }
        if (deltaVel != null) {
            knockVel.x += deltaVel.x;
            knockVel.z += deltaVel.z;
        }
        double maxV = 24.0;
        double h2 = knockVel.x * knockVel.x + knockVel.z * knockVel.z;
        if (h2 > maxV * maxV) {
            double s = maxV / Math.sqrt(h2);
            knockVel.x *= s;
            knockVel.z *= s;
        }
        if (stagger > 0.01) {
            recoilTimer = Math.max(recoilTimer, stagger);
            recoilScale = Math.min(recoilScale, 0.78);
        }
    }

    boolean drainKnockback(double dt, Vector3d pos) {
        boolean moved = false;
        if (knockPush.lengthSquared() > 1e-8) {
            pos.x += knockPush.x;
            pos.z += knockPush.z;
            knockPush.zero();
            moved = true;
        }
        if (knockVel.lengthSquared() > 1e-4) {
            pos.x += knockVel.x * dt;
            pos.z += knockVel.z * dt;
            double damp = Math.exp(-2.15 * dt);
            knockVel.mul(damp);
            if (knockVel.lengthSquared() < 1e-4) knockVel.zero();
            moved = true;
        }
        return moved;
    }

    public void applyRecoil(Vector3d pushBack, double strength) {
        double s = KinematicRig.clamp(strength, 0.1, 0.65);
        recoilScale = Math.min(recoilScale, 1.0 - s);
        recoilTimer = Math.max(recoilTimer, 0.22 + 0.28 * s);
        if (pushBack != null && pushBack.lengthSquared() > 1e-6) {
            Vector3d d = new Vector3d(pushBack.x, 0, pushBack.z);
            if (d.lengthSquared() > 1e-6) {
                d.normalize().mul(0.18 * s);
                knockPush.x += d.x;
                knockPush.z += d.z;
            }
        }
    }

    public double recoilDtFactor(double dt) {
        if (recoilTimer <= 0) {
            recoilScale = 1.0;
            return 1.0;
        }
        recoilTimer = Math.max(0, recoilTimer - dt);
        if (recoilTimer <= 0) {
            recoilScale = 1.0;
            return 1.0;
        }
        recoilScale = Math.min(1.0, recoilScale + dt * 1.4);
        return recoilScale;
    }

    public BiConsumer<Limb, Double> onFootLanded = (l, hard) -> {};
    public BooleanSupplier crush = () -> false;
    public Clear clear = (x, z, r, low) -> false;

    public interface Clear {
        boolean at(double x, double z, double r, double low);
    }

    public Runnable onFell = () -> {};
    public Runnable onBumped = () -> {};
    public BiConsumer<Double, Vector3d> onGroundImpact = (drop, at) -> {};

    public boolean heavyCrusher() {
        String c = shape.cls;
        return c != null && (c.equals("titan") || c.equals("colossus") || c.equals("primordial"));
    }

    public boolean structureCrusher() {
        return heavyCrusher() || ("brute".equals(shape.cls) && scale >= 0.72);
    }

    public Runnable onSlapImpact = () -> {};

    public interface Shows {
        void at(String kind, Vector3d at, double size);
    }

    public double armorMultiplier(Vector3d at, boolean trunk) {
        return 1;
    }

    public double weaponDamageMultiplier(String weapon, String block) {
        return 1;
    }

    public boolean feelsFire() {
        return false;
    }

    public void onPartStruck(
            TitanPart p,
            org.joml.Vector3i at,
            String block,
            String weapon,
            boolean broke,
            @Nullable
                    com.hypixel.hytale.component.Ref<
                                    com.hypixel.hytale.server.core.universe.world.storage
                                            .EntityStore>
                            by) {}

    @Nullable
    public String[] loot() {
        return null;
    }

    public Shows shows = (kind, at, size) -> {};

    public boolean canSubmerge() {
        return false;
    }

    public BooleanSupplier isHomed = () -> false;

    public double soil(Vector3d at) {
        return Double.NaN;
    }

    public boolean occupiesBlock(double x, double y, double z) {
        return false;
    }

    public BurrowController.Digs digs = BurrowController.NONE;

    public interface Water {
        double floor(double x, double z, double near);

        double surface(double x, double z, double near);

        default boolean soft(double x, double z, double y) {
            return true;
        }
    }

    @Nullable public Water water;

    public interface Sky {
        void column(int x, int z, int from, int to, double[] out);

        boolean night();

        @Nullable
        Vector3d light();
    }

    @Nullable public Sky sky;

    public interface Rock {
        default boolean canPushTree() {
            return true;
        }

        int at(int x, int y, int z);

        default void push(int x, int y, int z, double dx, double dz) {}

        default boolean obstacle(int x, int y, int z) {
            return at(x, y, z) == 1;
        }

        default boolean wet(int x, int y, int z) {
            return false;
        }

        default boolean hot(int x, int y, int z) {
            return wet(x, y, z);
        }
    }

    @Nullable public Rock rock;

    TitanBody(TitanShape g, Function<String, Bone> bone, String eyes) {
        shape = g;
        scale = g.scale;
        reflex = new ImpactReflexController(scale);
        root = bone.apply(g.parts.get(0).name);
        head = bone.apply(eyes);
    }

    abstract void tick(double dt, Ground world);

    public void stops() {
        halt();
    }

    public final void go(double x, double y, double z, double keep, double extra) {
        wish = null;
        round = false;
        if (ban != null && !ban.none()) {
            double d = Math.hypot(x - centre().x, z - centre().z);
            if (d > keep + (moving ? 0 : extra)) {
                double[] w =
                        steers()
                                ? ban.edge(centre().x, centre().z, x, z, ban.round)
                                : ban.way(centre().x, centre().z, x, z);
                if (!steers()) {
                    wish = new double[] {x, y, z, keep, extra};
                    wishNext = 0.25;
                }
                if (w != null) {
                    round = true;
                    makesFor(w[0], beside(w[0], y, w[1]), w[1], 0, 0);
                    return;
                }
            }
        }
        makesFor(x, y, z, keep, extra);
    }

    void makesFor(double x, double y, double z, double keep, double extra) {
        goal.set(x, y, z);
        hasGoal = true;
        stopAt = keep;
        slack = extra;
    }

    Vector3d outside(Vector3d p) {
        if (open(p.x, p.z)) return p;
        double[] o = ban.out(p.x, p.z, steers() ? ban.round + 1 : 1);
        return new Vector3d(o[0], p.y, o[1]);
    }

    public void stays() {
        halt();
    }

    public double nearly() {
        return 8 * scale + 4;
    }

    public boolean going() {
        return hasGoal;
    }

    void nears(Vector3d a) {
        go(a.x, usual(a.y), a.z, 0, 0);
    }

    public void leavesFor(Vector3d p) {
        go(p.x, usual(p.y), p.z, 0, 0);
    }

    public void turnsTo(Vector3d a) {
        faceWithin = 14;
        sprint = false;
        go(a.x, a.y, a.z, Math.hypot(a.x - centre().x, a.z - centre().z) + 8 * scale, 0);
    }

    void warnsFrom(Vector3d a) {}

    public void eases() {}

    public boolean open(double x, double z) {
        return ban == null || ban.none() || ban.far(x, z) >= (steers() ? ban.round : 0);
    }

    double beside(double x, double y, double z) {
        return y;
    }

    public boolean steers() {
        return false;
    }

    @Nullable public BaseProtectionRules.Ban ban;
    @Nullable private double[] wish;
    private boolean round, ticks;
    private double wishNext;

    public final void moves(double dt, Ground world) {
        ticks = true;
        try {
            tick(dt, world);
        } finally {
            ticks = false;
        }
        if (wish == null) return;
        if (ban == null || !hasGoal && !round) {
            wish = null;
            round = false;
            return;
        }
        double x = centre().x, z = centre().z;
        boolean there = round && !hasGoal;
        if (there ? Math.hypot(goal.x - x, goal.z - z) > 12 * scale + 4 : (wishNext -= dt) > 0) {
            if (there) {
                wish = null;
                round = false;
            }
            return;
        }
        wishNext = 0.25;
        double[] w = ban.way(x, z, wish[0], wish[2]);
        boolean fast = sprint;
        if (w == null) {
            if (round) {
                round = false;
                double[] a = wish;
                makesFor(a[0], a[1], a[2], a[3], a[4]);
                sprint = fast;
            }
        } else if (there && Math.hypot(w[0] - x, w[1] - z) < 4 * scale + 3) {
            wish = null;
            round = false;
        } else if (!round || there || Math.hypot(w[0] - goal.x, w[1] - goal.z) > 2) {
            round = true;
            makesFor(w[0], beside(w[0], wish[1], w[1]), w[1], 0, 0);
            sprint = fast;
        }
    }

    public double usual(double y) {
        return y;
    }

    public boolean minded() {
        return true;
    }

    public boolean mild() {
        return false;
    }

    public boolean fights() {
        return true;
    }

    public double sees() {
        return Double.NaN;
    }

    public boolean aloft() {
        return false;
    }

    public boolean hollow() {
        return false;
    }

    public String mood(TitanMind.Want w) {
        return w.word;
    }

    public String idles() {
        return "has stood about";
    }

    public double farsighted() {
        return 1;
    }

    public void caught(Vector3d at, double seconds) {}

    public String lurking() {
        return "ambush";
    }

    public boolean asleep() {
        return false;
    }

    public boolean sleeping() {
        return false;
    }

    public void stirs(double more) {}

    public void rouse(@Nullable Vector3d at) {}

    public double bears(Vector3d at) {
        return 0;
    }

    public boolean wakesNear() {
        return true;
    }

    @Nullable
    public String wakesAt(Vector3d at, boolean on) {
        return null;
    }

    @Nullable
    public Vector3d erupts() {
        return null;
    }

    public void touched(Vector3d at) {}

    public boolean feels(Vector3d at) {
        return false;
    }

    public boolean wakesAt(Vector3d at) {
        return false;
    }

    public void bedded(boolean first) {}

    public boolean heartShut() {
        return false;
    }

    public void atOnce() {}

    public boolean listens() {
        return false;
    }

    public double hears() {
        return 1;
    }

    public double effort() {
        return speed() / (6 * Math.sqrt(scale));
    }

    public double off(Vector3d at) {
        return Math.hypot(at.x - centre().x, at.z - centre().z);
    }

    public boolean hunts() {
        return false;
    }

    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        return false;
    }

    public int rider(MoveLibrary.Move m) {
        return (int) m.with("rider", 0);
    }

    public double suits(MoveLibrary.Move m, Vector3d at) {
        return 1;
    }

    public double patience(MoveLibrary.Move m) {
        return 14;
    }

    public boolean hidden() {
        return false;
    }

    public double surface() {
        return Double.NaN;
    }

    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new TitanBehavior(mind, this, around, seed);
    }

    public void halt() {
        hasGoal = false;
        moving = false;
        sprint = false;
        if (!ticks) {
            wish = null;
            round = false;
        }
    }

    public void plant() {}

    public abstract boolean ready();

    public String notReady() {
        return stance();
    }

    public void recover(boolean again) {
        if (again) started = false;
    }

    public abstract boolean standing();

    public double follows() {
        return 25;
    }

    public double followSlack() {
        return 5;
    }

    public boolean dies() {
        return false;
    }

    public boolean dead() {
        return true;
    }

    public boolean floatsDead() {
        return false;
    }

    @Nullable
    public String mortal() {
        return null;
    }

    public abstract double yaw();

    public boolean parks() {
        return sleeping() && !shape.kind.winds();
    }

    public void unparks() {
        held = true;
        bedded(true);
    }

    public void released() {
        held = false;
    }

    public boolean held;

    public abstract Vector3d centre();

    public abstract Vector3d middle();

    public abstract Vector3d face();

    public abstract Vector3d hips();

    public abstract double groundY();

    public double low(Vector3d at) {
        return groundY();
    }

    @Nullable
    public double[] posed() {
        return null;
    }

    public abstract double speed();

    public abstract double climbs();

    public double straight() {
        return Math.atan2(goal.x - centre().x, goal.z - centre().z);
    }

    public boolean lying() {
        return false;
    }

    public boolean flat() {
        return true;
    }

    public boolean rights() {
        return false;
    }

    public abstract String posture();

    public abstract String stance();

    public abstract String status();

    public record Member(
            String what,
            Bone[] bones,
            @Nullable Limb limb,
            double side,
            boolean carries,
            boolean strikes) {}

    public abstract List<Member> members();

    public abstract List<Limb> limbs();

    public abstract List<Limb> supports();

    public abstract boolean whole();

    public record Fall(boolean bare, boolean flat, String how) {}

    public abstract Fall falls(Member lost);

    public boolean upright() {
        return true;
    }

    public boolean limps() {
        return false;
    }

    public void hurries() {}

    public double reels(Vector3d way, double blocks) {
        return 0;
    }

    @Nullable
    public String cue(String what, Vector3d by) {
        return null;
    }

    public double cueHolds() {
        return 90;
    }

    public String cues() {
        return "";
    }

    public Map<String, MoveLibrary.Move> moves() {
        return MoveLibrary.of(shape.kind);
    }

    @Nullable
    public abstract String cannot(MoveLibrary.Move m);

    public abstract TitanAttack start(MoveLibrary.Move m, Vector3d at);

    public abstract Set<String> madeUp();

    public void lies(double seconds) {}

    public abstract List<ImprovisedAttacks.Plan> plans(
            Vector3d target, boolean rider, Ground world, Random rng);

    public List<ImprovisedAttacks.Slap> slaps(Vector3d spot, @Nullable String part, Random rng) {
        return List.of();
    }

    public abstract TitanAttack start(ImprovisedAttacks.Plan p, Vector3d at);

    public List<ImprovisedAttacks.Plan> air(String what, Vector3d at, java.util.Random rng) {
        return List.of();
    }

    @Nullable
    public ImprovisedAttacks.Plan dive(java.util.Random rng) {
        return null;
    }

    public abstract double comes();
}
