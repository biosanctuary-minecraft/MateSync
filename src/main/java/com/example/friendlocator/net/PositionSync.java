package com.example.friendlocator.net;

import com.example.friendlocator.FriendLocatorClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Отправка своих координат друзьям через /msg. */
public class PositionSync {

    private static final long HEARTBEAT_MS = 5000;
    private static final long INVITE_COOLDOWN_MS = 10000;

    private static int tick = 0;
    private static final Map<String, Vec3d> lastSentPos = new HashMap<>();
    private static final Map<String, Long> lastSentAt = new HashMap<>();
    private static final Map<String, Long> inviteAt = new HashMap<>();

    public static void reset() {
        tick = 0;
        lastSentPos.clear();
        lastSentAt.clear();
        inviteAt.clear();
    }

    public static void tick(MinecraftClient client) {
        if (client.player == null || client.getNetworkHandler() == null) return;
        tick++;

        List<String> friends = FriendLocatorClient.config.friends;
        // на случай, если свой ник уже попал в список (баг старой версии)
        String self = client.player.getGameProfile().getName();
        if (friends.removeIf(n -> n.equalsIgnoreCase(self))) {
            FriendLocatorClient.config.save();
        }
        if (friends.isEmpty()) return;

        // держим суммарный расход чата ~1 сообщение в секунду,
        // чтобы сервер не кикнул за спам
        int interval = 20 * friends.size();

        for (int i = 0; i < friends.size(); i++) {
            String name = friends.get(i);
            if ((tick - 20 * i) % interval != 0) continue;
            if (!isOnline(client, name)) continue;

            long now = System.currentTimeMillis();
            Vec3d pos = client.player.getPos();
            Vec3d prev = lastSentPos.get(name);
            boolean moved = prev == null || prev.squaredDistanceTo(pos) > 0.0025;
            boolean heartbeat = now - lastSentAt.getOrDefault(name, 0L) > HEARTBEAT_MS;
            if (moved || heartbeat) {
                sendPosition(client, name);
            }
        }
    }

    public static void sendPosition(MinecraftClient client, String name) {
        if (client.player == null || client.getNetworkHandler() == null) return;
        Vec3d p = client.player.getPos();
        String dim = client.player.getWorld().getRegistryKey().getValue().toString();
        lastSentPos.put(name, p);
        lastSentAt.put(name, System.currentTimeMillis());
        send(client, name, Protocol.encode("p", client.player.getGameProfile().getName(), p.x, p.y, p.z, dim));
    }

    public static void sendInvite(MinecraftClient client, String name) {
        long now = System.currentTimeMillis();
        if (now - inviteAt.getOrDefault(name, 0L) < INVITE_COOLDOWN_MS) return;
        inviteAt.put(name, now);
        send(client, name, Protocol.encode("inv", client.player.getGameProfile().getName(), 0, 0, 0, null));
    }

    public static void sendAccept(MinecraftClient client, String name) {
        send(client, name, Protocol.encode("acc", client.player.getGameProfile().getName(), 0, 0, 0, null));
        sendPosition(client, name); // сразу покажем другу, где мы
    }

    public static void sendDecline(MinecraftClient client, String name) {
        send(client, name, Protocol.encode("dec", client.player.getGameProfile().getName(), 0, 0, 0, null));
    }

    /** Есть ли игрок в списке игроков сервера (tab-лист). */
    public static boolean isOnline(MinecraftClient client, String name) {
        ClientPlayNetworkHandler h = client.getNetworkHandler();
        if (h == null) return false;
        for (PlayerListEntry e : h.getPlayerList()) {
            if (e.getProfile().getName().equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private static void send(MinecraftClient client, String name, String payload) {
        ClientPlayNetworkHandler h = client.getNetworkHandler();
        if (h == null || client.player == null) return;
        if (name.equalsIgnoreCase(client.player.getGameProfile().getName())) return; // не шлём себе
        h.sendChatCommand("msg " + name + " " + payload);
    }
}
