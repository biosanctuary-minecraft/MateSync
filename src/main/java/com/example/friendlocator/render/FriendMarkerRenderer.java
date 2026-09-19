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
 * Рисуются как обычный 2D-элемент экрана (проекция считается вручную), поэтому
 * не зависят от внутреннего рендера мира и видны сквозь стены.
 */
public class FriendMarkerRenderer {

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

        String myDim = client.world.getRegistryKey().getValue().toString();
        long now = System.currentTimeMillis();
        TextRenderer tr = client.textRenderer;

        for (String name : FriendLocatorClient.config.friends) {
            FriendStates.FriendState st = FriendLocatorClient.states.get(name);
            if (st.lastUpdate == 0 || now - st.lastUpdate > 20000) continue; // нет свежих данных

            // друг в другом измерении: пересчитываем в координаты нашего (обычный мир <-> нижний)
            Vec3d pos = DimUtil.convert(st.getSmoothed(now), st.dim, myDim);
            if (pos == null) continue;

            double dist = pos.distanceTo(client.player.getPos());
            Vec3d d = pos.add(0.0, 2.2, 0.0).subtract(camPos);
            double zf = d.dotProduct(fwd);
            if (zf <= 0.05) continue; // за спиной

            double ndcX = d.dotProduct(right) / (zf * tanY * aspect);
            double ndcY = d.dotProduct(up) / (zf * tanY);
            if (Math.abs(ndcX) > 1.05 || Math.abs(ndcY) > 1.05) continue; // вне экрана

            int sx = (int) ((ndcX * 0.5 + 0.5) * sw);
            int sy = (int) ((0.5 - ndcY * 0.5) * sh);
            int color = 0xFF000000 | FriendStates.colorFor(name);

            // квадрат с буквой
            ctx.fill(sx - 6, sy - 6, sx + 6, sy + 6, 0xFF000000);
            ctx.fill(sx - 5, sy - 5, sx + 5, sy + 5, color);
            String letter = name.substring(0, 1).toUpperCase(Locale.ROOT);
            ctx.drawTextWithShadow(tr, letter, sx - tr.getWidth(letter) / 2, sy - 4, 0xFFFFFFFF);

            // ник и расстояние
            ctx.drawTextWithShadow(tr, name, sx - tr.getWidth(name) / 2, sy + 9, color);
            String dtext = shortDistance(dist);
            ctx.drawTextWithShadow(tr, dtext, sx - tr.getWidth(dtext) / 2, sy + 19, 0xFFFFFFFF);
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
