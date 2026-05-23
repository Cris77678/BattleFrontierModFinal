package com.tuservidor.battlefrontier.round;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tuservidor.battlefrontier.BattleFrontier;

import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persists per-player completion timestamps for cooldown enforcement.
 * Stored in config/battlefrontier/progress/<uuid>.json
 * Sin Lombok — getters/setters explícitos.
 */
public class FrontierProgress {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String DIR = "config/battlefrontier/progress/";
    private static final ConcurrentHashMap<UUID, PlayerRecord> cache = new ConcurrentHashMap<>();

    public static class PlayerRecord {
        private UUID uuid;
        private long lastCompletionEpoch; // epoch seconds, 0 = never

        public PlayerRecord() {}
        public PlayerRecord(UUID uuid) { this.uuid = uuid; this.lastCompletionEpoch = 0; }

        public UUID getUuid()                    { return uuid; }
        public void setUuid(UUID v)              { this.uuid = v; }
        public long getLastCompletionEpoch()     { return lastCompletionEpoch; }
        public void setLastCompletionEpoch(long v){ this.lastCompletionEpoch = v; }

        public boolean isOnCooldown(int cooldownDays) {
            if (lastCompletionEpoch == 0) return false;
            long cooldownSeconds = (long) cooldownDays * 86400L;
            return Instant.now().getEpochSecond() < lastCompletionEpoch + cooldownSeconds;
        }

        public long daysRemaining(int cooldownDays) {
            long cooldownSeconds = (long) cooldownDays * 86400L;
            long remaining = (lastCompletionEpoch + cooldownSeconds) - Instant.now().getEpochSecond();
            return Math.max(0, (long) Math.ceil(remaining / 86400.0));
        }
    }

    public static PlayerRecord get(UUID uuid) {
        PlayerRecord cached = cache.get(uuid);
        if (cached != null) return cached;

        Path file = file(uuid);
        if (Files.exists(file)) {
            try {
                PlayerRecord loaded = GSON.fromJson(Files.readString(file), PlayerRecord.class);
                if (loaded != null) {
                    PlayerRecord existing = cache.putIfAbsent(uuid, loaded);
                    return existing != null ? existing : loaded;
                }
            } catch (IOException ignored) {}
        }

        PlayerRecord fresh = new PlayerRecord(uuid);
        PlayerRecord existing = cache.putIfAbsent(uuid, fresh);
        return existing != null ? existing : fresh;
    }

    public static void recordCompletion(UUID uuid) {
        PlayerRecord r = get(uuid);
        r.setLastCompletionEpoch(Instant.now().getEpochSecond());
        save(r);
    }

    private static void save(PlayerRecord r) {
        BattleFrontier.runAsync(() -> {
            try {
                Files.createDirectories(Path.of(DIR));
                Files.writeString(file(r.getUuid()), GSON.toJson(r));
            } catch (IOException e) {
                BattleFrontier.LOGGER.error("[Frontier] Failed to save progress for {}", r.getUuid(), e);
            }
        });
    }

    private static Path file(UUID uuid) {
        return Path.of(DIR + uuid + ".json");
    }
}
