package com.tuservidor.battlefrontier.gui;

import ca.landonjw.gooeylibs2.api.UIManager;
import ca.landonjw.gooeylibs2.api.button.GooeyButton;
import ca.landonjw.gooeylibs2.api.page.GooeyPage;
import ca.landonjw.gooeylibs2.api.template.types.ChestTemplate;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.arena.FrontierArena;
import com.tuservidor.battlefrontier.arena.FrontierArenaManager;
import com.tuservidor.battlefrontier.config.FrontierConfig;
import com.tuservidor.battlefrontier.round.FrontierManager;
import com.tuservidor.battlefrontier.round.FrontierProgress;
import com.tuservidor.battlefrontier.round.FrontierSession;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * GUI principal del jugador — /frontier gui
 *
 * Muestra opciones de sesión SIN permisos de edición.
 * Toda la lógica de apertura de GUI debe ejecutarse en MAIN THREAD
 * (UIManager.openUIForcefully es thread-safe pero requiere server context).
 *
 * DISEÑO DE HILOS:
 *  - open() → llamar desde main thread (server execute).
 *  - Los callbacks de botones son ejecutados por GooeyLibs2 en main thread.
 */
public class FrontierPlayerGui {

    private final ServerPlayer player;
    private final UUID uuid;

    public FrontierPlayerGui(ServerPlayer player) {
        this.player = player;
        this.uuid   = player.getUUID();
    }

    /**
     * Abre la GUI. Debe llamarse desde main thread o via server.execute().
     *
     * MAIN THREAD — GooeyLibs2 interactúa con el inventario del jugador.
     */
    public void open() {
        // Construir template en el mismo hilo — las operaciones son solo Java, no costosas
        ChestTemplate template = ChestTemplate.builder(6).build();
        FrontierSession session = FrontierSession.get(uuid);
        FrontierProgress.PlayerRecord record = FrontierProgress.get(uuid);
        FrontierConfig cfg = FrontierConfig.get();

        // Filler base
        GooeyButton filler = fillerBtn(Items.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 54; i++) template.set(i, filler);

        // Borde decorativo
        GooeyButton border = fillerBtn(Items.GRAY_STAINED_GLASS_PANE);
        for (int col = 0; col < 9; col++) {
            template.set(col, border);
            template.set(45 + col, border);
        }
        for (int row = 1; row <= 4; row++) {
            template.set(row * 9, border);
            template.set(row * 9 + 8, border);
        }

        // Título
        template.set(4, fillerBtn(Items.NETHER_STAR,
            "§6§l✦ Frente de Batalla ✦",
            List.of("§7Tu portal al combate definitivo")));

        if (session != null) {
            // ── SESIÓN ACTIVA ─────────────────────────────────────────────────
            buildActiveSessionLayout(template, session, cfg);
        } else {
            // ── SIN SESIÓN ────────────────────────────────────────────────────
            buildNoSessionLayout(template, record, cfg);
        }

        GooeyPage page = GooeyPage.builder()
            .template(template)
            .title(Component.literal("§6✦ Frente de Batalla"))
            .build();

        UIManager.openUIForcefully(player, page);
    }

    // ── Layout: sesión activa ─────────────────────────────────────────────────

