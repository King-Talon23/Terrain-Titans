package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.BipedalWalker;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.MoveLibrary.Key;
import com.kingtalon23.titans.combat.MoveLibrary.Move;
import com.kingtalon23.titans.combat.MoveLibrary.Space;
import com.kingtalon23.titans.physics.RubbleBodySimulator;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;

public final class KeyframedAttack extends TitanAttack {
    final BipedalWalker w;
    final Limb limb, spare;
    final double sign, tempo;
    double radius;
    double lean;
    public double pitch, yaw, roll, up, ahead, side, headPitch, headYaw;
    private final double s;
    private final Vector3d startLimb = new Vector3d(), startSpare = new Vector3d();
    private Ground ground;
    private int fired;
    double grip, gripDown;
    private boolean both;
    private double fade = 1;
    private boolean aborted;
    double takes;
    private double since, gone, azimuth;
    private final Vector3d ready = new Vector3d(),
            leave = new Vector3d(),
            left = new Vector3d(),
            held = new Vector3d(),
            heldSpare = new Vector3d();
    private final Quaterniond readyRot = new Quaterniond();
    final boolean stump;
    int dir;
    boolean body;
    private final double len;
    private final Vector3d home = new Vector3d(), along = new Vector3d(0, 0, 1);
    private final Quaterniond homeRot = new Quaterniond();
    private final double[] lane = new double[73];

    public KeyframedAttack(Move move, BipedalWalker w, boolean left, Vector3d at) {
        super(move);
        this.w = w;
        s = w.scale;
        limb = left ? w.armL : w.armR;
        spare = left ? w.armR : w.armL;
        sign = left ? 1 : -1;
        tempo = Math.pow(s, 0.26);
        stump = false;
        len = limb.len;
        target.set(at);
        if (toss != null) {
            size = KinematicRig.clamp(toss.radius * s, 3.6, MoveLibrary.rule("slab", "most", 15));
            grip = 0.86 * size;
            gripDown = 0.36 * size;
            both = toss.two && spare.alive() && !spare.support;
        }
        take(limb, move.arm, startLimb);
        take(spare, move.other, startSpare);
        w.action = this;
    }

    KeyframedAttack(
            Move move, BipedalWalker w, Limb limb, boolean stump, Vector3d at, Ground probe) {
        super(move);
        air = move.name.equals("swat") || move.name.equals("shield");
        this.w = w;
        s = w.scale;
        this.limb = limb;
        this.stump = stump;
        spare = limb == w.armL ? w.armR : w.armL;
        sign = limb.upper.offset.x > 0 ? 1 : -1;
        tempo = Math.sqrt(s);
        len = stump ? limb.l1 : limb.len;
        target.set(at);
        if (probe != null) {
            ground = probe;
            aim();
            return;
        }
        if (!move.arm.isEmpty()) {
            if (stump) {
                limb.upper.follow();
                limb.upper.rot.transform(limb.a, limb.at).add(limb.upper.pos);
                startLimb.set(
                        w.root.rot.transformInverse(new Vector3d(limb.at).sub(limb.upper.pos)));
                limb.busy = true;
            } else if (limb.alive()) {
                if (limb.support && !limb.swinging && !limb.loose) {
                    home.set(limb.at);
                    homeRot.set(limb.footRot);
                }
                begin(limb, startLimb);
                if (home.lengthSquared() == 0) {
                    home.set(limb.at);
                    homeRot.set(limb.footRot);
                }
            }
        }
        if (!move.other.isEmpty() && spare.alive() && spare != limb) begin(spare, startSpare);
        if (limb.end != null && !w.lying()) w.carry(limb, 0.5 * tempo);
        w.action = this;
    }

    private void begin(Limb l, Vector3d start) {
        l.capture();
        start.set(w.root.rot.transformInverse(new Vector3d(l.at).sub(l.upper.pos)));
        l.busy = true;
    }

    private void take(Limb l, List<Key> keys, Vector3d start) {
        if (keys.isEmpty() || !l.alive() || l.support) return;
        l.capture();
        start.set(w.root.rot.transformInverse(new Vector3d(l.at).sub(l.upper.pos)));
        l.busy = true;
    }

    @Override
    public void abort() {
        if (aborted) return;
        aborted = true;
        free(limb);
        free(spare);
    }

    private void drop(Limb l) {
        if (l.busy && l.end == null && l.support) l.loose = true;
        l.busy = false;
    }

    private void free(Limb l) {
        if (l.busy && l.support && l.alive() && (aborted || l.at.distance(home) > 0.3))
            l.groundRef = BipedalWalker.RECHECK;
        else if (l.busy && l.support && l.alive()) {
            l.at.set(home);
            l.footRot.set(homeRot);
        }
        l.busy = false;
        if (l.end != null && !w.lying()) w.carry(null, 0.8 * tempo);
    }

    @Override
    public boolean aborted() {
        return aborted;
    }

    @Override
    public boolean striking() {
        return !aborted && move.hold < 9
                ? w.rolls() > 1.2 * Math.sqrt(s)
                : !aborted && t >= move.hitFrom && t <= move.hitTo;
    }

    private void finish() {
        done = true;
        free(limb);
        free(spare);
        pitch = yaw = roll = up = ahead = side = headPitch = headYaw = 0;
        w.action = null;
    }

    @Override
    void handoff() {
        finish();
    }

