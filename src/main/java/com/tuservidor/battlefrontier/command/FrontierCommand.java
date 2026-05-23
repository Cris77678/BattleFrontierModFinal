package com.tuservidor.battlefrontier.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.arena.FrontierArena;
import com.tuservidor.battlefrontier.arena.FrontierArenaManager;
import com.tuservidor.battlefrontier.config.FrontierConfig;
import com.tuservidor.battlefrontier.gui.FrontierAdminGui;
import com.tuservidor.battlefrontier.gui.FrontierPlayerGui;
import com.tuservidor.battlefrontier.gui.StarterPickGui;
import com.tuservidor.battlefrontier.npc.FrontierNpcSpawner;
import com.tuservidor.battlefrontier.round.FrontierManager;
import com.tuservidor.battlefrontier.round.FrontierProgress;
import com.tuservidor.battlefrontier.round.FrontierSession;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Registro de todos los comandos /frontier.
 *
 * Jugador (sin permisos especiales):
 * /frontier gui          — Abre GUI del jugador
 * /frontier start        — Inicia sesión
 * /frontier leave        — Abandona sesión activa
 * /frontier info         — Muestra estado actual
 *
 * Admin (permiso nivel 2 o battlefrontier.admin):
 * /frontier admin                    — Abre GUI de administración
 * /frontier createarena <name>       — Crea arena por comando
 * /frontier deletearena <name>       — Elimina arena
 * /frontier setplayerspawn <arena>   — Setea spawn jugador en arena
 * /frontier setnpcspawn <arena>      — Setea spawn NPC en arena
 * /frontier setcenter <arena>        — Setea centro en arena
 * /frontier setcorner1 <arena>       — Setea esquina 1 de zona
 * /frontier setcorner2 <arena>       — Setea esquina 2 de zona
 * /frontier settrainer <arena> <id>  — Asigna entrenador fijo a arena
 * /frontier assign <player> <arena>  — Asigna jugador a arena específica (futuro)
 * /frontier spawntrainer <id>        — Spawnea NPC en tu posición (test)
 * /frontier setzone pos1|pos2|clear  — Zona global del Frente
 * /frontier reload                   — Recarga configuración
 *
 * NOTA: executeStart() es public para poder llamarse desde FrontierPlayerGui.
 */
public class FrontierCommand {

    private static final String PERM_ADMIN = "battlefrontier.admin";

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {

        var base = Commands.literal("frontier");

        // ══════════════════════════════════════════════════════════════════════
        // COMANDOS DE JUGADOR
        // ══════════════════════════════════════════════════════════════════════

        // /frontier gui
        base.then(Commands.literal("gui")
            .requires(src -> src.isPlayer())
            .executes(ctx -> {
                ServerPlayer p = playerOrNull(ctx.getSource());
                if (p == null) return 0;
                // MAIN THREAD — GooeyLibs2 requiere server context
                BattleFrontier.SERVER.execute(() -> new FrontierPlayerGui(p).open());
                return 1;
            }));

        // /frontier start
        base.then(Commands.literal("start")
            .requires(src -> src.isPlayer())
            .executes(ctx -> executeStart(ctx.getSource())));

        // /frontier leave
        base.then(Commands.literal("leave")
            .requires(src -> src.isPlayer())
            .executes(ctx -> {
                ServerPlayer p = playerOrNull(ctx.getSource());
                if (p == null) return 0;
                return abortFrontier(p);
            }));

        // /frontier info
        base.then(Commands.literal("info")
            .requires(src -> src.isPlayer())
            .executes(ctx -> {
                ServerPlayer p = playerOrNull(ctx.getSource());
                if (p == null) return 0;
                return showInfo(p);
            }));

        // ══════════════════════════════════════════════════════════════════════
        // COMANDOS ADMIN
        // ══════════════════════════════════════════════════════════════════════

        // /frontier admin
        base.then(Commands.literal("admin")
            .requires(src -> isAdmin(src))
            .executes(ctx -> {
                ServerPlayer p = playerOrNull(ctx.getSource());
                if (p == null) return 0;
                BattleFrontier.SERVER.execute(() -> new FrontierAdminGui(p).open());
                return 1;
            }));

        // /frontier createarena <name>
        base.then(Commands.literal("createarena")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("name", StringArgumentType.word())
                .executes(ctx -> {
                    ServerPlayer p = playerOrNull(ctx.getSource());
                    if (p == null) return 0;
                    String name = StringArgumentType.getString(ctx, "name");
                    if (FrontierArenaManager.get(name) != null) {
                        p.sendSystemMessage(Component.literal("§c[Frente] Ya existe una arena con ese nombre."));
                        return 0;
                    }
                    FrontierArena arena = FrontierArenaManager.create(name, p.getUUID());
                    if (arena != null) {
                        p.sendSystemMessage(Component.literal("§a[Frente] Arena '§f" + name + "§a' creada."));
                        return 1;
                    }
                    return 0;
                })));

