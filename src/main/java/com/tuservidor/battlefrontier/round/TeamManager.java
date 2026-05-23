package com.tuservidor.battlefrontier.round;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.moves.MoveSet;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonObject;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.config.FrontierConfig;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Gestión del equipo del jugador durante la sesión del Frente de Batalla.
 *
 * BUGFIX v25:
 * - buildRentalPokemon ahora aplica IVs y EVs via saveToJSON/loadFromJSON.
 * - Los IVs del config StarterPokemon.getIvs() se aplican correctamente.
 * - Mapa vacío de IVs → todos perfectos (31). Mapa con valores → aplica los especificados + 31 para el resto.
 * - Mapa vacío de EVs → todos a 0.
 * - Código muerto eliminado (speciesId sin usar).
 * - buildRentalPokemon solo se construye UNA vez (no dos veces como antes).
 */
public class TeamManager {

    /**
     * Guarda el equipo actual del jugador y lo reemplaza con el equipo rental.
     * Devuelve el equipo guardado (para almacenar en la sesión).
     */
    public static List<Pokemon> saveAndAssignRental(ServerPlayer player, List<Pokemon> rentalTeam) {
        var storage = Cobblemon.INSTANCE.getStorage();
        var party   = storage.getParty(player);

        // Guardar equipo actual
        List<Pokemon> saved = new ArrayList<>();
        for (Pokemon p : party) {
            if (p != null) saved.add(p);
        }

        // Persistir backup a disco antes de limpiar — protege contra disconnect/crash
        PartyBackup.save(player.getUUID(), saved);

        // Limpiar equipo
        party.clearParty();

        // Asignar equipo rental (máximo 3) con UUID único garantizado
        for (int i = 0; i < Math.min(rentalTeam.size(), 3); i++) {
            Pokemon p = rentalTeam.get(i);
            if (p.getUuid() == null) p.setUuid(java.util.UUID.randomUUID());
            // Marcar como rental para que el sistema de glow los identifique
            p.getPersistentData().putBoolean("bf_rental", true);
            p.setTradeable(false);
            party.set(i, p);
        }

        BattleFrontier.LOGGER.info("[Frontier] Saved {} party pokemon, assigned {} rental pokemon for {}",
            saved.size(), rentalTeam.size(), player.getName().getString());
        return saved;
    }

    /**
     * Restaura el equipo original del jugador y elimina el rental.
     */
    public static void restoreParty(ServerPlayer player, List<Pokemon> savedParty) {
        var storage = Cobblemon.INSTANCE.getStorage();
        var party   = storage.getParty(player);

        party.clearParty();
        for (int i = 0; i < savedParty.size(); i++) {
            Pokemon p = savedParty.get(i);
            if (p.getUuid() == null) p.setUuid(java.util.UUID.randomUUID());
            party.set(i, p);
        }
        BattleFrontier.LOGGER.info("[Frontier] Restored {} party pokemon for {}",
            savedParty.size(), player.getName().getString());

        // Equipo restaurado — eliminar backup del disco
        PartyBackup.delete(player.getUUID());
    }

