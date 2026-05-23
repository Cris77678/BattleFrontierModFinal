package com.tuservidor.battlefrontier.gui;

import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.export.ExportSession;
import com.tuservidor.battlefrontier.export.PartyExporter;
import com.tuservidor.battlefrontier.model.TrainerExport;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GUI para exportar un entrenador del Frente de Batalla.
 *
 * Layout (6 filas x 9 = 54 slots):
 *   Fila 0 ( 0- 8): borde
 *   Fila 1 ( 9-17): sprites reales de los Pokemon (slots 10-15)
 *   Fila 2 (18-26): borde
 *   Fila 3 (27-35): botones de edición de campos (clic cierra GUI y muestra comando)
 *   Fila 4 (36-44): cooldown +/- 
 *   Fila 5 (45-53): confirmar / cancelar
 *
 * Para editar un campo: clic en el botón → GUI se cierra → instrucción en chat
 * → jugador escribe /bfset ... → GUI se reabre automáticamente.
 */
public class ExportGui {

    public static final ConcurrentHashMap<UUID, Map<Integer, Runnable>> CLICK_MAPS = new ConcurrentHashMap<>();

    private final ServerPlayer player;
    private final PartyExporter exporter;

    public ExportGui(ServerPlayer player, TrainerExport draft, PartyExporter exporter) {
        this.player   = player;
        this.exporter = exporter;
        if (ExportSession.get(player.getUUID()) == null) {
            ExportSession.start(player.getUUID(), draft);
        }
    }

    // ── Open / Refresh ────────────────────────────────────────────────────────

    public void open() {
        ExportSession session = ExportSession.get(player.getUUID());
        if (session == null) return;
        TrainerExport draft = session.getDraft();
        List<Pokemon> realPokemon = session.getRealPokemon();

        SimpleContainer container = buildContainer(draft, realPokemon);
        Map<Integer, Runnable> clicks = buildClicks(draft);

        CLICK_MAPS.put(player.getUUID(), clicks);

        player.openMenu(new SimpleMenuProvider(
            (syncId, inv, p) -> new ExportMenu(syncId, inv, container, clicks),
            Component.literal("§6§lExportar Entrenador")
        ));
    }

    public void refresh() {
        BattleFrontier.SERVER.execute(this::open);
    }

    // ── Build container ───────────────────────────────────────────────────────

