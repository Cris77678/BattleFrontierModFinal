package com.tuservidor.battlefrontier.round;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.entity.npc.NPCBattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.config.FrontierConfig;
import com.tuservidor.battlefrontier.gui.StealPickGui;
import com.tuservidor.battlefrontier.npc.FrontierNpcSpawner;
import kotlin.Unit;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/**
 * Core state machine for the Battle Frontier.
 *
 * Responsibilities:
 *  - Pick a random trainer from the pool each round
 *  - Spawn the NPC at the player's position
 *  - Listen to BATTLE_STARTED_POST to trigger NPC auto-mega-evolution
 *  - Listen to BATTLE_VICTORY events to detect win/loss
 *  - Handle team steal flow after win
 *  - Handle completion (cooldown + rewards) or failure (restore party)
 *
 * Changes v2:
 *  - Auto-mega-evolution for NPC: on BATTLE_STARTED_POST, if any NPC Pokemon
 *    carries a held item whose ID matches an entry in the config's npcMegaStones
 *    map, MegaShowdown's Effect API is called to apply the mega-evolution aspect
 *    and register a revert on battle end — no MegaShowdown data component needed.
 */
public class FrontierManager {

    public static void register() {
        // Detectar victoria de batalla
        CobblemonEvents.BATTLE_VICTORY.subscribe(Priority.NORMAL, evt -> {
            handleBattleVictory(evt.getBattle(), new ArrayList<>(evt.getWinners()));
            return Unit.INSTANCE;
        });

        // Auto-mega para el NPC al inicio de la batalla + reforzar aura ROJA en NPC
        // + reforzar aura AZUL en Pokémon rental del jugador.
        // En Cobblemon, al entrar en batalla los Pokémon pueden recibir nuevas entidades
        // de batalla — el glow aplicado antes de la batalla puede perderse. Reaplicar aquí.
        CobblemonEvents.BATTLE_STARTED_POST.subscribe(Priority.NORMAL, evt -> {
            tryAutoMegaNpc(evt.getBattle());
            reapplyNpcGlow(evt.getBattle());
            reapplyPlayerRentalGlow(evt.getBattle());
            return Unit.INSTANCE;
        });

        // Gestionar aura AZUL cuando un Pokemon sale a la batalla o al mundo.
        // Casos:
        //  A) Jugador tiene sesion activa -> aplicar aura (Pokemon del rental)
        //  B) Sesion terminada pero Pokemon tiene tag bf_rental ->
        //     quitar el tag Y el aura (el jugador ya termino el Frente,
        //     el Pokemon es suyo libremente — no deberia seguir marcado)
        CobblemonEvents.POKEMON_SENT_POST.subscribe(Priority.NORMAL, evt -> {
            var pokemonEntity = evt.getPokemonEntity();
            var pokemon = pokemonEntity.getPokemon();

            // ── Pokémon del jugador: aura AZUL si es rental ───────────────────
            var owner = pokemon.getOwnerPlayer();
            if (owner != null) {
                boolean hasActiveSession = FrontierSession.has(owner.getUUID());
                boolean hasRentalTag = pokemon.getPersistentData().getBoolean("bf_rental");
                net.minecraft.server.level.ServerLevel entityLevel =
                    findEntityLevel(pokemonEntity.getUUID());
                net.minecraft.server.level.ServerLevel level =
                    entityLevel != null ? entityLevel : owner.serverLevel();

                if (hasActiveSession && hasRentalTag) {
                    com.tuservidor.battlefrontier.glow.FrontierGlow.applyStolenGlow(pokemonEntity, level);
                } else if (!hasActiveSession && hasRentalTag) {
                    pokemon.getPersistentData().remove("bf_rental");
                    com.tuservidor.battlefrontier.glow.FrontierGlow.removeGlow(pokemonEntity, level);
                    BattleFrontier.LOGGER.info("[Frontier] Cleaned bf_rental tag from {} (session ended)",
                        pokemon.getSpecies().getName());
                }
                return Unit.INSTANCE;
            }

            // ── Pokémon del NPC: aura ROJA si el NPC tiene tag bf_frontier ────
            // Los Pokémon del NPC no tienen ownerPlayer, pero su entidad está vinculada
            // al NPC. Buscamos si hay una sesión activa con este NPC y aplicamos el glow.
            // La forma más directa: buscar en todas las sesiones activas si alguna NPC
            // entity tiene Pokémon de este UUID, o simplemente verificar si el Pokémon
            // pertenece a un NPC con tag bf_frontier en su party.
            try {
                for (var lvl : BattleFrontier.SERVER.getAllLevels()) {
                    var npcEntity = lvl.getEntity(pokemonEntity.getUUID());
                    // El Pokémon del NPC tiene como "owner" una NPCEntity — no un player.
                    // Cobblemon expone esto mediante pokemon.getNpc() o via entity owner.
                    // Alternativa robusta: buscar en sesiones activas si algún NPC tiene este pokemon.
                    break;
                }

                // Approach robusto: verificar si alguna FrontierSession tiene un NPC activo
                // y si ese NPC tiene este Pokémon en su party.
                for (FrontierSession session : FrontierSession.all()) {
                    UUID npcUuid = session.getActiveNpcEntityUuid();
                    if (npcUuid == null) continue;
                    for (var lvl : BattleFrontier.SERVER.getAllLevels()) {
                        var entity = lvl.getEntity(npcUuid);
                        if (!(entity instanceof com.cobblemon.mod.common.entity.npc.NPCEntity npc)) continue;
                        var party = npc.getParty();
                        if (party == null) continue;
                        boolean belongsToNpc = false;
                        for (var p : party) {
                            if (p != null && p.getUuid() != null
                                    && p.getUuid().equals(pokemon.getUuid())) {
                                belongsToNpc = true;
                                break;
                            }
                        }
                        if (belongsToNpc) {
                            net.minecraft.server.level.ServerLevel entityLevel =
                                findEntityLevel(pokemonEntity.getUUID());
                            net.minecraft.server.level.ServerLevel glowLevel =
                                entityLevel != null ? entityLevel : lvl;
                            com.tuservidor.battlefrontier.glow.FrontierGlow.applyNpcGlow(
                                pokemonEntity, glowLevel);
                            BattleFrontier.LOGGER.info("[Frontier] NPC pokemon sent glow (RED): {}",
                                pokemon.getSpecies().getName());
                            return Unit.INSTANCE;
                        }
                        break;
                    }
                }
            } catch (Exception e) {
                BattleFrontier.LOGGER.warn("[Frontier] POKEMON_SENT_POST NPC glow error: {}", e.getMessage());
            }

            return Unit.INSTANCE;
        });
    }

