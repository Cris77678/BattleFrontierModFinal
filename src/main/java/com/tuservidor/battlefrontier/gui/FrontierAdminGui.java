package com.tuservidor.battlefrontier.gui;

import ca.landonjw.gooeylibs2.api.UIManager;
import ca.landonjw.gooeylibs2.api.button.GooeyButton;
import ca.landonjw.gooeylibs2.api.page.GooeyPage;
import ca.landonjw.gooeylibs2.api.template.types.ChestTemplate;
import com.tuservidor.battlefrontier.arena.FrontierArena;
import com.tuservidor.battlefrontier.arena.FrontierArenaManager;
import com.tuservidor.battlefrontier.BattleFrontier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/**
 * GUI de administración de arenas — /frontier admin
 *
 * Permite crear, editar, probar y eliminar arenas via GUI.
 * Solo accesible con permiso nivel 2 o nodo "battlefrontier.admin".
 *
 * DISEÑO DE HILOS:
 *  - Toda la GUI se construye y abre en MAIN THREAD (GooeyLibs2 requiere server context).
 *  - Las operaciones de guardado se delegan async a FrontierArenaManager.save().
 *  - No hay I/O bloqueante en callbacks de botones.
 */
public class FrontierAdminGui {

    private final ServerPlayer admin;