    private SimpleContainer buildContainer(TrainerExport draft, List<Pokemon> realPokemon) {
        SimpleContainer c = new SimpleContainer(54);
        for (int i = 0; i < 54; i++) c.setItem(i, filler());

        // ── Fila 1: sprites reales de los Pokemon (slots 10-15) ──────────────
        for (int i = 0; i < Math.min(realPokemon.size(), 6); i++) {
            Pokemon pk = realPokemon.get(i);
            // PokemonItem.from() genera el sprite real del Pokemon con su modelo
            ItemStack sprite = PokemonItem.from(pk);
            List<String> lore = new ArrayList<>();
            lore.add("§7Nivel: §f" + pk.getLevel());
            lore.add("§7Naturaleza: §f" + capitalize(pk.getNature().getName().getPath()));
            lore.add("§7Habilidad: §f" + pk.getAbility().getName());
            if (!pk.heldItem().isEmpty()) {
                String heldId = net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getKey(pk.heldItem().getItem()).getPath();
                lore.add("§7Objeto: §e" + capitalize(heldId.replace("_", " ")));
            }
            List<String> moveNames = new ArrayList<>();
            pk.getMoveSet().forEach(m -> { if (m != null) moveNames.add(m.getName()); });
            if (!moveNames.isEmpty()) lore.add("§7Movimientos: §f" + String.join(", ", moveNames));

            sprite.set(DataComponents.CUSTOM_NAME,
                Component.literal("§e§l" + capitalize(pk.getSpecies().getName()))
                    .withStyle(s -> s.withItalic(false)));
            sprite.set(DataComponents.LORE, new ItemLore(
                lore.stream().map(l -> (Component) Component.literal(l)
                    .withStyle(s -> s.withItalic(false))).toList()));
            c.setItem(10 + i, sprite);
        }

        // ── Fila 3: botones de campos editables ───────────────────────────────
        c.setItem(28, makeItem(Items.NAME_TAG, "§b§lID del Entrenador", List.of(
            "§7Actual: §e" + draft.getTrainerId(),
            "",
            "§aClick para editar",
            "§8→ escribe: /bfset id <valor>"
        )));

        c.setItem(30, makeItem(Items.WRITABLE_BOOK, "§a§lNombre del Entrenador", List.of(
            "§7Actual: §e" + draft.getTrainerName(),
            "",
            "§aClick para editar",
            "§8→ escribe: /bfset name <valor>"
        )));

        c.setItem(32, makeItem(Items.BOOK, "§d§lDialogo de Batalla", List.of(
            "§7Actual: §e" + truncate(draft.getBattleDialogue(), 35),
            "",
            "§aClick para editar",
            "§8→ escribe: /bfset battle <texto>"
        )));

        c.setItem(34, makeItem(Items.BOOK, "§c§lDialogo de Derrota", List.of(
            "§7Actual: §e" + truncate(draft.getDefeatDialogue(), 35),
            "",
            "§aClick para editar",
            "§8→ escribe: /bfset defeat <texto>"
        )));

        // ── Fila 4: Cooldown ──────────────────────────────────────────────────
        c.setItem(37, makeItem(Items.RED_DYE, "§c§l- 1h Cooldown", List.of(
            "§7Actual: §e" + draft.getCooldownHours() + "h"
        )));

        c.setItem(39, makeItem(Items.CLOCK, "§6§lCooldown", List.of(
            "§7Actual: §e" + draft.getCooldownHours() + " horas",
            "",
            "§8Usa los botones +/- para ajustar"
        )));

        c.setItem(41, makeItem(Items.LIME_DYE, "§a§l+ 1h Cooldown", List.of(
            "§7Actual: §e" + draft.getCooldownHours() + "h"
        )));

        // ── Fila 5: confirmar / cancelar ──────────────────────────────────────
        c.setItem(46, makeItem(Items.LIME_CONCRETE, "§a§l✔ EXPORTAR", List.of(
            "§7ID: §e" + draft.getTrainerId(),
            "§7Nombre: §e" + draft.getTrainerName(),
            "§7Pokemon: §e" + draft.getPokemonTeam().size(),
            "§7Cooldown: §e" + draft.getCooldownHours() + "h",
            "",
            "§aClick para guardar el archivo"
        )));

        c.setItem(52, makeItem(Items.RED_CONCRETE, "§c§l✖ Cancelar", List.of(
            "§7Descarta la exportacion"
        )));

        return c;
    }

    // ── Click handlers ────────────────────────────────────────────────────────

    private Map<Integer, Runnable> buildClicks(TrainerExport draft) {
        Map<Integer, Runnable> clicks = new HashMap<>();

        // Botones de campo editable: cierran la GUI y muestran instrucción en chat
        clicks.put(28, () -> promptEdit(
            "§b[Exportar] §7Escribe el nuevo ID del entrenador:",
            "§e/bfset id <nuevo_id>",
            "§8Ejemplo: §7/bfset id champion_red"
        ));
        clicks.put(30, () -> promptEdit(
            "§a[Exportar] §7Escribe el nuevo nombre del entrenador:",
            "§e/bfset name <nombre>",
            "§8Ejemplo: §7/bfset name \"Campeón Rojo\""
        ));
        clicks.put(32, () -> promptEdit(
            "§d[Exportar] §7Escribe el diálogo de batalla:",
            "§e/bfset battle <texto>",
            "§8Ejemplo: §7/bfset battle ¡Prepárate para lo peor!"
        ));
        clicks.put(34, () -> promptEdit(
            "§c[Exportar] §7Escribe el diálogo de derrota:",
            "§e/bfset defeat <texto>",
            "§8Ejemplo: §7/bfset defeat ¡Increíble, me ganaste!"
        ));

        // Cooldown -
        clicks.put(37, () -> {
            ExportSession s = ExportSession.get(player.getUUID());
            if (s == null) return;
            s.getDraft().setCooldownHours(Math.max(0, s.getDraft().getCooldownHours() - 1));
            refresh();
        });

        // Cooldown +
        clicks.put(41, () -> {
            ExportSession s = ExportSession.get(player.getUUID());
            if (s == null) return;
            s.getDraft().setCooldownHours(Math.min(720, s.getDraft().getCooldownHours() + 1));
            refresh();
        });

        // Confirmar
        clicks.put(46, this::confirmExport);

        // Cancelar
        clicks.put(52, () -> {
            ExportSession.clear(player.getUUID());
            CLICK_MAPS.remove(player.getUUID());
            player.closeContainer();
            player.sendSystemMessage(Component.literal("§7[BattleFrontier] Exportacion cancelada."));
        });

        return clicks;
    }