    // ── Auto-mega NPC ─────────────────────────────────────────────────────────

    /**
     * Re-aplica el aura AZUL a los Pokémon rental del jugador al inicio de la batalla.
     * En Cobblemon, las entidades de Pokémon en batalla pueden ser distintas a las del mundo —
     * el glow aplicado antes puede haberse perdido. Reaplicar en BATTLE_STARTED_POST garantiza
     * que el jugador siempre vea el aura azul en sus Pokémon durante el combate.
     */
    private static void reapplyPlayerRentalGlow(PokemonBattle battle) {
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof PlayerBattleActor pba)) continue;
            ServerPlayer player = pba.getEntity();
            if (player == null) continue;
            if (!FrontierSession.has(player.getUUID())) continue;

            pba.getPokemonList().forEach(bp -> {
                if (bp == null) return;
                var pokemon = bp.getOriginalPokemon();
                if (pokemon == null) return;
                if (!pokemon.getPersistentData().getBoolean("bf_rental")) return;
                var entity = pokemon.getEntity();
                if (entity == null) return;
                for (var lvl : BattleFrontier.SERVER.getAllLevels()) {
                    if (lvl.getEntity(entity.getUUID()) != null) {
                        com.tuservidor.battlefrontier.glow.FrontierGlow.applyStolenGlow(
                            entity, (net.minecraft.server.level.ServerLevel) lvl);
                        BattleFrontier.LOGGER.info("[Frontier] Player rental glow reapplied: {}",
                            pokemon.getSpecies().getName());
                        break;
                    }
                }
            });
        }
    }

    /**
     * Re-aplica el aura ROJA a los Pokemon del NPC cuando la batalla comenzó.
     * En BATTLE_STARTED_POST los BattlePokemon ya tienen entidades activas en el mundo.
     */
    private static void reapplyNpcGlow(PokemonBattle battle) {
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof NPCBattleActor npcActor)) continue;
            if (npcActor.getNpc() == null) continue;
            if (!npcActor.getNpc().getTags().contains("bf_frontier")) continue;

            npcActor.getPokemonList().forEach(bp -> {
                if (bp == null) return;
                // Intentar obtener la entidad de batalla (bp.getEntity()) primero,
                // luego fallback al pokemon original. En BATTLE_STARTED_POST la entidad
                // puede no estar activa todavía — por eso también manejamos esto
                // en POKEMON_SENT_POST.
                com.cobblemon.mod.common.entity.pokemon.PokemonEntity entity = null;
                try { entity = bp.getEntity(); } catch (Exception ignored) {}
                if (entity == null) {
                    var orig = bp.getOriginalPokemon();
                    if (orig != null) { try { entity = orig.getEntity(); } catch (Exception ignored) {} }
                }
                if (entity == null) return;
                net.minecraft.server.level.ServerLevel lvl = findEntityLevel(entity.getUUID());
                if (lvl == null) return;
                com.tuservidor.battlefrontier.glow.FrontierGlow.applyNpcGlow(entity, lvl);
                BattleFrontier.LOGGER.info("[Frontier] NPC battle glow (RED): {}",
                    bp.getOriginalPokemon() != null
                        ? bp.getOriginalPokemon().getSpecies().getName() : "?");
            });
        }
    }

    /**
     * Aplica mega-evolución a los Pokémon NPC del Frente de Batalla usando la
     * API oficial de CobblemonMegaShowdown.
     *
     * Estrategia correcta (v25):
     *  1. Usar MegaGimmick.megaEvolveInBattle(pokemon, battlePokemon) — el método
     *     oficial que lee los DataComponents del held item (REGISTRY_TYPE_COMPONENT
     *     y RESOURCE_LOCATION_COMPONENT) para localizar el MegaGimmick en el
     *     datapack y aplicar los aspects correctos según aspect_conditions.
     *
     *  2. Fallback al config npcMegaStones (para ítems vanilla sin DataComponents):
     *     Si el ítem no tiene DataComponents de MegaShowdown, se usa el mapa
     *     item_id → aspecto del config, pero se aplica via Effect.getEffect() +
     *     AspectUtils.appendRevertDataPokemon() — el mismo pipeline interno.
     *
     *  El revert es automático porque megaEvolveInBattle registra "battle_end_revert"
     *  que MegaShowdown limpia en el evento BATTLE_VICTORY/LOSS.
     *
     *  Para NPCs, el revert extra en removeRentalGlow() garantiza limpieza incluso
     *  si el evento de Cobblemon se dispara antes que el de MegaShowdown.
     */
    private static void tryAutoMegaNpc(PokemonBattle battle) {
        // Localizar actores NPC y jugador
        NPCBattleActor npcActor = null;
        PlayerBattleActor playerActor = null;
        for (BattleActor actor : battle.getActors()) {
            if (actor instanceof NPCBattleActor nba) npcActor = nba;
            if (actor instanceof PlayerBattleActor pba) playerActor = pba;
        }
        if (npcActor == null || playerActor == null) return;

        // Verificar NPC del Frente
        if (npcActor.getNpc() == null) return;
        if (!npcActor.getNpc().getTags().contains("bf_frontier")) return;

        // Verificar sesión activa
        ServerPlayer player = playerActor.getEntity();
        if (player == null) return;
        if (FrontierSession.get(player.getUUID()) == null) return;

        // Mapa de fallback del config (para ítems sin DataComponents de MSD)
        Map<String, String> megaStonesFallback = FrontierConfig.get().getNpcMegaStones();

        npcActor.getPokemonList().forEach(bp -> {
            if (bp == null) return;
            Pokemon pokemon = bp.getOriginalPokemon();
            if (pokemon == null) return;

            ItemStack heldItem = pokemon.heldItem();
            if (heldItem == null || heldItem.isEmpty()) return;

            String speciesName = pokemon.getSpecies().getName();

            try {
                // ── Estrategia 1: API oficial MegaShowdown ────────────────────
                // MegaGimmick.megaEvolveInBattle lee los DataComponents del item
                // (REGISTRY_TYPE_COMPONENT + RESOURCE_LOCATION_COMPONENT) para
                // encontrar el MegaGimmick correcto en el datapack registry y
                // aplica los aspects via applyEffectsBattle + registra revert.
                com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick
                    .megaEvolveInBattle(pokemon, bp);

                // Verificar que la mega se aplicó (el Pokémon tiene el aspecto ahora)
                boolean megaApplied = pokemon.getAspects().stream()
                    .anyMatch(a -> a.contains("mega_evolution") && !a.contains("none"));

                if (megaApplied) {
                    BattleFrontier.LOGGER.info(
                        "[Frontier] Auto-mega (API oficial) aplicado a NPC {}: aspects={}",
                        speciesName, pokemon.getAspects());
                    return; // Listo, no necesitamos el fallback
                }

                // ── Estrategia 2: Fallback por config (ítems vanilla) ─────────
                // Si megaEvolveInBattle no aplicó nada (item sin DataComponents MSD),
                // usar el mapa npcMegaStones del config como fallback.
                if (megaStonesFallback == null || megaStonesFallback.isEmpty()) return;

                String heldItemId = net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getKey(heldItem.getItem()).toString();
                String aspectApply = megaStonesFallback.get(heldItemId);
                if (aspectApply == null) return;

                BattleFrontier.LOGGER.info(
                    "[Frontier] Auto-mega (config fallback): {} held {} -> aspect '{}'",
                    speciesName, heldItemId, aspectApply);

                var megaEffect = com.github.yajatkaul.mega_showdown.api.codec.Effect
                    .getEffect("mega_showdown:mega_evolution");

                megaEffect.applyEffectsBattle(
                    pokemon,
                    List.of(aspectApply),
                    Optional.empty(),
                    null,
                    bp
                );

                com.github.yajatkaul.mega_showdown.utils.AspectUtils
                    .appendRevertDataPokemon(
                        megaEffect,
                        List.of("mega_evolution=none"),
                        Optional.empty(),
                        pokemon,
                        "battle_end_revert"
                    );

                BattleFrontier.LOGGER.info(
                    "[Frontier] Auto-mega (fallback) aplicado a NPC {} correctamente", speciesName);

            } catch (NoClassDefFoundError e) {
                BattleFrontier.LOGGER.warn(
                    "[Frontier] MegaShowdown no está instalado — auto-mega desactivado para {}", speciesName);
            } catch (Exception e) {
                BattleFrontier.LOGGER.error(
                    "[Frontier] Error aplicando auto-mega a NPC {}: {}", speciesName, e.getMessage());
            }
        });
    }

    // ── Spawn round ───────────────────────────────────────────────────────────

    /**
     * Pick a random trainer from pool and spawn their NPC for the current round.
     * Excluye el entrenador de la ronda anterior para evitar repetición inmediata.
     * Si el pool solo tiene 1 entrenador, se usa ese sin importar.
     */
    public static void spawnNextRound(ServerPlayer player, FrontierSession session) {
        FrontierConfig cfg = FrontierConfig.get();

        // BUGFIX 2: Verificar que la sesión sigue activa y en estado correcto.
        // spawnNextRound puede ser llamada múltiples veces (timeout + manual close)
        // si el jugador cierra el GUI mientras el timeout también expira.
        // El guard de estado evita que se spawne una ronda extra después de completar.
        if (session == null) return;
        if (session.getState() == FrontierSession.State.COMPLETED
                || session.getState() == FrontierSession.State.FAILED) {
            BattleFrontier.LOGGER.warn("[Frontier] spawnNextRound called on finished session ({}), ignoring",
                session.getState());
            return;
        }

        // Si currentRound > totalRounds → jugador completó todas las rondas
        if (session.getCurrentRound() > cfg.getTotalRounds()) {
            handleCompletion(player, session, cfg);
            return;
        }

        List<String> pool = new ArrayList<>(cfg.getEffectiveTrainerPool());
        if (pool.isEmpty()) {
            player.sendSystemMessage(Component.literal(
                cfg.format(cfg.getMsgNoTrainers())));
            abortSession(player, session);
            return;
        }

        // Excluir el entrenador usado en la ronda anterior para evitar repetición,
        // pero solo si el pool tiene más de 1 opción disponible
        String lastTrainer = session.getLastTrainerId();
        List<String> available = new ArrayList<>(pool);
        if (lastTrainer != null && available.size() > 1) {
            available.remove(lastTrainer);
        }

        // Selección aleatoria con seed única por ronda y jugador para más variedad
        String trainerId = available.get(new Random().nextInt(available.size()));
        session.setLastTrainerId(trainerId); // guardar para excluirlo en la siguiente ronda
        session.setCurrentTrainerId(trainerId);

        UUID npcUuid = FrontierNpcSpawner.spawnTrainer(player, session, trainerId);
        if (npcUuid == null) {
            player.sendSystemMessage(Component.literal(
                "§c[Frente] Error al spawnear el NPC del entrenador '" + trainerId + "'."));
            abortSession(player, session);
            return;
        }
        session.setActiveNpcEntityUuid(npcUuid);
        session.setState(FrontierSession.State.ROUND_ACTIVE);

        BattleFrontier.LOGGER.info("[Frontier] Session ready — player={} npcUuid={} round={} trainer={}",
            player.getName().getString(), npcUuid, session.getCurrentRound(), trainerId);

        player.sendSystemMessage(Component.literal(
            cfg.format(cfg.getMsgRoundStart(),
                "%round%", String.valueOf(session.getCurrentRound()),
                "%total%", String.valueOf(cfg.getTotalRounds()),
                "%trainer%", trainerId)));
    }

    // ── Battle victory handler ────────────────────────────────────────────────

    private static void handleBattleVictory(PokemonBattle battle, List<BattleActor> winners) {
        PlayerBattleActor playerActor = null;
        NPCBattleActor    npcActor    = null;

        for (BattleActor actor : battle.getActors()) {
            if (actor instanceof PlayerBattleActor pba) playerActor = pba;
            if (actor instanceof NPCBattleActor nba)    npcActor    = nba;
        }

        if (playerActor == null || npcActor == null) return;

        ServerPlayer player = playerActor.getEntity();
        if (player == null) return;

        // BUGFIX 1: npcActor.getNpc() puede ser null si el NPC fue despawneado
        // por lag antes de que llegue el evento BATTLE_VICTORY.
        // Verificar antes de llamar getUUID() para evitar NPE.
        if (npcActor.getNpc() == null) {
            BattleFrontier.LOGGER.warn("[Frontier] BATTLE_VICTORY — npcActor.getNpc() is null, ignoring");
            return;
        }

        FrontierSession session = FrontierSession.get(player.getUUID());
        if (session == null) return;
        if (session.getState() != FrontierSession.State.ROUND_ACTIVE) {
            BattleFrontier.LOGGER.warn("[Frontier] BATTLE_VICTORY ignored — session state is {} (not ROUND_ACTIVE)",
                session.getState());
            return;
        }

        UUID battleNpcUuid = npcActor.getNpc().getUUID();
        BattleFrontier.LOGGER.info("[Frontier] BATTLE_VICTORY — player={} battleNpcUuid={} sessionNpcUuid={}",
            player.getName().getString(), battleNpcUuid, session.getActiveNpcEntityUuid());
        if (!battleNpcUuid.equals(session.getActiveNpcEntityUuid())) {
            BattleFrontier.LOGGER.warn("[Frontier] UUID mismatch — battle is not a Frontier battle, ignoring");
            return;
        }

        FrontierConfig cfg = FrontierConfig.get();
        boolean playerWon = winners.stream().anyMatch(a -> a instanceof PlayerBattleActor);

        // Capturar equipo del NPC ANTES de que el servidor lo despawnee
        List<Pokemon> capturedNpcTeam = new ArrayList<>();

        npcActor.getPokemonList().forEach(bp -> {
            BattleFrontier.LOGGER.info("[Frontier] BattlePokemon: {} originalPokemon={}",
                bp, bp != null ? bp.getOriginalPokemon() : "NULL");
            if (bp != null && bp.getOriginalPokemon() != null)
                capturedNpcTeam.add(bp.getOriginalPokemon());
        });

        if (capturedNpcTeam.isEmpty() && npcActor.getNpc() != null) {
            BattleFrontier.LOGGER.info("[Frontier] Trying NPCPartyStore fallback...");
            var party = npcActor.getNpc().getParty();
            if (party != null) {
                party.forEach(p -> {
                    if (p != null) capturedNpcTeam.add(p);
                });
            }
        }

        if (capturedNpcTeam.isEmpty()) {
            BattleFrontier.LOGGER.info("[Frontier] Trying world entity lookup fallback...");
            UUID npcUuid = session.getActiveNpcEntityUuid();
            if (npcUuid != null) {
                for (var lvl : BattleFrontier.SERVER.getAllLevels()) {
                    var entity = lvl.getEntity(npcUuid);
                    if (entity instanceof NPCEntity npcEntity) {
                        var party = npcEntity.getParty();
                        if (party != null) {
                            party.forEach(p -> { if (p != null) capturedNpcTeam.add(p); });
                            BattleFrontier.LOGGER.info("[Frontier] Found {} Pokemon via world lookup", capturedNpcTeam.size());
                        }
                        break;
                    }
                }
            }
        }

        BattleFrontier.LOGGER.info("[Frontier] Captured {} NPC Pokemon before despawn", capturedNpcTeam.size());

        BattleFrontier.SERVER.execute(() -> {
            FrontierNpcSpawner.despawnNpc(player, session.getActiveNpcEntityUuid());

            if (playerWon) {
                handleRoundWin(player, session, capturedNpcTeam, cfg);
            } else {
                handleRoundLoss(player, session, cfg);
            }
        });
    }

    private static void handleRoundWin(ServerPlayer player, FrontierSession session,
                                        List<Pokemon> npcTeam, FrontierConfig cfg) {
        player.sendSystemMessage(Component.literal(
            cfg.format(cfg.getMsgRoundWin(),
                "%round%", String.valueOf(session.getCurrentRound()))));

        session.setLastNpcTeam(npcTeam);
        BattleFrontier.LOGGER.info("[Frontier] NPC team for steal GUI: {} Pokemon", npcTeam.size());

        // Curar equipo rental a través del party store — las referencias en sesión
        // pueden diferir de las del storage de Cobblemon
        try {
            var healParty = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player);
            healParty.forEach(p -> { if (p != null) p.heal(); });
            // Sincronizar la lista de rental con el estado real del party
            java.util.List<Pokemon> freshRental = new java.util.ArrayList<>();
            healParty.forEach(p -> { if (p != null) freshRental.add(p); });
            if (!freshRental.isEmpty()) session.setRentalTeam(freshRental);
        } catch (Exception e) {
            BattleFrontier.LOGGER.warn("[Frontier] Could not heal rental party: {}", e.getMessage());
        }

        // Aplicar aura AZUL a todos los Pokemon del equipo rental actual del jugador
        // (incluye los que ya tenia + el que robe en rondas anteriores)
        applyRentalGlow(player);

        final List<Pokemon> teamForGui = new ArrayList<>(npcTeam);

        // BUGFIX: Revertir manualmente la mega-evolución de los Pokémon del NPC
        // antes de mostrarlos en el GUI de robo. El evento battle_end_revert de
        // MegaShowdown puede dispararse después de BATTLE_VICTORY, dejando el
        // Pokémon en forma mega en el GUI — lo que confunde al jugador.
        teamForGui.forEach(p -> {
            if (p == null) return;
            try {
                com.github.yajatkaul.mega_showdown.utils.AspectUtils
                    .revertPokemonsIfRequired(p, false);
            } catch (NoClassDefFoundError | Exception ignored) {
                // MegaShowdown no instalado o Pokémon sin datos de revert — ignorar
            }
        });

        session.setState(FrontierSession.State.CHOOSING_STEAL);
        session.advanceRound();
        new StealPickGui(player, session, teamForGui).open();
    }

    private static void handleRoundLoss(ServerPlayer player, FrontierSession session,
                                         FrontierConfig cfg) {
        player.sendSystemMessage(Component.literal(
            cfg.format(cfg.getMsgRoundLoss(),
                "%round%", String.valueOf(session.getCurrentRound()))));

        session.setState(FrontierSession.State.FAILED);
        removeRentalGlow(player);

        // ORDEN CRÍTICO: eliminar sesión y arena ANTES de restaurar party e inventario.
        // El tick watcher solo procesa jugadores con sesión activa. Si la sesión sigue
        // activa durante restore(), el tick watcher puede re-insertar el exit item
        // o llamar clearContent() mientras restore() está escribiendo los items.
        com.tuservidor.battlefrontier.arena.FrontierArenaManager.releaseArena(player.getUUID());
        FrontierSession.remove(player.getUUID());

        // Restaurar party e inventario con sesión ya eliminada — sin interferencia del tick watcher.
        TeamManager.restoreParty(player, session.getSavedParty());
        com.tuservidor.battlefrontier.round.InventoryBackup.restore(player);
    }

    private static void handleCompletion(ServerPlayer player, FrontierSession session,
                                          FrontierConfig cfg) {
        session.setState(FrontierSession.State.COMPLETED);

        removeRentalGlow(player);
        // BUGFIX 9: Eliminar sesión y arena ANTES de restaurar party e inventario.
        // Si la sesión sigue activa cuando restoreParty() y restore() corren,
        // el tick watcher puede re-insertar el exit item en el inventario restaurado.
        com.tuservidor.battlefrontier.arena.FrontierArenaManager.releaseArena(player.getUUID());
        FrontierSession.remove(player.getUUID());
        TeamManager.restoreParty(player, session.getSavedParty());
        com.tuservidor.battlefrontier.round.InventoryBackup.restore(player);

        FrontierProgress.recordCompletion(player.getUUID());

        String broadcast = cfg.format(cfg.getMsgCompleted(),
            "%player%", player.getName().getString(),
            "%total%", String.valueOf(cfg.getTotalRounds()));
        BattleFrontier.SERVER.getPlayerList().broadcastSystemMessage(
            Component.literal(broadcast), false);

        for (String cmd : cfg.getCompletionCommands()) {
            String finalCmd = cmd.replace("{player}", player.getName().getString());
            BattleFrontier.SERVER.getCommands().performPrefixedCommand(
                BattleFrontier.SERVER.createCommandSourceStack(), finalCmd);
        }

        BattleFrontier.LOGGER.info("[Frontier] {} completed the Battle Frontier!",
            player.getName().getString());
    }

    // ── Abort ─────────────────────────────────────────────────────────────────

    public static void abortSession(ServerPlayer player, FrontierSession session) {
        // Desactivar el NPC primero (usa discardNpcAndOrphans internamente para limpiar
        // también los Pokémon del NPC, no solo el entity del NPC)
        UUID npcUuid = session.getActiveNpcEntityUuid();
        if (npcUuid != null) {
            for (var lvl : BattleFrontier.SERVER.getAllLevels()) {
                var entity = lvl.getEntity(npcUuid);
                if (entity instanceof NPCEntity npc) {
                    var party = npc.getParty();
                    if (party != null) {
                        party.forEach(p -> {
                            if (p != null && p.getEntity() != null) p.getEntity().discard();
                        });
                    }
                    entity.discard();
                    break;
                } else if (entity != null) {
                    entity.discard();
                    break;
                }
            }
        }

        removeRentalGlow(player);

        // ORDEN CRITICO: sesión y arena se eliminan ANTES de restaurar party e inventario.
        // El tick watcher solo procesa jugadores con sesión activa — eliminándola primero
        // garantiza que no re-inserte el exit item mientras restore() reconstruye el inventario.
        com.tuservidor.battlefrontier.arena.FrontierArenaManager.releaseArena(player.getUUID());
        FrontierSession.remove(player.getUUID());

        TeamManager.restoreParty(player, session.getSavedParty());
        com.tuservidor.battlefrontier.round.InventoryBackup.restore(player);
        player.sendSystemMessage(Component.literal(
            FrontierConfig.get().format(FrontierConfig.get().getMsgAborted())));
    }

    // ── Glow helpers ──────────────────────────────────────────────────────────

    /**
     * Aplica aura AZUL a todos los PokemonEntity del equipo rental actual del jugador.
     * Se llama tras ganar una ronda para que los Pokemon robados se vean azules.
     */
    private static void applyRentalGlow(ServerPlayer player) {
        try {
            var party = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player);
            party.forEach(pokemon -> {
                if (pokemon == null) return;
                // Solo aplica glow a los que son rental
                if (!pokemon.getPersistentData().getBoolean("bf_rental")) return;
                var entity = pokemon.getEntity();
                if (entity != null) {
                    // Usar el nivel real de la entidad, no el del jugador
                    net.minecraft.server.level.ServerLevel entityLevel = findEntityLevel(entity.getUUID());
                    com.tuservidor.battlefrontier.glow.FrontierGlow.applyStolenGlow(
                        entity, entityLevel != null ? entityLevel : player.serverLevel());
                }
            });
        } catch (Exception e) {
            BattleFrontier.LOGGER.warn("[Frontier] Could not apply rental glow: {}", e.getMessage());
        }
    }

    /**
     * Quita el aura y el tag bf_rental de todos los Pokemon del equipo rental.
     * Se llama al terminar la sesion (victoria, derrota, abort).
     * También barre la PC por si el jugador metió algún robado ahí durante la sesión.
     */
    private static void removeRentalGlow(ServerPlayer player) {
        try {
            // -- Party --
            var party = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player);
            party.forEach(pokemon -> {
                if (pokemon == null) return;
                pokemon.getPersistentData().remove("bf_rental");
                var entity = pokemon.getEntity();
                if (entity != null) {
                    // BUGFIX 6: El Pokemon puede estar en una dimensión diferente al jugador
                    // (ej: arena en otra dimensión). El glow usa el scoreboard del nivel
                    // donde vive la entidad — usar player.serverLevel() cuando el Pokemon
                    // está en otra dimensión hace que el scoreboard incorrecto sea usado
                    // y el glow NUNCA se quita. Buscamos el nivel real de la entidad.
                    net.minecraft.server.level.ServerLevel entityLevel = findEntityLevel(entity.getUUID());
                    com.tuservidor.battlefrontier.glow.FrontierGlow.removeGlow(
                        entity, entityLevel != null ? entityLevel : player.serverLevel());
                }
            });

            // -- PC: barrer por si algún robado fue guardado durante la sesión --
            var pc = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getPC(player);
            pc.forEach(pokemon -> {
                if (pokemon == null) return;
                if (pokemon.getPersistentData().getBoolean("bf_rental")) {
                    pokemon.getPersistentData().remove("bf_rental");
                    BattleFrontier.LOGGER.info("[Frontier] Cleaned bf_rental tag from {} in PC",
                        pokemon.getSpecies().getName());
                }
            });
        } catch (Exception e) {
            BattleFrontier.LOGGER.warn("[Frontier] Could not remove rental glow: {}", e.getMessage());
        }
    }

    /**
     * Busca el ServerLevel donde vive una entidad dada su UUID.
     * Necesario porque el Pokemon puede estar en una dimensión diferente al jugador
     * (arena en otra dimensión) y el scoreboard de glow es por nivel.
     */
    private static net.minecraft.server.level.ServerLevel findEntityLevel(UUID entityUuid) {
        for (var lvl : BattleFrontier.SERVER.getAllLevels()) {
            if (lvl.getEntity(entityUuid) != null) return lvl;
        }
        return null;
    }
}
