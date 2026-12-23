package com.kingtalon23.titans.physics;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.builtin.adventure.camera.asset.camerashake.CameraShake;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.AccumulationMode;
import com.hypixel.hytale.protocol.packets.camera.CameraShakeEffect;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class CameraQuakeEffects {
    record Shape(double in, double hold, double out) {
        double seconds() {
            return in + hold + out;
        }
    }

    record Moment(double x, String shape, boolean calm) {}

    record Size(double strength, double reach) {}

    public record Ground(String match, String land, String bits, int color) {}

    static double cap = 0.06, rider = 0.3, air = 0.5, calmSeconds = 1.4;
    static final Map<String, Size> sizes = new HashMap<>();
    static final Map<String, Moment> moments = new HashMap<>();
    static final Map<String, Shape> shapes = new LinkedHashMap<>();
    static final List<Ground> grounds = new ArrayList<>();
    private static final Map<String, Boolean> missing = new ConcurrentHashMap<>();

    public static void load() {
        try (InputStream in =
                CameraQuakeEffects.class.getResourceAsStream("/titans/effects.json")) {
            if (in == null) {
                TitanEngine.log("effects.json missing from the jar; no ground shake");
                return;
            }
            parse(new InputStreamReader(in, StandardCharsets.UTF_8));
            TitanEngine.log("effects: shake capped at " + cap + ", classes " + sizes);
        } catch (Exception e) {
            TitanEngine.log("effects.json failed to load (" + e + "); no ground shake");
            moments.clear();
        }
    }

    static void parse(Reader in) {
        JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
        cap = KinematicRig.clamp(num(o, "cap", cap), 0, 0.06);
        rider = num(o, "rider", rider);
        air = num(o, "air", air);
        calmSeconds = num(o, "calmSeconds", calmSeconds);
        sizes.clear();
        moments.clear();
        shapes.clear();
        grounds.clear();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("classes").entrySet())
            sizes.put(
                    e.getKey(),
                    new Size(
                            num(e.getValue().getAsJsonObject(), "strength", 0),
                            num(e.getValue().getAsJsonObject(), "reach", 0)));
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("shapes").entrySet()) {
            JsonObject q = e.getValue().getAsJsonObject();
            shapes.put(
                    e.getKey(), new Shape(num(q, "in", 0), num(q, "hold", 0), num(q, "out", 0.3)));
        }
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("moments").entrySet()) {
            JsonObject q = e.getValue().getAsJsonObject();
            moments.put(
                    e.getKey(),
                    new Moment(
                            num(q, "x", 1),
                            q.get("shape").getAsString(),
                            q.has("calm") && q.get("calm").getAsBoolean()));
        }
        for (JsonElement e : o.getAsJsonArray("ground")) {
            JsonObject q = e.getAsJsonObject();
            grounds.add(
                    new Ground(
                            q.get("block").getAsString(),
                            q.get("land").getAsString(),
                            q.get("bits").getAsString(),
                            q.has("color")
                                    ? Integer.decode(q.get("color").getAsString())
                                    : 0x8d7f66));
        }
    }

    private static double num(JsonObject o, String k, double d) {
        return MoveLibrary.num(o, k, d);
    }

    static double strength(
            String cls, String moment, double distance, double share, double setting) {
        Size s = sizes.get(cls);
        Moment m = moments.get(moment);
        double d = Math.max(0, distance);
        if (s == null || m == null || d >= s.reach) return 0;
        double near = 1 - d / s.reach;
        return KinematicRig.clamp(
                Math.min(cap, s.strength * m.x * KinematicRig.clamp(share, 0, 1))
                        * near
                        * near
                        * KinematicRig.clamp(setting, 0, 1),
                0,
                cap);
    }

    private static final Map<UUID, double[]> felt = new HashMap<>();
    private static final Map<String, Double> last = new HashMap<>();

    public static void thump(
            Store<EntityStore> es,
            String who,
            String cls,
            String moment,
            Vector3d at,
            double share,
            @Nullable TitanPart body) {
        Moment m = moments.get(moment);
        Size s = sizes.get(cls);
        if (m == null || s == null || s.strength <= 0 || share <= 0) return;
        double now = System.nanoTime() / 1e9, length = shapes.get(m.shape).seconds();
        if (m.calm && now < last.getOrDefault(who, -1e9) + calmSeconds) return;
        String asset =
                "Titan_"
                        + Character.toUpperCase(m.shape.charAt(0))
                        + m.shape.substring(1)
                        + "_"
                        + Character.toUpperCase(cls.charAt(0))
                        + cls.substring(1);
        int id = CameraShake.getAssetMap().getIndexOrDefault(asset, -1);
        if (id < 0) {
            if (missing.put(asset, true) == null)
                TitanEngine.log("no camera shake asset " + asset + "; left out");
            return;
        }
        StringBuilder sent = new StringBuilder();
        for (PlayerRef p : es.getExternalData().getWorld().getPlayerRefs()) {
            if (p.getTransform() == null) continue;
            Vector3d feet = p.getTransform().getPosition();
            double d = feet.distance(at),
                    k = strength(cls, moment, d, share, setting(p.getUuid()) / 100.0);
            if (k <= 0) continue;
            String how = "";
            if (body != null && rides(body, feet)) {
                if (moment.equals("step") || moment.equals("sprint")) {
                    k *= rider;
                    how = " riding";
                }
            } else if (flying(es, p)) {
                k *= air;
                how = " in the air";
            }
            if (k < 0.0004) continue;
            double[] f = felt.get(p.getUuid());
            if (f != null && now < f[0] && f[1] * Math.min(1, (f[0] - now) / (0.7 * f[2])) >= k)
                continue;
            felt.put(p.getUuid(), new double[] {now + length, k, length});
            p.getPacketHandler()
                    .writeNoCache(
                            new CameraShakeEffect(
                                    id, (float) Math.min(cap, k), AccumulationMode.Set));
            sent.append(
                    String.format(
                            Locale.ROOT, " %s %.4f at %.0f blocks%s;", p.getUsername(), k, d, how));
        }
        if (sent.isEmpty()) return;
        last.put(who, now + length);
        TitanEngine.log("SHAKE " + moment + " of " + who + " (" + cls + "):" + sent);
    }

    private static boolean flying(Store<EntityStore> es, PlayerRef p) {
        Ref<EntityStore> r = p.getReference();
        if (r == null || !r.isValid() || r.getStore() != es) return false;
        MovementStatesComponent m = es.getComponent(r, MovementStatesComponent.getComponentType());
        return m != null && m.getMovementStates() != null && !m.getMovementStates().onGround;
    }

    static boolean rides(TitanPart root, Vector3d feet) {
        return ridden(root, feet) != null;
    }

    @Nullable
    public static TitanPart ridden(TitanPart root, Vector3d feet) {
        Vector3d v = new Vector3d();
        for (TitanPart p : TitanEngine.parts) {
            if (p.grid == null || TitanEngine.root(p) != root) continue;
            double far = 18 * Math.max(p.cx, Math.max(p.cy, p.cz)) * 1.8;
            if (feet.distanceSquared(p.pos) > far * far) continue;
            Quaterniond back = new Quaterniond(p.rot).conjugate();
            for (double down = 0.2; down < 1.6; down += 0.6) {
                back.transform(v.set(feet).sub(0, down, 0).sub(p.pos)).add(p.pivot);
                if (p.blockAt((int) Math.floor(v.x), (int) Math.floor(v.y), (int) Math.floor(v.z))
                        != 0) return p;
            }
        }
        return null;
    }

    public static Ground ground(String block) {
        for (Ground g : grounds) if (block != null && block.contains(g.match)) return g;
        return grounds.isEmpty()
                ? new Ground("", "Block_Land_Hard_Dirt", "Block_Break_Dirt", 0x8d7f66)
                : grounds.get(grounds.size() - 1);
    }

    private static Path file;
    private static final Map<String, Integer> settings = new ConcurrentHashMap<>();

    public static void settings(Path folder) {
        file = folder.resolve("shake.json");
        try {
            if (!Files.exists(file)) return;
            for (Map.Entry<String, JsonElement> e :
                    JsonParser.parseString(Files.readString(file)).getAsJsonObject().entrySet())
                settings.put(e.getKey(), (int) KinematicRig.clamp(e.getValue().getAsInt(), 0, 100));
        } catch (Exception e) {
            TitanEngine.log("could not read " + file + ": " + e);
        }
    }

    public static void kick(@Nullable PlayerRef p, String shake, double strength) {
        int id = CameraShake.getAssetMap().getIndexOrDefault(shake, -1);
        if (id < 0 && missing.put(shake, true) == null)
            TitanEngine.log("no camera shake asset " + shake + "; left out");
        double k = p == null ? 0 : Math.min(cap, strength) * setting(p.getUuid()) / 100.0;
        if (id >= 0 && k > 0.0004)
            p.getPacketHandler()
                    .writeNoCache(new CameraShakeEffect(id, (float) k, AccumulationMode.Set));
    }

    static int setting(UUID player) {
        return settings.getOrDefault(player.toString(), 100);
    }

    public static void set(UUID player, int percent, Consumer<String> reply) {
        int p = (int) KinematicRig.clamp(percent, 0, 100);
        settings.put(player.toString(), p);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, new Gson().toJson(settings));
        } catch (Exception e) {
            reply.accept("shake " + p + "%, but it could not be saved: " + e);
            return;
        }
        reply.accept(p == 0 ? "Titans no longer shake your camera" : "ground shake " + p + "%");
    }

    private CameraQuakeEffects() {}
}
