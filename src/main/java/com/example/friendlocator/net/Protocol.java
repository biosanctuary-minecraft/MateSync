package com.example.friendlocator.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Кодирование/декодирование пакетов, передаваемых через /msg. */
public class Protocol {

    public static final String PREFIX = "fxl:";

    public record Payload(String op, String from, double x, double y, double z, String dim) {}

    public static String encode(String op, String from, double x, double y, double z, String dim) {
        JsonObject o = new JsonObject();
        o.addProperty("op", op);
        o.addProperty("f", from);
        if (dim != null) {
            o.addProperty("x", Math.round(x * 100.0) / 100.0);
            o.addProperty("y", Math.round(y * 100.0) / 100.0);
            o.addProperty("z", Math.round(z * 100.0) / 100.0);
            o.addProperty("d", dim);
        }
        return PREFIX + Base64.getEncoder().encodeToString(o.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static Payload decode(String raw) {
        try {
            int i = raw.indexOf(PREFIX);
            if (i < 0) return null;
            String b64 = raw.substring(i + PREFIX.length()).trim();
            int sp = b64.indexOf(' ');
            if (sp >= 0) b64 = b64.substring(0, sp);
            JsonObject o = JsonParser.parseString(
                    new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8)).getAsJsonObject();
            return new Payload(
                    opt(o, "op"), opt(o, "f"),
                    o.has("x") ? o.get("x").getAsDouble() : 0,
                    o.has("y") ? o.get("y").getAsDouble() : 0,
                    o.has("z") ? o.get("z").getAsDouble() : 0,
                    opt(o, "d"));
        } catch (Exception e) {
            return null;
        }
    }

    private static String opt(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }
}
