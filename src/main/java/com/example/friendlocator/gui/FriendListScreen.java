package com.example.friendlocator.gui;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.net.MessageHandler;
import com.example.friendlocator.net.PositionSync;
import com.example.friendlocator.sync.FriendStates;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.List;

/** Меню: список друзей, удаление, отправка запроса по нику. */
public class FriendListScreen extends Screen {

    private static final int PAGE = 6;

    private TextFieldWidget nameField;
    private String status = "";
    private int page = 0;

    public FriendListScreen() {
        super(Text.translatable("gui.friendlocator.title"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;

        this.nameField = new TextFieldWidget(this.textRenderer, cx - 100, 60, 150, 20,
                Text.translatable("gui.friendlocator.nick"));
        this.nameField.setMaxLength(16);
        addDrawableChild(this.nameField);

        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.friendlocator.send"), b -> sendRequest())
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

    private void sendRequest() {
        String name = nameField.getText().trim();
        if (name.isEmpty()) { status = "Введи ник игрока."; return; }
        if (!name.matches("[A-Za-z0-9_]{1,16}")) { status = "Ник: только A-Z, a-z, 0-9 и _"; return; }
        if (this.client.player == null) return;
        if (name.equalsIgnoreCase(this.client.player.getGameProfile().getName())) { status = "Это ты :)"; return; }
        if (FriendLocatorClient.config.isFriend(name)) { status = name + " уже в друзьях."; return; }
        if (MessageHandler.isIgnored(name)) { status = name + " отклонил прошлый запрос."; return; }
        if (!PositionSync.isOnline(this.client, name)) { status = "Игрок не найден на этом сервере."; return; }
        PositionSync.sendInvite(this.client, name);
        status = "Запрос отправлен " + name + ". Ждём ответа...";
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 20, 0xFFFFFF);
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.translatable("gui.friendlocator.hint"),
                this.width / 2, 42, 0x909090);
        if (!status.isEmpty()) {
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal(status), this.width / 2, 85, 0xFFD75A);
        }
    }
}
