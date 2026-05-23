package com.tuservidor.battlefrontier.gui;

import ca.landonjw.gooeylibs2.api.UIManager;
import ca.landonjw.gooeylibs2.api.button.GooeyButton;
import ca.landonjw.gooeylibs2.api.page.GooeyPage;
import ca.landonjw.gooeylibs2.api.template.types.ChestTemplate;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.round.FrontierSession;
import com.tuservidor.battlefrontier.round.TeamManager;
import com.google.gson.JsonObject;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

public class ReplacePickGui {

    public static final ConcurrentHashMap<UUID, Map<Integer, Runnable>> CLICK_MAPS = new ConcurrentHashMap<>();

    private final ServerPlayer player;
    private final FrontierSession session;

    public ReplacePickGui(ServerPlayer player, FrontierSession session) {
        this.player  = player;
        this.session = session;
    }

    public void open() {
        List<Pokemon> rental = new ArrayList<>(session.getRentalTeam());
        Pokemon stolen = session.getPendingSteal();

        BattleFrontier.runAsync(() -> {
            ChestTemplate template = ChestTemplate.builder(4).build();

            // Filler
            GooeyButton filler = fillerBtn();
            for (int i = 0; i < 36; i++) template.set(i, filler);

            // Slot 13 — preview del Pokémon robado con sprite real
            if (stolen != null) {
                ItemStack sprite = PokemonItem.from(stolen);
                sprite.set(DataComponents.CUSTOM_NAME,
                    Component.literal("§d§l→ " + com.tuservidor.battlefrontier.util.PokemonLore.capitalize(stolen.getSpecies().getName()))
                        .withStyle(s -> s.withItalic(false)));
                com.tuservidor.battlefrontier.util.PokemonLore.applyTo(sprite, stolen, "§eElige cuál Pokémon reemplazar");
                template.set(13, GooeyButton.builder().display(sprite).onClick(a -> {}).build());
            }

            // Slots 19, 22, 25 — equipo rental con lore completo en español
            int[] rentalSlots = {19, 22, 25};
            for (int i = 0; i < Math.min(rental.size(), 3); i++) {
                final int idx = i;
                final Pokemon p = rental.get(i);
                ItemStack sprite = PokemonItem.from(p);
                sprite.set(DataComponents.CUSTOM_NAME,
                    Component.literal("§e" + com.tuservidor.battlefrontier.util.PokemonLore.capitalize(p.getSpecies().getName()))
                        .withStyle(s -> s.withItalic(false)));
                com.tuservidor.battlefrontier.util.PokemonLore.applyTo(sprite, p, "§cClick para reemplazar");
                template.set(rentalSlots[i], GooeyButton.builder()
                    .display(sprite)
                    .onClick(a -> BattleFrontier.SERVER.execute(() -> doReplace(idx)))
                    .build());
            }

            // Slot 22 — no reemplazar
            template.set(31, GooeyButton.builder()
                .display(StealPickGui.namedItem(Items.ARROW,
                    "§7No reemplazar — conservar equipo",
                    List.of("§8Continúa sin cambiar tu equipo")))
                .onClick(a -> BattleFrontier.SERVER.execute(() -> {
                    StealPickGui.cancelTimeout(player.getUUID());
                    session.setPendingSteal(null);
                    session.setState(FrontierSession.State.ROUND_ACTIVE);
                    UIManager.closeUI(player);
                    com.tuservidor.battlefrontier.round.FrontierManager.spawnNextRound(player, session);
                }))
                .build());

            GooeyPage page = GooeyPage.builder()
                .template(template)
                .title(Component.literal("§6§lElige qué Pokémon reemplazar"))
                .build();

            BattleFrontier.SERVER.execute(() -> UIManager.openUIForcefully(player, page));
        });

        // Timeout
        StealPickGui.cancelTimeout(player.getUUID());
        ScheduledFuture<?> future = StealPickGui.SCHEDULER.schedule(() ->
            BattleFrontier.SERVER.execute(() -> {
                FrontierSession s = FrontierSession.get(player.getUUID());
                if (s != null && s.getState() == FrontierSession.State.CHOOSING_REPLACE) {
                    player.sendSystemMessage(Component.literal("§7[Frente] Tiempo agotado — conservando equipo."));
                    UIManager.closeUI(player);
                    s.setPendingSteal(null);
                    s.setState(FrontierSession.State.ROUND_ACTIVE);
                    com.tuservidor.battlefrontier.round.FrontierManager.spawnNextRound(player, s);
                }
            }), StealPickGui.TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
        StealPickGui.TIMEOUTS.put(player.getUUID(), future);
    }

    private void doReplace(int slotIndex) {
        StealPickGui.cancelTimeout(player.getUUID());
        Pokemon stolen = session.getPendingSteal();
        if (stolen == null) return;

        // BUGFIX: Limpiar datos de mega-revert del NPC en el Pokémon robado.
        // Si el NPC mega-evolucionó, "battle_end_revert" e "is_mega" quedan en
        // el PersistentData. Sin esta limpieza, el Pokémon revierte su forma
        // automáticamente al final de la próxima batalla del jugador.
        stolen.getPersistentData().remove("battle_end_revert");
        stolen.getPersistentData().remove("is_mega");
        stolen.getPersistentData().remove("form_changing");
        try {
            com.github.yajatkaul.mega_showdown.utils.AspectUtils
                .revertPokemonsIfRequired(stolen, false);
        } catch (NoClassDefFoundError | Exception ignored) {}

        // Al robar el Pokémon del NPC, garantizar IVs perfectos conservando sus EVs.
        // Usamos el spec string con min_ivs=31_6 si Cobblemon lo acepta en setProperties,
        // pero como el Pokémon ya existe usamos applyStatsViaJson solo para IVs
        // y applyEvsOnly para conservar los EVs que tenia del YAML del entrenador.
        try {
            // Leer EVs actuales del Pokémon robado para preservarlos
            var registryAccess = com.tuservidor.battlefrontier.BattleFrontier.SERVER.registryAccess();
            com.google.gson.JsonObject tempJson = new com.google.gson.JsonObject();
            stolen.saveToJSON(registryAccess, tempJson);

            // Extraer EVs actuales
            java.util.Map<String, Integer> currentEvs = new java.util.LinkedHashMap<>();
            if (tempJson.has("evs") && tempJson.get("evs").isJsonObject()) {
                for (var e : tempJson.getAsJsonObject("evs").entrySet()) {
                    currentEvs.put(e.getKey(), e.getValue().getAsInt());
                }
            }

            // Aplicar IVs perfectos + conservar EVs del NPC
            TeamManager.applyStatsViaJson(stolen, null, currentEvs.isEmpty() ? null : currentEvs);
        } catch (Exception ignored) {}

        TeamManager.replaceRentalPokemon(player, session, slotIndex, stolen);
        session.setPendingSteal(null);
        session.setState(FrontierSession.State.ROUND_ACTIVE);
        UIManager.closeUI(player);
        player.sendSystemMessage(Component.literal(
            "§a[Frente] §7¡" + StealPickGui.capitalize(stolen.getSpecies().getName()) + " se unió a tu equipo!"));

        // Marcar el Pokemon robado con NBT para identificarlo aunque salga de la sesion
        stolen.getPersistentData().putBoolean("bf_rental", true);

        // Marcar como NO tradeable permanentemente — los Pokemon del Frente
        // nunca pueden ser intercambiados, independientemente de la sesion
        stolen.setTradeable(false);

        // Aplicar aura AZUL a todo el equipo rental (incluye el recién robado)
        applyGlowToRentalTeam();

        com.tuservidor.battlefrontier.round.FrontierManager.spawnNextRound(player, session);
    }

    /**
     * Aplica aura AZUL a todos los PokemonEntity del equipo rental actual del jugador.
     * Se llama tras robar/reemplazar un Pokémon para que el aura se vea de inmediato.
     */
    private void applyGlowToRentalTeam() {
        try {
            var party = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player);
            party.forEach(pokemon -> {
                if (pokemon == null) return;
                if (!pokemon.getPersistentData().getBoolean("bf_rental")) return;
                var entity = pokemon.getEntity();
                if (entity == null) return;
                // Buscar el nivel real de la entidad (puede diferir del nivel del jugador)
                net.minecraft.server.level.ServerLevel entityLevel = null;
                for (var lvl : com.tuservidor.battlefrontier.BattleFrontier.SERVER.getAllLevels()) {
                    if (lvl.getEntity(entity.getUUID()) != null) { entityLevel = lvl; break; }
                }
                com.tuservidor.battlefrontier.glow.FrontierGlow.applyStolenGlow(
                    entity, entityLevel != null ? entityLevel : player.serverLevel());
            });
        } catch (Exception e) {
            BattleFrontier.LOGGER.warn("[Frontier] Could not apply rental glow after replace: {}", e.getMessage());
        }
    }

    private GooeyButton fillerBtn() {
        ItemStack s = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(" ").withStyle(st -> st.withItalic(false)));
        return GooeyButton.builder().display(s).onClick(a -> {}).build();
    }
}
