package com.kingtalon23.titans.gear;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.core.TitanEngine;
import com.sun.net.httpserver.HttpServer;

import org.joml.Vector3d;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import javax.annotation.Nullable;

public final class PilotSensor {
    private static volatile String latestJson = "{}";
    private static HttpServer server;

    public static void start() {
        if (server != null) return;
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 7098), 0);
            s.createContext(
                    "/state",
                    ex -> {
                        byte[] body = latestJson.getBytes(StandardCharsets.UTF_8);
                        ex.getResponseHeaders().set("Content-Type", "application/json");
                        ex.sendResponseHeaders(200, body.length);
                        try (OutputStream os = ex.getResponseBody()) {
                            os.write(body);
                        }
                    });
            s.setExecutor(null);
            s.start();
            server = s;
            TitanEngine.log("PilotSensor listening on http://127.0.0.1:7098/state");
        } catch (Exception e) {
            TitanEngine.log("PilotSensor failed to bind 7098: " + e);
        }
    }

    public static void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private static final class Anchor {
        double x, y, z, dist, yaw, pitch, score;
    }

    static void update(
            World w,
            Store<EntityStore> es,
            PlayerRef pr,
            Ref<EntityStore> ref,
            Vector3d vel,
            boolean onGround,
            boolean hooked,
            double hookDist,
            boolean boostReady,
            @Nullable String anim) {
        TransformComponent tr = es.getComponent(ref, TransformComponent.getComponentType());
        if (tr == null) return;
        HeadRotation hr = es.getComponent(ref, HeadRotation.getComponentType());
        Vector3d pos = tr.getPosition();
        Vector3d eye = new Vector3d(pos.x, pos.y + 1.6, pos.z);
        float hy = hr != null ? hr.getRotation().yaw() : tr.getRotation().yaw();
        float hp = hr != null ? hr.getRotation().pitch() : 0f;

        int[] hit = new int[3];
        double gClear =
                GrappleCablePhysics.ray(
                        pos,
                        new Vector3d(0, -1, 0),
                        40.0,
                        (x, y, z) -> TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y, z)),
                        hit);
        if (gClear < 0) gClear = 40.0;

        Vector3d fwd = dirFromYawPitch(hy, 0);
        double aClear =
                GrappleCablePhysics.ray(
                        eye,
                        fwd,
                        40.0,
                        (x, y, z) -> TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y, z)),
                        hit);
        if (aClear < 0) aClear = 40.0;

        Anchor left = scanSide(w, eye, hy, +1);
        Anchor right = scanSide(w, eye, hy, -1);

        StringBuilder sb = new StringBuilder(384);
        sb.append(
                String.format(
                        Locale.ROOT,
                        "{\"t\":%d,\"x\":%.2f,\"y\":%.2f,\"z\":%.2f,\"vx\":%.2f,\"vy\":%.2f,\"vz\":%.2f,"
                            + "\"hy\":%.4f,\"hp\":%.4f,\"onGround\":%s,\"groundClear\":%.2f,\"aheadClear\":%.2f,"
                            + "\"hooked\":%s,\"hookDist\":%.2f,\"boostReady\":%s,\"anim\":%s",
                        TitanEngine.ticks,
                        pos.x,
                        pos.y,
                        pos.z,
                        vel.x,
                        vel.y,
                        vel.z,
                        hy,
                        hp,
                        onGround,
                        gClear,
                        aClear,
                        hooked,
                        hookDist,
                        boostReady,
                        anim == null ? "null" : "\"" + anim + "\""));
        sb.append(",\"leftAnchor\":");
        appendAnchor(sb, left);
        sb.append(",\"rightAnchor\":");
        appendAnchor(sb, right);
        sb.append('}');
        latestJson = sb.toString();
    }

    @Nullable
    private static Anchor scanSide(World w, Vector3d eye, double baseYaw, int sign) {
        int[] hit = new int[3];
        Anchor best = null;
        double[] yawDegs = {22, 34, 46, 58};
        double[] pitchDegs = {8, 18, 28};
        for (double yd : yawDegs) {
            double yaw = wrapPi(baseYaw + sign * Math.toRadians(yd));
            for (double pd : pitchDegs) {
                double pitch = Math.toRadians(pd);
                Vector3d dir = dirFromYawPitch(yaw, pitch);
                double d =
                        GrappleCablePhysics.ray(
                                eye,
                                dir,
                                38.0,
                                (x, y, z) ->
                                        TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y, z)),
                                hit);
                if (d < 16.0 || d > 38.0) continue;
                double ay = eye.y + dir.y * d;
                double lift = ay - eye.y;
                if (lift < 2.0) continue;
                double score = lift * 2.0 - Math.abs(d - 29.0) * 0.45 - Math.abs(yd - 36.0) * 0.15;
                if (best == null || score > best.score) {
                    Anchor a = new Anchor();
                    a.x = eye.x + dir.x * d;
                    a.y = ay;
                    a.z = eye.z + dir.z * d;
                    a.dist = d;
                    a.yaw = yaw;
                    a.pitch = pitch;
                    a.score = score;
                    best = a;
                }
            }
        }
        return best;
    }

    private static void appendAnchor(StringBuilder sb, @Nullable Anchor a) {
        if (a == null) {
            sb.append("null");
            return;
        }
        sb.append(
                String.format(
                        Locale.ROOT,
                        "{\"x\":%.2f,\"y\":%.2f,\"z\":%.2f,\"dist\":%.2f,\"yaw\":%.4f,\"pitch\":%.4f}",
                        a.x,
                        a.y,
                        a.z,
                        a.dist,
                        a.yaw,
                        a.pitch));
    }

    private static Vector3d dirFromYawPitch(double yaw, double pitch) {
        double cp = Math.cos(pitch);
        return new Vector3d(-Math.sin(yaw) * cp, Math.sin(pitch), -Math.cos(yaw) * cp);
    }

    private static double wrapPi(double a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }
}