    public void tick(double dt, Ground world) {
        ground = world;
        if (aborted) {
            fade -= dt / (0.9 * tempo);
            if (fade <= 0) {
                finish();
                return;
            }
        } else {
            if (toss != null && t >= toss.cock) wind(dt);
            else
                t =
                        Math.min(
                                t + dt / tempo,
                                Math.max(t, Math.min(waitAt, toss == null ? 9e9 : toss.cock)));
            if (w.rolling() && !w.rollsOut()) t = Math.min(t, Math.max(move.hold, t - dt / tempo));
            if (!locked || self != null) aim();
            if (t >= move.lock) locked = true;
            while (fired < move.events.size() && move.events.get(fired).t() <= t)
                did(move.events.get(fired++).what());
            if (t >= move.end) {
                finish();
                return;
            }
        }
        double[] b = posture(sample(move.body, move.warp(t)), lean);
        if (toss != null && !planned) {
            double
                    z =
                            KinematicRig.wrap(
                                    Math.atan2(target.x - w.centre().x, target.z - w.centre().z)
                                            - w.yaw()),
                    most = Math.toRadians(60) * dt;
            azimuth += KinematicRig.clamp(KinematicRig.clamp(z, -0.6, 0.6) - azimuth, -most, most);
        }
        double f = KinematicRig.ease(fade), rad = Math.PI / 180;
        pitch = f * b[0] * rad;
        yaw = f * (b[1] * rad + twist(t));
        roll = f * b[2] * rad;
        up = f * b[3];
        ahead = f * b[4];
        side = f * b[5];
        headPitch = f * b[7];
        headYaw = f * b[8];
    }

    private double twist(double t) {
        return toss == null
                ? 0
                : azimuth
                        * KinematicRig.ease((t - toss.cock + 0.6) / 0.6)
                        * (1 - KinematicRig.ease((t - toss.go - 0.5) / (move.end - toss.go - 0.5)));
    }

    private void wind(double dt) {
        if (!planned) {
            plan(dt);
            planned = true;
        }
        since += dt;
        t =
                since < takes
                        ? KinematicRig.lerp(toss.cock, toss.go, since / takes)
                        : toss.go + (since - takes) / tempo;
        if (!released && since >= takes + 1.99 * dt) {
            gone = since - dt;
            left.set(leave).fma(gone - takes, launch);
            released = true;
            event.accept("release");
        }
    }

    private void plan(double dt) {
        carry();
        ready.set(load);
        readyRot.set(loadRot);
        held.set(side(sign));
        heldSpare.set(side(-sign));
        double[] b = posture(sample(move.body, toss.go), lean),
                at = move.load.get(move.load.size() - 1).v();
        b[1] += Math.toDegrees(azimuth);
        Vector3d arm = shoulder(limb, b),
                other = shoulder(spare, b),
                from = both ? new Vector3d(arm).add(other).mul(0.5) : arm;
        leave.set(turned(b).transform(new Vector3d(at[0] * sign, at[1], at[2]).mul(limb.len)))
                .add(from);
        landing.set(target).add(0, 0.35 * size, 0);
        Vector3d c = w.centre(), way = new Vector3d(landing.x - c.x, 0, landing.z - c.z);
        double out = way.length(),
                clear = (both ? 15 : 12.5) * s + size,
                least = clear + toss.gap * s;
        if (out < 1e-3) way.set(Math.sin(w.yaw()), 0, Math.cos(w.yaw()));
        else way.normalize();
        if (out < least) {
            landing.x = c.x + way.x * least;
            landing.z = c.z + way.z * least;
            out = least;
        }
        double ahead1 = (leave.x - c.x) * way.x + (leave.z - c.z) * way.z,
                most1 = Math.max(clear, out - toss.gap * s);
        if (ahead1 > most1) leave.fma(most1 - ahead1, way);
        double slow = toss.slow * Math.sqrt(s),
                g = toss.gravity,
                fast = toss.fast * Math.sqrt(s),
                low = Math.toRadians(toss.low),
                high = Math.toRadians(toss.high),
                want = KinematicRig.lerp(low, high, steep);
        shortOf = false;
        for (int n = 0; n < 4; n++) {
            Vector3d v = null, weak = null;
            for (int i = 0; i <= 24 && v == null; i++)
                for (int e = -1; e <= 1; e += 2) {
                    double a = want + e * i * (high - low) / 24;
                    if (a < low - 1e-6 || a > high + 1e-6) continue;
                    Vector3d q = RubbleBodySimulator.launch(leave, landing, g, a);
                    if (q == null || q.length() > fast) continue;
                    if (q.length() >= slow) {
                        v = q;
                        break;
                    }
                    if (weak == null || q.length() > weak.length()) weak = q;
                }
            if (v == null) v = weak;
            for (double a = high; v == null && a < Math.toRadians(toss.raise); ) {
                a += Math.toRadians(1);
                Vector3d q = RubbleBodySimulator.launch(leave, landing, g, a);
                if (q != null && q.length() <= fast) v = q;
            }
            if (v == null) {
                double d = Math.max(1e-6, Math.hypot(landing.x - leave.x, landing.z - leave.z)),
                        a = Math.toRadians(toss.raise);
                Vector3d q = RubbleBodySimulator.launch(leave, landing, g, a);
                if (q == null) a = Math.max(low, Math.min(a, Math.atan2(landing.y - leave.y, d)));
                v =
                        new Vector3d(
                                        (landing.x - leave.x) / d * Math.cos(a),
                                        Math.sin(a),
                                        (landing.z - leave.z) / d * Math.cos(a))
                                .mul(fast);
                shortOf = q != null;
            }
            launch.set(v);
            double off = 0;
            for (int i = 0; i < 6; i++)
                for (int h = 0; h < (both ? 2 : 1); h++) {
                    Vector3d from1 = h == 0 ? arm : other,
                            hand =
                                    new Vector3d(leave)
                                            .add(h == 0 ? held : heldSpare)
                                            .fma(2.5 * dt, launch);
                    double over = hand.distance(from1) - 0.94 * limb.len;
                    if (over > 0) {
                        leave.fma(over / hand.distance(from1), new Vector3d(from1).sub(hand));
                        off = Math.max(off, over);
                    }
                }
            if (off < 0.05) break;
        }
        takes = KinematicRig.clamp(2 * ready.distance(leave) / launch.length(), 0.2, 0.95 * tempo);
        takes = Math.max(4, Math.round(takes / dt)) * dt;
        fly =
                RubbleBodySimulator.during(
                        launch, Math.hypot(landing.x - leave.x, landing.z - leave.z));
        spin.set(toss.flatSpin ? new Vector3d(0, sign, 0) : new Vector3d(launch.z, 0, -launch.x));
        if (spin.lengthSquared() > 1e-6)
            spin.normalize(KinematicRig.clamp(turns / Math.max(0.5, fly), 0.1, 2.6));
        if (!toss.flatSpin) spin.rotateY(skew);
    }