    /**
     * Cierra la GUI y muestra instrucciones de edición en el chat.
     * El jugador escribe el comando → /bfset lo procesa y reabre la GUI.
     */
    private void promptEdit(String header, String command, String example) {
        player.closeContainer();
        player.sendSystemMessage(Component.literal(""));
        player.sendSystemMessage(Component.literal(header));
        player.sendSystemMessage(Component.literal(command));
        player.sendSystemMessage(Component.literal(example));
        player.sendSystemMessage(Component.literal("§7(La GUI se reabrirá automáticamente al ejecutar el comando)"));
        player.sendSystemMessage(Component.literal(""));
    }

    // ── Export ────────────────────────────────────────────────────────────────

    private void confirmExport() {
        ExportSession session = ExportSession.get(player.getUUID());
        if (session == null) return;
        TrainerExport trainer = session.getDraft();

        if (trainer.getTrainerId() == null || trainer.getTrainerId().isBlank()
                || trainer.getTrainerId().equals("nuevo_entrenador")) {
            player.sendSystemMessage(Component.literal(
                "§c[BattleFrontier] Cambia el ID primero. Usa: §e/bfset id <valor>"));
            return;
        }

        try {
            var path = exporter.writeTrainer(trainer);
            player.sendSystemMessage(Component.literal(
                "§a[BattleFrontier] §7Entrenador §e" + trainer.getTrainerId()
                + " §7exportado → §e" + path));
            player.sendSystemMessage(Component.literal(
                "§7Si CobblemonNPCs está instalado usa §e/trainerconfig reload §7para aplicar."));
        } catch (IOException e) {
            BattleFrontier.LOGGER.error("[BattleFrontier] Export failed", e);
            player.sendSystemMessage(Component.literal(
                "§c[BattleFrontier] Error al exportar: " + e.getMessage()));
            return;
        }

        ExportSession.clear(player.getUUID());
        CLICK_MAPS.remove(player.getUUID());
        player.closeContainer();
    }

    // ── Item helpers ──────────────────────────────────────────────────────────

    private ItemStack makeItem(net.minecraft.world.item.Item item, String name, List<String> lore) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME,
            Component.literal(name).withStyle(s -> s.withItalic(false)));
        if (lore != null && !lore.isEmpty()) {
            stack.set(DataComponents.LORE, new ItemLore(
                lore.stream()
                    .map(l -> (Component) Component.literal(l).withStyle(s -> s.withItalic(false)))
                    .toList()));
        }
        return stack;
    }

    private ItemStack filler() {
        return makeItem(Items.GRAY_STAINED_GLASS_PANE, " ", null);
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }

    // ── Custom menu ───────────────────────────────────────────────────────────

    public static class ExportMenu extends ChestMenu {

        private final Map<Integer, Runnable> handlers;

        public ExportMenu(int syncId, Inventory playerInv, SimpleContainer container,
                          Map<Integer, Runnable> handlers) {
            super(MenuType.GENERIC_9x6, syncId, playerInv, container, 6);
            this.handlers = handlers;
        }

        @Override
        public void clicked(int slotId, int button, ClickType clickType, Player player) {
            if (slotId >= 0 && slotId < 54) {
                Runnable handler = handlers.get(slotId);
                if (handler != null) handler.run();
            }
        }

        @Override public boolean stillValid(Player player) { return true; }
        @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
    }
}
