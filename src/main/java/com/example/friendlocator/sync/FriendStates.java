package com.example.friendlocator.sync;

import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class FriendStates {

    /** Сколько секунд метка «едет» по скорости друга без новых данных (то же значение учитывает отправитель). */
    public static final double PREDICT_MAX_S = 10.0;

    private static final int[] PALETTE = {
            0xE5484D, 0xF5A524, 0xF5D90A, 0x9BE564, 0x46A758,
            0x00B4D8, 0x5BC0BE, 0x9B5DE5, 0xF15BB5, 0xFF8A5B
    };

    private final Map<String, FriendState> map = new HashMap<>();

    public static class FriendState {
        public Vec3d target;
        public Vec3d rendered;
        public String dim = "";
        public Vec3d vel = Vec3d.ZERO; // блоков в секунду
        public long lastUpdate;
        private long lastRender;

        /**
         * Плавная позиция: последняя полученная точка + движение по скорости друга
         * (не дольше PREDICT_MAX_S секунд), а метка плавно подтягивается к этой цели каждый кадр.
         */
        public Vec3d getSmoothed(long now) {
            if (target == null) return Vec3d.ZERO;
            Vec3d goal = target;
            if (vel != null && lastUpdate > 0) {
                double el = Math.min(PREDICT_MAX_S, Math.max(0.0, (now - lastUpdate) / 1000.0));
                goal = target.add(vel.multiply(el));
            }
            if (rendered == null) {
                rendered = goal;
                lastRender = now;
                return goal;
            }
            double dt = Math.max(0.05, (now - lastRender) / 1000.0);
            lastRender = now;
            // 12.0 — скорость сглаживания (больше = резче, меньше = ленивее)
            double k = 1.0 - Math.exp(-dt * 12.0);
            rendered = new Vec3d(
                    rendered.x + (goal.x - rendered.x) * k,
                    rendered.y + (goal.y - rendered.y) * k,
                    rendered.z + (goal.z - rendered.z) * k);
            return rendered;
        }
    }

    public FriendState get(String name) {
        return map.computeIfAbsent(name, n -> new FriendState());
    }

    public void update(String name, Vec3d pos, String dim) {
        update(name, pos, dim, Vec3d.ZERO);
    }

    public void update(String name, Vec3d pos, String dim, Vec3d vel) {
        FriendState s = get(name);
        if (!s.dim.equals(dim)) s.rendered = null; // мгновенный скачок при смене измерения
        s.target = pos;
        s.vel = vel;
        s.dim = dim;
        s.lastUpdate = System.currentTimeMillis();
    }

    public void remove(String name) {
        map.remove(name);
    }

    public void clear() {
        map.clear();
    }

    public static int colorFor(String name) {
        return PALETTE[Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode(), PALETTE.length)];
    }
}
