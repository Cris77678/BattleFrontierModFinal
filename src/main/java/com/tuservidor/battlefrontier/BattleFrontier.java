package com.tuservidor.battlefrontier;

import com.tuservidor.battlefrontier.arena.FrontierArenaManager;
import com.tuservidor.battlefrontier.command.ExportCommand;
import com.tuservidor.battlefrontier.command.FrontierCommand;
import com.tuservidor.battlefrontier.config.FrontierConfig;
import com.tuservidor.battlefrontier.export.ExportSession;
import com.tuservidor.battlefrontier.gui.*;
import com.tuservidor.battlefrontier.round.FrontierManager;
import com.tuservidor.battlefrontier.round.FrontierProgress;
import com.tuservidor.battlefrontier.round.FrontierSession;
import com.tuservidor.battlefrontier.round.PartyBackup;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.*;

public class BattleFrontier implements DedicatedServerModInitializer {

    public static final String MOD_ID = "battlefrontier";
    public static final Logger LOGGER  = LoggerFactory.getLogger(MOD_ID);

    public static MinecraftServer SERVER;

    // ── Executor centralizado ─────────────────────────────────────────────────
    // UN solo hilo daemon para I/O async (JSON, archivos). No crear threads ad-hoc.
    // ASYNC WORKER THREAD — solo I/O, nunca tocar API de Minecraft aquí.
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "BattleFrontier-async");
        t.setDaemon(true);
        return t;
    });

    public static void runAsync(Runnable task) {
        CompletableFuture.runAsync(task, EXECUTOR)
            .exceptionally(e -> { LOGGER.error("[BattleFrontier] Async error", e); return null; });
    }

    // ── Variables del tick watcher ────────────────────────────────────────────
    // Estas maps viven aquí (no en lambdas anónimas) para ser limpiables en disconnect.
    // MAIN THREAD — solo se leen/escriben en el server tick.
    private static final ConcurrentHashMap<UUID, Vec3> lastPositions = new ConcurrentHashMap<>();
    private static final Set<UUID> beingReturned = Collections.newSetFromMap(new ConcurrentHashMap<>());

    // ── Autoguardado ──────────────────────────────────────────────────────────
    // En vez de llamar save() en cada mutación, usamos un autoguardado periódico.
    // Intervalo: cada 5 minutos (6000 ticks). Evita I/O excesivo.
    // El guardado puntual por cambio crítico (create/delete arena) sigue existiendo.
    private static int autoSaveTick = 0;
    private static final int AUTO_SAVE_INTERVAL_TICKS = 6000; // 5 min

    @Override
    public void onInitializeServer() {
        LOGGER.info("[BattleFrontier] Cargando v25...");

        FrontierConfig.reload();

        // Registrar listener de chat para GUI admin (antes de SERVER_STARTED)
        FrontierAdminChatListener.register();

        FrontierManager.register();

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) -> {
            ExportCommand.register(dispatcher);
            FrontierCommand.register(dispatcher);
        });

        // ── SERVER_STARTED ────────────────────────────────────────────────────
        // El bloqueo total de comandos se hace vía CommandBlockMixin (mixin en
        // ServerGamePacketListenerImpl). Aquí solo inicializamos sistemas del servidor.
        ServerLifecycleEvents.SERVER_STARTED.register(srv -> {
            SERVER = srv;
            com.tuservidor.battlefrontier.glow.FrontierGlow.ensureTeams(srv);
            FrontierArenaManager.load();

            LOGGER.info("[BattleFrontier] Listo. Rondas: {} | Pool: {} | CD: {} días | Arenas: {}",
                FrontierConfig.get().getTotalRounds(),
                FrontierConfig.get().getTrainerPool().size(),
                FrontierConfig.get().getCooldownDaysAfterCompletion(),
                FrontierArenaManager.count());

            // Fallback: bloquear comandos de mods externos de trade/economy
            registerCommandBlocks(srv);
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(srv -> {
            // MAIN THREAD — guardar estado final antes de cierre
            FrontierArenaManager.save();
            SERVER = null;
            EXECUTOR.shutdown();
            LOGGER.info("[BattleFrontier] Apagado limpio.");
        });

        // ── Interacción bloqueada durante sesión ──────────────────────────────

        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack held = player.getItemInHand(hand);
            // Click derecho con el ítem de salida → salir del Frontier
            if (com.tuservidor.battlefrontier.item.FrontierExitItem.is(held)) {
                SERVER.execute(() ->
                    com.tuservidor.battlefrontier.item.FrontierExitItem.executeExit((ServerPlayer) player));
                return InteractionResultHolder.success(held);
            }
            if (isChoosingState(player.getUUID()))
                return InteractionResultHolder.fail(held);
            return InteractionResultHolder.pass(held);
        });

        // Bloquear tirar el ítem de salida (Q key)
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            return true; // no bloqueamos romper bloques
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            UUID uuid = player.getUUID();
            if (isActiveSession(uuid)) {
                var blockState = world.getBlockState(hitResult.getBlockPos());
                String blockId = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getKey(blockState.getBlock()).toString();

                // Bloquear PC de Cobblemon
                if (blockId.contains("cobblemon:pc") || blockId.contains("pc_base") || blockId.contains("pc_top")) {
                    player.sendSystemMessage(Component.literal(
                        "§c[Frente de Batalla] No puedes acceder a la PC durante una sesión activa."));
                    return InteractionResult.FAIL;
                }

                // Bloquear contenedores (baúles, barriles, dispensadores, etc.)
                // Esto evita que el jugador guarde items o pokéballs en contenedores
                String[] containers = {"chest", "barrel", "dispenser", "dropper", "hopper",
                                       "shulker", "ender_chest", "furnace", "smoker",
                                       "blast_furnace", "brewing_stand", "anvil",
                                       "grindstone", "smithing_table", "loom",
                                       "cartography_table", "fletching_table",
                                       "enchanting_table", "beacon"};
                for (String c : containers) {
                    if (blockId.contains(c)) {
                        player.sendSystemMessage(Component.literal(
                            "§c[Frente de Batalla] No puedes usar contenedores durante una sesión activa."));
                        return InteractionResult.FAIL;
                    }
                }
            }
            if (isChoosingState(uuid)) return InteractionResult.FAIL;
            return InteractionResult.PASS;
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            UUID uuid = player.getUUID();
            if (isActiveSession(uuid)) {
                if (entity instanceof com.cobblemon.mod.common.entity.npc.NPCEntity npc
                        && npc.getTags().contains("bf_frontier")) {
                    return InteractionResult.PASS;
                }
                if (entity instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity) {
                    return InteractionResult.FAIL;
                }
                if (entity instanceof net.minecraft.server.level.ServerPlayer) {
                    player.sendSystemMessage(Component.literal(
                        "§c[Frente de Batalla] No puedes interactuar con otros jugadores durante la sesión."));
                    return InteractionResult.FAIL;
                }
            }
            if (isChoosingState(uuid)) return InteractionResult.FAIL;
            return InteractionResult.PASS;
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (isChoosingState(player.getUUID())) return InteractionResult.FAIL;
            return InteractionResult.PASS;
        });

        // ── DISCONNECT ────────────────────────────────────────────────────────
        // MAIN THREAD — limpieza de sesión y entidades en el server thread.
        ServerPlayConnectionEvents.DISCONNECT.register((handler, srv) -> {
            UUID uuid = handler.player.getUUID();

            // BUGFIX 8: Siempre limpiar lastPositions y beingReturned al desconectar
            // para evitar memory leak. Antes solo se limpiaban si había sesión activa.
            lastPositions.remove(uuid);
            beingReturned.remove(uuid);

            FrontierAdminChatListener.cancel(uuid);

            StealPickGui.cancelTimeout(uuid);

            FrontierSession session = FrontierSession.get(uuid);
            if (session != null) {
                // Liberar arena si el jugador la tenía ocupada
                FrontierArenaManager.releaseArena(uuid);

                final UUID npcUuid = session.getActiveNpcEntityUuid();
                if (npcUuid != null) {
                    // MAIN THREAD — discard de entidades requiere server thread
                    srv.execute(() -> discardNpcAndOrphans(srv, npcUuid));
                }
                FrontierSession.remove(uuid);
            }

            // Restaurar party desde backup si existe — MAIN THREAD (Cobblemon API)
            if (PartyBackup.exists(uuid)) {
                final var playerRef = handler.player;
                srv.execute(() -> {
                    LOGGER.info("[Frontier] Restaurando party de backup para {} al desconectar.", uuid);
                    var party = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(playerRef);
                    party.clearParty();
                    PartyBackup.restoreAndDelete(playerRef);
                });
            }

            // Restaurar inventario desde backup si existe
            if (com.tuservidor.battlefrontier.round.InventoryBackup.exists(uuid)) {
                final var playerRef = handler.player;
                srv.execute(() -> {
                    LOGGER.info("[Frontier] Restaurando inventario de backup para {} al desconectar.", uuid);
                    com.tuservidor.battlefrontier.round.InventoryBackup.restore(playerRef);
                });
            }

            ExportSession.clear(uuid);
            ExportGui.CLICK_MAPS.remove(uuid);
            StarterPickGui.CLICK_MAPS.remove(uuid);
            StealPickGui.CLICK_MAPS.remove(uuid);
            ReplacePickGui.CLICK_MAPS.remove(uuid);
        });

        // ── JOIN ──────────────────────────────────────────────────────────────
        ServerPlayConnectionEvents.JOIN.register((handler, sender, srv) -> {
            UUID uuid = handler.player.getUUID();

            // Restaurar party si había backup de sesión interrumpida por crash
            if (PartyBackup.exists(uuid) && !FrontierSession.has(uuid)) {
                LOGGER.warn("[Frontier] Backup de party encontrado para {} al entrar — restaurando.", uuid);
                srv.execute(() -> {
                    handler.player.sendSystemMessage(Component.literal(
                        "§e[Frente de Batalla] §7Tu equipo original fue restaurado automáticamente."));
                    PartyBackup.restoreAndDelete(handler.player);
                });
            }

            // Restaurar inventario si había backup (crash/kick durante sesión)
            if (com.tuservidor.battlefrontier.round.InventoryBackup.exists(uuid)
                    && !FrontierSession.has(uuid)) {
                LOGGER.warn("[Frontier] Backup de inventario encontrado para {} al entrar — restaurando.", uuid);
                srv.execute(() -> {
                    handler.player.sendSystemMessage(Component.literal(
                        "§e[Frente de Batalla] §7Tu inventario fue restaurado automáticamente."));
                    com.tuservidor.battlefrontier.round.InventoryBackup.restore(handler.player);
                });
            }

            // Limpiar entidades bf_frontier huérfanas de sesión anterior
            srv.execute(() -> discardOrphanEntities(srv));
        });

        // ── TICK — Anti-teleport watcher ──────────────────────────────────────
        // OPTIMIZACIÓN: Solo itera jugadores con sesión activa, no todos los jugadores.
        // Elimina el ConcurrentHashMap grande y el loop constante de todos los jugadores.
        // Usa lastPositions solo para jugadores en sesión — se limpia al salir.
        //
        // MAIN THREAD — serverPlayer.teleportTo() solo puede llamarse aquí.
        // Frecuencia: cada tick (necesario para detectar teleports inmediatamente).
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            // Autoguardado periódico de arenas (evita guardar en cada mutación menor)
            // NOTA: el guardado real es async, esta es solo la señal de disparo.
            if (++autoSaveTick >= AUTO_SAVE_INTERVAL_TICKS) {
                autoSaveTick = 0;
                FrontierArenaManager.save(); // → async internamente
            }

            // Anti-teleport: solo jugadores con sesión activa
            for (FrontierSession session : FrontierSession.all()) {
                UUID uuid = session.getPlayerUuid();

                if (beingReturned.contains(uuid)) {
                    beingReturned.remove(uuid);
                    var sp = server.getPlayerList().getPlayer(uuid);
                    if (sp != null) lastPositions.put(uuid, sp.position());
                    continue;
                }

                var sp = server.getPlayerList().getPlayer(uuid);
                if (sp == null) continue;

                // Asegurar que el ítem de salida siempre esté en slot 8
                var inv = sp.getInventory();
                boolean hasExitItem = false;
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    if (com.tuservidor.battlefrontier.item.FrontierExitItem.is(inv.getItem(i))) {
                        if (i != 8) {
                            inv.setItem(i, ItemStack.EMPTY);
                        } else {
                            hasExitItem = true;
                        }
                    }
                }
                if (!hasExitItem) {
                    com.tuservidor.battlefrontier.item.FrontierExitItem.give(sp);
                }

                Vec3 current = sp.position();
                Vec3 last    = lastPositions.get(uuid);
                if (last != null) {
                    // BUGFIX 7: Usar distancia horizontal (XZ) para el anti-teleport.
                    // distanceTo() mide distancia 3D — si el jugador cae legítimamente
                    // desde altura (Y cambia mucho), el anti-teleport lo regresaba
                    // a donde estaba flotando. Medir solo X y Z ignora caídas normales.
                    double dx = current.x - last.x;
                    double dz = current.z - last.z;
                    double horizontalDist = Math.sqrt(dx * dx + dz * dz);

                    if (horizontalDist > 10.0) {
                        beingReturned.add(uuid);
                        sp.teleportTo(last.x, last.y, last.z);
                        sp.sendSystemMessage(Component.literal(
                            "§c[Frente de Batalla] No puedes teletransportarte durante una sesión activa."));
                        BattleFrontier.LOGGER.info("[Frontier] Teleport bloqueado para {} ({} bloques horiz.).",
                            uuid, (int) horizontalDist);
                        continue;
                    }
                }
                lastPositions.put(uuid, current);
            }
        });
    }

    // ── Helpers privados ──────────────────────────────────────────────────────

    /**
     * Registra bloqueos de comandos legacy (trade, gts…) como fallback
     * por si el mixin no cubre algún mod que registre comandos propios.
     * El bloqueo principal ya está en CommandBlockMixin.
     */
    private static void registerCommandBlocks(MinecraftServer srv) {
        var dispatcher = srv.getCommands().getDispatcher();
        String[] blockedCmds = {"poketrade", "gts", "trade", "pokegts", "wondertrade",
                                 "pc", "pokebox", "pokeshout", "pokesell"};
        for (String cmd : blockedCmds) {
            try {
                dispatcher.register(
                    net.minecraft.commands.Commands.literal(cmd)
                        .requires(src -> {
                            if (!src.isPlayer()) return true;
                            try {
                                var p = src.getPlayerOrException();
                                if (FrontierSession.has(p.getUUID())) {
                                    p.sendSystemMessage(Component.literal(
                                        "§c[Frente de Batalla] No puedes usar este comando durante la sesión."));
                                    return false;
                                }
                            } catch (Exception ignored) {}
                            return true;
                        }));
            } catch (Exception e) {
                LOGGER.warn("[BattleFrontier] No se pudo bloquear /{}: {}", cmd, e.getMessage());
            }
        }
    }

    /**
     * Elimina el NPC activo y todas las entidades huérfanas bf_frontier.
     * MAIN THREAD — discard() requiere server thread.
     */
    private static void discardNpcAndOrphans(MinecraftServer srv, UUID npcUuid) {
        for (var level : srv.getAllLevels()) {
            var entity = level.getEntity(npcUuid);
            if (entity instanceof com.cobblemon.mod.common.entity.npc.NPCEntity npc) {
                var party = npc.getParty();
                if (party != null) {
                    party.forEach(pokemon -> {
                        if (pokemon == null) return;
                        var pkEntity = pokemon.getEntity();
                        if (pkEntity != null) pkEntity.discard();
                    });
                }
                entity.discard();
                break;
            } else if (entity != null) {
                entity.discard();
                break;
            }
        }
        discardOrphanEntities(srv);
    }

    /**
     * Elimina entidades con tag bf_frontier en todos los niveles.
     * Seguro llamar en cualquier momento desde MAIN THREAD.
     */
    private static void discardOrphanEntities(MinecraftServer srv) {
        for (var lvl : srv.getAllLevels()) {
            List<net.minecraft.world.entity.Entity> toDiscard = new ArrayList<>();
            lvl.getAllEntities().forEach(e -> {
                if (e.getTags().contains("bf_frontier")) toDiscard.add(e);
            });
            for (var e : toDiscard) {
                e.discard();
                LOGGER.info("[Frontier] Entidad huérfana bf_frontier eliminada: {}", e.getUUID());
            }
        }
    }

    private static boolean isActiveSession(UUID uuid) { return FrontierSession.has(uuid); }

    private static boolean isChoosingState(UUID uuid) {
        FrontierSession s = FrontierSession.get(uuid);
        if (s == null) return false;
        return s.getState() == FrontierSession.State.CHOOSING_STEAL
            || s.getState() == FrontierSession.State.CHOOSING_REPLACE;
    }
}