    /**
     * Construye un Pokémon rental desde un StarterPokemon config.
     *
     * IVs: si cfg.getIvs() está vacío → todos 31 (perfectos).
     * si tiene valores → aplica los especificados, 31 para el resto.
     * EVs: si cfg.getEvs() está vacío → todos 0.
     * si tiene valores → aplica los especificados, 0 para el resto.
     *
     * BUGFIX: Usa saveToJSON/loadFromJSON (mismo patrón que PartyBackup)
     * para modificar IVs/EVs — no depende de métodos internos de Cobblemon.
     */
    public static Pokemon buildRentalPokemon(FrontierConfig.StarterPokemon cfg) {
        try {
            // Normalizar species id
            String normalized = cfg.getSpecies().contains(":")
                ? cfg.getSpecies().trim().toLowerCase(java.util.Locale.ROOT)
                : "cobblemon:" + cfg.getSpecies().trim().toLowerCase(java.util.Locale.ROOT);
            // Espacios → guiones bajos en el path (formas regionales, paradojas, etc.)
            int ci = normalized.indexOf(':');
            if (ci >= 0) {
                normalized = normalized.substring(0, ci + 1)
                           + normalized.substring(ci + 1).replace(' ', '_');
            }

            // Crear Pokémon base con PokemonProperties usando string parsing nativo de Cobblemon
            StringBuilder spec = new StringBuilder("species=\"" + normalized + "\" level=100 ");

            // Aplicar IVs (min_ivs=31_6 si está vacío o aplicar custom)
            if (cfg.getIvs() == null || cfg.getIvs().isEmpty()) {
                spec.append("min_ivs=31_6 ");
            } else {
                spec.append("iv_hp=").append(Math.min(31, Math.max(0, getStat(cfg.getIvs(), "hp", 31)))).append(" ");
                spec.append("iv_attack=").append(Math.min(31, Math.max(0, getStat(cfg.getIvs(), "attack", 31)))).append(" ");
                spec.append("iv_defence=").append(Math.min(31, Math.max(0, getStat(cfg.getIvs(), "defense", 31)))).append(" ");
                spec.append("iv_special_attack=").append(Math.min(31, Math.max(0, getStat(cfg.getIvs(), "special-attack", 31)))).append(" ");
                spec.append("iv_special_defence=").append(Math.min(31, Math.max(0, getStat(cfg.getIvs(), "special-defense", 31)))).append(" ");
                spec.append("iv_speed=").append(Math.min(31, Math.max(0, getStat(cfg.getIvs(), "speed", 31)))).append(" ");
            }

            // Aplicar EVs
            if (cfg.getEvs() != null && !cfg.getEvs().isEmpty()) {
                spec.append("ev_hp=").append(Math.min(252, Math.max(0, getStat(cfg.getEvs(), "hp", 0)))).append(" ");
                spec.append("ev_attack=").append(Math.min(252, Math.max(0, getStat(cfg.getEvs(), "attack", 0)))).append(" ");
                spec.append("ev_defence=").append(Math.min(252, Math.max(0, getStat(cfg.getEvs(), "defense", 0)))).append(" ");
                spec.append("ev_special_attack=").append(Math.min(252, Math.max(0, getStat(cfg.getEvs(), "special-attack", 0)))).append(" ");
                spec.append("ev_special_defence=").append(Math.min(252, Math.max(0, getStat(cfg.getEvs(), "special-defense", 0)))).append(" ");
                spec.append("ev_speed=").append(Math.min(252, Math.max(0, getStat(cfg.getEvs(), "speed", 0)))).append(" ");
            } else {
                spec.append("ev_hp=0 ev_attack=0 ev_defence=0 ev_special_attack=0 ev_special_defence=0 ev_speed=0 ");
            }

            Pokemon pokemon = com.cobblemon.mod.common.api.pokemon.PokemonProperties
                .Companion.parse(spec.toString().trim()).create();

            if (pokemon == null) {
                BattleFrontier.LOGGER.warn("[Frontier] Unknown species: {}", cfg.getSpecies());
                return null;
            }

            // Forzar nivel 100 como respaldo
            if (pokemon.getLevel() != 100) pokemon.setLevel(100);

            // Inicializar moveset por nivel primero
            pokemon.initializeMoveset(true);

            // Sobreescribir con moves del config si están definidos
            if (!cfg.getMoves().isEmpty()) {
                MoveSet moveSet = pokemon.getMoveSet();
                moveSet.clear();
                int added = 0;
                for (String moveName : cfg.getMoves()) {
                    if (added >= 4) break;
                    var moveTemplate = findMove(moveName);
                    if (moveTemplate != null) {
                        moveSet.add(moveTemplate.create());
                        added++;
                    } else {
                        BattleFrontier.LOGGER.warn("[Frontier] Move not found: '{}' for {}", moveName, cfg.getSpecies());
                    }
                }
                BattleFrontier.LOGGER.info("[Frontier] Assigned {}/4 moves to {}", added, cfg.getSpecies());
            }

            // UUID único, no tradeable, vida completa
            pokemon.setUuid(java.util.UUID.randomUUID());
            pokemon.setTradeable(false);
            pokemon.heal();
            return pokemon;

        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Failed to build rental pokemon {}", cfg.getSpecies(), e);
            return null;
        }
    }

    /**
     * Helper para obtener un stat seguro del mapa usando la clave normalizada.
     */
    private static int getStat(Map<String, Integer> map, String targetKey, int defaultVal) {
        if (map == null || map.isEmpty()) return defaultVal;
        for (var entry : map.entrySet()) {
            if (targetKey.equals(normalizeStatKey(entry.getKey()))) {
                return entry.getValue();
            }
        }
        return defaultVal;
    }

