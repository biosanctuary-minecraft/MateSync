package com.example.friendlocator.net;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.config.FriendConfig;
import com.example.friendlocator.sync.FriendStates;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Vec3d;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Передача координат вне игрового чата: через pub/sub-сервис (по умолчанию ntfy.sh).
 * Все, кто ввёл одинаковый код комнаты, видят друг друга. Данные шифруются AES-GCM
 * ключом, выведенным из кода комнаты, — сам сервис читает только шифротекст.
 */
public final class Relay {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();
    private static final SecureRandom RNG = new SecureRandom();

    /** Недавние позиции (t, x, y, z) — для оценки скорости. */
    private static final java.util.ArrayDeque<double[]> samples = new java.util.ArrayDeque<>();

    private static volatile int generation = 0;
    private static volatile Stream<String> stream;
    private static volatile String status = "не подключено";

    private static volatile String base = "";
    private static volatile String topic = "";
    private static volatile byte[] key;
    private static long lastSent = 0;
    private static Vec3d sentPos = Vec3d.ZERO;
    private static Vec3d sentVel = Vec3d.ZERO;
    private static String sentDim = "";

    // --- защита от лимита 429 (у публичного ntfy.sh: запас 60 запросов, +1 каждые 5 с) ---
    /** Отправка, если реальная позиция ушла от той, что видит друг, дальше этого (блоков). */
    private static final double ERROR_BLOCKS = 2.0;
    /** Раз в столько мс шлём «я тут», даже если стоим на месте. */
    private static final long HEARTBEAT_MS = 8000;
    /** Запас токенов, который не тратим на обычные обновления — остаётся для «я тут». */
    private static final double EVENT_RESERVE = 6.0;
    private static final double BUCKET_MAX = 60.0;
    private static final double REFILL_MS = 5000.0;

    private static double tokens = 30.0;
    private static long tokenAt = 0;
    private static boolean limited = true;
    private static volatile long blockedUntil = 0;

    /** Последняя метка времени от каждого игрока — отсекает повторы. */
    private static final Map<String, Long> lastSeen = new ConcurrentHashMap<>();
    /** Друзья, удалённые вручную в этой сессии, — не добавлять обратно. */
    private static final Set<String> forgotten = ConcurrentHashMap.newKeySet();

    private Relay() {}

    /** Что мод сделал с последним полученным пакетом (для диагностики в меню). */
    private static volatile String rxNote = "пока ничего не получено";

    public static String rxNote() {
        return rxNote;
    }

    public static String status() {
        String s = System.currentTimeMillis() < blockedUntil ? status + " (лимит, пауза)" : status;
        if (Direct.enabled()) s += " | прямое: " + Direct.status();
        return s;
    }

    // ------------------------------------------------------------------ учёт лимита

    private static synchronized void refill(long now) {
        if (tokenAt == 0) tokenAt = now;
        tokens = Math.min(BUCKET_MAX, tokens + (now - tokenAt) / REFILL_MS);
        tokenAt = now;
    }

    /** Берёт токен, если после этого останется не меньше reserve. */
    private static synchronized boolean takeToken(long now, double reserve) {
        if (!limited) return true;
        refill(now);
        if (tokens - 1.0 < reserve) return false;
        tokens -= 1.0;
        return true;
    }

    /** Подключение к потоку приёма — тоже запрос. */
    private static synchronized void spendOne(long now) {
        if (!limited) return;
        refill(now);
        tokens = Math.max(0.0, tokens - 1.0);
    }

    /** Сервер ответил 429 — считаем запас пустым. */
    private static synchronized void penalize(long now) {
        tokens = 0.0;
        tokenAt = now;
    }

    public static void forget(String name) {
        forgotten.add(name.toLowerCase(Locale.ROOT));
    }

