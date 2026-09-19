package com.example.friendlocator.gui;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.net.PositionSync;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Экран входящего приглашения: принять / отклонить. */
public class InviteScreen extends Screen {

    private final String from;

    public InviteScreen(String from) {
        super(Text.translatable("gui.friendlocator.invite_title"));
        this.from = from;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.friendlocator.accept"), b -> {
            FriendLocatorClient.config.addFriend(this.from);
            PositionSync.sendAccept(this.client, this.from);
            this.close();
        }).dimensions(cx - 110, this.height / 2 + 10, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.friendlocator.decline"), b -> {
            PositionSync.sendDecline(this.client, this.from);
            this.close();
        }).dimensions(cx + 10, this.height / 2 + 10, 100, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("gui.friendlocator.invite_text", this.from),
                this.width / 2, this.height / 2 - 30, 0xFFFFFF);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("gui.friendlocator.invite_sub"),
                this.width / 2, this.height / 2 - 18, 0xB0B0B0);
    }
}
