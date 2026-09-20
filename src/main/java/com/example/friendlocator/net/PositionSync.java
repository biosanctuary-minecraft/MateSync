package com.example.friendlocator.net;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;

/** Вспомогательные проверки по игровому серверу. */
public class PositionSync {

    /** Есть ли игрок в списке игроков сервера (tab-лист). */
    public static boolean isOnline(MinecraftClient client, String name) {
        ClientPlayNetworkHandler h = client.getNetworkHandler();
        if (h == null) return false;
        for (PlayerListEntry e : h.getPlayerList()) {
            if (e.getProfile().getName().equalsIgnoreCase(name)) return true;
        }
        return false;
    }
}