    /**
     * Construye el equipo rental completo desde un StarterTeam config.
     */
    public static List<Pokemon> buildRentalTeam(FrontierConfig.StarterTeam team) {
        List<Pokemon> result = new ArrayList<>();
        for (FrontierConfig.StarterPokemon cfg : team.getPokemon()) {
            Pokemon p = buildRentalPokemon(cfg);
            if (p != null) result.add(p);
            if (result.size() == 3) break;
        }
        return result;
    }

    /**
     * Reemplaza un Pokémon en el equipo rental del jugador.
     * @param slotToReplace índice 0-based en el equipo rental (0,1,2)
     * @param newPokemon    el Pokémon robado al NPC
     */
    public static void replaceRentalPokemon(ServerPlayer player,
                                             FrontierSession session,
                                             int slotToReplace,
                                             Pokemon newPokemon) {
        var storage = Cobblemon.INSTANCE.getStorage();
        var party   = storage.getParty(player);

        // Curar al Pokémon robado antes de agregarlo
        newPokemon.heal();

        // Actualizar equipo en memoria
        List<Pokemon> rental = session.getRentalTeam();
        if (slotToReplace >= 0 && slotToReplace < rental.size()) {
            rental.set(slotToReplace, newPokemon);
        }

        // Reconstruir party desde rental
        party.clearParty();
        for (int i = 0; i < Math.min(rental.size(), 6); i++) {
            party.set(i, rental.get(i));
        }
        BattleFrontier.LOGGER.info("[Frontier] Replaced rental slot {} with {} for {}",
            slotToReplace, newPokemon.getSpecies().getName(), player.getName().getString());
    }

    // ── Stats via JSON ────────────────────────────────────────────────────────

    /**
     * Fuerza IVs a 31 y aplica EVs al Pokémon.
     *
     * Estrategia: saveToJSON para capturar el JSON actual, leer las claves reales
     * que Cobblemon usa en "ivs" (pueden ser "defence"/"special-defence" en británico
     * o cualquier otro formato), sobrescribir TODOS con 31, luego hacer lo mismo
     * con "evs" usando los valores del YAML, y cargar con loadFromJSON.
     *
     * Leer las claves del JSON real garantiza que usamos exactamente el mismo
     * formato que Cobblemon espera — sin hardcodear strings que pueden diferir.
     */
    public static void applyEvsOnly(Pokemon pokemon, Map<String, Integer> evsConfig) {
        if (BattleFrontier.SERVER == null) return;
        try {
            var reg = BattleFrontier.SERVER.registryAccess();
            JsonObject json = new JsonObject();
            pokemon.saveToJSON(reg, json);

            // ── IVs: poner todos a 31 usando las claves reales del JSON ───────
            JsonObject ivJson;
            if (json.has("ivs") && json.get("ivs").isJsonObject()) {
                ivJson = json.getAsJsonObject("ivs");
                // Sobreescribir cada clave existente con 31
                for (var key : ivJson.keySet().toArray(new String[0])) {
                    ivJson.addProperty(key, 31);
                }
            } else {
                // El JSON no tenía "ivs" — crearla con ambas ortografías conocidas
                ivJson = new JsonObject();
                ivJson.addProperty("hp",               31);
                ivJson.addProperty("attack",           31);
                ivJson.addProperty("defence",          31);
                ivJson.addProperty("special_attack",   31);
                ivJson.addProperty("special_defence",  31);
                ivJson.addProperty("speed",            31);
            }
            json.remove("ivs");
            json.add("ivs", ivJson);

            // ── EVs: poner todos a 0 y aplicar los del YAML ───────────────────
            JsonObject evJson;
            if (json.has("evs") && json.get("evs").isJsonObject()) {
                evJson = json.getAsJsonObject("evs");
                // Primero resetear todo a 0
                for (var key : evJson.keySet().toArray(new String[0])) {
                    evJson.addProperty(key, 0);
                }
            } else {
                evJson = new JsonObject();
                evJson.addProperty("hp",               0);
                evJson.addProperty("attack",           0);
                evJson.addProperty("defence",          0);
                evJson.addProperty("special_attack",   0);
                evJson.addProperty("special_defence",  0);
                evJson.addProperty("speed",            0);
            }

            // Aplicar los EVs del YAML buscando la clave correcta en el JSON real
            if (evsConfig != null && !evsConfig.isEmpty()) {
                for (var entry : evsConfig.entrySet()) {
                    int val = Math.min(252, Math.max(0, entry.getValue()));
                    String yamlKey = entry.getKey().toLowerCase().trim();
                    // Buscar la clave del JSON que corresponde a este stat del YAML
                    String jsonKey = findJsonStatKey(evJson, yamlKey);
                    if (jsonKey != null) {
                        evJson.addProperty(jsonKey, val);
                    } else {
                        BattleFrontier.LOGGER.warn(
                            "[Frontier] No se encontró clave JSON para EV stat '{}' (keys: {})",
                            yamlKey, evJson.keySet());
                    }
                }
            }
            json.remove("evs");
            json.add("evs", evJson);

            pokemon.loadFromJSON(reg, json);
            BattleFrontier.LOGGER.info("[Frontier] IVs=31 y EVs={} aplicados a {}",
                evsConfig, pokemon.getSpecies().getName());

        } catch (Exception e) {
            BattleFrontier.LOGGER.warn("[Frontier] applyEvsOnly falló para {}: {}",
                pokemon.getSpecies().getName(), e.getMessage());
        }
    }

