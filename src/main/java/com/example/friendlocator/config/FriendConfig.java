package com.example.friendlocator.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class FriendConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public final List<String> friends = new ArrayList<>();
    public boolean showHud = true;
    public boolean showWorldMarkers = true;
    public boolean showSecondDim = true;   // показывать координаты и во втором измерении
    public boolean verticalLayout = false; // панель: false — в одну строку, true — с переносами
    public float hudScale = 1.0f;          // масштаб текста панели
    public float markerScale = 1.0f;       // масштаб меток над друзьями
    public int hudX = 4;
    public int hudY = 4;
    public String roomCode = "";
    public String relayUrl = "https://ntfy.sh";
    /** Как часто слать свои координаты. Для ntfy.sh не меньше 5000; для своего сервера можно меньше. */
    public int sendIntervalMs = 5000;

    private final Path file;

    private FriendConfig(Path file) {
        this.file = file;
    }

    public static FriendConfig load() {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("friendlocator");
        Path file = dir.resolve("friends.json");
        FriendConfig cfg = new FriendConfig(file);
        try {
            if (Files.exists(file)) {
                JsonObject root = GSON.fromJson(Files.readString(file), JsonObject.class);
                if (root != null) {
                    if (root.has("friends")) {
                        for (JsonElement e : root.getAsJsonArray("friends")) {
                            String name = e.getAsString();
                            if (!cfg.friends.contains(name)) cfg.friends.add(name);
                        }
                    }
                    cfg.showHud = !root.has("showHud") || root.get("showHud").getAsBoolean();
                    cfg.showWorldMarkers = !root.has("showWorldMarkers") || root.get("showWorldMarkers").getAsBoolean();
                    if (root.has("showSecondDim")) cfg.showSecondDim = root.get("showSecondDim").getAsBoolean();
                    if (root.has("verticalLayout")) cfg.verticalLayout = root.get("verticalLayout").getAsBoolean();
                    if (root.has("hudScale")) cfg.hudScale = Math.max(0.5f, Math.min(3.0f, root.get("hudScale").getAsFloat()));
                    if (root.has("markerScale")) cfg.markerScale = Math.max(0.5f, Math.min(3.0f, root.get("markerScale").getAsFloat()));
                    if (root.has("hudX")) cfg.hudX = root.get("hudX").getAsInt();
                    if (root.has("hudY")) cfg.hudY = root.get("hudY").getAsInt();
                    if (root.has("roomCode")) cfg.roomCode = root.get("roomCode").getAsString();
                    if (root.has("relayUrl")) cfg.relayUrl = root.get("relayUrl").getAsString();
                    if (root.has("sendIntervalMs")) {
                        cfg.sendIntervalMs = Math.max(250, Math.min(60000, root.get("sendIntervalMs").getAsInt()));
                    }
                }
            } else {
                Files.createDirectories(dir);
                cfg.save();
            }
        } catch (Exception ignored) {
        }
        return cfg;
    }

    public void save() {
        try {
            JsonObject root = new JsonObject();
            JsonArray arr = new JsonArray();
            for (String f : friends) arr.add(f);
            root.add("friends", arr);
            root.addProperty("showHud", showHud);
            root.addProperty("showWorldMarkers", showWorldMarkers);
            root.addProperty("showSecondDim", showSecondDim);
            root.addProperty("verticalLayout", verticalLayout);
            root.addProperty("hudScale", hudScale);
            root.addProperty("markerScale", markerScale);
            root.addProperty("hudX", hudX);
            root.addProperty("hudY", hudY);
            root.addProperty("roomCode", roomCode);
            root.addProperty("relayUrl", relayUrl);
            root.addProperty("sendIntervalMs", sendIntervalMs);
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root));
        } catch (IOException ignored) {
        }
    }

    public boolean addFriend(String name) {
        String n = name.trim();
        if (n.isEmpty() || friends.contains(n)) return false;
        friends.add(n);
        save();
        return true;
    }

    public void removeFriend(String name) {
        if (friends.remove(name)) save();
    }

    public boolean isFriend(String name) {
        return friends.contains(name);
    }
}
