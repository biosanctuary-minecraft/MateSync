package com.example.friendlocator.sync;

import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class FriendStates {

    private static final int[] PALETTE = {
            0xE5484D, 0xF5A524, 0xF5D90A, 0x9BE564, 0x46A758,
            0x00B4D8, 0x5BC0BE, 0x9B5DE5, 0xF15BB5, 0xFF8A5B
    };

    private final Map<String, FriendState> map = new HashMap<>();

    public static class FriendState {
        public Vec3d target;
        public Vec3d rendered;
        public String dim = "";
        public long lastUpdate;
        private long lastRender;

        /** Плавная интерполяция: метка подтягивается к реальной позиции друга. */
        public Vec3d getSmoothed(long now) {
            if (target == null) return Vec3d.ZERO;
            if (rendered == null) {
                rendered = target;
                lastRender = now;
                return target;
            }
            double dt = Math.max(0.05, (now - lastRender) / 1000.0);
            lastRender = now;
            // 12.0 — скорость сглаживания (больше = резче, меньше = ленивее)
            double k = 1.0 - Math.exp(-dt * 12.0);
            rendered = new Vec3d(
                    rendered.x + (target.x - rendered.x) * k,
                    rendered.y + (target.y - rendered.y) * k,
                    rendered.z + (target.z - rendered.z) * k);
            return rendered;
        }
    }

    public FriendState get(String name) {
        return map.computeIfAbsent(name, n -> new FriendState());
    }

    public void update(String name, Vec3d pos, String dim) {
        FriendState s = get(name);
        if (!s.dim.equals(dim)) s.rendered = null; // мгновенный скачок при смене измерения
        s.target = pos;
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