    private void did(String what) {
        switch (what) {
            case "roll" -> w.roll(dir, target, false);
            case "rock" -> w.roll(dir, null, true);
            case "fall" -> {
                w.fall(ImprovisedAttacks.limit("downSeconds", 8) * tempo);
                drop(limb);
                drop(spare);
            }
            case "hands" -> {
                drop(limb);
                drop(spare);
            }
            default -> {}
        }
        event.accept(what);
    }

    private double[] posture(double[] k, double lean) {
        double l = k[6] * lean;
        return new double[] {
            k[0] + l * move.leanPitch,
            sign * (k[1] + l * move.leanYaw),
            sign * k[2],
            k[3] * s - l * move.leanDrop * w.restHeight,
            k[4] * s + l * move.leanAhead * w.legLen,
            sign * k[5] * s,
            l,
            k[7],
            sign * k[8]
        };
    }

    private Vector3d shoulderThen() {
        Vector3d at = new Vector3d(limb.upper.pos).sub(w.root.pos);
        if (move.strikeTo < 9) {
            double[] b = posture(sample(move.body, move.warp(move.strikeTo)), lean);
            at.rotateAxis(Math.toRadians(b[0]) - pitch, Math.cos(w.yaw()), 0, -Math.sin(w.yaw()))
                    .rotateY(Math.toRadians(b[1]) - yaw);
        }
        return at.add(w.root.pos);
    }

    private boolean first = true;
    private double slid;

    private void onLimb(Vector3d p) {
        Vector3d axis = new Vector3d(),
                end =
                        on.alive()
                                ? on.joint()
                                : on.upper.rot.transform(new Vector3d(on.a)).add(on.upper.pos),
                from = limb.upper.pos;
        double r = KinematicRig.clamp(ImprovisedAttacks.axis(on, p, axis), 3 * s, 8 * s);
        if (on == spare && on.busy) {
            Vector3d a = on.lower.pos, b = on.joint(), d = new Vector3d(b).sub(a);
            axis.set(a)
                    .fma(
                            KinematicRig.clamp(
                                    new Vector3d(p).sub(a).dot(d)
                                            / Math.max(1e-9, d.lengthSquared()),
                                    0.25,
                                    0.9),
                            d);
            p = new Vector3d(p).sub(a).dot(d) < 0.25 * d.lengthSquared() ? new Vector3d(axis) : p;
        }
        Vector3d out = new Vector3d(p).sub(axis), along1 = new Vector3d(end).sub(axis);
        Vector3d hips = w.root.rot.transform(new Vector3d(w.pelvis)).add(w.root.pos),
                neck = w.neck();
        Vector3d at = new Vector3d(axis);
        double want = 0;
        while (want < 1
                && (at.distance(from) > 0.93 * len
                        || on.end == null && CombatMoveSelector.toSegment(at, hips, neck) < 12 * s))
            ImprovisedAttacks.axis(on, new Vector3d(p).sub(out).fma(want += 0.05, along1), at);
        slid = first ? want : slid + KinematicRig.clamp(want - slid, -0.03, 0.03);
        if (slid > 0) ImprovisedAttacks.axis(on, new Vector3d(p).sub(out).fma(slid, along1), axis);
        Vector3d bone = new Vector3d(end).sub(on.upper.pos),
                way =
                        new Vector3d(from)
                                .fma(0.5 * len, w.root.rot.transform(new Vector3d(0, 0, 1)))
                                .sub(axis);
        if (bone.lengthSquared() > 1e-6) {
            bone.normalize();
            way.fma(-way.dot(bone), bone);
        }
        if (way.lengthSquared() < 1e-6) way.set(w.root.rot.transform(new Vector3d(0, 0, 1)));
        way.normalize();
        if (out.lengthSquared() > 1e-6 && out.normalize().dot(way) > 0.2) way.set(out);
        if (first) outward.set(way);
        else if (outward.lerp(way, 0.2).lengthSquared() < 1e-6) outward.set(way);
        outward.normalize();
        first = false;
        strike.set(axis).fma(r, outward);
    }

