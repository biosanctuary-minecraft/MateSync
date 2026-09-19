package com.example.friendlocator.net;

import com.example.friendlocator.FriendLocatorClient;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Приём и разбор сообщений, скрытие технических /msg из чата. */
public class MessageHandler {

    private static final Set<String> declinedUs = new HashSet<>();

    public static void register() {
        // шёпоты /msg приходят либо как chat-сообщения (ваниль), либо как game-сообщения
        // (некоторые плагины) — перехватываем оба типа
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> onMessage(message));
        ClientReceiveMessageEvents.ALLOW_CHAT.register(
                (message, signedMessage, sender, params, timestamp) -> onMessage(message));
    }

    public static boolean isIgnored(String name) {
        return declinedUs.contains(name.toLowerCase(Locale.ROOT));
    }

    private static boolean onMessage(Text message) {
        if (message == null) return true;
        String raw = message.getString();
        if (!raw.contains(Protocol.PREFIX)) return true;

        Protocol.Payload payload = Protocol.decode(raw);
        if (payload != null) {
            try {
                handle(payload);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return false; // прячем техническое сообщение из чата
    }

    private static void handle(Protocol.Payload p) {
        MinecraftClient client = MinecraftClient.getInstance();
        // сервер присылает нам эхо наших же /msg («You whisper to ...») — игнорируем его
        if (client.player != null
                && p.from().equalsIgnoreCase(client.player.getGameProfile().getName())) {
            return;
        }
        switch (p.op()) {
            case "inv" -> onInvite(client, p.from());
            case "acc" -> onAccepted(client, p.from());
            case "dec" -> onDeclined(client, p.from());
            case "p" -> onPosition(p);
            default -> { }
        }
    }

    private static void onInvite(MinecraftClient client, String from) {
        if (from.isEmpty() || client.player == null) return;
        if (from.equalsIgnoreCase(client.player.getGameProfile().getName())) return;
        if (FriendLocatorClient.config.isFriend(from)) {
            PositionSync.sendAccept(client, from); // уже друзья — просто возобновляем синхронизацию
            return;
        }
        if (!FriendLocatorClient.pendingInvites.contains(from)) {
            FriendLocatorClient.pendingInvites.add(from);
            feedback(client, Formatting.YELLOW, from + " хочет поделиться координатами — открой меню (K)");
        }
    }

    private static void onAccepted(MinecraftClient client, String from) {
        if (from.isEmpty() || client.player == null) return;
        if (FriendLocatorClient.config.addFriend(from)) {
            feedback(client, Formatting.GREEN, from + " принял запрос — синхронизация запущена");
            PositionSync.sendPosition(client, from);
        }
    }

    private static void onDeclined(MinecraftClient client, String from) {
        if (from.isEmpty()) return;
        declinedUs.add(from.toLowerCase(Locale.ROOT));
        feedback(client, Formatting.RED, from + " отклонил запрос");
    }

    private static void onPosition(Protocol.Payload p) {
        if (p.from().isEmpty() || !FriendLocatorClient.config.isFriend(p.from())) return;
        FriendLocatorClient.states.update(p.from(), new Vec3d(p.x(), p.y(), p.z()), p.dim());
    }

    private static void feedback(MinecraftClient client, Formatting color, String message) {
        if (client != null && client.inGameHud != null) {
            client.inGameHud.getChatHud().addMessage(
                    Text.literal("[FriendLocator] ").formatted(color)
                            .append(Text.literal(message).formatted(color)));
        }
    }
}
