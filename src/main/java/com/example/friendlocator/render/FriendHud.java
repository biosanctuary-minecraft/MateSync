package com.example.friendlocator.render;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.config.FriendConfig;
import com.example.friendlocator.gui.FriendListScreen;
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

/** HUD: метки над друзьями и панель со списком (координаты, расстояние). */
public class FriendHud {

    private record Row(String text, int color) {}

    /** Границы панели на экране (с учётом масштаба) — для перетаскивания в меню. */
    private static int boxX, boxY, boxW, boxH;

    public static boolean contains(double mx, double my) {
        return boxW > 0 && mx >= boxX && mx <= boxX + boxW && my >= boxY && my <= boxY + boxH;
    }

    public static int panelX() { return boxX + 2; }

    public static int panelY() { return boxY + 2; }

    /** Вызывается игрой каждый кадр. */
    public static void render(DrawContext ctx, RenderTickCounter counter) {
        boxW = 0;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;
        if (client.options.hudHidden) return;

        if (FriendLocatorClient.config.showWorldMarkers) {
            FriendMarkerRenderer.render(ctx, client);
        }
        // пока открыто меню мода, панель рисует само меню — поверх размытия фона
        if (client.currentScreen instanceof FriendListScreen) return;
        if (FriendLocatorClient.config.showHud) {
            drawPanel(ctx, client, false);
        }
    }

    /** Рисует панель «Друзья». edit = true — с рамкой (режим перемещения в меню). */
    public static void drawPanel(DrawContext ctx, MinecraftClient client, boolean edit) {
        if (client == null || client.player == null || client.world == null) {
            boxW = 0;
            return;
        }
        FriendConfig cfg = FriendLocatorClient.config;
        TextRenderer tr = client.textRenderer;
        List<Row> rows = buildRows(client);

        float s = Math.max(0.5f, Math.min(3.0f, cfg.hudScale));
        int w = 0;
        for (Row r : rows) w = Math.max(w, tr.getWidth(r.text()));
        int h = rows.size() * 10;
        int scaledW = (int) Math.ceil(w * s);
        int scaledH = (int) Math.ceil(h * s);

        int sw = client.getWindow().getScaledWidth();
        int sh = client.getWindow().getScaledHeight();
        int x = Math.max(0, Math.min(cfg.hudX, sw - scaledW));
        int y = Math.max(0, Math.min(cfg.hudY, sh - scaledH));

        boxX = x - 2;
        boxY = y - 2;
        boxW = scaledW + 4;
        boxH = scaledH + 4;

        if (edit) { // подсветка и рамка — видно, что панель можно двигать
            ctx.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0x30FFFFFF);
            int c = 0xFFFFD75A;
            ctx.fill(boxX, boxY, boxX + boxW, boxY + 1, c);
            ctx.fill(boxX, boxY + boxH - 1, boxX + boxW, boxY + boxH, c);
            ctx.fill(boxX, boxY, boxX + 1, boxY + boxH, c);
            ctx.fill(boxX + boxW - 1, boxY, boxX + boxW, boxY + boxH, c);
        }

        // без фоновой подложки — только текст с тенью
        Gfx.pushScaled(ctx, x, y, s);
        int yy = 0;
        for (Row r : rows) {
            ctx.drawTextWithShadow(tr, r.text(), 0, yy, 0xFF000000 | r.color());
            yy += 10;
        }
        Gfx.pop(ctx);
    }

    private static List<Row> buildRows(MinecraftClient client) {
        FriendConfig cfg = FriendLocatorClient.config;
        long now = System.currentTimeMillis();
        String myDim = client.world.getRegistryKey().getValue().toString();

        List<Row> rows = new ArrayList<>();
        rows.add(new Row("Друзья", 0xFFFFFF));

        List<String> friends = cfg.friends;
        if (friends.isEmpty()) {
            rows.add(new Row("пусто — нажми K, введи код комнаты", 0x909090));
        }
        for (String name : friends) {
            FriendStates.FriendState st = FriendLocatorClient.states.get(name);
            int color = FriendStates.colorFor(name);

            if (!PositionSync.isOnline(client, name)) {
                rows.add(new Row(name + " — не в сети", 0x777777));
                continue;
            }
            if (st.lastUpdate == 0) {
                rows.add(new Row(name + " — ожидание данных", color));
                continue;
            }

            Vec3d p = st.getSmoothed(now);
            String primary;
            String secondary = null;
            if (st.dim.equals(DimUtil.OVER)) {
                primary = "Овер " + fmt(p);
                secondary = "Незер " + fmt(DimUtil.convert(p, DimUtil.OVER, DimUtil.NETHER));
            } else if (st.dim.equals(DimUtil.NETHER)) {
                primary = "Незер " + fmt(p);
                secondary = "Овер " + fmt(DimUtil.convert(p, DimUtil.NETHER, DimUtil.OVER));
            } else {
                primary = DimUtil.shortName(st.dim) + " " + fmt(p);
            }
            if (!cfg.showSecondDim) secondary = null;

            String dist = "";
            Vec3d conv = DimUtil.convert(p, st.dim, myDim);
            if (conv != null) {
                dist = FriendMarkerRenderer.formatDistance(client.player.getPos().distanceTo(conv));
            }

            if (!cfg.verticalLayout) {
                String line = name + "  " + primary + (secondary != null ? " | " + secondary : "")
                        + (dist.isEmpty() ? "" : "   " + dist);
                rows.add(new Row(line, color));
            } else {
                rows.add(new Row(name + (dist.isEmpty() ? "" : "   " + dist), color));
                rows.add(new Row("  " + primary, color));
                if (secondary != null) rows.add(new Row("  " + secondary, color));
            }
        }
        return rows;
    }

    private static String fmt(Vec3d v) {
        return String.format(Locale.US, "%d, %d, %d",
                (int) Math.floor(v.x), (int) Math.floor(v.y), (int) Math.floor(v.z));
    }
}
