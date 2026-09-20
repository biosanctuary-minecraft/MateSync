package com.example.friendlocator.render;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.sync.DimUtil;
import com.example.friendlocator.sync.FriendStates;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;

import java.util.Locale;

/**
 * Метки друзей в стиле Xaero's: квадрат с буквой, под ним ник и расстояние.
 * Если друг вне экрана или за спиной — метка не пропадает, а «прилипает» к краю экрана
 * в его направлении. Если данные давно не приходили — метка серая, а через 2 минуты скрывается.
 */
public class FriendMarkerRenderer {

    private static final long STALE_MS = 20_000;
    private static final long HIDE_MS = 120_000;

    private static boolean errorLogged = false;

    public static void render(DrawContext ctx, MinecraftClient client) {
        try {
            doRender(ctx, client);
        } catch (Exception e) {
            if (!errorLogged) {
                errorLogged = true;
                e.printStackTrace();
            }
        }
    }

    private static void doRender(DrawContext ctx, MinecraftClient client) {
        Camera camera = client.gameRenderer.getCamera();
        Vec3d camPos = camera.getPos();
        double yaw = Math.toRadians(camera.getYaw());
        double pitch = Math.toRadians(camera.getPitch());
        double cp = Math.cos(pitch);

        // базис камеры: вперёд / вправо / вверх
        Vec3d fwd = new Vec3d(-Math.sin(yaw) * cp, -Math.sin(pitch), Math.cos(yaw) * cp);
        Vec3d right = new Vec3d(-Math.cos(yaw), 0.0, -Math.sin(yaw));
        Vec3d up = new Vec3d(-Math.sin(yaw) * Math.sin(pitch), cp, Math.cos(yaw) * Math.sin(pitch));

        int sw = client.getWindow().getScaledWidth();
        int sh = client.getWindow().getScaledHeight();
        double tanY = Math.tan(Math.toRadians(client.options.getFov().getValue()) / 2.0);
        double aspect = (double) sw / (double) sh;

        float s = Math.max(0.5f, Math.min(3.0f, FriendLocatorClient.config.markerScale));
        // допустимая область для метки (с запасом под подписи снизу)
        double halfW = sw / 2.0 - 14.0 * s;
        double top = sh / 2.0 - 12.0 * s;
        double bottom = sh / 2.0 - 34.0 * s;

        String myDim = client.world.getRegistryKey().getValue().toString();
        long now = System.currentTimeMillis();
        TextRenderer tr = client.textRenderer;

        for (String name : FriendLocatorClient.config.friends) {
            FriendStates.FriendState st = FriendLocatorClient.states.get(name);
            if (st.lastUpdate == 0) continue;
            long age = now - st.lastUpdate;
            if (age > HIDE_MS) continue;
            boolean stale = age > STALE_MS;

            // друг в другом измерении: пересчитываем в координаты нашего (обычный мир <-> нижний)
            Vec3d pos = DimUtil.convert(st.getSmoothed(now), st.dim, myDim);
            if (pos == null) continue; // энд <-> другой мир: сопоставить координаты нельзя

            double dist = pos.distanceTo(client.player.getPos());
            Vec3d d = pos.add(0.0, 2.2, 0.0).subtract(camPos);
            double zf = d.dotProduct(fwd);
            double xr = d.dotProduct(right);
            double yu = d.dotProduct(up);

            // смещение от центра экрана в пикселях (y вниз)
            double px, py;
            if (zf > 0.05) {
                px = xr / (zf * tanY * aspect) * (sw / 2.0);
                py = -yu / (zf * tanY) * (sh / 2.0);
            } else { // за спиной — направление на друга
                double len = Math.hypot(xr, yu);
                if (len < 1e-6) {
                    px = 0.0;
                    py = 1e6;
                } else {
                    px = xr / len * 1e6;
                    py = -yu / len * 1e6;
                }
            }

            // вписываем в рамку экрана, сохраняя направление
            double k = 1.0;
            if (Math.abs(px) > halfW) k = Math.min(k, halfW / Math.abs(px));
            if (py < 0 && -py > top) k = Math.min(k, top / -py);
            if (py > 0 && py > bottom) k = Math.min(k, bottom / py);
            px *= k;
            py *= k;

            float sx = (float) (sw / 2.0 + px);
            float sy = (float) (sh / 2.0 + py);
            int color = stale ? 0xFF888888 : (0xFF000000 | FriendStates.colorFor(name));

            Gfx.pushScaled(ctx, sx, sy, s);
            // квадрат с буквой
            ctx.fill(-6, -6, 6, 6, 0xFF000000);
            ctx.fill(-5, -5, 5, 5, color);
            String letter = name.substring(0, 1).toUpperCase(Locale.ROOT);
            ctx.drawTextWithShadow(tr, letter, -tr.getWidth(letter) / 2, -4, 0xFFFFFFFF);
            // ник и расстояние
            ctx.drawTextWithShadow(tr, name, -tr.getWidth(name) / 2, 9, color);
            String dtext = shortDistance(dist);
            ctx.drawTextWithShadow(tr, dtext, -tr.getWidth(dtext) / 2, 19, 0xFFFFFFFF);
            Gfx.pop(ctx);
        }
    }

    /** «318.6km» / «245m» — как у Xaero's. */
    public static String shortDistance(double d) {
        if (d < 1000.0) return Math.round(d) + "m";
        return String.format(Locale.US, "%.1fkm", d / 1000.0);
    }

    /** Для панели: «318.5 км» / «245 м». */
    public static String formatDistance(double d) {
        if (d < 1000.0) return Math.round(d) + " м";
        return String.format(Locale.US, "%.1f км", d / 1000.0);
    }
}