    private void aim() {
        if (self != null) {
            Vector3d p = self.get();
            if (p != null && on == null) strike.set(p);
            if (p != null && on != null) onLimb(p);
            along.set(strike.x - limb.upper.pos.x, 0, strike.z - limb.upper.pos.z);
            if (along.lengthSquared() > 1e-4) along.normalize();
            else along.set(Math.sin(w.yaw()), 0, Math.cos(w.yaw()));
            return;
        }
        if (air) {
            Vector3d from = shoulderThen(),
                    d = new Vector3d(target).sub(from),
                    flat = new Vector3d(d.x, 0, d.z);
            Vector3d in = w.root.rot.transformInverse(new Vector3d(d));
            if (strike.lengthSquared() > 0
                    && (in.x * sign < -0.6 * d.length() || in.z < -0.3 * d.length())) {
                locked = true;
                return;
            }
            if (move.name.equals("shield")) {
                Vector3d chest = new Vector3d(w.middle()).lerp(w.face(), 0.35),
                        to = new Vector3d(target).sub(chest);
                double gap = to.length();
                d.set(chest)
                        .fma(
                                Math.min(TitanMind.n("air", "palm", 16) * s, 0.7 * gap)
                                        / Math.max(1e-3, gap),
                                to)
                        .sub(from);
                flat.set(to.x, 0, to.z);
            }
            double far = d.length(), most = 0.97 * len;
            if (flat.lengthSquared() > 1e-4) along.set(flat).normalize();
            if (far > most) d.mul(most / far);
            strike.set(from).add(d);
            strike.y = Math.max(strike.y, w.groundY() + 2 * s);
            return;
        }
        Vector3d c = w.centre();
        if (move.made) {
            Vector3d j = limb.upper.pos, d = new Vector3d(target).sub(j);
            d.y = 0;
            if (d.lengthSquared() > 1e-4) along.set(d).normalize();
        }
        if (move.made && w.lying()) {
            Vector3d j = limb.upper.pos;
            double d = Math.hypot(target.x - j.x, target.z - j.z);
            for (int n = 0; n < 6; n++) {
                strike.set(j.x + along.x * d, 0, j.z + along.z * d);
                strike.y = top(strike.x, strike.z);
                double up = strike.y + (limb.end != null ? -limb.soleY : 0) - j.y,
                        r = 0.93 * len,
                        most = Math.abs(up) >= r ? 0 : Math.sqrt(r * r - up * up);
                if (d <= most + 1e-6) break;
                d = most;
            }
            return;
        }
        Vector3d to = gripAt != null ? gripAt : target;
        double d = Math.hypot(to.x - c.x, to.z - c.z),
                a = d < 1e-3 ? 0 : KinematicRig.wrap(Math.atan2(to.x - c.x, to.z - c.z) - w.yaw()),
                lim = Math.toRadians(move.angle);
        a = KinematicRig.clamp(a, -lim, lim);
        radius =
                gripAt != null
                        ? d
                        : move.radius > 0
                                ? move.radius * s
                                : KinematicRig.clamp(d, move.near * s, move.far * s);
        if (move.arm.stream().anyMatch(k -> k.space() == Space.ARC)
                || move.other.stream().anyMatch(k -> k.space() == Space.ARC))
            for (int i = 0; i < lane.length; i++) {
                double q = Math.toRadians(i * 5 - 180);
                lane[i] =
                        top(
                                c.x + Math.sin(w.yaw() + q) * radius,
                                c.z + Math.cos(w.yaw() + q) * radius);
            }
        strike.set(c.x + Math.sin(w.yaw() + a) * radius, 0, c.z + Math.cos(w.yaw() + a) * radius);
        for (int n = 0; n < 12; n++) {
            strike.y = top(strike.x, strike.z);
            lean = 0;
            missed = 0;
            double worst = need(1);
            if (worst <= 0) {
                double lo = 0, hi = 1;
                for (int i = 0; i < 12; i++) {
                    double m = (lo + hi) / 2;
                    if (need(m) <= 0) hi = m;
                    else lo = m;
                }
                lean = hi;
                return;
            }
            lean = 1;
            if (move.arm.stream()
                    .noneMatch(k ->
                            k.space() == Space.TARGET
                                    || k.space() == Space.GRIP
                                    || k.space() == Space.THROUGH)) return;
            if (gripAt != null) break;
            double out = Math.hypot(strike.x - c.x, strike.z - c.z),
                    near = Math.max(Math.min(out, 11 * s), out - Math.min(worst + 0.3 * s, 5 * s));
            if (!move.load.isEmpty() && !both)
                a = KinematicRig.lerp(a, sign * Math.toRadians(14), 0.3);
            strike.set(c.x + Math.sin(w.yaw() + a) * near, 0, c.z + Math.cos(w.yaw() + a) * near);
        }
        strike.y = top(strike.x, strike.z);
        missed = Math.max(0, need(1));
    }

    double missed;

    private double need(double l) {
        double worst = -1e9;
        for (Key k : move.arm) {
            if (k.space() != Space.TARGET
                    && k.space() != Space.ARC
                    && k.space() != Space.GRIP
                    && k.space() != Space.THROUGH) continue;
            if (k.space() == Space.GRIP && k.t() > move.load.get(0).t()) continue;
            if (k.space() == Space.THROUGH && k.how() == MoveLibrary.STOP) continue;
            Vector3d p =
                    k.space() == Space.TARGET
                            ? spot(k.v())
                            : k.space() == Space.THROUGH
                                    ? through(k.v())
                                    : k.space() == Space.GRIP
                                            ? lift(strike).add(side(sign))
                                            : arc(k.v(), sign);
            worst =
                    Math.max(
                            worst,
                            p.distance(shoulder(posture(sample(move.body, k.t()), l)))
                                    - 0.93 * len);
        }
        return worst;
    }

