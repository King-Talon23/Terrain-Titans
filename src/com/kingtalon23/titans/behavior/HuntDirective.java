package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.CombatTactics;
import com.kingtalon23.titans.combat.MoveLibrary;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

import javax.annotation.Nullable;

public final class HuntDirective {
    private final TitanBody k;
    private final TitanBehavior life;
    private final TitanMind mind;
    private final CombatTactics tactics;
    private final Random rng;
    private final double q;
    private final Map<String, Double> no = new HashMap<>();
    private double time, left, looked;
    @Nullable public MoveLibrary.Move next;

    public HuntDirective(
            TitanBody k, TitanBehavior life, TitanMind mind, CombatTactics tactics, long seed) {
        this.k = k;
        this.life = life;
        this.mind = mind;
        this.tactics = tactics;
        rng = new Random(seed * 41 + 9);
        q = Math.sqrt(k.scale);
    }

    @Nullable
    public MoveLibrary.Move wants(
            Vector3d at,
            Vector3d moves,
            boolean on,
            boolean tied,
            boolean gentle,
            String last,
            Predicate<String> rested,
            double dt) {
        time += dt;
        left -= dt;
        if ((looked -= dt) <= 0) {
            looked = 0.2;
            List<MoveLibrary.Move> can = new ArrayList<>();
            List<Double> worth = new ArrayList<>();
            double sum = 0;
            for (MoveLibrary.Move m : k.moves().values()) {
                int rider = k.rider(m);
                if (on ? rider == 0 : tied ? rider == 3 : rider == 1 || rider == 3) continue;
                if (gentle && rider != 1
                        || !rested.test(m.name)
                        || no.getOrDefault(m.name, 0.0) > time
                        || k.cannot(m) != null) continue;
                double w =
                        m.weight
                                * tactics.likes(m.name)
                                * (m.name.equals(last) ? 0.25 : 1)
                                * k.suits(m, at);
                if (m.name.equals("ambush"))
                    w *=
                            k.hidden()
                                    ? at.distance(k.middle()) < 45 * k.scale ? 3 : 0.5
                                    : 0.3 * mind.temper.patient();
                can.add(m);
                worth.add(w);
                sum += w;
            }
            if (next != null && (left <= 0 || !can.contains(next))) {
                if (next.name.equals("ambush")) no.put("ambush", time + 45 * q);
                next = null;
            }
            if (next != null && k.fits(next, at, moves)) {
                MoveLibrary.Move m = next;
                next = null;
                return m;
            }
            for (int i = 0; i < can.size(); i++)
                if (can.get(i) != next
                        && rng.nextDouble() < 0.5 * worth.get(i) / sum
                        && k.fits(can.get(i), at, moves)) {
                    next = null;
                    return can.get(i);
                }
            if (next == null && sum > 0) {
                double pick = rng.nextDouble() * sum;
                for (int i = 0; i < can.size(); i++)
                    if ((pick -= worth.get(i)) <= 0) {
                        next = can.get(i);
                        break;
                    }
                if (next == null) next = can.get(can.size() - 1);
                left = (next.name.equals("ambush") ? k.hidden() ? 14 : 28 : k.patience(next)) * q;
            }
        }
        if (next != null && !life.hunt(next.name, at, moves, dt)) {
            no.put(next.name, time + 6 * q);
            next = null;
            looked = 0;
        }
        return null;
    }

    public boolean told(MoveLibrary.Move m, Vector3d at, Vector3d moves, double dt) {
        next = null;
        k.atOnce();
        if (k.cannot(m) == null && (m.name.equals("thrash") && k.ready() || k.fits(m, at, moves)))
            return true;
        life.ordered = true;
        try {
            life.hunt(m.name, at, moves, dt);
        } finally {
            life.ordered = false;
        }
        return false;
    }

    public void stop() {
        next = null;
    }
}
