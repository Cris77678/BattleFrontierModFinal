package com.tuservidor.battlefrontier.round;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tuservidor.battlefrontier.BattleFrontier;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persists the player's original party to disk before the Frontier starts.
 * Used to restore the party if the player disconnects, crashes, or cheats.
 *
 * Format: config/battlefrontier/backup/<uuid>.json
 * Each file contains a list of Cobblemon export strings (one per Pokémon).
 */
public class PartyBackup {

    private static final Gson   GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String DIR  = "config/battlefrontier/backup/";

    // In-memory cache: uuid → list of pokemon export strings
    private static final ConcurrentHashMap<UUID, List<String>> cache = new ConcurrentHashMap<>();

    /**
     * Save the given list of Pokémon as this player's backup.
     * Called before replacing the party with the rental team.
     */
    public static void save(UUID uuid, List<Pokemon> party) {
        List<String> exports = new ArrayList<>();
        for (Pokemon p : party) {
            try {
                var registryAccess = com.tuservidor.battlefrontier.BattleFrontier.SERVER.registryAccess();
                // BUGFIX: saveToJSON modifica el JsonObject in-place y devuelve Unit (Kotlin).
                // El patrón correcto es crear el JsonObject, pasarlo, y luego leerlo.
                com.google.gson.JsonObject obj = new com.google.gson.JsonObject();
                p.saveToJSON(registryAccess, obj);
                if (obj.size() == 0) {
                    BattleFrontier.LOGGER.warn("[Frontier] saveToJSON produced empty object for {} — skipping",
                        p.getSpecies().getName());
                    continue;
                }
                exports.add(obj.toString());
            } catch (Exception e) {
                BattleFrontier.LOGGER.error("[Frontier] Failed to serialize Pokémon for backup", e);
            }
        }
        cache.put(uuid, exports);
        BattleFrontier.runAsync(() -> writeToDisk(uuid, exports));
        BattleFrontier.LOGGER.info("[Frontier] Backed up {} Pokémon for {}", exports.size(), uuid);
    }

    /**
     * Returns true if a backup exists for this player (on disk or in cache).
     */
    public static boolean exists(UUID uuid) {
        if (cache.containsKey(uuid)) return true;
        return Files.exists(file(uuid));
    }

    /**
     * Restore the backed-up party to the player and delete the backup.
     */
    public static void restoreAndDelete(ServerPlayer player) {
        UUID uuid = player.getUUID();
        List<String> exports = cache.get(uuid);

        if (exports == null) {
            // Try loading from disk
            Path f = file(uuid);
            if (!Files.exists(f)) {
                BattleFrontier.LOGGER.warn("[Frontier] No backup found for {}", uuid);
                return;
            }
            try {
                String json = Files.readString(f);
                String[] arr = GSON.fromJson(json, String[].class);
                exports = Arrays.asList(arr);
            } catch (IOException e) {
                BattleFrontier.LOGGER.error("[Frontier] Failed to read backup for {}", uuid, e);
                return;
            }
        }

        // Rebuild Pokémon from JSON strings
        List<Pokemon> restored = new ArrayList<>();
        for (String exportStr : exports) {
            try {
                Pokemon p = new Pokemon();
                var registryAccess = com.tuservidor.battlefrontier.BattleFrontier.SERVER.registryAccess();
                p.loadFromJSON(registryAccess, com.google.gson.JsonParser.parseString(exportStr).getAsJsonObject());
                restored.add(p);
            } catch (Exception e) {
                BattleFrontier.LOGGER.error("[Frontier] Failed to deserialize backup Pokémon", e);
            }
        }

        if (!restored.isEmpty()) {
            var party = Cobblemon.INSTANCE.getStorage().getParty(player);
            party.clearParty();
            for (int i = 0; i < Math.min(restored.size(), 6); i++) {
                party.set(i, restored.get(i));
            }
            BattleFrontier.LOGGER.info("[Frontier] Restored {} Pokémon from backup for {}", restored.size(), uuid);
        }

        delete(uuid);
    }

    public static void delete(UUID uuid) {
        cache.remove(uuid);
        BattleFrontier.runAsync(() -> {
            try { Files.deleteIfExists(file(uuid)); }
            catch (IOException e) { BattleFrontier.LOGGER.error("[Frontier] Failed to delete backup for {}", uuid, e); }
        });
    }

    // ── Disk helpers ──────────────────────────────────────────────────────────

    private static void writeToDisk(UUID uuid, List<String> exports) {
        try {
            Files.createDirectories(Path.of(DIR));
            Files.writeString(file(uuid), GSON.toJson(exports.toArray(new String[0])));
        } catch (IOException e) {
            BattleFrontier.LOGGER.error("[Frontier] Failed to write backup for {}", uuid, e);
        }
    }

    private static Path file(UUID uuid) {
        return Path.of(DIR + uuid + ".json");
    }
}
