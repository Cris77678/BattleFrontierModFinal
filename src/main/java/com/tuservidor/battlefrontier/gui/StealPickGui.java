package com.tuservidor.battlefrontier.gui;

import ca.landonjw.gooeylibs2.api.UIManager;
import ca.landonjw.gooeylibs2.api.button.GooeyButton;
import ca.landonjw.gooeylibs2.api.page.GooeyPage;
import ca.landonjw.gooeylibs2.api.template.types.ChestTemplate;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.cobblemon.mod.common.item.PokemonItem;
import com.tuservidor.battlefrontier.round.FrontierSession;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class StealPickGui {

    public static final ConcurrentHashMap<UUID, Map<Integer, Runnable>> CLICK_MAPS = new ConcurrentHashMap<>();

    static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "BattleFrontier-timeout");
        t.setDaemon(true);
        return t;
    });
    static final ConcurrentHashMap<UUID, ScheduledFuture<?>> TIMEOUTS = new ConcurrentHashMap<>();
    static final int TIMEOUT_SECONDS = 60;

    private final ServerPlayer player;
    private final FrontierSession session;
    private final List<Pokemon> npcTeam;

    public StealPickGui(ServerPlayer player, FrontierSession session, List<Pokemon> npcTeam) {
        this.player  = player;
        this.session = session;
        this.npcTeam = new ArrayList<>(npcTeam);
    }

    public void open() {
        // npcTeam ya viene capturado desde FrontierManager antes del advanceRound()

        BattleFrontier.runAsync(() -> {
            ChestTemplate template = ChestTemplate.builder(4).build();

            // Filler
            GooeyButton filler = fillerBtn();
            for (int i = 0; i < 36; i++) template.set(i, filler);

            // Slot 4 — título
            template.set(13, plainBtn(Items.WRITTEN_BOOK,
                "§d§lEquipo del rival",
                List.of("§7Elige un Pokémon para robar", "§8o salta con la flecha de abajo")));

            // Slots 19, 22, 25 — Pokémon del NPC con sprite real
            int[] slots = {19, 22, 25};
            // Equipo rental actual para verificar límite de especiales
            java.util.List<Pokemon> currentRental = session.getRentalTeam();

            for (int i = 0; i < Math.min(npcTeam.size(), 3); i++) {
                final Pokemon pokemon = npcTeam.get(i);
                com.tuservidor.battlefrontier.util.LegendaryChecker.Category cat =
                    com.tuservidor.battlefrontier.util.LegendaryChecker.getCategory(pokemon);
                boolean isSpecial = cat != com.tuservidor.battlefrontier.util.LegendaryChecker.Category.NONE;
                boolean wouldViolate = com.tuservidor.battlefrontier.util.LegendaryChecker
                    .wouldViolateLimit(pokemon, currentRental);

                if (wouldViolate) {
                    String catName = com.tuservidor.battlefrontier.util.LegendaryChecker.getCategoryDisplayName(cat);
                    ItemStack sprite = PokemonItem.from(pokemon);
                    sprite.set(DataComponents.CUSTOM_NAME,
                        Component.literal("§8§l" + com.tuservidor.battlefrontier.util.PokemonLore.capitalize(pokemon.getSpecies().getName()) + " §c[BLOQUEADO]")
                            .withStyle(s -> s.withItalic(false)));
                    com.tuservidor.battlefrontier.util.PokemonLore.applyTo(sprite, pokemon,
                        "§c✖ " + catName + " bloqueado\n§8Ya llevas un Pokémon especial");
                    template.set(slots[i], GooeyButton.builder()
                        .display(sprite)
                        .onClick(a -> BattleFrontier.SERVER.execute(() ->
                            player.sendSystemMessage(Component.literal(
                                "§c[Frente] Ya llevas un Pokémon especial. Solo puedes llevar uno por equipo."))))
                        .build());
                } else {
                    String catLabel = isSpecial
                        ? "§d⭐ " + com.tuservidor.battlefrontier.util.LegendaryChecker.getCategoryDisplayName(cat) + "\n"
                        : "";
                    String extra = catLabel + "§aClick para robar";
                    ItemStack sprite = PokemonItem.from(pokemon);
                    sprite.set(DataComponents.CUSTOM_NAME,
                        Component.literal("§e§l" + com.tuservidor.battlefrontier.util.PokemonLore.capitalize(pokemon.getSpecies().getName()))
                            .withStyle(s -> s.withItalic(false)));
                    com.tuservidor.battlefrontier.util.PokemonLore.applyTo(sprite, pokemon, extra);
                    template.set(slots[i], GooeyButton.builder()
                        .display(sprite)
                        .onClick(a -> BattleFrontier.SERVER.execute(() -> stealPokemon(pokemon)))
                        .build());
                }
            }

            // Slot 22 — skip
            template.set(31, GooeyButton.builder()
                .display(namedItem(Items.ARROW, "§7Saltar — no robar ninguno",
                    List.of("§8Continúa sin robar")))
                .onClick(a -> BattleFrontier.SERVER.execute(() -> {
                    cancelTimeout(player.getUUID());
                    session.setPendingSteal(null);
                    session.setState(FrontierSession.State.ROUND_ACTIVE);
                    com.tuservidor.battlefrontier.round.FrontierManager.spawnNextRound(player, session);
                }))
                .build());

            GooeyPage page = GooeyPage.builder()
                .template(template)
                .title(Component.literal("§d§lElige un Pokémon del rival"))
                .build();

            // Abrir en el hilo del servidor igual que PokeBuilder
            BattleFrontier.SERVER.execute(() -> UIManager.openUIForcefully(player, page));
        });

        // Timeout
        cancelTimeout(player.getUUID());
        ScheduledFuture<?> future = SCHEDULER.schedule(() ->
            BattleFrontier.SERVER.execute(() -> {
                FrontierSession s = FrontierSession.get(player.getUUID());
                // BUGFIX 3: Verificar estado ANTES de actuar. Si el jugador ya cerró
                // el GUI manualmente, el estado ya no es CHOOSING_STEAL y spawnNextRound
                // ya fue llamado — el timeout no debe llamarlo de nuevo.
                if (s != null && s.getState() == FrontierSession.State.CHOOSING_STEAL) {
                    player.sendSystemMessage(Component.literal("§7[Frente] Tiempo agotado — continuando sin robar."));
                    UIManager.closeUI(player);
                    s.setPendingSteal(null);
                    s.setState(FrontierSession.State.ROUND_ACTIVE);
                    com.tuservidor.battlefrontier.round.FrontierManager.spawnNextRound(player, s);
                }
            }), TIMEOUT_SECONDS, TimeUnit.SECONDS);
        TIMEOUTS.put(player.getUUID(), future);
    }

    private void stealPokemon(Pokemon stolen) {
        cancelTimeout(player.getUUID());

        // Los Pokemon robados siempre vuelven a nivel 100 para el jugador.
        // El nivel 120 es solo para la batalla del NPC — al ser robados
        // se normalizan para no darle al jugador un Pokemon sobreleveleado.
        if (stolen.getLevel() > 100) {
            stolen.setLevel(100);
            BattleFrontier.LOGGER.info("[Frontier] Stolen pokemon {} level normalized to 100",
                stolen.getSpecies().getName());
        }

        session.setPendingSteal(stolen);
        session.setState(FrontierSession.State.CHOOSING_REPLACE);
        new ReplacePickGui(player, session).open();
    }

    public static void cancelTimeout(UUID uuid) {
        ScheduledFuture<?> f = TIMEOUTS.remove(uuid);
        if (f != null) f.cancel(false);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private GooeyButton fillerBtn() {
        ItemStack s = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(" ").withStyle(st -> st.withItalic(false)));
        return GooeyButton.builder().display(s).onClick(a -> {}).build();
    }

    private GooeyButton plainBtn(net.minecraft.world.item.Item item, String name, List<String> lore) {
        return GooeyButton.builder().display(namedItem(item, name, lore)).onClick(a -> {}).build();
    }

    static ItemStack namedItem(net.minecraft.world.item.Item item, String name, List<String> lore) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(st -> st.withItalic(false)));
        if (lore != null && !lore.isEmpty()) {
            s.set(DataComponents.LORE, new ItemLore(
                lore.stream().map(l -> (Component) Component.literal(l)
                    .withStyle(st -> st.withItalic(false))).toList()));
        }
        return s;
    }

    static ItemStack make(net.minecraft.world.item.Item item, String name, List<String> lore) {
        return namedItem(item, name, lore);
    }

    static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }
}