    private Vector3d shoulder(double[] b) {
        return shoulder(limb, b);
    }

    private Quaterniond turned(double[] b) {
        double rad = Math.PI / 180;
        return new Quaterniond()
                .rotateY(w.yaw() + b[1] * rad)
                .rotateX(b[0] * rad + (move.made ? w.tilt() : 0))
                .rotateZ(b[2] * rad);
    }

    private Vector3d shoulder(Limb limb, double[] b) {
        double y = w.yaw();
        Quaterniond q = turned(b);
        Vector3d c = w.centre();
        return q.transform(new Vector3d(limb.upper.offset).sub(w.pelvis))
                .add(
                        c.x + b[5] * Math.cos(y) + b[4] * Math.sin(y),
                        w.hipHeight() + b[3],
                        c.z - b[5] * Math.sin(y) + b[4] * Math.cos(y));
    }

    private double top(double x, double z) {
        double g = w.groundY(), hi = -1e9;
        for (double[] o : new double[][] {{0, 0}, {1.5, 0}, {-1.5, 0}, {0, 1.5}, {0, -1.5}}) {
            double y = ground.top(x + o[0] * s, z + o[1] * s, g);
            if (!Double.isNaN(y)) hi = Math.max(hi, y);
        }
        return hi < -1e8 ? g : KinematicRig.clamp(hi, g - 8 * s, g + 8 * s);
    }

    private Vector3d spot(double[] v) {
        double y = w.yaw(), x = sign * v[0] * s, z = v[2] * s;
        return new Vector3d(
                strike.x + x * Math.cos(y) + z * Math.sin(y),
                strike.y + v[1] * s,
                strike.z - x * Math.sin(y) + z * Math.cos(y));
    }

    private Vector3d through(double[] v) {
        if (self != null) {
            Vector3d p = new Vector3d(strike).fma(v[1] * s, outward);
            if (v[0] != 0) {
                Vector3d up = w.root.rot.transform(new Vector3d(0, 1, 0)),
                        down = up.fma(-up.dot(outward), outward);
                if (down.lengthSquared() > 0.05) p.fma(v[0] * s, down.normalize());
            }
            return p;
        }
        Vector3d p =
                new Vector3d(
                        strike.x + (along.z * v[0] + along.x * v[2]) * s,
                        strike.y + v[1] * s,
                        strike.z + (-along.x * v[0] + along.z * v[2]) * s);
        if (limb.end != null && !stump) p.y -= limb.soleY;
        return p;
    }

    private Vector3d lift(Vector3d top) {
        return new Vector3d(top.x, top.y - 0.36 * toss.depth * size / toss.radius, top.z);
    }

    private Vector3d side(double sd) {
        if (planned) return new Vector3d(sd == sign ? held : heldSpare);
        Vector3d g = new Vector3d(sd * grip, -gripDown, 0);
        if (!both && !move.load.isEmpty() && limb.upper.pos != null) {
            double up =
                    KinematicRig.ease((load.y - limb.upper.pos.y) / (0.6 * limb.len) + 0.3)
                            * (t > move.load.get(0).t() ? 1 : 0);
            g.lerp(new Vector3d(0, -0.75 * grip, 0), up);
        }
        return new Quaterniond().rotateY(w.yaw()).transform(g);
    }

    private boolean bothArms() {
        return !move.made && move.with("bothArms", 0) > 0;
    }

    private boolean secondArm() {
        return bothArms() && t >= move.with("secondAt", 1.04) && spare.alive();
    }

    private Limb activeLimb() {
        return secondArm() ? spare : limb;
    }

    @Override
    public boolean lost(boolean holds) {
        if (move.made) return !body && !(stump ? limb.upper.alive() : limb.alive());
        return move.usesArm() && (!limb.alive() || bothArms() && !spare.alive())
                || holds && lostHand()
                || !w.legL.alive()
                || !w.legR.alive();
    }

    @Override
    public String with() {
        if (move.made ? body : !move.usesArm()) return "body";
        if (bothArms()) return "both arms";
        for (TitanBody.Member m : w.members())
            if (m.limb() == limb) return m.what() + (stump ? " stump" : "");
        return "?";
    }

    @Override
    boolean grips() {
        return !move.made && move.with("grips", 0) > 0 && !aborted;
    }

    @Override
    boolean holds() {
        return grips() && t < move.with("drops", 9e9);
    }

    @Override
    public boolean uses(String part) {
        if (part.equals(limb.upper.name)
                || part.equals(limb.lower.name)
                || limb.end != null && part.equals(limb.end.name)) return true;
        return bothArms()
                && spare != null
                && (part.equals(spare.upper.name)
                        || part.equals(spare.lower.name)
                        || spare.end != null && part.equals(spare.end.name));
    }

    @Override
    double left() {
        return move.strikeTo > 9 ? 0.3 : Math.max(0, move.strikeTo - t) * tempo;
    }

