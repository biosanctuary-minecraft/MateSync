package com.example.friendlocator.render;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.net.PositionSync;
import com.example.friendlocator.sync.FriendStates;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** HUD-панель: список друзей, их координаты, измерение, дистанция. */
public class FriendHud {

    private record Row(String text, int color) {}

    public static void render(DrawContext ctx, RenderTickCounter counter) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!FriendLocatorClient.config.showHud) return;
        if (client.player == null || client.world == null) return;
        if (client.options.hudHidden) return;

        TextRenderer tr = client.textRenderer;
        long now = System.currentTimeMillis();
        String myDim = client.world.getRegistryKey().getValue().toString();

        List<Row> rows = new ArrayList<>();
        rows.add(new Row("Друзья", 0xFFFFFF));

        List<String> friends = FriendLocatorClient.config.friends;
        if (friends.isEmpty()) {
            rows.add(new Row("список пуст — нажми K", 0x909090));
        }
        for (String name : friends) {
            FriendStates.FriendState st = FriendLocatorClient.states.get(name);
            int color = FriendStates.colorFor(name);
            String line;
            if (!PositionSync.isOnline(client, name)) {
                line = name + " — не в сети";
                color = 0x777777;
            } else if (st.lastUpdate == 0) {
                line = name + " — ожидание данных";
            } else if (!st.dim.equals(myDim)) {
                line = name + " — " + shortDim(st.dim);
            } else {
                Vec3d p = st.getSmoothed(now);
                double dist = client.player.getPos().distanceTo(p);
                line = String.format(Locale.US, "%s  %d, %d, %d   %s",
                        name, (int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z),
                        FriendMarkerRenderer.formatDistance(dist));
            }
            rows.add(new Row(line, color));
        }

        String pending = FriendLocatorClient.pendingInvites.peek();
        if (pending != null) {
            rows.add(new Row("Запрос от " + pending + " — нажми K", 0xFFD700));
        }

        int w = 0;
        for (Row r : rows) w = Math.max(w, tr.getWidth(r.text()));
        int x = 4, y = 4;
        int h = rows.size() * 10 + 6;
        ctx.fill(x - 3, y - 3, x + w + 3, y + h, 0x82000000);
        int yy = y;
        for (Row r : rows) {
            ctx.drawTextWithShadow(tr, r.text(), x, yy + 3, r.color());
            yy += 10;
        }
    }

    private static String shortDim(String dim) {
        return switch (dim) {
            case "minecraft:overworld" -> "обычный мир";
            case "minecraft:the_nether" -> "нижний мир";
            case "minecraft:the_end" -> "энд";
            default -> dim.replace("minecraft:", "");
        };
    }
}