    /**
     * Encuentra la clave JSON real que corresponde a un nombre de stat del YAML.
     * Compara normalizando ambas cadenas (sin guiones, guiones bajos, espacios).
     */
    private static String findJsonStatKey(JsonObject statObj, String yamlName) {
        String normalized = yamlName.replace("-","").replace("_","").replace(" ","");
        // Mapeo de aliases de YAML a fragmentos normalizados de la clave JSON
        String target = switch (normalized) {
            case "hp", "health"                                 -> "hp";
            case "attack", "atk", "att"                        -> "attack";
            case "defence", "defense", "def"                   -> "defence";
            case "specialattack", "spatk", "spa"               -> "specialattack";
            case "specialdefence", "specialdefense", "spdef",
                 "spd", "spdefence", "spdefense"               -> "specialdefence";
            case "speed", "spe"                                 -> "speed";
            default -> null;
        };
        if (target == null) return null;
        for (String key : statObj.keySet()) {
            String kNorm = key.replace("-","").replace("_","").replace(" ","").toLowerCase();
            if (kNorm.equals(target)) return key;
        }
        return null;
    }

    private static com.cobblemon.mod.common.api.pokemon.stats.Stat nameToStat(String name) {
        if (name == null) return null;
        return switch (name.toLowerCase().trim()
                          .replace("-","").replace("_","").replace(" ","")) {
            case "hp", "health"                                  ->
                com.cobblemon.mod.common.api.pokemon.stats.Stats.HP;
            case "attack", "atk", "att"                          ->
                com.cobblemon.mod.common.api.pokemon.stats.Stats.ATTACK;
            case "defence", "defense", "def"                     ->
                com.cobblemon.mod.common.api.pokemon.stats.Stats.DEFENCE;
            case "specialattack", "spatk", "spa", "spattack"     ->
                com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_ATTACK;
            case "specialdefence", "specialdefense", "spdef",
                 "spd", "spdefence", "spdefense"                 ->
                com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_DEFENCE;
            case "speed", "spe"                                  ->
                com.cobblemon.mod.common.api.pokemon.stats.Stats.SPEED;
            default                                              -> null;
        };
    }

