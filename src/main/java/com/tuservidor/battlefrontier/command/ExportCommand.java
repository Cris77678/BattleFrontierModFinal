package com.tuservidor.battlefrontier.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.export.ExportSession;
import com.tuservidor.battlefrontier.export.PartyExporter;
import com.tuservidor.battlefrontier.gui.ExportGui;
import com.tuservidor.battlefrontier.model.TrainerExport;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.util.ArrayList;

/**
 * Commands:
 *
 *   /exporttrainer <id>
 *       Quick export — exports your current party directly with default values.
 *       Requires op level 2.
 *
 *   /exporttrainer gui
 *       Opens the GUI to configure all fields before exporting.
 *       Requires op level 2.
 *
 *   /bfset id <value>       — set trainer ID for current GUI session
 *   /bfset name <value>     — set trainer name
 *   /bfset battle <value>   — set battle dialogue
 *   /bfset defeat <value>   — set defeat dialogue
 *   /bfset skin <value>     — set skin profile name
 *   /bfset cooldown <hours> — set cooldown
 */
public class ExportCommand {

    private static final PartyExporter EXPORTER = new PartyExporter();

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {

        // ── /exporttrainer ────────────────────────────────────────────────────
        var exportBase = Commands.literal("exporttrainer")
            .requires(src -> src.hasPermission(2));

        // /exporttrainer gui
        exportBase.then(Commands.literal("gui")
            .executes(ctx -> openGui(ctx.getSource())));

        // /exporttrainer <trainer_id>  — quick export with defaults
        exportBase.then(Commands.argument("trainer_id", StringArgumentType.word())
            .executes(ctx -> {
                String id = StringArgumentType.getString(ctx, "trainer_id");
                return quickExport(ctx.getSource(), id);
            }));

        // /exporttrainer alone → open GUI
        exportBase.executes(ctx -> openGui(ctx.getSource()));

        dispatcher.register(exportBase);

        // ── /bfset ────────────────────────────────────────────────────────────
        var bfset = Commands.literal("bfset")
            .requires(src -> src.hasPermission(2));

        bfset.then(Commands.literal("id")
            .then(Commands.argument("value", StringArgumentType.word())
                .executes(ctx -> {
                    String v = StringArgumentType.getString(ctx, "value");
                    return setField(ctx.getSource(), draft -> draft.setTrainerId(v.toLowerCase()),
                        "ID", v);
                })));

        bfset.then(Commands.literal("name")
            .then(Commands.argument("value", StringArgumentType.greedyString())
                .executes(ctx -> {
                    String v = StringArgumentType.getString(ctx, "value");
                    return setField(ctx.getSource(), draft -> draft.setTrainerName(v),
                        "Nombre", v);
                })));

        bfset.then(Commands.literal("battle")
            .then(Commands.argument("value", StringArgumentType.greedyString())
                .executes(ctx -> {
                    String v = StringArgumentType.getString(ctx, "value");
                    return setField(ctx.getSource(), draft -> draft.setBattleDialogue(v),
                        "Diálogo de batalla", v);
                })));

        bfset.then(Commands.literal("defeat")
            .then(Commands.argument("value", StringArgumentType.greedyString())
                .executes(ctx -> {
                    String v = StringArgumentType.getString(ctx, "value");
                    return setField(ctx.getSource(), draft -> draft.setDefeatDialogue(v),
                        "Diálogo de derrota", v);
                })));

        bfset.then(Commands.literal("skin")
            .then(Commands.argument("value", StringArgumentType.word())
                .executes(ctx -> {
                    String v = StringArgumentType.getString(ctx, "value");
                    return setField(ctx.getSource(), draft -> draft.setSkin(v),
                        "Skin", v);
                })));

        bfset.then(Commands.literal("cooldown")
            .then(Commands.argument("hours", DoubleArgumentType.doubleArg(0, 720))
                .executes(ctx -> {
                    double h = DoubleArgumentType.getDouble(ctx, "hours");
                    return setField(ctx.getSource(), draft -> draft.setCooldownHours(h),
                        "Cooldown", h + "h");
                })));

        dispatcher.register(bfset);
    }