    public FrontierAdminGui(ServerPlayer admin) {
        this.admin = admin;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MENÚ PRINCIPAL
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Abre el menú principal de administración.
     * MAIN THREAD.
     */
    public void open() {
        ChestTemplate t = ChestTemplate.builder(6).build();
        fillBorder(t, Items.CYAN_STAINED_GLASS_PANE);
        fillInner(t, Items.BLACK_STAINED_GLASS_PANE);

        // Título
        t.set(4, info(Items.COMMAND_BLOCK, "§b§l⚙ Admin — Frente de Batalla",
            List.of("§7Gestiona las arenas del servidor.", "§8Total arenas: §e" + FrontierArenaManager.count())));

        // ── Columna izquierda: acciones globales ──────────────────────────────
        t.set(10, makeBtn(Items.EMERALD_BLOCK, "§a§l+ Crear Arena",
            List.of("§7Crea una nueva arena.", "§7Escribe el nombre en el chat."),
            this::promptCreateArena));

        t.set(19, makeBtn(Items.PAPER, "§e§l≡ Listar Arenas",
            List.of("§7Ver todas las arenas configuradas."),
            this::openArenaList));

        t.set(28, makeBtn(Items.WRITABLE_BOOK, "§6§l✎ Editar Arena",
            List.of("§7Selecciona una arena para editar."),
            this::openArenaList));

        t.set(37, makeBtn(Items.COMPARATOR, "§7§l⊟ Sesiones Activas",
            List.of("§7Ver jugadores activos en el Frente."),
            this::openActiveSessions));

        // ── Columna derecha: info ─────────────────────────────────────────────
        Collection<FrontierArena> arenas = FrontierArenaManager.all();
        long active  = arenas.stream().filter(a -> a.getStatus() == FrontierArena.Status.ACTIVE).count();
        long inUse   = arenas.stream().filter(a -> a.getStatus() == FrontierArena.Status.IN_USE).count();
        long inactive= arenas.stream().filter(a -> a.getStatus() == FrontierArena.Status.INACTIVE).count();

        t.set(14, info(Items.MAP, "§f§lEstadísticas",
            List.of("§aActivas: §f" + active,
                    "§6En uso: §f" + inUse,
                    "§cInactivas: §f" + inactive,
                    "§7Total: §f" + arenas.size())));

        // Cerrar
        t.set(49, makeBtn(Items.BARRIER, "§7Cerrar", List.of(), () -> admin.closeContainer()));

        UIManager.openUIForcefully(admin, GooeyPage.builder()
            .template(t)
            .title(Component.literal("§b⚙ Admin — Arenas"))
            .build());
    }

    // ══════════════════════════════════════════════════════════════════════════
    // LISTA DE ARENAS
    // ══════════════════════════════════════════════════════════════════════════

    private void openArenaList() {
        List<FrontierArena> list = new ArrayList<>(FrontierArenaManager.all());
        ChestTemplate t = ChestTemplate.builder(6).build();
        fillBorder(t, Items.GRAY_STAINED_GLASS_PANE);
        fillInner(t, Items.BLACK_STAINED_GLASS_PANE);

        t.set(4, info(Items.PAPER, "§e§l≡ Arenas Configuradas",
            List.of("§7Haz click en una arena para editarla.")));

        // Mostrar hasta 28 arenas (slots 10-44 sin bordes)
        int[] slots = {
            10,11,12,13,14,15,16,
            19,20,21,22,23,24,25,
            28,29,30,31,32,33,34,
            37,38,39,40,41,42,43
        };
        int idx = 0;
        for (FrontierArena arena : list) {
            if (idx >= slots.length) break;
            net.minecraft.world.item.Item icon = switch (arena.getStatus()) {
                case ACTIVE   -> Items.LIME_CONCRETE;
                case IN_USE   -> Items.YELLOW_CONCRETE;
                case INACTIVE -> Items.RED_CONCRETE;
            };
            String statusLabel = switch (arena.getStatus()) {
                case ACTIVE   -> "§aACTIVA";
                case IN_USE   -> "§6EN USO";
                case INACTIVE -> "§cINACTIVA";
            };
            List<String> lore = new ArrayList<>(List.of(
                "§7Estado: " + statusLabel,
                "§7Mundo: §e" + nvl(arena.getWorldKey(), "—"),
                "§7Entrenador: §e" + nvl(arena.getAssignedTrainerId(), "Pool aleatorio"),
                "§7Spawn jugador: " + (arena.hasPlayerSpawn() ? "§a✔" : "§c✘"),
                "§7Spawn NPC: "     + (arena.hasNpcSpawn()    ? "§a✔" : "§c✘"),
                "§7Zona: "         + (arena.hasZone()         ? "§a✔" : "§c—"),
                "",
                "§eClick para editar"
            ));
            t.set(slots[idx++], makeBtn(icon, "§f§l" + arena.getName(), lore,
                () -> openArenaEditor(arena)));
        }

        if (list.isEmpty()) {
            t.set(22, info(Items.BARRIER, "§cSin arenas",
                List.of("§7Crea una con §e+ Crear Arena§7.")));
        }

        // Volver
        t.set(49, makeBtn(Items.ARROW, "§7◀ Volver", List.of(), this::open));

        UIManager.openUIForcefully(admin, GooeyPage.builder()
            .template(t)
            .title(Component.literal("§e≡ Lista de Arenas"))
            .build());
    }

    // ══════════════════════════════════════════════════════════════════════════
    // EDITOR DE ARENA
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Editor completo de una arena. Cada botón muestra estado actual y
     * al hacer click ejecuta la acción correspondiente (setea posición, etc.).
     * MAIN THREAD.
     */
    private void openArenaEditor(FrontierArena arena) {
        ChestTemplate t = ChestTemplate.builder(6).build();
        fillBorder(t, Items.CYAN_STAINED_GLASS_PANE);
        fillInner(t, Items.BLACK_STAINED_GLASS_PANE);

        // Cabecera
        t.set(4, info(Items.BEACON, "§b§lEditando: §f" + arena.getName(),
            List.of("§7Estado: " + statusLabel(arena),
                    "§7Validez: " + validLabel(arena))));

        // ── Fila 2: Spawns ────────────────────────────────────────────────────
        t.set(10, makeBtn(Items.LIME_BED, "§aSpawn Jugador",
            List.of("§7Actual: " + pos(arena.getPlayerSpawnX(), arena.getPlayerSpawnY(), arena.getPlayerSpawnZ()),
                    "§eClick: guarda TU posición actual"),
            () -> { arena.setPlayerSpawnFrom(admin); saveAndRefresh(arena); }));

        t.set(11, makeBtn(Items.MAGENTA_BED, "§dSpawn NPC",
            List.of("§7Actual: " + pos(arena.getNpcSpawnX(), arena.getNpcSpawnY(), arena.getNpcSpawnZ()),
                    "§eClick: guarda TU posición actual"),
            () -> { arena.setNpcSpawnFrom(admin); saveAndRefresh(arena); }));

        t.set(12, makeBtn(Items.COMPASS, "§6Centro",
            List.of("§7Actual: " + pos(arena.getCenterX(), arena.getCenterY(), arena.getCenterZ()),
                    "§eClick: guarda TU posición actual"),
            () -> { arena.setCenterFrom(admin); saveAndRefresh(arena); }));

        // ── Fila 2: Zona ──────────────────────────────────────────────────────
        t.set(14, makeBtn(Items.YELLOW_WOOL, "§eEsquina 1 (Corner1)",
            List.of("§7Actual: " + pos(arena.getCorner1X(), arena.getCorner1Y(), arena.getCorner1Z()),
                    "§eClick: guarda TU posición actual"),
            () -> { arena.setCorner1From(admin); saveAndRefresh(arena); }));

        t.set(15, makeBtn(Items.ORANGE_WOOL, "§6Esquina 2 (Corner2)",
            List.of("§7Actual: " + pos(arena.getCorner2X(), arena.getCorner2Y(), arena.getCorner2Z()),
                    "§eClick: guarda TU posición actual"),
            () -> { arena.setCorner2From(admin); saveAndRefresh(arena); }));

        // ── Fila 3: Configuración ─────────────────────────────────────────────
        t.set(19, makeBtn(Items.EXPERIENCE_BOTTLE, "§bEntrenador Asignado",
            List.of("§7Actual: §e" + nvl(arena.getAssignedTrainerId(), "Pool aleatorio"),
                    "§eClick para cambiar el entrenador",
                    "§8Escribe el trainer_id en el chat"),
            () -> {
                admin.closeContainer();
                admin.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "§e[Frente Admin] §7Escribe el §btrainer_id§7 a asignar (o §ccancel§7):"));
                FrontierAdminChatListener.awaitName(admin, input -> {
                    if (input.equalsIgnoreCase("cancel")) {
                        admin.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7[Frente] Cancelado."));
                        BattleFrontier.SERVER.execute(() -> openArenaEditor(arena));
                        return;
                    }
                    arena.setAssignedTrainerId(input.isBlank() ? null : input.trim());
                    com.tuservidor.battlefrontier.arena.FrontierArenaManager.save();
                    admin.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "§a[Frente] Entrenador '§f" + input + "§a' asignado a '§f" + arena.getName() + "§a'."));
                    BattleFrontier.SERVER.execute(() -> openArenaEditor(arena));
                });
            }));

        t.set(20, makeBtn(Items.NAME_TAG, "§fRenombrar Arena",
            List.of("§7Nombre actual: §e" + arena.getName(),
                    "§eClick para cambiar el nombre",
                    "§c¡No se puede renombrar si la arena está en uso!"),
            () -> {
                if (arena.getStatus() == FrontierArena.Status.IN_USE) {
                    admin.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "§c[Frente] La arena está en uso, no puedes renombrarla."));
                    return;
                }
                admin.closeContainer();
                admin.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "§e[Frente Admin] §7Escribe el §bnuevo nombre§7 para la arena '§f" + arena.getName() + "§7' (o §ccancel§7):"));
                FrontierAdminChatListener.awaitName(admin, newName -> {
                    if (newName.equalsIgnoreCase("cancel")) {
                        admin.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7[Frente] Cancelado."));
                        BattleFrontier.SERVER.execute(() -> openArenaEditor(arena));
                        return;
                    }
                    if (com.tuservidor.battlefrontier.arena.FrontierArenaManager.get(newName) != null) {
                        admin.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                            "§c[Frente] Ya existe una arena llamada '§f" + newName + "§c'."));
                        BattleFrontier.SERVER.execute(() -> openArenaEditor(arena));
                        return;
                    }
                    String oldName = arena.getName();
                    // Eliminar del manager y re-insertar con nuevo nombre
                    com.tuservidor.battlefrontier.arena.FrontierArenaManager.delete(oldName);
                    arena.setName(newName.trim());
                    com.tuservidor.battlefrontier.arena.FrontierArenaManager.all(); // force reload from internal
                    // Re-add manually via create-copy pattern
                    com.tuservidor.battlefrontier.arena.FrontierArenaManager.reinsert(arena);
                    com.tuservidor.battlefrontier.arena.FrontierArenaManager.save();
                    admin.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "§a[Frente] Arena renombrada de '§f" + oldName + "§a' a '§f" + newName + "§a'."));
                    BattleFrontier.SERVER.execute(() -> openArenaEditor(arena));
                });
            }));

        // Activar/Desactivar
        boolean isActive = arena.getStatus() == FrontierArena.Status.ACTIVE;
        t.set(22, makeBtn(
            isActive ? Items.REDSTONE_TORCH : Items.TORCH,
            isActive ? "§c✘ Desactivar Arena" : "§a✔ Activar Arena",
            List.of(isActive ? "§7Click para desactivar (no visible a jugadores)."
                             : "§7Click para activar (disponible a jugadores)."),
            () -> {
                if (arena.getStatus() == FrontierArena.Status.IN_USE) {
                    admin.sendSystemMessage(Component.literal("§c[Frente] La arena está en uso, no se puede cambiar estado."));
                    return;
                }
                arena.setStatus(isActive ? FrontierArena.Status.INACTIVE : FrontierArena.Status.ACTIVE);
                saveAndRefresh(arena);
            }));

        // Probar arena (teleport al spawn de jugador)
        t.set(24, makeBtn(Items.ENDER_EYE, "§d▶ Probar Arena",
            List.of("§7Te teletransporta al spawn de jugador", "§7para verificar la configuración."),
            () -> {
                String err = arena.validate();
                if (err != null) {
                    admin.sendSystemMessage(Component.literal("§c[Frente] Arena inválida: " + err));
                    return;
                }
                admin.closeContainer();
                var server = BattleFrontier.SERVER;
                var levelKey = net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION,
                    net.minecraft.resources.ResourceLocation.parse(arena.getWorldKey()));
                var level = server.getLevel(levelKey);
                if (level == null) { admin.sendSystemMessage(Component.literal("§c[Frente] Dimensión no encontrada.")); return; }
                admin.teleportTo(level, arena.getPlayerSpawnX(), arena.getPlayerSpawnY(), arena.getPlayerSpawnZ(),
                    arena.getPlayerSpawnYaw(), arena.getPlayerSpawnPitch());
                admin.sendSystemMessage(Component.literal("§a[Frente] Teletransportado a spawn de jugador de '" + arena.getName() + "'."));
            }));

        // ── Fila 4: Peligro ───────────────────────────────────────────────────
        t.set(31, makeBtn(Items.TNT, "§c§lEliminar Arena",
            List.of("§c¡CUIDADO! §7Esto elimina la arena permanentemente.",
                    "§7Haz click para confirmar."),
            () -> confirmDelete(arena)));

        // Guardar explícito
        t.set(37, makeBtn(Items.WRITABLE_BOOK, "§a§l💾 Guardar Cambios",
            List.of("§7Guarda todos los cambios al disco."),
            () -> { FrontierArenaManager.save();
                admin.sendSystemMessage(Component.literal("§a[Frente] Arena '" + arena.getName() + "' guardada.")); }));

        // Volver
        t.set(49, makeBtn(Items.ARROW, "§7◀ Volver", List.of(), this::openArenaList));

        UIManager.openUIForcefully(admin, GooeyPage.builder()
            .template(t)
            .title(Component.literal("§b✎ " + arena.getName()))
            .build());
    }

    // ── Confirmación de borrado ───────────────────────────────────────────────

    private void confirmDelete(FrontierArena arena) {
        ChestTemplate t = ChestTemplate.builder(3).build();
        GooeyButton fill = info(Items.RED_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 27; i++) t.set(i, fill);

        t.set(11, makeBtn(Items.TNT, "§c§lSÍ, ELIMINAR '" + arena.getName() + "'",
            List.of("§cEsta acción no se puede deshacer."),
            () -> {
                boolean ok = FrontierArenaManager.delete(arena.getName());
                admin.closeContainer();
                admin.sendSystemMessage(Component.literal(ok
                    ? "§a[Frente] Arena '" + arena.getName() + "' eliminada."
                    : "§c[Frente] No se pudo eliminar la arena."));
            }));

        t.set(15, makeBtn(Items.LIME_CONCRETE, "§a§lNO, Volver",
            List.of("§7Cancelar y volver al editor."),
            () -> openArenaEditor(arena)));

        UIManager.openUIForcefully(admin, GooeyPage.builder()
            .template(t)
            .title(Component.literal("§c¿Eliminar " + arena.getName() + "?"))
            .build());
    }

    // ── Sesiones activas ──────────────────────────────────────────────────────

    private void openActiveSessions() {
        ChestTemplate t = ChestTemplate.builder(4).build();
        fillBorder(t, Items.GRAY_STAINED_GLASS_PANE);
        fillInner(t, Items.BLACK_STAINED_GLASS_PANE);

        t.set(4, info(Items.CLOCK, "§6§lSesiones Activas", List.of("§7Jugadores en el Frente ahora mismo.")));

        var sessions = com.tuservidor.battlefrontier.round.FrontierSession.all();
        int[] innerSlots = {10,11,12,13,14,15,16,19,20,21,22,23,24,25};
        int idx = 0;
        for (var session : sessions) {
            if (idx >= innerSlots.length) break;
            var p = BattleFrontier.SERVER.getPlayerList().getPlayer(session.getPlayerUuid());
            String name = p != null ? p.getName().getString() : session.getPlayerUuid().toString().substring(0, 8);
            t.set(innerSlots[idx++], info(Items.PLAYER_HEAD, "§f" + name,
                List.of("§7Ronda: §e" + session.getCurrentRound(),
                        "§7Estado: §a" + session.getState().name(),
                        "§7Entrenador: §b" + nvl(session.getCurrentTrainerId(), "—"))));
        }
        if (sessions.isEmpty()) t.set(22, info(Items.BARRIER, "§8Sin sesiones activas", List.of()));

        t.set(31, makeBtn(Items.ARROW, "§7◀ Volver", List.of(), this::open));

        UIManager.openUIForcefully(admin, GooeyPage.builder()
            .template(t)
            .title(Component.literal("§6Sesiones Activas"))
            .build());
    }

    // ── Prompt de creación vía chat ───────────────────────────────────────────

    private void promptCreateArena() {
        admin.closeContainer();
        admin.sendSystemMessage(Component.literal(
            "§e[Frente Admin] §7Escribe en el chat el §bnombre de la nueva arena§7 o §ccancel§7 para cancelar."));
        // El listener de chat está en FrontierAdminChatListener (clase separada)
        FrontierAdminChatListener.awaitName(admin, name -> {
            if (name.equalsIgnoreCase("cancel")) {
                admin.sendSystemMessage(Component.literal("§7[Frente] Creación cancelada."));
                return;
            }
            if (FrontierArenaManager.get(name) != null) {
                admin.sendSystemMessage(Component.literal("§c[Frente] Ya existe una arena con ese nombre."));
                return;
            }
            FrontierArena arena = FrontierArenaManager.create(name, admin.getUUID());
            if (arena != null) {
                admin.sendSystemMessage(Component.literal("§a[Frente] Arena '§f" + name + "§a' creada. Ábrela para configurarla."));
                BattleFrontier.SERVER.execute(() -> openArenaEditor(arena));
            }
        });
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void saveAndRefresh(FrontierArena arena) {
        FrontierArenaManager.save();
        admin.sendSystemMessage(Component.literal("§a[Frente] Cambios guardados en '" + arena.getName() + "'."));
        BattleFrontier.SERVER.execute(() -> openArenaEditor(arena));
    }

    private static String pos(double x, double y, double z) {
        if (x == 0 && y == 0 && z == 0) return "§8No definido";
        return String.format("§e%.0f, %.0f, %.0f", x, y, z);
    }

    private static String statusLabel(FrontierArena a) {
        return switch (a.getStatus()) {
            case ACTIVE   -> "§aACTIVA";
            case IN_USE   -> "§6EN USO";
            case INACTIVE -> "§cINACTIVA";
        };
    }

    private static String validLabel(FrontierArena a) {
        String err = a.validate();
        return err == null ? "§a✔ Válida" : "§c✘ " + err;
    }

    private static String nvl(String s, String def) { return s != null ? s : def; }

    private static void fillBorder(ChestTemplate t, net.minecraft.world.item.Item item) {
        int rows = t.getRows();
        GooeyButton b = info(item, " ", List.of());
        for (int col = 0; col < 9; col++) { t.set(col, b); t.set((rows - 1) * 9 + col, b); }
        for (int row = 1; row < rows - 1; row++) { t.set(row * 9, b); t.set(row * 9 + 8, b); }
    }

    private static void fillInner(ChestTemplate t, net.minecraft.world.item.Item item) {
        int rows = t.getRows();
        GooeyButton b = info(item, " ", List.of());
        for (int row = 1; row < rows - 1; row++)
            for (int col = 1; col < 8; col++) t.set(row * 9 + col, b);
    }

    private static GooeyButton info(net.minecraft.world.item.Item item, String title, List<String> lore) {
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
        return GooeyButton.builder().display(stack).onClick(a -> {}).build();
    }

    private static GooeyButton makeBtn(net.minecraft.world.item.Item item, String title,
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
}