    private void buildActiveSessionLayout(ChestTemplate t, FrontierSession session, FrontierConfig cfg) {
        int round   = session.getCurrentRound();
        int total   = cfg.getTotalRounds();
        String state = session.getState().name();

        // Info de ronda — slot 13
        t.set(13, makeBtn(Items.BOOK,
            "§e§lProgreso Actual",
            List.of(
                "§7Ronda: §e" + round + "§7/§e" + total,
                "§7Estado: §a" + state,
                "§7Pokémon: §e" + session.getRentalTeam().size(),
                "§7Entrenador: §b" + nvl(session.getCurrentTrainerId(), "—")
            ), null));

        // Arena asignada — slot 15
        Optional<FrontierArena> arena = FrontierArenaManager.findByCurrentPlayer(player.getUUID());
        String arenaName = arena.map(FrontierArena::getName).orElse("§8Sin arena asignada");
        t.set(15, makeBtn(Items.BEACON,
            "§b§lArena Actual",
            List.of("§7Arena: §e" + arenaName,
                    "§7Mundo: §7" + arena.map(FrontierArena::getWorldKey).orElse("—")),
            null));

        // Teletransportarse a spawn de arena — slot 28
        t.set(28, makeBtn(Items.ENDER_PEARL,
            "§a§lIr a Spawn de Arena",
            List.of("§7Te lleva al punto de inicio", "§7de tu arena actual."),
            arena.isPresent() ? () -> teleportToArenaSpawn(arena.get()) : null));

        // Ver racha — slot 30 (no hay racha persitida aún, mostramos ronda como proxy)
        t.set(30, makeBtn(Items.GOLDEN_SWORD,
            "§6§lRacha Actual",
            List.of("§7Rondas completadas esta sesión:", "§e" + (round - 1) + " victorias"),
            null));

        // Cancelar sesión — slot 32
        t.set(32, makeBtn(Items.RED_CONCRETE,
            "§c§lAbandonar Sesión",
            List.of("§7Cancela tu sesión actual.", "§cPERDERÁS tu progreso.", "§7Tu equipo será restaurado."),
            this::confirmAbort));

        // Cerrar — slot 49
        t.set(49, makeBtn(Items.BARRIER,
            "§7Cerrar",
            List.of("§7Cierra este menú."),
            () -> player.closeContainer()));
    }

    // ── Layout: sin sesión ────────────────────────────────────────────────────

    private void buildNoSessionLayout(ChestTemplate t, FrontierProgress.PlayerRecord record, FrontierConfig cfg) {
        boolean onCooldown = record.isOnCooldown(cfg.getCooldownDaysAfterCompletion());

        // Iniciar desafío — slot 22
        if (onCooldown) {
            long days = record.daysRemaining(cfg.getCooldownDaysAfterCompletion());
            t.set(22, makeBtn(Items.CLOCK,
                "§c§lEn Tiempo de Espera",
                List.of("§7Ya completaste el Frente.",
                        "§7Vuelve en §e" + days + " día(s)§7."),
                null));
        } else {
            t.set(22, makeBtn(Items.EMERALD,
                "§a§l▶ Iniciar Desafío",
                List.of("§7Comienza el Frente de Batalla.",
                        "§7Deberás elegir tu equipo inicial."),
                this::startFrontier));
        }

        // Info general — slot 20
        t.set(20, makeBtn(Items.MAP,
            "§e§lInformación",
            List.of(
                "§7Rondas totales: §e" + cfg.getTotalRounds(),
                "§7Enfréntate a " + cfg.getTotalRounds() + " entrenadores",
                "§7consecutivos para completar el Frente.",
                "§8El equipo es prestado — no usas",
                "§8tus propios Pokémon."
            ), null));

        // Recompensas — slot 24
        List<String> rewardLore = new ArrayList<>();
        rewardLore.add("§7Al completar el Frente recibirás:");
        for (String cmd : cfg.getCompletionCommands()) {
            rewardLore.add("§8• §e" + cmd.replace("{player}", "ti"));
        }
        t.set(24, makeBtn(Items.CHEST,
            "§6§lRecompensas",
            rewardLore, null));

        // Cerrar — slot 49
        t.set(49, makeBtn(Items.BARRIER,
            "§7Cerrar",
            List.of("§7Cierra este menú."),
            () -> player.closeContainer()));
    }

    // ── Acciones ──────────────────────────────────────────────────────────────

    /** Inicia el Frente directamente desde la GUI — Main thread. */
    private void startFrontier() {
        player.closeContainer();
        // Reusar la lógica existente de FrontierCommand (no duplicar validaciones)
        BattleFrontier.SERVER.execute(() -> {
            // Simula /frontier start con validaciones completas
            com.tuservidor.battlefrontier.command.FrontierCommand.executeStart(player);
        });
    }