    /** (Пере)запуск по текущему конфигу. */
    public static synchronized void restart() {
        stop();
        forgotten.clear();
        FriendConfig cfg = FriendLocatorClient.config;
        String room = cfg.roomCode == null ? "" : cfg.roomCode.trim();
        if (room.isEmpty()) {
            status = "не подключено";
            return;
        }
        String url = cfg.relayUrl == null ? "https://ntfy.sh" : cfg.relayUrl.trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        base = url;
        topic = "mtsync-" + hex(sha256("mtsync-topic:" + room)).substring(0, 32);
        key = sha256("mtsync-key:" + room);
        lastSent = 0;
        sentDim = "";
        limited = base.contains("ntfy.sh");   // на своём сервере лимиты обычно свои
        synchronized (Relay.class) {
            tokens = 30.0;
            tokenAt = 0;
        }
        blockedUntil = 0;
        status = "подключение...";

        final int gen = ++generation;
        final String b = base, t = topic;
        final byte[] k = key;
        Thread th = new Thread(() -> listenLoop(gen, b, t, k), "friendlocator-relay");
        th.setDaemon(true);
        th.start();
        Direct.restart(gen, k);
    }

    public static synchronized void stop() {
        Direct.stop();
        generation++;
        Stream<String> s = stream;
        stream = null;
        if (s != null) {
            try { s.close(); } catch (Exception ignored) { }
        }
        lastSeen.clear();
        samples.clear();
        key = null;
        status = "не подключено";
    }

    // ------------------------------------------------------------------ приём

