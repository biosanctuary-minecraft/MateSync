package com.example.friendlocator.sync;

import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class FriendStates {

    /** Сколько секунд метка «едет» по скорости друга без новых данных (только для relay — там пакеты редкие). */
    public static final double PREDICT_MAX_S = 10.0;

    /**
     * Буфер сглаживания для прямого соединения: рендерим точку с небольшим отставанием
     * от реального времени, чтобы почти всегда иметь «следующий» пакет для интерполяции.
     * Прямой канал шлёт примерно раз в 100 мс при движении — этого с запасом хватает.
     */
    private static final long DIRECT_RENDER_DELAY_MS = 150;

    private static final int[] PALETTE = {
            0xE5484D, 0xF5A524, 0xF5D90A, 0x9BE564, 0x46A758,
            0x00B4D8, 0x5BC0BE, 0x9B5DE5, 0xF15BB5, 0xFF8A5B
    };

    private final Map<String, FriendState> map = new HashMap<>();

    public static class FriendState {
        public Vec3d target;
        public Vec3d rendered;
        public String dim = "";
        public Vec3d vel = Vec3d.ZERO; // блоков в секунду (используется только для relay-экстраполяции)
        public long lastUpdate;
        private long lastRender;
        /** Предыдущая полученная точка и её время — для интерполяции между двумя последними пакетами (прямое соединение). */
        private Vec3d prevTarget;
        private long prevUpdate;
        /** Пришёл ли последний пакет по прямому соединению (иначе — через relay/ntfy). */
        private boolean direct;
        /** HP друга (0..maxHp обычно); -1 — неизвестно (например, старая версия мода у друга). */
        public float hp = -1f;
        /** Максимум HP друга (обычно 20, но меняется от Health Boost/Absorption и т.п.). */
        public float maxHp = 20f;

        private static Vec3d lerp(Vec3d a, Vec3d b, double t) {
            return new Vec3d(
                    a.x + (b.x - a.x) * t,
                    a.y + (b.y - a.y) * t,
                    a.z + (b.z - a.z) * t);
        }

        /**
         * Плавная позиция экрана.
         * Прямое соединение: пакеты частые и стабильные — просто интерполируем между двумя
         * последними полученными точками с небольшой буферной задержкой, без угадывания
         * скорости — отсюда чёткое и плавное движение без «резинки» и рывков.
         * Relay (ntfy): пакеты редкие и с задержкой — там по-прежнему едем по последней
         * известной скорости (не дольше PREDICT_MAX_S), иначе метка подолгу стоит на месте.
         */
        public Vec3d getSmoothed(long now) {
            if (target == null) return Vec3d.ZERO;
            Vec3d goal;
            if (direct && prevTarget != null && lastUpdate > prevUpdate) {
                long renderTime = now - DIRECT_RENDER_DELAY_MS;
                long span = lastUpdate - prevUpdate;
                if (renderTime <= prevUpdate) {
                    goal = prevTarget;
                } else if (renderTime >= lastUpdate) {
                    goal = target; // новых данных пока нет — ждём (максимум один пакет, это доли секунды)
                } else {
                    double t = (renderTime - prevUpdate) / (double) span;
                    goal = lerp(prevTarget, target, t);
                }
            } else if (vel != null && lastUpdate > 0) {
                double el = Math.min(PREDICT_MAX_S, Math.max(0.0, (now - lastUpdate) / 1000.0));
                goal = target.add(vel.multiply(el));
            } else {
                goal = target;
            }

            if (rendered == null) {
                rendered = goal;
                lastRender = now;
                return goal;
            }
            double dt = Math.max(0.001, (now - lastRender) / 1000.0);
            lastRender = now;
            // Для прямого соединения goal уже сам по себе гладкий (интерполяция по времени),
            // так что тут только лёгкая довыглаживание рывков кадра; для relay — как раньше, помягче.
            double smoothRate = direct ? 25.0 : 12.0;
            double k = 1.0 - Math.exp(-dt * smoothRate);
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
        update(name, pos, dim, Vec3d.ZERO, -1f, 20f, false);
    }

    public void update(String name, Vec3d pos, String dim, Vec3d vel, float hp, float maxHp, boolean direct) {
        FriendState s = get(name);
        boolean dimChanged = !s.dim.equals(dim);
        if (dimChanged) {
            s.rendered = null; // мгновенный скачок при смене измерения
        }
        if (!dimChanged && s.direct && direct && s.lastUpdate > 0) {
            // сдвигаем окно интерполяции: текущая точка становится «предыдущей»
            s.prevTarget = s.target;
            s.prevUpdate = s.lastUpdate;
        } else {
            // первый пакет, смена измерения или смена источника (relay <-> прямое) —
            // старая и новая точка несопоставимы, интерполировать между ними нельзя
            s.prevTarget = null;
            s.prevUpdate = 0;
        }
        s.target = pos;
        s.vel = vel;
        s.dim = dim;
        s.hp = hp;
        s.maxHp = maxHp > 0 ? maxHp : 20f;
        s.lastUpdate = System.currentTimeMillis();
        s.direct = direct;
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
