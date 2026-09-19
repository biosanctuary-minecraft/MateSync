package com.example.friendlocator.render;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.sync.FriendStates;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.Locale;

/** Метка в мире над другом: ник + расстояние (стиль Xaero's, видна сквозь стены). */
public class FriendMarkerRenderer {

    private static boolean errored = false;

    public static void render(WorldRenderContext ctx) {
        if (errored) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (!FriendLocatorClient.config.showWorldMarkers) return;
        if (client.player == null || client.world == null) return;
        try {
            doRender(ctx, client);
        } catch (Exception e) {
            errored = true; // не роняем игру из-за меток
            e.printStackTrace();
        }
    }

    private static void doRender(WorldRenderContext ctx, MinecraftClient client) {
        Camera camera = ctx.camera();
        Vec3d camPos = camera.getPos();
        String myDim = client.world.getRegistryKey().getValue().toString();
        long now = System.currentTimeMillis();

        TextRenderer tr = client.textRenderer;
        VertexConsumerProvider.Immediate immediate = client.getBufferBuilders().getEntityVertexConsumers();
        boolean any = false;

        for (String name : FriendLocatorClient.config.friends) {
            FriendStates.FriendState st = FriendLocatorClient.states.get(name);
            if (now - st.lastUpdate > 5000) continue;  // нет свежих данных
            if (!st.dim.equals(myDim)) continue;       // друг в другом измерении

            Vec3d pos = st.getSmoothed(now);
            double dist = pos.distanceTo(client.player.getPos());
            Vec3d relFull = pos.add(0.0, 2.2, 0.0).subtract(camPos);

            // дальние метки рисуем на расстоянии максимум 200 блоков по тому же
            // направлению — на экране位置 то же самое, зато не режется far-plane
            double trueDist = Math.max(0.001, relFull.length());
            double drawDist = Math.min(trueDist, 200.0);
            Vec3d rel = relFull.multiply(drawDist / trueDist);

            MatrixStack matrices = new MatrixStack();
            matrices.push();
            matrices.translate(rel.x, rel.y, rel.z);
            matrices.multiply(new Quaternionf(camera.getRotation()));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180.0f));
            // масштаб пропорционален дистанции => постоянный размер на экране
            float scale = (float) Math.max(0.03, drawDist * 0.012);
            matrices.scale(scale, scale, scale);
            Matrix4f matrix = matrices.peek().getPositionMatrix();

            String line2 = formatDistance(dist);
            int w1 = tr.getWidth(name);
            int w2 = tr.getWidth(line2);
            int color = 0xFF000000 | FriendStates.colorFor(name);

            tr.draw(name, -w1 / 2.0f, -21.0f, color, true, matrix, immediate,
                    TextRenderer.TextLayerType.SEE_THROUGH, 0x66000000, LightmapTextureManager.MAX_LIGHT_COORDINATE);
            tr.draw(line2, -w2 / 2.0f, -11.0f, 0xFFFFFFFF, true, matrix, immediate,
                    TextRenderer.TextLayerType.SEE_THROUGH, 0x66000000, LightmapTextureManager.MAX_LIGHT_COORDINATE);
            matrices.pop();
            any = true;
        }

        if (any) immediate.draw();
    }

    public static String formatDistance(double d) {
        if (d < 1000.0) return Math.round(d) + " м";
        return String.format(Locale.US, "%.1f км", d / 1000.0);
    }
}
