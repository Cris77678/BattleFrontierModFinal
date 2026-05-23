package com.tuservidor.battlefrontier.gui;

import ca.landonjw.gooeylibs2.api.UIManager;
import ca.landonjw.gooeylibs2.api.button.GooeyButton;
import ca.landonjw.gooeylibs2.api.page.GooeyPage;
import ca.landonjw.gooeylibs2.api.template.types.ChestTemplate;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.config.FrontierConfig;
import com.tuservidor.battlefrontier.round.FrontierSession;
import com.tuservidor.battlefrontier.round.TeamManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GUI de selección de equipo inicial — usa GooeyLibs2.
 * Layout 6 filas: cada equipo ocupa una columna con sus 3 Pokémon.
 */
public class StarterPickGui {

    public static final ConcurrentHashMap<UUID, Map<Integer, Runnable>> CLICK_MAPS = new ConcurrentHashMap<>();

    private final ServerPlayer player;
    private final FrontierSession session;

    public StarterPickGui(ServerPlayer player, FrontierSession session) {
        this.player  = player;
        this.session = session;
    }

    public void open() {
        List<FrontierConfig.StarterTeam> teams = FrontierConfig.get().getStarterTeams();

        BattleFrontier.runAsync(() -> {
            ChestTemplate template = ChestTemplate.builder(6).build();

            // Filler
            GooeyButton filler = fillerBtn(Items.GRAY_STAINED_GLASS_PANE);
            for (int i = 0; i < 54; i++) template.set(i, filler);

            // Título en fila 0 centro
            template.set(4, fillerBtn(Items.NETHER_STAR,
                "§6§lFrente de Batalla",
                List.of("§7Elige tu equipo para comenzar", "§8Nivel 100 · 3 Pokémon")));

            // Separadores morados verticales entre equipos
            GooeyButton purple = fillerBtn(Items.PURPLE_STAINED_GLASS_PANE);

            // Distribuir equipos: hasta 3 equipos en columnas 1, 4, 7
            int[] teamCols = {1, 4, 7};
            for (int t = 0; t < Math.min(teams.size(), 3); t++) {
                FrontierConfig.StarterTeam team = teams.get(t);
                int col = teamCols[t];
                final int teamIdx = t;

                // Título del equipo en fila 1 (slot = 9 + col)
                List<String> teamLore = new ArrayList<>();
                teamLore.add("§7Haz click en cualquier");
                teamLore.add("§7Pokémon para elegir este equipo");
                template.set(9 + col, makeBtn(
                    Items.GRASS_BLOCK, "§6§l" + team.getName(), teamLore, () -> {}));

                // Construir Pokémon reales para mostrar todos los datos
                List<FrontierConfig.StarterPokemon> pokes = team.getPokemon();
                int[] pokeRows = {18, 27, 36};
                for (int p = 0; p < Math.min(pokes.size(), 3); p++) {
                    FrontierConfig.StarterPokemon pokeCfg = pokes.get(p);
                    String speciesName = pokeCfg.getSpecies().contains(":")
                        ? pokeCfg.getSpecies().split(":")[1] : pokeCfg.getSpecies();

                    // Construir el Pokémon real para obtener naturaleza/habilidad
                    com.cobblemon.mod.common.pokemon.Pokemon builtPoke =
                        com.tuservidor.battlefrontier.round.TeamManager.buildRentalPokemon(pokeCfg);

                    // Usar sprite real y PokemonLore completo en español
                    ItemStack pokeItem;
                    if (builtPoke != null) {
                        pokeItem = com.cobblemon.mod.common.item.PokemonItem.from(builtPoke);
                        pokeItem.set(DataComponents.CUSTOM_NAME,
                            Component.literal("§e§l" + com.tuservidor.battlefrontier.util.PokemonLore.capitalize(speciesName))
                                .withStyle(s -> s.withItalic(false)));
                        com.tuservidor.battlefrontier.util.PokemonLore.applyTo(pokeItem, builtPoke,
                            "§aClick para elegir §6§l" + team.getName());
                    } else {
                        pokeItem = new ItemStack(Items.EGG);
                        pokeItem.set(DataComponents.CUSTOM_NAME,
                            Component.literal("§e§l" + com.tuservidor.battlefrontier.util.PokemonLore.capitalize(speciesName))
                                .withStyle(s -> s.withItalic(false)));
                    }

                    template.set(pokeRows[p] + col, GooeyButton.builder()
                        .display(pokeItem)
                        .onClick(a -> BattleFrontier.SERVER.execute(() -> pickTeam(team)))
                        .build());
                }

                // Botón confirmar en fila 5
                template.set(45 + col, makeBtn(
                    Items.LIME_CONCRETE,
                    "§a§l✔ " + team.getName(),
                    List.of("§7Jugar con este equipo"),
                    () -> BattleFrontier.SERVER.execute(() -> pickTeam(team))));
            }

            // Separadores
            for (int row = 1; row <= 5; row++) {
                template.set(row * 9 + 3, purple);
                template.set(row * 9 + 6, purple);
            }

            // Cancelar slot 49 (fila 5 centro)
            template.set(49, makeBtn(Items.BARRIER, "§c§lCancelar",
                List.of("§7Salir sin elegir equipo"),
                () -> BattleFrontier.SERVER.execute(() -> {
                    CLICK_MAPS.remove(player.getUUID());
                    UIManager.closeUI(player);
                    // BUGFIX: Eliminar sesión y arena ANTES de restaurar el inventario.
                    // El tick watcher deja de dar el exit item en cuanto la sesión se elimina.
                    com.tuservidor.battlefrontier.arena.FrontierArenaManager.releaseArena(player.getUUID());
                    FrontierSession.remove(player.getUUID());
                    com.tuservidor.battlefrontier.round.InventoryBackup.restore(player);
                    player.sendSystemMessage(Component.literal(
                        FrontierConfig.get().format(FrontierConfig.get().getMsgAborted())));
                })));

            GooeyPage page = GooeyPage.builder()
                .template(template)
                .title(Component.literal("§6§lFrente de Batalla — Elige tu equipo"))
                .build();

            BattleFrontier.SERVER.execute(() -> UIManager.openUIForcefully(player, page));
        });
    }