    // ── Handlers ──────────────────────────────────────────────────────────────

    private static int openGui(CommandSourceStack src) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            TrainerExport draft = EXPORTER.buildFromParty(player);

            if (draft.getPokemonTeam().isEmpty()) {
                player.sendSystemMessage(Component.literal(
                    "§c[BattleFrontier] No tienes Pokémon en tu equipo."));
                return 0;
            }

            // Set defaults
            draft.setTrainerId("nuevo_entrenador");
            draft.setTrainerName(player.getName().getString());
            draft.setBattleDialogue("¡Prepárate para pelear!");
            draft.setDefeatDialogue("¡Increíble, me ganaste!");
            draft.setCooldownHours(12);
            draft.setRewards(new TrainerExport.RewardEntry(new ArrayList<>(), new ArrayList<>()));

            // Guardar también los Pokemon reales para los sprites de la GUI
            var party = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player);
            java.util.List<com.cobblemon.mod.common.pokemon.Pokemon> realPokemon = new ArrayList<>();
            for (var pk : party) { if (pk != null) realPokemon.add(pk); }

            ExportSession.start(player.getUUID(), draft, realPokemon);

            BattleFrontier.SERVER.execute(() ->
                new ExportGui(player, draft, EXPORTER).open());
            return 1;

        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[BattleFrontier] GUI open error", e);
            return 0;
        }
    }

    private static int quickExport(CommandSourceStack src, String trainerId) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            TrainerExport trainer = EXPORTER.buildFromParty(player);

            if (trainer.getPokemonTeam().isEmpty()) {
                player.sendSystemMessage(Component.literal(
                    "§c[BattleFrontier] No tienes Pokémon en tu equipo."));
                return 0;
            }

            trainer.setTrainerId(trainerId.toLowerCase());
            trainer.setTrainerName(player.getName().getString());
            trainer.setBattleDialogue("¡Prepárate para pelear!");
            trainer.setDefeatDialogue("¡Increíble, me ganaste!");
            trainer.setCooldownHours(12);
            trainer.setRewards(new TrainerExport.RewardEntry(new ArrayList<>(), new ArrayList<>()));

            var path = EXPORTER.writeTrainer(trainer);
            player.sendSystemMessage(Component.literal(
                "§a[BattleFrontier] §7Exportado como §e" + trainerId
                + " §7→ §e" + path));
            player.sendSystemMessage(Component.literal(
                "§7Usa §e/exporttrainer gui §7para configurar todos los campos."));
            player.sendSystemMessage(Component.literal(
                "§7Si CobblemonNPCs está instalado, usa §e/trainerconfig reload §7para aplicar."));
            return 1;

        } catch (IOException e) {
            BattleFrontier.LOGGER.error("[BattleFrontier] Quick export error", e);
            src.sendFailure(Component.literal("§c[BattleFrontier] Error: " + e.getMessage()));
            return 0;
        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[BattleFrontier] Quick export error", e);
            return 0;
        }
    }

    private static int setField(CommandSourceStack src,
                                  java.util.function.Consumer<TrainerExport> setter,
                                  String fieldName, String value) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            ExportSession session = ExportSession.get(player.getUUID());
            if (session == null) {
                player.sendSystemMessage(Component.literal(
                    "§c[BattleFrontier] No tienes una sesión activa. Usa §e/exporttrainer gui §cprimero."));
                return 0;
            }
            setter.accept(session.getDraft());
            player.sendSystemMessage(Component.literal(
                "§a[BattleFrontier] §7" + fieldName + " actualizado: §e" + value));

            // Refresh GUI — reusar sesión existente, no crear nuevo draft
            BattleFrontier.SERVER.execute(() ->
                new ExportGui(player, session.getDraft(), EXPORTER).open());
            return 1;
        } catch (Exception e) {
            return 0;
        }
    }
}