    @Override
    public double reach(Vector3d p) {
        if (!move.made) {
            if (!move.usesArm()) return 1e9;
            double d = CombatMoveSelector.toSegment(p, limb.lower.pos, limb.at);
            if (bothArms() && spare != null && spare.alive())
                d = Math.min(d, CombatMoveSelector.toSegment(p, spare.lower.pos, spare.at));
            return d;
        }
        if (air)
            return CombatMoveSelector.toSegment(
                    p, new Vector3d(limb.lower.pos).lerp(limb.at, 0.7), limb.at);
        if (!body)
            return CombatMoveSelector.toSegment(
                    p, stump ? limb.upper.pos : limb.lower.pos, limb.at);
        if (move.name.equals("headbutt")) return p.distance(w.face()) - 3.5 * s;
        if (!ploughs()) return 1e9;
        Vector3d a = w.hips(), b = w.face();
        double r = MoveLibrary.rule("improvised", "bodyRadius", 10) * s,
                flat =
                        CombatMoveSelector.toSegment(
                                new Vector3d(p.x, 0, p.z),
                                new Vector3d(a.x, 0, a.z),
                                new Vector3d(b.x, 0, b.z)),
                over = Math.max(0, p.y - Math.max(a.y, b.y) - 0.6 * r);
        return Math.min(CombatMoveSelector.toSegment(p, a, b), Math.hypot(flat + 0.5 * s, over))
                - r
                + MoveLibrary.rule("hit", "armRadius", 4.5) * s;
    }

    @Override
    public Vector3d tip() {
        return activeLimb().at;
    }

    @Override
    Vector3d lands() {
        return body && move.name.equals("headbutt")
                ? new Vector3d(w.face().x, w.groundY(), w.face().z)
                : strike;
    }

    @Override
    Vector3d way() {
        if (self != null) return new Vector3d(outward).mul(1, 0, 1);
        if (move.made) return null;
        Limb cur = activeLimb();
        double sd = cur == spare ? -sign : sign;
        Vector3d v = new Vector3d(cur.at).sub(w.centre().x, 0, w.centre().z);
        v.y = 0;
        return (move.name.equals("sweep") || move.name.equals("sweep2"))
                ? v.set(-sd * v.z, 0, sd * v.x)
                : v;
    }

    @Override
    public Vector3d from() {
        return body ? w.middle() : w.centre();
    }

    @Override
    boolean shakes() {
        return move.name.equals("shake")
                || body && !move.name.equals("headbutt") && !move.name.equals("drop");
    }

    @Override
    public boolean ploughs() {
        return body && !move.name.equals("headbutt") && !move.name.equals("buck");
    }

    @Override
    public boolean gouges() {
        return move.name.equals("sweep") || move.name.equals("sweep2");
    }

    @Override
    Vector3d hands() {
        Vector3d v = new Vector3d(limb.at);
        return toss.two ? v.add(spare.at).mul(0.5) : v;
    }

    boolean lostHand() {
        return both && !spare.alive();
    }

    @Override
    boolean carrying() {
        return !aborted && !move.load.isEmpty() && t >= move.load.get(0).t() && !released;
    }

    @Override
    void carry() {
        if (planned) {
            double h = takes, x = Math.min(since, h), u = x / h, uu = u * u, uuu = uu * u;
            double sp = spin.length();
            if (sp > 1e-6)
                loadRot.set(new Quaterniond())
                        .rotateAxis(
                                sp
                                        * (h * uu / 2
                                                + Math.max(
                                                        0,
                                                        Math.min(since, released ? gone : 9e9)
                                                                - h)),
                                new Vector3d(spin).div(sp))
                        .mul(readyRot);
            else loadRot.set(readyRot);
            if (!released)
                load.set(ready)
                        .mul(1 - 3 * uu + 2 * uuu)
                        .fma(3 * uu - 2 * uuu, leave)
                        .fma((uuu - uu) * h, launch)
                        .fma(Math.max(0, since - h), launch);
            else {
                double v = launch.length(), far = 0.3 * limb.len;
                load.set(left).fma(far / v * (1 - Math.exp(-(since - gone) * v / far)), launch);
            }
            return;
        }
        List<Key> keys = move.load;
        double time = move.warp(t);
        Vector3d mid =
                both
                        ? new Vector3d(w.armL.upper.offset).add(w.armR.upper.offset).mul(0.5)
                        : new Vector3d(limb.upper.offset);
        w.root.rot.transform(mid).add(w.root.pos);
        double[][] rel = new double[keys.size()][];
        for (int i = 0; i < rel.length; i++) {
            double[] v = keys.get(i).v();
            Vector3d d =
                    i < 2
                            ? lift(strike).sub(mid)
                            : w.root.rot.transform(
                                    new Vector3d(v[0] * sign, v[1], v[2]).mul(limb.len));
            rel[i] = new double[] {d.x, d.y, d.z, d.length(), v[3]};
        }
        int i = 0;
        while (i < keys.size() - 2 && time > keys.get(i + 1).t()) i++;
        double[] v = blend(keys, rel, i, time);
        Vector3d d = new Vector3d(v[0], v[1], v[2]);
        load.set(
                        d.lengthSquared() < 1e-6
                                ? new Vector3d(0, -1, 0).mul(v[3])
                                : d.normalize().mul(v[3]))
                .add(mid);
        loadRot.rotationY(w.yaw() + twist(t)).rotateX(Math.toRadians(v[4]));
    }

    private Vector3d arc(double[] v, double sd) {
        double a = Math.toRadians(sd * v[0]), r = v[1] * radius;
        Vector3d c = w.centre();
        double q = KinematicRig.clamp((Math.toDegrees(KinematicRig.wrap(a)) + 180) / 5, 0, 72),
                sum = 0,
                n = 0;
        for (int i = (int) q - 3; i <= (int) q + 4; i++) {
            double h = -1e9, weight = Math.max(0, 1 - Math.abs(i - q) / 3.5);
            for (int j = -2; j <= 2; j++) h = Math.max(h, lane[Math.floorMod(i + j, 72)]);
            sum += h * weight;
            n += weight;
        }
        return new Vector3d(
                c.x + Math.sin(w.yaw() + a) * r,
                sum / n + v[2] * s,
                c.z + Math.cos(w.yaw() + a) * r);
    }