    /** Abre GUI de confirmación de abandono — Main thread. */
    private void confirmAbort() {
        ChestTemplate t = ChestTemplate.builder(3).build();
        GooeyButton filler = fillerBtn(Items.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) t.set(i, filler);

        t.set(11, makeBtn(Items.LIME_CONCRETE,
            "§a§lConfirmar Abandono",
            List.of("§7Sí, abandonar sesión y restaurar equipo."),
            () -> {
                player.closeContainer();
                FrontierSession session = FrontierSession.get(uuid);
                if (session != null) FrontierManager.abortSession(player, session);
            }));

        t.set(15, makeBtn(Items.RED_CONCRETE,
            "§c§lCancelar",
            List.of("§7No, seguir en el Frente."),
            () -> open())); // volver al menú principal

        UIManager.openUIForcefully(player, GooeyPage.builder()
            .template(t)
            .title(Component.literal("§c¿Confirmar abandono?"))
            .build());
    }

    /** Teletransporta al jugador al spawn de arena — Main thread. */
    private void teleportToArenaSpawn(FrontierArena arena) {
        player.closeContainer();
        var server = BattleFrontier.SERVER;
        var levelKey = net.minecraft.resources.ResourceKey.create(
            net.minecraft.core.registries.Registries.DIMENSION,
            net.minecraft.resources.ResourceLocation.parse(arena.getWorldKey()));
        var level = server.getLevel(levelKey);
        if (level == null) {
            player.sendSystemMessage(Component.literal("§c[Frente] Dimensión de arena no encontrada."));
            return;
        }
        player.teleportTo(level,
            arena.getPlayerSpawnX(), arena.getPlayerSpawnY(), arena.getPlayerSpawnZ(),
            arena.getPlayerSpawnYaw(), arena.getPlayerSpawnPitch());
        player.sendSystemMessage(Component.literal("§a[Frente] Teletransportado a tu arena."));
    }

    // ── Builders de botones ───────────────────────────────────────────────────

    private GooeyButton fillerBtn(net.minecraft.world.item.Item item) {
        ItemStack stack = new ItemStack(item);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
            Component.literal(" ").withStyle(s -> s.withItalic(false)));
        return GooeyButton.builder()
            .display(stack)
            .onClick(action -> {})
            .build();
    }

    private GooeyButton fillerBtn(net.minecraft.world.item.Item item, String title, List<String> lore) {
        ItemStack stack = new ItemStack(item);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
            Component.literal(title).withStyle(s -> s.withItalic(false)));
        if (!lore.isEmpty()) {
            var loreComp = lore.stream()
                .map(l -> (Component) Component.literal(l).withStyle(s -> s.withItalic(false)))
                .toList();
            stack.set(net.minecraft.core.component.DataComponents.LORE,
                new net.minecraft.world.item.component.ItemLore(loreComp));
        }
        return GooeyButton.builder()
            .display(stack)
            .onClick(action -> {})
            .build();
    }

    private GooeyButton makeBtn(net.minecraft.world.item.Item item, String title,
                                List<String> lore, Runnable onClick) {
        ItemStack stack = new ItemStack(item);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
            Component.literal(title).withStyle(s -> s.withItalic(false)));
        if (!lore.isEmpty()) {
            var loreComp = lore.stream()
                .map(l -> (Component) Component.literal(l).withStyle(s -> s.withItalic(false)))
                .toList();
            stack.set(net.minecraft.core.component.DataComponents.LORE,
                new net.minecraft.world.item.component.ItemLore(loreComp));
        }
        return GooeyButton.builder()
            .display(stack)
            .onClick(action -> { if (onClick != null) onClick.run(); })
            .build();
    }

    private static String nvl(String s, String def) { return s != null ? s : def; }
}