    private static void listenLoop(int gen, String baseUrl, String topicName, byte[] k) {
        int failures = 0;
        while (gen == generation) {
            try {
                spendOne(System.currentTimeMillis());
                HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/" + topicName + "/json"))
                        .GET().build();
                HttpResponse<Stream<String>> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofLines());
                if (resp.statusCode() != 200) {
                    if (resp.statusCode() == 429) penalize(System.currentTimeMillis());
                    resp.body().close();
                    throw new IllegalStateException("HTTP " + resp.statusCode());
                }
                Stream<String> body = resp.body();
                if (gen != generation) {
                    body.close();
                    return;
                }
                stream = body;
                status = "подключено";
                failures = 0;
                body.forEach(line -> onLine(gen, line, k));
            } catch (Exception e) {
                if (gen != generation) return;
                status = "нет связи, повтор...";
            }
            if (gen != generation) return;
            failures++;
            try {
                Thread.sleep(Math.min(30000L, 2000L * failures));
            } catch (InterruptedException ie) {
                return;
            }
        }
    }

    private static void onLine(int gen, String line, byte[] k) {
        if (gen != generation) return;
        try {
            JsonObject o = JsonParser.parseString(line).getAsJsonObject();
            if (!"message".equals(opt(o, "event"))) return;
            handleEncrypted(gen, opt(o, "message"), k, false);
        } catch (Exception ignored) {
        }
    }

    /**
     * Расшифровывает пакет позиции (из ntfy или прямого соединения) и применяет его.
     * viaDirect — пришёл ли пакет по прямому соединению (для выбора интерполяции).
     * false — пакет не расшифровался (чужой код / мусор).
     */
    static boolean handleEncrypted(int gen, String b64, byte[] k, boolean viaDirect) {
        String plain = decrypt(b64, k);
        if (plain == null) return false;
        try {
            JsonObject p = JsonParser.parseString(plain).getAsJsonObject();

            final String name = opt(p, "n");
            final String dim = opt(p, "d");
            final String server = opt(p, "s");
            final double x = p.get("x").getAsDouble();
            final double y = p.get("y").getAsDouble();
            final double z = p.get("z").getAsDouble();
            final long ts = p.has("t") ? p.get("t").getAsLong() : 0L;
            final Vec3d vel = new Vec3d(num(p, "vx"), num(p, "vy"), num(p, "vz"));
            // -1 — старая версия друга ещё не шлёт HP
            final float hp = p.has("hp") && !p.get("hp").isJsonNull() ? p.get("hp").getAsFloat() : -1f;
            final float maxHp = p.has("mhp") && !p.get("mhp").isJsonNull() ? p.get("mhp").getAsFloat() : 20f;

            // все изменения состояния — в главном потоке клиента
            MinecraftClient.getInstance().execute(() -> apply(gen, name, x, y, z, vel, hp, maxHp, dim, server, ts, viaDirect));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void apply(int gen, String name, double x, double y, double z, Vec3d vel, float hp, float maxHp,
                              String dim, String server, long ts, boolean viaDirect) {
        if (gen != generation) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            rxNote = "отклонён пакет: странный ник";
            return;
        }
        // своё же эхо игнорируем
        if (name.equalsIgnoreCase(mc.player.getGameProfile().getName())) return;
        // тот же сервер: либо адреса совпали, либо друг есть в списке игроков (Tab) — адреса могут
        // быть записаны по-разному у двух игроков
        String mine = currentServer(mc);
        if (!server.equalsIgnoreCase(mine) && !PositionSync.isOnline(mc, name)) {
            rxNote = "отклонён пакет " + name + ": его нет в списке игроков, адрес сервера " + server + " ≠ " + mine;
            return;
        }

        String lower = name.toLowerCase(Locale.ROOT);
        if (forgotten.contains(lower)) return;
        Long prev = lastSeen.get(lower);
        if (prev != null && ts <= prev) return;
        lastSeen.put(lower, ts);

        FriendLocatorClient.config.addFriend(name);
        FriendLocatorClient.states.update(name, new Vec3d(x, y, z), dim, vel, hp, maxHp, viaDirect);
        rxNote = "получено от " + name;
    }

    // ------------------------------------------------------------------ отправка

    /** Вызывать каждый клиентский тик. */
    public static void tick(MinecraftClient mc) {
        byte[] k = key;
        if (k == null || mc.player == null || mc.getNetworkHandler() == null) return;
        long now = System.currentTimeMillis();
        Vec3d pos = mc.player.getPos();

        // копим позиции за последние ~1.5 с, чтобы оценить скорость
        samples.addLast(new double[]{now, pos.x, pos.y, pos.z});
        while (samples.size() > 2 && now - (long) samples.peekFirst()[0] > 1500) samples.removeFirst();

        String dim = mc.player.getWorld().getRegistryKey().getValue().toString();

        // есть прямое соединение — шлём по нему часто и не трогаем ntfy
        if (Direct.isUp()) {
            tickDirect(mc, k, now, pos, dim);
            return;
        }

        if (now < blockedUntil) return; // сервер сказал «слишком часто» — ждём

        boolean first = lastSent == 0;
        boolean dimChanged = !dim.equals(sentDim);
        long since = now - lastSent;

        // насколько реальная позиция ушла от той, что сейчас видит друг (он едет по последней скорости)
        double err = 0.0;
        if (!first && !dimChanged) {
            double el = Math.min(FriendStates.PREDICT_MAX_S, since / 1000.0);
            err = sentPos.add(sentVel.multiply(el)).distanceTo(pos);
        }
        boolean event = first || dimChanged
                || (err > ERROR_BLOCKS && since >= FriendLocatorClient.config.minSendIntervalMs);
        boolean heartbeat = since >= HEARTBEAT_MS;
        if (!event && !heartbeat) return;

        boolean ok = event && takeToken(now, EVENT_RESERVE);
        if (!ok && heartbeat) ok = takeToken(now, 0.0);
        if (!ok) return;

        double[] v = estimateVelocity(now, pos);
        lastSent = now;
        sentPos = pos;
        sentVel = new Vec3d(v[0], v[1], v[2]);
        sentDim = dim;

        try {
            String body = encrypt(buildPayload(mc, pos, v, dim, now), k);
            HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/" + topic))
                    .header("Cache", "no")     // не хранить сообщения на сервере
                    .header("Firebase", "no")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HTTP.sendAsync(req, HttpResponse.BodyHandlers.discarding())
                    .thenAccept(resp -> {
                        if (resp.statusCode() == 429) {
                            long wait = 10;
                            try {
                                wait = Long.parseLong(resp.headers().firstValue("Retry-After").orElse("10").trim());
                            } catch (NumberFormatException ignored) {
                            }
                            long t = System.currentTimeMillis();
                            blockedUntil = t + Math.max(2, Math.min(60, wait)) * 1000L;
                            penalize(t);
                        }
                    })
                    .exceptionally(e -> null);
        } catch (Exception ignored) {
        }
    }

    private static long lastDirect = 0;
    private static Vec3d lastDirectPos = null;

    /** Прямой канал: до 10 раз в секунду при движении, раз в секунду на месте. */
    private static void tickDirect(MinecraftClient mc, byte[] k, long now, Vec3d pos, String dim) {
        boolean moved = lastDirectPos == null || lastDirectPos.squaredDistanceTo(pos) > 0.0004;
        if (now - lastDirect < (moved ? 100 : 1000)) return;
        lastDirect = now;
        lastDirectPos = pos;
        try {
            String body = encrypt(buildPayload(mc, pos, estimateVelocity(now, pos), dim, now), k);
            Direct.broadcast(body.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    /** Скорость (блоков/с) по позициям за последние ~1.5 с. */
    private static double[] estimateVelocity(long now, Vec3d pos) {
        double vx = 0, vy = 0, vz = 0;
        double[] old = samples.peekFirst();
        double dt = (now - (long) old[0]) / 1000.0;
        if (dt >= 0.3) {
            vx = (pos.x - old[1]) / dt;
            vy = (pos.y - old[2]) / dt;
            vz = (pos.z - old[3]) / dt;
            // телепорт / смена измерения — это не скорость
            if (Math.sqrt(vx * vx + vy * vy + vz * vz) > 80) { vx = 0; vy = 0; vz = 0; }
        }
        return new double[]{vx, vy, vz};
    }

    private static String buildPayload(MinecraftClient mc, Vec3d pos, double[] v, String dim, long now) {
        JsonObject o = new JsonObject();
        o.addProperty("n", mc.player.getGameProfile().getName());
        o.addProperty("x", Math.round(pos.x * 100.0) / 100.0);
        o.addProperty("y", Math.round(pos.y * 100.0) / 100.0);
        o.addProperty("z", Math.round(pos.z * 100.0) / 100.0);
        o.addProperty("vx", Math.round(v[0] * 100.0) / 100.0);
        o.addProperty("vy", Math.round(v[1] * 100.0) / 100.0);
        o.addProperty("vz", Math.round(v[2] * 100.0) / 100.0);
        o.addProperty("hp", Math.round(mc.player.getHealth() * 10.0) / 10.0);
        o.addProperty("mhp", Math.round(mc.player.getMaxHealth() * 10.0) / 10.0);
        o.addProperty("d", dim);
        o.addProperty("s", currentServer(mc));
        o.addProperty("t", now);
        return o.toString();
    }

    private static String currentServer(MinecraftClient mc) {
        return mc.getCurrentServerEntry() != null ? mc.getCurrentServerEntry().address : "local";
    }

    // ------------------------------------------------------------------ крипто

    private static String encrypt(String plain, byte[] k) throws Exception {
        byte[] iv = new byte[12];
        RNG.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k, "AES"), new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] out = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        return Base64.getEncoder().encodeToString(out);
    }

    private static String decrypt(String b64, byte[] k) {
        try {
            byte[] in = Base64.getDecoder().decode(b64.trim());
            if (in.length < 13) return null;
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k, "AES"), new GCMParameterSpec(128, in, 0, 12));
            return new String(c.doFinal(in, 12, in.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null; // чужое или битое сообщение
        }
    }

    private static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static double num(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsDouble() : 0.0;
    }

    private static String opt(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }
}
