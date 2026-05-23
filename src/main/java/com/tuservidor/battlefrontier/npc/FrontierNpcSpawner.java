package com.tuservidor.battlefrontier.npc;

import com.cobblemon.mod.common.api.npc.NPCClass;
import com.cobblemon.mod.common.api.npc.NPCClasses;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.storage.party.NPCPartyStore;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.config.FrontierConfig;
import com.tuservidor.battlefrontier.round.FrontierSession;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.LinkedHashMap;

/**
 * Spawns trainer NPC entities for the Battle Frontier.
 *
 * Changes v2:
 *  - NPC Pokémon use scaled level from roundForScaledLevel config.
 *  - Support for "held_item" field in trainer YAML (enables NPC auto-mega).
 */
public class FrontierNpcSpawner {

    public  static final String FRONTIER_TAG   = "bf_frontier";
    private static final String TRAINER_ID_TAG = "bf_trainer=";
    private static final Path   TRAINERS_DIR   = Path.of("config/battlefrontier/trainers");
    private static final int    TEAM_SIZE      = 3;

    public static UUID spawnTrainer(ServerPlayer player, FrontierSession session, String trainerId) {
        try {
            ServerLevel level = player.serverLevel();

            // Determinar posición de spawn: usar arena si está disponible, si no frente al jugador
            com.tuservidor.battlefrontier.arena.FrontierArena arena =
                com.tuservidor.battlefrontier.arena.FrontierArenaManager
                    .findByCurrentPlayer(player.getUUID())
                    .orElse(null);

            Vec3 pos;
            float npcYaw;
            if (arena != null && arena.hasNpcSpawn()) {
                pos = arena.getNpcSpawnVec();
                npcYaw = arena.getNpcSpawnYaw();
                // Si la arena tiene dimensión diferente, cambiar de level
                if (arena.getWorldKey() != null) {
                    var levelKey = net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.DIMENSION,
                        net.minecraft.resources.ResourceLocation.parse(arena.getWorldKey()));
                    ServerLevel arenaLevel = BattleFrontier.SERVER.getLevel(levelKey);
                    if (arenaLevel != null) level = arenaLevel;
                }
                BattleFrontier.LOGGER.info("[Frontier] Spawning NPC at arena '{}' npc spawn: {}", arena.getName(), pos);
            } else {
                pos = getFrontPosition(player);
                npcYaw = player.getYHeadRot();
                BattleFrontier.LOGGER.info("[Frontier] Spawning NPC in front of player (no arena): {}", pos);
            }

            TrainerDef def = loadTrainer(trainerId);
            if (def == null) {
                BattleFrontier.LOGGER.error("[Frontier] Trainer '{}' not found in trainers dir", trainerId);
                return null;
            }

            // ── Calcular nivel efectivo segun ronda de la sesion ──────────────
            FrontierConfig cfg = FrontierConfig.get();

            int npcLevel;
            if (session != null && session.getCurrentRound() >= cfg.getRoundForScaledLevel()) {
                npcLevel = cfg.getLevelScaled();
                BattleFrontier.LOGGER.info("[Frontier] Round {} >= {} -> NPC level {}",
                    session.getCurrentRound(), cfg.getRoundForScaledLevel(), npcLevel);
            } else {
                npcLevel = 100;
            }

            List<PokemonDef> selected = pickRandom(def.pokemon, TEAM_SIZE);
            if (selected.isEmpty()) {
                BattleFrontier.LOGGER.error("[Frontier] Trainer '{}' has no Pokemon defined", trainerId);
                return null;
            }

            NPCEntity npc = new NPCEntity(level);
            NPCClass npcClass = Optional.ofNullable(NPCClasses.INSTANCE.getByName("standard"))
                .orElse(NPCClasses.INSTANCE.random());
            npc.setNpc(npcClass);
            npc.moveTo(pos.x, pos.y, pos.z, npcYaw, 0);
            npc.setYHeadRot(npcYaw);
            npc.addTag(FRONTIER_TAG);
            npc.addTag(TRAINER_ID_TAG + trainerId);
            npc.setCustomName(Component.literal("§6[Frente] §e" + def.name));
            npc.setCustomNameVisible(true);
            // BUGFIX: Calcular skill antes de llamar setSkill (solo una vez).
            // La llamada previa a setSkill(3) era sobreescrita siempre — eliminada.
            int npcSkill;
            if (session != null && session.getCurrentRound() >= cfg.getRoundForScaledLevel()) {
                npcSkill = 5; // Máxima dificultad en rondas de alto nivel
            } else if (session != null && session.getCurrentRound() >= 4) {
                npcSkill = 4; // Dificultad alta desde ronda 4
            } else {
                npcSkill = 3; // Dificultad media en rondas iniciales
            }
            npc.setSkill(npcSkill);
            BattleFrontier.LOGGER.info("[Frontier] NPC skill set to {} for round {}",
                npcSkill, session != null ? session.getCurrentRound() : 1);
            // Nota: CobblemonNPCs usa formato SINGLES (1v1) por defecto.
            // No se necesita setBattleFormat — NPCEntity no expone ese método.
            npc.setInvulnerable(true);
            npc.setPersistenceRequired();
            npc.setNoAi(true);

            NPCPartyStore party = new NPCPartyStore(npc);
            int slot = 0;
            for (PokemonDef pd : selected) {
                Pokemon pokemon = buildPokemon(pd, npcLevel);
                if (pokemon != null) {
                    party.set(slot++, pokemon);
                    BattleFrontier.LOGGER.info("[Frontier]   Slot {}: {} lv{} heldItem={}",
                        slot, pd.species, npcLevel, pd.heldItem != null ? pd.heldItem : "none");
                }
            }
            party.initialize();
            npc.setParty(party);

            if (!level.addFreshEntity(npc)) {
                BattleFrontier.LOGGER.error("[Frontier] addFreshEntity returned false for '{}'", trainerId);
                return null;
            }

            // El aura ROJA se aplica a los Pokémon del NPC (no al NPC entity) en
            // BATTLE_STARTED_POST vía reapplyNpcGlow(), cuando ya tienen entidades activas.
            BattleFrontier.LOGGER.info("[Frontier] Spawned '{}' (UUID: {}) for {} — interact to battle",
                trainerId, npc.getUUID(), player.getName().getString());
            return npc.getUUID();

        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Error spawning trainer '{}'", trainerId, e);
            return null;
        }
    }

    public static void despawnNpc(ServerPlayer player, UUID npcUuid) {
        if (npcUuid == null) return;
        // Buscar en todos los niveles — el NPC puede estar en la dimensión de la arena
        for (var level : BattleFrontier.SERVER.getAllLevels()) {
            Entity entity = level.getEntity(npcUuid);
            if (entity != null) {
                entity.discard();
                BattleFrontier.LOGGER.info("[Frontier] Despawned NPC {}", npcUuid);
                return;
            }
        }
        BattleFrontier.LOGGER.warn("[Frontier] Could not find NPC {} to despawn", npcUuid);
    }

    public static boolean isFrontierNpc(Entity entity) {
        return entity instanceof NPCEntity && entity.getTags().contains(FRONTIER_TAG);
    }

    public static String getTrainerId(Entity entity) {
        return entity.getTags().stream()
            .filter(t -> t.startsWith(TRAINER_ID_TAG))
            .map(t -> t.substring(TRAINER_ID_TAG.length()))
            .findFirst().orElse(null);
    }

    // ── YAML loading ──────────────────────────────────────────────────────────

    private static TrainerDef loadTrainer(String trainerId) {
        if (!Files.exists(TRAINERS_DIR)) {
            BattleFrontier.LOGGER.warn("[Frontier] Trainers dir not found at {}", TRAINERS_DIR);
            return null;
        }
        try (var stream = Files.list(TRAINERS_DIR)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".yml")).toList()) {
                try (Reader r = Files.newBufferedReader(file)) {
                    Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
                    Object root = yaml.load(r);
                    if (!(root instanceof Map<?, ?> rootMap)) continue;
                    Object trainersObj = rootMap.get("trainers");
                    if (!(trainersObj instanceof List<?> trainerList)) continue;

                    for (Object entry : trainerList) {
                        if (!(entry instanceof Map<?, ?> trainerMap)) continue;
                        String id = String.valueOf(trainerMap.get("trainer_id"));
                        if (!trainerId.equals(id)) continue;

                        Object nameObj = trainerMap.get("trainer_name");
                        String name = nameObj != null ? String.valueOf(nameObj) : trainerId;

                        List<PokemonDef> pokemon = new ArrayList<>();
                        Object teamObj = trainerMap.get("pokemon_team");
                        if (teamObj instanceof List<?> teamList) {
                            for (Object pkEntry : teamList) {
                                if (!(pkEntry instanceof Map<?, ?> pkMap)) continue;

                                Object speciesObj = pkMap.get("species");
                                String species = speciesObj != null
                                    ? String.valueOf(speciesObj) : "cobblemon:magikarp";

                                int yamlLevel = 100;
                                Object lvlObj = pkMap.get("level");
                                if (lvlObj instanceof Number) yamlLevel = ((Number) lvlObj).intValue();

                                // held_item field — optional, enables auto-mega
                                Object heldObj = pkMap.get("held_item");
                                String heldItem = heldObj != null ? String.valueOf(heldObj) : null;

                                // nature — optional
                                Object natureObj = pkMap.get("nature");
                                String nature = natureObj != null ? String.valueOf(natureObj) : null;

                                // ability — optional
                                Object abilityObj = pkMap.get("ability");
                                String ability = abilityObj != null ? String.valueOf(abilityObj) : null;

                                // moves — optional list
                                List<String> moves = new ArrayList<>();
                                Object movesObj = pkMap.get("moves");
                                if (movesObj instanceof List<?> moveList) {
                                    for (Object mv : moveList) {
                                        if (mv != null) moves.add(String.valueOf(mv));
                                    }
                                }

                                // ivs — optional map (hp, atk, def, spa, spd, spe)
                                Map<String, Integer> ivs = new LinkedHashMap<>();
                                Object ivsObj = pkMap.get("ivs");
                                if (ivsObj instanceof Map<?, ?> ivsMap) {
                                    for (var e : ivsMap.entrySet()) {
                                        if (e.getValue() instanceof Number n)
                                            ivs.put(String.valueOf(e.getKey()), n.intValue());
                                    }
                                }

                                // evs — optional map
                                Map<String, Integer> evs = new LinkedHashMap<>();
                                Object evsObj = pkMap.get("evs");
                                if (evsObj instanceof Map<?, ?> evsMap) {
                                    for (var e : evsMap.entrySet()) {
                                        if (e.getValue() instanceof Number n)
                                            evs.put(String.valueOf(e.getKey()), n.intValue());
                                    }
                                }

                                pokemon.add(new PokemonDef(species, yamlLevel, heldItem,
                                    nature, ability, moves, ivs, evs));
                            }
                        }
                        BattleFrontier.LOGGER.info("[Frontier] Loaded trainer '{}' ({} Pokemon) from {}",
                            trainerId, pokemon.size(), file.getFileName());
                        return new TrainerDef(id, name, pokemon);
                    }
                } catch (Exception e) {
                    BattleFrontier.LOGGER.warn("[Frontier] Could not read {}: {}", file, e.getMessage());
                }
            }
        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Failed to scan trainers dir", e);
        }
        BattleFrontier.LOGGER.error("[Frontier] Trainer '{}' not found in battlefrontier/trainers/", trainerId);
        return null;
    }

    // ── Pokemon building ──────────────────────────────────────────────────────

    private static Pokemon buildPokemon(PokemonDef pd, int level) {
        try {
            String normalized = pd.species.trim().toLowerCase(Locale.ROOT);
            if (!normalized.contains(":")) normalized = "cobblemon:" + normalized;
            // Formas regionales y nombres compuestos usan guión bajo, no espacio.
            // Ej: "cobblemon:raging bolt" → "cobblemon:raging_bolt"
            //     "cobblemon:iron valiant" → "cobblemon:iron_valiant"
            // Reemplazar espacios solo en la parte del path (después de ":").
            int colonIdx = normalized.indexOf(':');
            if (colonIdx >= 0) {
                String namespace = normalized.substring(0, colonIdx);
                String path = normalized.substring(colonIdx + 1).replace(' ', '_');
                normalized = namespace + ":" + path;
            }

            // Spec string: species, level, nature, ability e IVs perfectos via min_ivs=31_6
            // min_ivs=31_6 es el atributo nativo de Cobblemon para IVs perfectos —
            // más fiable que applyStatsViaJson ya que se aplica en create() sin loadFromJSON.
            StringBuilder spec = new StringBuilder("species=\"" + normalized + "\" level=" + level);
            if (pd.nature != null && !pd.nature.isBlank()) {
                spec.append(" nature=").append(pd.nature.trim().toLowerCase(Locale.ROOT));
            }
            if (pd.ability != null && !pd.ability.isBlank()) {
                spec.append(" ability=").append(pd.ability.trim().toLowerCase(Locale.ROOT));
            }
            // IVs perfectos via atributo nativo — no depende de saveToJSON/loadFromJSON
            if (pd.ivs == null || pd.ivs.isEmpty()) {
                spec.append(" min_ivs=31_6");
            } else {
                // IVs custom desde el YAML
                spec.append(" iv_hp=").append(clamp(pd.ivs.getOrDefault("hp", 31), 0, 31));
                spec.append(" iv_attack=").append(clamp(pd.ivs.getOrDefault("attack",
                    pd.ivs.getOrDefault("atk", 31)), 0, 31));
                spec.append(" iv_defence=").append(clamp(pd.ivs.getOrDefault("defense",
                    pd.ivs.getOrDefault("def", 31)), 0, 31));
                spec.append(" iv_special_attack=").append(clamp(pd.ivs.getOrDefault("special-attack",
                    pd.ivs.getOrDefault("spa", 31)), 0, 31));
                spec.append(" iv_special_defence=").append(clamp(pd.ivs.getOrDefault("special-defense",
                    pd.ivs.getOrDefault("spd", 31)), 0, 31));
                spec.append(" iv_speed=").append(clamp(pd.ivs.getOrDefault("speed",
                    pd.ivs.getOrDefault("spe", 31)), 0, 31));
            }

            Pokemon pokemon = PokemonProperties.Companion.parse(spec.toString()).create();
            if (pokemon == null) return null;

            if (pokemon.getLevel() != level) pokemon.setLevel(level);

            // Held item
            if (pd.heldItem != null && !pd.heldItem.isBlank()) {
                try {
                    ResourceLocation itemKey = ResourceLocation.tryParse(pd.heldItem.trim());
                    if (itemKey != null) {
                        var item = BuiltInRegistries.ITEM.get(itemKey);
                        if (item != null && !item.equals(net.minecraft.world.item.Items.AIR)) {
                            pokemon.swapHeldItem(new ItemStack(item), false, false);
                        } else {
                            BattleFrontier.LOGGER.warn("[Frontier] Unknown item '{}', skipping", pd.heldItem);
                        }
                    }
                } catch (Exception e) {
                    BattleFrontier.LOGGER.warn("[Frontier] held_item error '{}': {}", pd.heldItem, e.getMessage());
                }
            }

            pokemon.setTradeable(false);

            // EVs via applyStatsViaJson — solo EVs, IVs ya están fijados por el spec
            // Se aplica ANTES de asignar moves para evitar que loadFromJSON los borre.
            if (pd.evs != null && !pd.evs.isEmpty()) {
                com.tuservidor.battlefrontier.round.TeamManager.applyEvsOnly(pokemon, pd.evs);
                BattleFrontier.LOGGER.info("[Frontier] EVs aplicados a {}: {}", normalized, pd.evs);
            } else {
                com.tuservidor.battlefrontier.round.TeamManager.applyEvsOnly(pokemon, null);
            }

            // Moves — DESPUÉS de applyEvsOnly para que loadFromJSON no los sobreescriba
            if (pd.moves != null && !pd.moves.isEmpty()) {
                var moveSet = pokemon.getMoveSet();
                moveSet.clear();
                int added = 0;
                for (String moveName : pd.moves) {
                    if (added >= 4) break;
                    var template = com.tuservidor.battlefrontier.round.TeamManager.findMovePublic(moveName);
                    if (template != null) { moveSet.add(template.create()); added++; }
                    else BattleFrontier.LOGGER.warn("[Frontier] Move desconocido '{}' para {}", moveName, normalized);
                }
                BattleFrontier.LOGGER.info("[Frontier] Moves {}/4 asignados a {}", added, normalized);
            }

            return pokemon;

        } catch (Exception e) {
            BattleFrontier.LOGGER.warn("[Frontier] No se pudo construir '{}': {}", pd.species, e.getMessage());
            return null;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static <T> List<T> pickRandom(List<T> source, int count) {
        if (source.isEmpty()) return List.of();
        List<T> copy = new ArrayList<>(source);
        Collections.shuffle(copy);
        return copy.subList(0, Math.min(count, copy.size()));
    }

    private static Vec3 getFrontPosition(ServerPlayer player) {
        double yawRad = Math.toRadians(player.getYRot());
        return new Vec3(
            player.getX() - Math.sin(yawRad) * 2.5,
            player.getY(),
            player.getZ() + Math.cos(yawRad) * 2.5);
    }

    private record TrainerDef(String id, String name, List<PokemonDef> pokemon) {}

    /** Pokemon definition read from the trainer YAML file. */
    private record PokemonDef(
        String species,
        int level,
        String heldItem,
        String nature,
        String ability,
        List<String> moves,
        Map<String, Integer> ivs,
        Map<String, Integer> evs
    ) {}
}
