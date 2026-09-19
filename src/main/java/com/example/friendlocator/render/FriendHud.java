package com.example.friendlocator.render;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.net.PositionSync;
import com.example.friendlocator.sync.DimUtil;
import com.example.friendlocator.sync.FriendStates;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** HUD: метки над друзьями и панель со списком (координаты в обоих мирах, расстояние). */
public class FriendHud {

    private record Row(String text, int color) {}

    /** Границы панели на экране — нужны меню, чтобы панель можно было перетащить. */
    private static int boxX, boxY, boxW, boxH;

    public static boolean contains(double mx, double my) {
        return boxW > 0 && mx >= boxX && mx <= boxX + boxW && my >= boxY && my <= boxY + boxH;
    }

    public static void render(DrawContext ctx, RenderTickCounter counter) {
        boxW = 0;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;
        if (client.options.hudHidden) return;

        if (FriendLocatorClient.config.showWorldMarkers) {
            FriendMarkerRenderer.render(ctx, client);
        }
        if (!FriendLocatorClient.config.showHud) return;

        TextRenderer tr = client.textRenderer;
        long now = System.currentTimeMillis();
        String myDim = client.world.getRegistryKey().getValue().toString();

        List<Row> rows = new ArrayList<>();
        rows.add(new Row("Друзья", 0xFFFFFF));

        List<String> friends = FriendLocatorClient.config.friends;
        if (friends.isEmpty()) {
            rows.add(new Row("пусто — нажми K, введи код комнаты", 0x909090));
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
            } else {
                Vec3d p = st.getSmoothed(now);
                line = name + "  " + coordsText(p, st.dim);
                Vec3d conv = DimUtil.convert(p, st.dim, myDim);
                if (conv != null) {
                    line += "   " + FriendMarkerRenderer.formatDistance(client.player.getPos().distanceTo(conv));
                }
            }
            rows.add(new Row(line, color));
        }

        int w = 0;
        for (Row r : rows) w = Math.max(w, tr.getWidth(r.text()));
        int h = rows.size() * 10;
        int sw = client.getWindow().getScaledWidth();
        int sh = client.getWindow().getScaledHeight();
        int x = Math.max(0, Math.min(FriendLocatorClient.config.hudX, sw - w));
        int y = Math.max(0, Math.min(FriendLocatorClient.config.hudY, sh - h));

        boxX = x - 2;
        boxY = y - 2;
        boxW = w + 4;
        boxH = h + 4;

        // без фоновой подложки — только текст с тенью
        int yy = y;
        for (Row r : rows) {
            ctx.drawTextWithShadow(tr, r.text(), x, yy, 0xFF000000 | r.color());
            yy += 10;
        }
    }

    /** Координаты сразу в обычном мире и в нижнем; реальное измерение друга — первым. */
    private static String coordsText(Vec3d p, String dim) {
        if (dim.equals(DimUtil.OVER)) {
            return "Овер " + fmt(p) + " | Незер " + fmt(DimUtil.convert(p, DimUtil.OVER, DimUtil.NETHER));
        }
        if (dim.equals(DimUtil.NETHER)) {
            return "Незер " + fmt(p) + " | Овер " + fmt(DimUtil.convert(p, DimUtil.NETHER, DimUtil.OVER));
        }
        return DimUtil.shortName(dim) + " " + fmt(p);
    }

    private static String fmt(Vec3d v) {
        return String.format(Locale.US, "%d, %d, %d",
                (int) Math.floor(v.x), (int) Math.floor(v.y), (int) Math.floor(v.z));
    }
}
