package com.example.friendlocator;

import com.example.friendlocator.config.FriendConfig;
import com.example.friendlocator.gui.FriendListScreen;
import com.example.friendlocator.net.Relay;
import com.example.friendlocator.render.FriendHud;
import com.example.friendlocator.render.FriendMarkerRenderer;
import com.example.friendlocator.sync.FriendStates;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class FriendLocatorClient implements ClientModInitializer {

    public static final String MOD_ID = "friendlocator";
    public static FriendConfig config;
    public static final FriendStates states = new FriendStates();

    private static KeyBinding openKey;
    private static KeyBinding hudKey;

    @Override
    public void onInitializeClient() {
        config = FriendConfig.load();

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.friendlocator.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.friendlocator"));
        hudKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.friendlocator.hud", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "category.friendlocator"));

        // на сервере — подключаемся к комнате, при выходе — сбрасываем всё временное
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Relay.restart());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            Relay.stop();
            states.clear();
        });

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        HudRenderCallback.EVENT.register(FriendHud::render);
        WorldRenderEvents.AFTER_ENTITIES.register(FriendMarkerRenderer::render);
    }

    private void onTick(MinecraftClient client) {
        while (openKey.wasPressed()) {
            if (client.currentScreen == null && client.player != null) {
                client.setScreen(new FriendListScreen());
            }
        }
        while (hudKey.wasPressed()) {
            config.showHud = !config.showHud;
            config.save();
        }
        Relay.tick(client);
    }
}
