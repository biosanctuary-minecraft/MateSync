package com.example.friendlocator.gui;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.net.PositionSync;
import com.example.friendlocator.net.Relay;
import com.example.friendlocator.render.FriendHud;
import com.example.friendlocator.sync.FriendStates;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.List;

/** Меню: код комнаты и список друзей. */
public class FriendListScreen extends Screen {

    private static final int PAGE = 6;

    private TextFieldWidget nameField;
    private String status = "";
    private int page = 0;
    private boolean dragging = false;
    private double grabDX, grabDY;

    public FriendListScreen() {
        super(Text.translatable("gui.friendlocator.title"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;

        this.nameField = new TextFieldWidget(this.textRenderer, cx - 100, 60, 150, 20,
                Text.translatable("gui.friendlocator.room"));
        this.nameField.setMaxLength(64);
        this.nameField.setText(FriendLocatorClient.config.roomCode);
        addDrawableChild(this.nameField);

        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.friendlocator.send"), b -> connect())
                .dimensions(cx + 55, 60, 100, 20).build());

        List<String> friends = FriendLocatorClient.config.friends;
        int maxPage = Math.max(0, (friends.size() - 1) / PAGE);
        if (page > maxPage) page = maxPage;

        int y = 100;
        for (int i = page * PAGE; i < Math.min(friends.size(), (page + 1) * PAGE); i++) {
            final String name = friends.get(i);
            boolean online = PositionSync.isOnline(this.client, name);
            String label = (online ? "● " : "○ ") + name;
            addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> { })
                    .dimensions(cx - 100, y, 150, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.translatable("gui.friendlocator.remove"), b -> {
                FriendLocatorClient.config.removeFriend(name);
                FriendLocatorClient.states.remove(name);
                Relay.forget(name);
                this.clearAndInit();
            }).dimensions(cx + 55, y, 100, 20).build());
            y += 24;
        }

        if (maxPage > 0) {
            addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> {
                page = Math.max(0, page - 1);
                this.clearAndInit();
            }).dimensions(cx - 100, this.height - 52, 45, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> {
                page = Math.min(maxPage, page + 1);
                this.clearAndInit();
            }).dimensions(cx - 51, this.height - 52, 45, 20).build());
        }

        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> this.close())
                .dimensions(cx - 100, this.height - 28, 145, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("HUD"), b -> {
            FriendLocatorClient.config.showHud = !FriendLocatorClient.config.showHud;
            FriendLocatorClient.config.save();
        }).dimensions(cx + 50, this.height - 28, 45, 20).build());
    }

    private void connect() {
        String code = nameField.getText().trim();
        if (!code.isEmpty() && code.length() < 8) {
            status = "Код слишком короткий: минимум 8 символов.";
            return;
        }
        FriendLocatorClient.config.roomCode = code;
        FriendLocatorClient.config.save();
        Relay.restart();
        status = code.isEmpty() ? "Отключено от комнаты." : "";
    }

    // перетаскивание панели «Друзья» мышью
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && FriendHud.contains(mx, my)) {
            dragging = true;
            grabDX = mx - FriendLocatorClient.config.hudX;
            grabDY = my - FriendLocatorClient.config.hudY;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            FriendLocatorClient.config.hudX = Math.max(0, (int) (mx - grabDX));
            FriendLocatorClient.config.hudY = Math.max(0, (int) (my - grabDY));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging && button == 0) {
            dragging = false;
            FriendLocatorClient.config.save();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 20, 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.translatable("gui.friendlocator.hint"),
                this.width / 2, 42, 0xFF909090);
        String line = status.isEmpty() ? "Связь: " + Relay.status() : status;
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal(line), this.width / 2, 85, 0xFFFFD75A);
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.translatable("gui.friendlocator.drag"),
                this.width / 2, this.height - 66, 0xFF909090);
    }
}