    public void arm(Limb l, double dt) {
        boolean main = l == limb;
        List<Key> keys = main ? move.arm : move.other;
        double time = move.warp(t), sd = main ? sign : -sign;
        l.upper.follow();
        Vector3d from = new Vector3d(l.upper.pos);
        double len = main ? this.len : l.len;
        int i = 0;
        while (i < keys.size() - 2 && time > keys.get(i + 1).t()) i++;
        Key a = keys.get(i), b = keys.get(Math.min(i + 1, keys.size() - 1));
        double swivel =
                KinematicRig.lerp(
                        elbow(a),
                        elbow(b),
                        b == a ? 0 : KinematicRig.ease((time - a.t()) / (b.t() - a.t())));
        Vector3d p;
        if (!move.load.isEmpty() && time >= move.load.get(0).t() && (main || both)) carry();
        if (a.space() == Space.GRIP && b.space() == Space.GRIP) {
            p = new Vector3d(load).add(side(sd)).sub(from);
            p.mul(Math.min(1, 0.985 * len / p.length())).add(from);
        } else if (a.space() == Space.ARC && b.space() == Space.ARC)
            p = fit(arc(sample(keys, time), sd), from, l);
        else {
            double[][] rel = new double[keys.size()][];
            for (int j = Math.max(0, i - 1); j <= Math.min(keys.size() - 1, i + 2); j++) {
                Vector3d d = place(keys.get(j), l, sd, main).sub(from);
                rel[j] = new double[] {d.x, d.y, d.z, d.length()};
            }
            double[] v = blend(keys, rel, i, time);
            Vector3d d = new Vector3d(v[0], v[1], v[2]);
            if (d.lengthSquared() < 1e-6) d.set(0, -1, 0);
            p = d.normalize().mul(Math.min(v[3], 0.985 * len)).add(from);
        }
        if (move.made) {
            boolean foot = l.end != null && !stump;
            double low = foot ? -l.soleY : stump && main ? 1.5 * s : 0.3 * s,
                    g =
                            w.lying() && (move.hold > 9 || move.name.equals("rock")) || !w.lying()
                                    ? top(p.x, p.z) + low
                                    : -1e9;
            if (p.y < g) {
                p.y = g;
                Vector3d d = new Vector3d(p).sub(from);
                if (d.length() > 0.985 * len) {
                    double h = Math.hypot(d.x, d.z),
                            m = Math.sqrt(Math.max(0, 0.97 * len * len - d.y * d.y));
                    if (h > m) {
                        p.x = from.x + d.x * m / h;
                        p.z = from.z + d.z * m / h;
                    }
                }
            }
            if (stump && main) {
                club(l, p, from);
                return;
            }
            if (foot) {
                double near =
                        KinematicRig.ease(
                                new Vector3d(p).add(0, l.soleY, 0).distance(home) / (6 * s));
                l.footRot
                        .set(homeRot)
                        .slerp(
                                new Quaterniond()
                                        .rotateY(w.yaw())
                                        .rotateX(
                                                Math.toRadians(move.name.equals("kick") ? -12 : 4)),
                                w.lying() ? 1 : near);
                l.at.set(l.footRot.transform(new Vector3d(0, l.soleY, 0))).add(p);
                l.pole = w.lying() ? w.elbow(l) : null;
                l.solve(new Quaterniond().rotateY(w.yaw()), 0, dt);
                l.pole = null;
                return;
            }
            if (w.lying() || move.name.equals("fist") || self != null) {
                l.at.set(p);
                l.pole = elbow(l, main);
                l.solve(new Quaterniond().rotateY(w.yaw()), 0, dt);
                l.pole = null;
                return;
            }
        }
        l.at.set(p);
        l.solve(
                new Quaterniond(w.root.rot).rotateX(-Math.PI / 2 * 0.9),
                sd * Math.toRadians(swivel),
                dt);
    }

    private Vector3d beside;

    private Vector3d elbow(Limb l, boolean main) {
        double sd = Math.signum(l.upper.offset.x);
        if (!move.name.equals("rock") && (w.rolling() || move.hold < 9))
            return w.root.rot.transform(new Vector3d(sd, 0, -0.3));
        if (main && self != null) return w.root.rot.transform(new Vector3d(0.9 * sd, 0.1, -0.6));
        if (self != null) return w.root.rot.transform(new Vector3d(0.9 * sd, -0.25, -0.4));
        if (!main || !move.name.equals("fist")) return w.elbow(l);
        if (beside == null || !locked) {
            Vector3d out = w.root.rot.transform(new Vector3d(sd, 0, 0)),
                    q = new Vector3d(along.z, 0, -along.x);
            double side =
                    q.dot(out)
                            + 0.25 * q.dot(new Vector3d(Math.sin(w.yaw()), 0, Math.cos(w.yaw())));
            if (beside == null) beside = q.mul(side < 0 ? -1 : 1);
            else beside.set(q.dot(beside) < 0 ? q.negate() : q);
        }
        return new Vector3d(beside).add(0, 0.35, 0);
    }