    private void pickTeam(FrontierConfig.StarterTeam team) {
        List<com.cobblemon.mod.common.pokemon.Pokemon> rental = TeamManager.buildRentalTeam(team);
        if (rental.isEmpty()) {
            player.sendSystemMessage(Component.literal(
                "§c[BattleFrontier] Error al construir el equipo. Revisa la config."));
            return;
        }
        List<com.cobblemon.mod.common.pokemon.Pokemon> saved =
            TeamManager.saveAndAssignRental(player, rental);
        session.setSavedParty(saved);
        session.setRentalTeam(rental);
        session.setState(FrontierSession.State.ROUND_ACTIVE);
        CLICK_MAPS.remove(player.getUUID());
        UIManager.closeUI(player);
        player.sendSystemMessage(Component.literal(
            FrontierConfig.get().format(FrontierConfig.get().getMsgStart())));
        BattleFrontier.SERVER.execute(() ->
            com.tuservidor.battlefrontier.round.FrontierManager.spawnNextRound(player, session));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private GooeyButton fillerBtn(net.minecraft.world.item.Item item) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(" ").withStyle(st -> st.withItalic(false)));
        return GooeyButton.builder().display(s).onClick(a -> {}).build();
    }

    private GooeyButton fillerBtn(net.minecraft.world.item.Item item, String name, List<String> lore) {
        return makeBtn(item, name, lore, () -> {});
    }

    private GooeyButton makeBtn(net.minecraft.world.item.Item item, String name,
                                 List<String> lore, Runnable onClick) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(st -> st.withItalic(false)));
        if (!lore.isEmpty()) {
            s.set(DataComponents.LORE, new ItemLore(
                lore.stream().map(l -> (Component) Component.literal(l)
                    .withStyle(st -> st.withItalic(false))).toList()));
        }
        return GooeyButton.builder()
            .display(s)
            .onClick(a -> onClick.run())
            .build();
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