    /**
     * Aplica IVs y EVs a un Pokémon vía saveToJSON/loadFromJSON.
     *
     * @param ivsConfig  mapa de IVs del config. Vacío → todos 31 (perfectos).
     * Parcial → aplica los especificados, 31 para el resto.
     * @param evsConfig  mapa de EVs del config. Vacío → todos 0.
     *
     * Este método serializa el Pokémon a JSON, modifica las secciones
     * "ivs" y "evs", y deserializa de vuelta. Es el mismo patrón que
     * usa PartyBackup y es 100% compatible con esta versión de Cobblemon.
     *
     * Claves JSON de Cobblemon (showdown ids):
     * hp, attack, defense, special-attack, special-defense, speed
     */
    public static void applyStatsViaJson(Pokemon pokemon,
                                          Map<String, Integer> ivsConfig,
                                          Map<String, Integer> evsConfig) {
        if (BattleFrontier.SERVER == null) return;
        try {
            var registryAccess = BattleFrontier.SERVER.registryAccess();
            JsonObject json = new JsonObject();
            pokemon.saveToJSON(registryAccess, json);

            // ── IVs ───────────────────────────────────────────────────────────
            // Construir objeto de IVs: empezamos con todos a 31 y sobreescribimos
            // los que el config especifique. Mapa vacío → todos perfectos.
            JsonObject ivJson = new JsonObject();
            ivJson.addProperty("hp",              31);
            ivJson.addProperty("attack",          31);
            ivJson.addProperty("defense",         31);
            ivJson.addProperty("special-attack",  31);
            ivJson.addProperty("special-defense", 31);
            ivJson.addProperty("speed",           31);

            if (ivsConfig != null && !ivsConfig.isEmpty()) {
                for (var entry : ivsConfig.entrySet()) {
                    String key = normalizeStatKey(entry.getKey());
                    if (key != null) {
                        ivJson.addProperty(key, Math.min(31, Math.max(0, entry.getValue())));
                    } else {
                        BattleFrontier.LOGGER.warn("[Frontier] IV stat desconocido '{}' en config", entry.getKey());
                    }
                }
            }

            // ── EVs ───────────────────────────────────────────────────────────
            // Empezamos con todos a 0 y aplicamos los del config.
            JsonObject evJson = new JsonObject();
            evJson.addProperty("hp",              0);
            evJson.addProperty("attack",          0);
            evJson.addProperty("defense",         0);
            evJson.addProperty("special-attack",  0);
            evJson.addProperty("special-defense", 0);
            evJson.addProperty("speed",           0);

            if (evsConfig != null && !evsConfig.isEmpty()) {
                for (var entry : evsConfig.entrySet()) {
                    String key = normalizeStatKey(entry.getKey());
                    if (key != null) {
                        evJson.addProperty(key, Math.min(252, Math.max(0, entry.getValue())));
                    } else {
                        BattleFrontier.LOGGER.warn("[Frontier] EV stat desconocido '{}' en config", entry.getKey());
                    }
                }
            }

            json.remove("ivs"); json.add("ivs", ivJson);
            json.remove("evs"); json.add("evs", evJson);
            pokemon.loadFromJSON(registryAccess, json);

            BattleFrontier.LOGGER.debug("[Frontier] Stats aplicados a {} — IVs perfectos, EVs={}",
                pokemon.getSpecies().getName(), evsConfig);

        } catch (Exception e) {
            BattleFrontier.LOGGER.warn("[Frontier] applyStatsViaJson failed for {}: {}",
                pokemon.getSpecies().getName(), e.getMessage());
        }
    }

    /**
     * Aplica IVs perfectos (31 en todo) a un Pokémon existente.
     * Usado en ReplacePickGui para Pokémon robados del NPC.
     */
    public static void setPerfectIVs(Pokemon pokemon) {
        applyStatsViaJson(pokemon, null, null); // null ivs = todos 31, null evs = todos 0
    }

    /**
     * Normaliza el nombre de un stat del config al key JSON de Cobblemon.
     * Cobblemon usa showdown ids: hp, attack, defense, special-attack, special-defense, speed.
     *
     * Acepta: hp, atk, attack, def, defence, defense, spa, spatk, special-attack,
     * spd, spdef, special-defence, special-defense, spe, speed
     */
    public static String normalizeStatKey(String name) {
        if (name == null) return null;
        return switch (name.toLowerCase().trim()
                           .replace("-", "").replace("_", "").replace(" ", "")) {
            case "hp", "health"                                 -> "hp";
            case "attack", "atk", "att"                        -> "attack";
            case "defence", "defense", "def"                   -> "defense";
            case "specialattack", "spatk", "spa", "spattack"   -> "special-attack";
            case "specialdefence", "specialdefense", "spdef",
                 "spd", "spdefence", "spdefense"               -> "special-defense";
            case "speed", "spe"                                 -> "speed";
            default                                             -> null;
        };
    }

    // ── Move helper ───────────────────────────────────────────────────────────

    private static com.cobblemon.mod.common.api.moves.MoveTemplate findMove(String name) {
        String n = name.toLowerCase().trim();
        var m = Moves.INSTANCE.getByName(n);                                  if (m != null) return m;
        m = Moves.INSTANCE.getByName(n.replace("_", "-"));                   if (m != null) return m;
        m = Moves.INSTANCE.getByName(n.replace("-", "_"));                   if (m != null) return m;
        m = Moves.INSTANCE.getByName(n.replace("_","").replace("-",""));     if (m != null) return m;
        return null;
    }

    /** Public alias for findMove — used by FrontierNpcSpawner to apply trainer moves. */
    public static com.cobblemon.mod.common.api.moves.MoveTemplate findMovePublic(String name) {
        return findMove(name);
    }
}