    private void club(Limb l, Vector3d p, Vector3d from) {
        Vector3d d = new Vector3d(p).sub(from);
        if (d.lengthSquared() < 1e-6) return;
        d.normalize();
        Vector3d now = l.upper.rot.transform(new Vector3d(l.a)).normalize();
        double far = now.angle(d), most = Math.toRadians(17) / tempo;
        if (far > most) {
            Vector3d about = new Vector3d(now).cross(d);
            if (about.lengthSquared() < 1e-6)
                about.set(now).cross(w.root.rot.transform(new Vector3d(0, 0, 1)));
            if (about.lengthSquared() > 1e-6) {
                about.normalize();
                d.set(now).rotateAxis(most, about.x, about.y, about.z);
            }
        }
        l.upper
                .local
                .set(l.upper.parent.rot)
                .conjugate()
                .mul(new Quaterniond().rotationTo(now, d).mul(l.upper.rot))
                .normalize();
        l.upper.follow();
        l.at.set(d).mul(l.l1).add(from);
        if (l.lower.alive()) l.lower.follow();
    }

    private static double elbow(Key k) {
        return k.space() == Space.JOINTS ? 0 : k.v()[3];
    }

    private Vector3d place(Key k, Limb l, double sd, boolean main) {
        double[] v = k.v();
        Vector3d from = l.upper.pos;
        return switch (k.space()) {
            case START ->
                    w.root.rot.transform(new Vector3d(main ? startLimb : startSpare)).add(from);
            case REST ->
                    new Quaterniond(w.root.rot)
                            .slerp(new Quaterniond().rotateY(w.yaw()), 0.7)
                            .transform(new Vector3d(l.a).add(l.b).mul(0.985))
                            .add(from);
            case BODY ->
                    w.root.rot.transform(new Vector3d(sd * v[0], v[1], v[2]).mul(l.len)).add(from);
            case TARGET -> spot(v);
            case ARC -> fit(arc(v, sd), from, l);
            case GRIP ->
                    new Vector3d(
                                    k.t() <= move.load.get(0).t()
                                                    || move.warp(t) < move.load.get(0).t()
                                            ? lift(strike)
                                            : load)
                            .add(side(sd));
            case AIM ->
                    new Vector3d(
                                    along.z * sign * v[0] + along.x * v[2],
                                    v[1],
                                    -along.x * sign * v[0] + along.z * v[2])
                            .mul(main ? len : l.len)
                            .add(from);
            case THROUGH -> through(v);
            case HOME ->
                    new Vector3d(home)
                            .add(0, v[1] * s, 0)
                            .add(
                                    l.end != null
                                            ? homeRot.transform(new Vector3d(0, -l.soleY, 0))
                                            : new Vector3d());
            case JOINTS -> {
                double r = Math.PI / 180;
                Quaterniond
                        u = new Quaterniond().rotationZYX(-sd * v[2] * r, -sd * v[1] * r, v[0] * r),
                        f = new Quaterniond().rotationZYX(-sd * v[5] * r, -sd * v[4] * r, v[3] * r);
                yield w.root.rot
                        .transform(u.transform(f.transform(new Vector3d(l.b)).add(l.a)))
                        .add(from);
            }
        };
    }

    private static Vector3d fit(Vector3d p, Vector3d from, Limb l) {
        Vector3d d = p.sub(from);
        double q = d.length() / l.len;
        if (q <= 0.88) return d.add(from);
        double r = (0.88 + 0.09 * Math.tanh((q - 0.88) / 0.09)) * l.len,
                flat = Math.hypot(d.x, d.z);
        Vector3d near = new Vector3d(d).mul(r / d.length());
        if (flat < 1e-6) return near.add(from);
        double y = KinematicRig.clamp(d.y, -0.9 * r, 0.9 * r), k = Math.sqrt(r * r - y * y) / flat;
        return near.lerp(d.set(d.x * k, y, d.z * k), KinematicRig.ease((q - 0.88) / 0.25))
                .add(from);
    }

    static double[] sample(List<Key> keys, double time) {
        double[][] v = new double[keys.size()][];
        for (int i = 0; i < v.length; i++) v[i] = keys.get(i).v();
        int i = 0;
        while (i < keys.size() - 2 && time > keys.get(i + 1).t()) i++;
        return blend(keys, v, i, time);
    }

    private static double[] blend(List<Key> keys, double[][] v, int i, double time) {
        if (time <= keys.get(i).t() || i + 1 >= keys.size()) return v[i].clone();
        Key a = keys.get(i), b = keys.get(i + 1);
        if (time >= b.t()) return v[i + 1].clone();
        double h = b.t() - a.t(),
                u = (time - a.t()) / h,
                e = KinematicRig.ease(u),
                uu = u * u,
                uuu = uu * u;
        double[] o = new double[v[i].length];
        boolean plain = a.how() != MoveLibrary.PASS && b.how() == MoveLibrary.STOP;
        for (int n = 0; n < o.length; n++) {
            double p = v[i][n], q = v[i + 1][n];
            if (plain) {
                o[n] = KinematicRig.lerp(p, q, e);
                continue;
            }
            double m0 =
                    a.how() == MoveLibrary.PASS && i > 0
                            ? (q - v[i - 1][n]) / (b.t() - keys.get(i - 1).t())
                            : 0;
            double m1 =
                    b.how() == MoveLibrary.PASS && i + 2 < keys.size()
                            ? (v[i + 2][n] - p) / (keys.get(i + 2).t() - a.t())
                            : b.how() == MoveLibrary.HIT ? (q - p) / h : 0;
            o[n] =
                    (2 * uuu - 3 * uu + 1) * p
                            + (uuu - 2 * uu + u) * h * m0
                            + (3 * uu - 2 * uuu) * q
                            + (uuu - uu) * h * m1;
        }
        return o;
    }
}