        // /frontier deletearena <name>
        base.then(Commands.literal("deletearena")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("name", StringArgumentType.word())
                .executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "name");
                    boolean ok = FrontierArenaManager.delete(name);
                    ctx.getSource().sendSystemMessage(Component.literal(ok
                        ? "§a[Frente] Arena '" + name + "' eliminada."
                        : "§c[Frente] Arena '" + name + "' no encontrada."));
                    return ok ? 1 : 0;
                })));

        // /frontier setplayerspawn <arena>
        base.then(Commands.literal("setplayerspawn")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("arena", StringArgumentType.word())
                .executes(ctx -> setArenaPos(ctx.getSource(),
                    StringArgumentType.getString(ctx, "arena"), "player_spawn"))));

        // /frontier setnpcspawn <arena>
        base.then(Commands.literal("setnpcspawn")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("arena", StringArgumentType.word())
                .executes(ctx -> setArenaPos(ctx.getSource(),
                    StringArgumentType.getString(ctx, "arena"), "npc_spawn"))));

        // /frontier setcenter <arena>
        base.then(Commands.literal("setcenter")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("arena", StringArgumentType.word())
                .executes(ctx -> setArenaPos(ctx.getSource(),
                    StringArgumentType.getString(ctx, "arena"), "center"))));

        // /frontier setcorner1 <arena>
        base.then(Commands.literal("setcorner1")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("arena", StringArgumentType.word())
                .executes(ctx -> setArenaPos(ctx.getSource(),
                    StringArgumentType.getString(ctx, "arena"), "corner1"))));

        // /frontier setcorner2 <arena>
        base.then(Commands.literal("setcorner2")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("arena", StringArgumentType.word())
                .executes(ctx -> setArenaPos(ctx.getSource(),
                    StringArgumentType.getString(ctx, "arena"), "corner2"))));

        // /frontier settrainer <arena> <trainer_id>
        base.then(Commands.literal("settrainer")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("arena", StringArgumentType.word())
                .then(Commands.argument("trainer_id", StringArgumentType.word())
                    .executes(ctx -> {
                        String arenaName = StringArgumentType.getString(ctx, "arena");
                        String trainerId = StringArgumentType.getString(ctx, "trainer_id");
                        FrontierArena arena = FrontierArenaManager.get(arenaName);
                        if (arena == null) {
                            ctx.getSource().sendSystemMessage(Component.literal("§c[Frente] Arena '" + arenaName + "' no encontrada."));
                            return 0;
                        }
                        arena.setAssignedTrainerId(trainerId);
                        FrontierArenaManager.save();
                        ctx.getSource().sendSystemMessage(Component.literal(
                            "§a[Frente] Entrenador '§f" + trainerId + "§a' asignado a arena '§f" + arenaName + "§a'."));
                        return 1;
                    }))));

        // /frontier spawntrainer <id>
        base.then(Commands.literal("spawntrainer")
            .requires(src -> isAdmin(src))
            .then(Commands.argument("trainer_id", StringArgumentType.word())
                .executes(ctx -> {
                    ServerPlayer p = playerOrNull(ctx.getSource());
                    if (p == null) return 0;
                    String id = StringArgumentType.getString(ctx, "trainer_id");
                    UUID npcUuid = FrontierNpcSpawner.spawnTrainer(p, null, id);
                    if (npcUuid == null) {
                        p.sendSystemMessage(Component.literal("§c[Frente] Error al spawnear '" + id + "'. Revisa los logs."));
                        return 0;
                    }
                    p.sendSystemMessage(Component.literal("§a[Frente] NPC '" + id + "' spawneado."));
                    return 1;
                })));

        // /frontier setzone pos1|pos2|clear|info (heredado)
        base.then(Commands.literal("setzone")
            .requires(src -> isAdmin(src))
            .then(Commands.literal("pos1").executes(ctx -> setZone(ctx.getSource(), "pos1")))
            .then(Commands.literal("pos2").executes(ctx -> setZone(ctx.getSource(), "pos2")))
            .then(Commands.literal("clear").executes(ctx -> setZone(ctx.getSource(), "clear")))
            .then(Commands.literal("info").executes(ctx -> setZone(ctx.getSource(), "info"))));

        // /frontier reload
        base.then(Commands.literal("reload")
            .requires(src -> isAdmin(src))
            .executes(ctx -> {
                FrontierConfig.reload();
                FrontierArenaManager.load(); // también recargar arenas
                ctx.getSource().sendSystemMessage(Component.literal("§a[Frente] Configuración y arenas recargadas."));
                return 1;
            }));

        // Default: mostrar ayuda
        base.executes(ctx -> {
            boolean adm = isAdmin(ctx.getSource());
            ctx.getSource().sendSystemMessage(Component.literal(
                "§6=== Frente de Batalla ===\n"
                + "§e/frontier gui §7— Abrir menú del jugador\n"
                + "§e/frontier start §7— Iniciar el Frente\n"
                + "§e/frontier leave §7— Abandonar sesión\n"
                + "§e/frontier info §7— Ver estado actual\n"
                + (adm ? "§8— Admin —\n"
                        + "§e/frontier admin §7— Panel de administración\n"
                        + "§e/frontier createarena <n> §7— Crear arena\n"
                        + "§e/frontier deletearena <n> §7— Eliminar arena\n"
                        + "§e/frontier setplayerspawn <arena> §7— Spawn jugador\n"
                        + "§e/frontier setnpcspawn <arena> §7— Spawn NPC\n"
                        + "§e/frontier settrainer <arena> <id> §7— Asignar entrenador\n"
                        + "§e/frontier reload §7— Recargar config"
                       : "")));
            return 1;
        });

        // /frontier remove — borra la entidad que el jugador tiene enfrente (solo admins).
        // Útil para limpiar NPCs/Pokémon huérfanos que quedaron en el mundo.
        base.then(Commands.literal("remove")
            .requires(src -> isAdmin(src) && src.isPlayer())
            .executes(ctx -> {
                ServerPlayer p = ctx.getSource().getPlayerOrException();
                var aabb = p.getBoundingBox()
                    .expandTowards(p.getLookAngle().scale(5.0))
                    .inflate(1.0);
                var entities = p.level().getEntities(p, aabb, e -> !e.isRemoved() && e != p);
                if (entities.isEmpty()) {
                    p.sendSystemMessage(Component.literal("§c[Frente] No hay entidad enfrente."));
                    return 0;
                }
                // La más cercana a la línea de visión
                net.minecraft.world.entity.Entity closest = null;
                double minDist = Double.MAX_VALUE;
                var eyePos = p.getEyePosition();
                var lookDir = p.getLookAngle();
                for (var e : entities) {
                    var toEntity = e.position().add(0, e.getBbHeight() / 2.0, 0).subtract(eyePos);
                    double dot = toEntity.dot(lookDir);
                    if (dot < 0) continue;
                    var proj = eyePos.add(lookDir.scale(dot));
                    double dist = proj.distanceTo(e.position().add(0, e.getBbHeight() / 2.0, 0));
                    if (dist < minDist) { minDist = dist; closest = e; }
                }
                if (closest == null) {
                    p.sendSystemMessage(Component.literal("§c[Frente] No hay entidad en la dirección de tu mirada."));
                    return 0;
                }
                String desc = closest.getClass().getSimpleName() + " (UUID: " + closest.getStringUUID() + ")";
                closest.discard();
                p.sendSystemMessage(Component.literal("§a[Frente] Entidad eliminada: §f" + desc));
                BattleFrontier.LOGGER.info("[Frontier] Admin {} removed entity: {}", p.getName().getString(), desc);
                return 1;
            }));

        dispatcher.register(base);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HANDLERS — reutilizables desde GUI y desde comandos
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Lógica de inicio del Frente. Public para ser llamada desde FrontierPlayerGui.
     * MAIN THREAD.
     */
    public static int executeStart(CommandSourceStack src) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            return executeStart(player);
        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Error parseando source en start", e);
            return 0;
        }
    }

    /**
     * Overload que acepta directamente un ServerPlayer — evita duplicar validaciones.
     * Llamado desde FrontierPlayerGui.startFrontier().
     */
    public static int executeStart(ServerPlayer player) {
        UUID uuid = player.getUUID();
        FrontierConfig cfg = FrontierConfig.get();

        if (FrontierSession.has(uuid)) {
            player.sendSystemMessage(Component.literal(cfg.format(cfg.getMsgAlreadyIn())));
            return 0;
        }
        if (!cfg.isInZone(player)) {
            player.sendSystemMessage(Component.literal(
                "§c[Frente de Batalla] Debes estar en la zona del Frente para comenzar."));
            return 0;
        }
        FrontierProgress.PlayerRecord record = FrontierProgress.get(uuid);
        if (record.isOnCooldown(cfg.getCooldownDaysAfterCompletion())) {
            long days = record.daysRemaining(cfg.getCooldownDaysAfterCompletion());
            player.sendSystemMessage(Component.literal(
                cfg.format(cfg.getMsgCooldown(), "%days%", String.valueOf(days))));
            return 0;
        }
        FrontierSession session = FrontierSession.start(uuid);

        // 1. Asignar arena y teletransportar ANTES de guardar el inventario
        Optional<com.tuservidor.battlefrontier.arena.FrontierArena> arenaOpt =
            com.tuservidor.battlefrontier.arena.FrontierArenaManager.findAvailable();
        if (arenaOpt.isPresent()) {
            com.tuservidor.battlefrontier.arena.FrontierArena arena = arenaOpt.get();
            arena.occupy(uuid);
            com.tuservidor.battlefrontier.arena.FrontierArenaManager.save();
            BattleFrontier.LOGGER.info("[Frontier] Arena '{}' asignada a {}", arena.getName(), player.getName().getString());

            var server = BattleFrontier.SERVER;
            var levelKey = net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(arena.getWorldKey()));
            var arenaLevel = server.getLevel(levelKey);
            if (arenaLevel != null) {
                player.teleportTo(arenaLevel,
                    arena.getPlayerSpawnX(), arena.getPlayerSpawnY(), arena.getPlayerSpawnZ(),
                    Set.of(), arena.getPlayerSpawnYaw(), arena.getPlayerSpawnPitch());
            }
        }

        // 2. Guardar inventario ANTES de dar el ítem de salida (DESPUÉS de la tele).
        // BUGFIX: El inventario debe guardarse PRIMERO, antes de que el exit item
        // exista en el inventario. InventoryBackup.save() también filtra bf_exit_item
        // como seguridad adicional, pero el orden correcto es la garantía principal.
        
        // Cerrar cualquier GUI/Inventario abierto para forzar que el ítem del cursor regrese al inventario principal
        player.closeContainer();
        
        com.tuservidor.battlefrontier.round.InventoryBackup.save(player);
        com.tuservidor.battlefrontier.item.FrontierExitItem.give(player);

        // 3. Abrir GUI de selección de equipo
        BattleFrontier.SERVER.execute(() -> new StarterPickGui(player, session).open());
        return 1;
    }

    private static int abortFrontier(ServerPlayer player) {
        FrontierSession session = FrontierSession.get(player.getUUID());
        if (session == null) {
            player.sendSystemMessage(Component.literal(
                FrontierConfig.get().format(FrontierConfig.get().getMsgNotIn())));
            return 0;
        }
        FrontierManager.abortSession(player, session);
        return 1;
    }

    private static int showInfo(ServerPlayer player) {
        UUID uuid = player.getUUID();
        FrontierConfig cfg = FrontierConfig.get();
        FrontierSession session = FrontierSession.get(uuid);
        if (session == null) {
            FrontierProgress.PlayerRecord record = FrontierProgress.get(uuid);
            if (record.isOnCooldown(cfg.getCooldownDaysAfterCompletion())) {
                long days = record.daysRemaining(cfg.getCooldownDaysAfterCompletion());
                player.sendSystemMessage(Component.literal(
                    cfg.format(cfg.getMsgCooldown(), "%days%", String.valueOf(days))));
            } else {
                player.sendSystemMessage(Component.literal(cfg.format(cfg.getMsgNotIn())));
            }
            return 1;
        }
        player.sendSystemMessage(Component.literal(
            "§6=== Frente de Batalla ===\n"
            + "§7Ronda: §e" + session.getCurrentRound() + "§7/§e" + cfg.getTotalRounds() + "\n"
            + "§7Estado: §e" + session.getState().name() + "\n"
            + "§7Entrenador: §e" + nvl(session.getCurrentTrainerId(), "—") + "\n"
            + "§7Pokémon rental: §e" + session.getRentalTeam().size()));
        return 1;
    }

    // ── Helpers setArenaPos ────────────────────────────────────────────────────

    private static int setArenaPos(CommandSourceStack src, String arenaName, String type) {
        try {
            ServerPlayer p = src.getPlayerOrException();
            FrontierArena arena = FrontierArenaManager.get(arenaName);
            if (arena == null) {
                p.sendSystemMessage(Component.literal("§c[Frente] Arena '" + arenaName + "' no encontrada."));
                return 0;
            }
            String label = switch (type) {
                case "player_spawn" -> { arena.setPlayerSpawnFrom(p); yield "Spawn jugador"; }
                case "npc_spawn"    -> { arena.setNpcSpawnFrom(p);    yield "Spawn NPC"; }
                case "center"       -> { arena.setCenterFrom(p);      yield "Centro"; }
                case "corner1"      -> { arena.setCorner1From(p);     yield "Esquina 1"; }
                case "corner2"      -> { arena.setCorner2From(p);     yield "Esquina 2"; }
                default             -> { yield "Posición"; }
            };
            FrontierArenaManager.save();
            p.sendSystemMessage(Component.literal(
                "§a[Frente] " + label + " de '" + arenaName + "' guardado en " +
                String.format("%.0f, %.0f, %.0f", p.getX(), p.getY(), p.getZ())));
            return 1;
        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Error en setArenaPos", e);
            return 0;
        }
    }

    private static int setZone(CommandSourceStack src, String action) {
        try {
            FrontierConfig cfg = FrontierConfig.get();
            switch (action) {
                case "pos1" -> {
                    ServerPlayer p = src.getPlayerOrException();
                    cfg.setZoneCorner1(p);
                    src.sendSystemMessage(Component.literal("§a[Frente] Esquina 1 guardada."));
                }
                case "pos2" -> {
                    ServerPlayer p = src.getPlayerOrException();
                    cfg.setZoneCorner2(p);
                    src.sendSystemMessage(Component.literal("§a[Frente] Esquina 2 guardada."));
                }
                case "clear" -> {
                    cfg.clearZone();
                    src.sendSystemMessage(Component.literal("§a[Frente] Zona eliminada."));
                }
                case "info" -> {
                    FrontierConfig.FrontierZone z = cfg.getZone();
                    src.sendSystemMessage(Component.literal(z == null
                        ? "§7[Frente] Sin zona definida."
                        : "§6[Frente] Zona: §e" + z.getWorld()));
                }
            }
            return 1;
        } catch (Exception e) { return 0; }
    }

    // ── Utils ─────────────────────────────────────────────────────────────────

    private static boolean isAdmin(CommandSourceStack src) {
        return src.hasPermission(2);
    }

    private static ServerPlayer playerOrNull(CommandSourceStack src) {
        try { return src.getPlayerOrException(); }
        catch (Exception e) { return null; }
    }

    private static String nvl(String s, String def) { return s != null ? s : def; }
}
