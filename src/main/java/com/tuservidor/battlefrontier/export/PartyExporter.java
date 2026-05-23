package com.tuservidor.battlefrontier.export;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.moves.MoveSet;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.EVs;
import com.cobblemon.mod.common.pokemon.IVs;
import com.tuservidor.battlefrontier.BattleFrontier;
import com.tuservidor.battlefrontier.model.TrainerExport;
import net.minecraft.server.level.ServerPlayer;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

public class PartyExporter {

    private static final Path OUTPUT_DIR = Path.of("config/battlefrontier/trainers");
    private static final Path NPC_TRAINERS_YML = Path.of("config/cobblemonnpcs/trainers.yml");

    private final Yaml yaml;

    public PartyExporter() {
        LoaderOptions loaderOpts = new LoaderOptions();
        loaderOpts.setAllowDuplicateKeys(false);
        DumperOptions dumperOpts = new DumperOptions();
        dumperOpts.setPrettyFlow(true);
        dumperOpts.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        dumperOpts.setIndent(4);
        dumperOpts.setIndicatorIndent(2);
        Representer representer = new Representer(dumperOpts);
        this.yaml = new Yaml(new SafeConstructor(loaderOpts), representer, dumperOpts, loaderOpts);
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Build a TrainerExport from the player's current party.
     * Does NOT write anything to disk — used by the GUI flow.
     */
    public TrainerExport buildFromParty(ServerPlayer player) {
        var party = Cobblemon.INSTANCE.getStorage().getParty(player);
        List<TrainerExport.PokemonEntry> team = new ArrayList<>();

        for (Pokemon pokemon : party) {
            if (pokemon == null) continue;
            team.add(buildEntry(pokemon));
        }

        TrainerExport export = new TrainerExport();
        export.setPokemonTeam(team);
        return export;
    }

    /**
     * Write a completed TrainerExport to:
     *   1. config/battlefrontier/trainers/<trainerId>.yml  (standalone backup)
     *   2. Appended into config/cobblemonnpcs/trainers.yml (if it exists)
     *
     * @return path of the standalone file written
     */
    public Path writeTrainer(TrainerExport trainer) throws IOException {
        Files.createDirectories(OUTPUT_DIR);

        // 1. Write standalone file
        Path standalone = OUTPUT_DIR.resolve(trainer.getTrainerId() + ".yml");
        Map<String, Object> singleMap = new LinkedHashMap<>();
        singleMap.put("trainers", List.of(toConfigMap(trainer)));
        try (Writer w = Files.newBufferedWriter(standalone)) {
            yaml.dump(singleMap, w);
        }

        // 2. Merge into CobblemonNPCs trainers.yml if it exists
        if (Files.exists(NPC_TRAINERS_YML)) {
            mergeIntoNpcYml(trainer);
        }

        BattleFrontier.LOGGER.info("[BattleFrontier] Exported trainer '{}' to {}",
            trainer.getTrainerId(), standalone);
        return standalone;
    }

    // ── YAML helpers ──────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private void mergeIntoNpcYml(TrainerExport trainer) throws IOException {
        Object root;
        try (Reader r = Files.newBufferedReader(NPC_TRAINERS_YML)) {
            root = yaml.load(r);
        }

        List<Map<String, Object>> trainerList;
        if (root instanceof Map<?, ?> mapRoot && mapRoot.get("trainers") instanceof List<?> list) {
            trainerList = (List<Map<String, Object>>) list;
        } else {
            trainerList = new ArrayList<>();
        }

        // Remove existing entry with same ID
        trainerList.removeIf(m -> trainer.getTrainerId().equals(m.get("trainer_id")));
        trainerList.add(toConfigMap(trainer));

        Map<String, Object> newRoot = new LinkedHashMap<>();
        newRoot.put("trainers", trainerList);
        try (Writer w = Files.newBufferedWriter(NPC_TRAINERS_YML)) {
            yaml.dump(newRoot, w);
        }
        BattleFrontier.LOGGER.info("[BattleFrontier] Merged trainer '{}' into CobblemonNPCs trainers.yml",
            trainer.getTrainerId());
    }

    private Map<String, Object> toConfigMap(TrainerExport t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("trainer_id",       t.getTrainerId());
        m.put("trainer_name",     t.getTrainerName());
        m.put("battle_dialogue",  t.getBattleDialogue());
        m.put("defeat_dialogue",  t.getDefeatDialogue());
        m.put("cooldown_hours",   t.getCooldownHours());
        if (t.getSkin() != null && !t.getSkin().isBlank()) {
            m.put("skin", t.getSkin());
        }
        m.put("pokemon_team", t.getPokemonTeam().stream()
            .map(this::entryToMap)
            .collect(Collectors.toList()));
        if (t.getRewards() != null) {
            Map<String, Object> rewardMap = rewardToMap(t.getRewards());
            if (!rewardMap.isEmpty()) m.put("rewards", rewardMap);
        }
        return m;
    }

    private Map<String, Object> entryToMap(TrainerExport.PokemonEntry e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("species", e.getSpecies());
        m.put("level",   e.getLevel());
        if (e.getNature()   != null) m.put("nature",    e.getNature());
        if (e.getAbility()  != null) m.put("ability",   e.getAbility());
        if (e.getHeldItem() != null) m.put("held_item", e.getHeldItem());
        if (e.getMoves()    != null && !e.getMoves().isEmpty()) m.put("moves", e.getMoves());
        if (e.getIvs() != null) m.put("ivs", ivsToMap(e.getIvs()));
        if (e.getEvs() != null) m.put("evs", evsToMap(e.getEvs()));
        return m;
    }

    private Map<String, Object> ivsToMap(TrainerExport.Ivs iv) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hp",  iv.getHp());  m.put("atk", iv.getAtk());
        m.put("def", iv.getDef()); m.put("spa", iv.getSpa());
        m.put("spd", iv.getSpd()); m.put("spe", iv.getSpe());
        return m;
    }

    private Map<String, Object> evsToMap(TrainerExport.Evs ev) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hp",  ev.getHp());  m.put("atk", ev.getAtk());
        m.put("def", ev.getDef()); m.put("spa", ev.getSpa());
        m.put("spd", ev.getSpd()); m.put("spe", ev.getSpe());
        return m;
    }

    private Map<String, Object> rewardToMap(TrainerExport.RewardEntry r) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (r.getItems() != null && !r.getItems().isEmpty()) {
            m.put("items", r.getItems().stream().map(i -> {
                Map<String, Object> im = new LinkedHashMap<>();
                im.put("item",  i.getItem());
                im.put("count", i.getCount());
                return im;
            }).collect(Collectors.toList()));
        }
        if (r.getCommands() != null && !r.getCommands().isEmpty()) {
            m.put("commands", r.getCommands());
        }
        return m;
    }

    // ── Pokemon → Entry ───────────────────────────────────────────────────────

    private TrainerExport.PokemonEntry buildEntry(Pokemon p) {
        String species = "cobblemon:" + p.getSpecies().getName().toLowerCase();

        // Nature — use getName() in Cobblemon 1.7
        String nature = p.getNature().getName().getPath().toLowerCase();

        // Ability
        String ability = p.getAbility().getName();

        // Held item
        String heldItem = null;
        if (!p.heldItem().isEmpty()) {
            heldItem = p.heldItem().getItem().toString();
        }

        // Moves
        MoveSet moveSet = p.getMoveSet();
        List<String> moves = new ArrayList<>();
        moveSet.forEach(move -> {
            if (move != null) moves.add(move.getName());
        });

        // IVs — use get(Stat) in Cobblemon 1.7, default to 0 if null
        IVs ivData = p.getIvs();
        TrainerExport.Ivs ivs = new TrainerExport.Ivs(
            ivStat(ivData, com.cobblemon.mod.common.api.pokemon.stats.Stats.HP),
            ivStat(ivData, com.cobblemon.mod.common.api.pokemon.stats.Stats.ATTACK),
            ivStat(ivData, com.cobblemon.mod.common.api.pokemon.stats.Stats.DEFENCE),
            ivStat(ivData, com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_ATTACK),
            ivStat(ivData, com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_DEFENCE),
            ivStat(ivData, com.cobblemon.mod.common.api.pokemon.stats.Stats.SPEED)
        );

        // EVs
        EVs evData = p.getEvs();
        TrainerExport.Evs evs = new TrainerExport.Evs(
            evStat(evData, com.cobblemon.mod.common.api.pokemon.stats.Stats.HP),
            evStat(evData, com.cobblemon.mod.common.api.pokemon.stats.Stats.ATTACK),
            evStat(evData, com.cobblemon.mod.common.api.pokemon.stats.Stats.DEFENCE),
            evStat(evData, com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_ATTACK),
            evStat(evData, com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_DEFENCE),
            evStat(evData, com.cobblemon.mod.common.api.pokemon.stats.Stats.SPEED)
        );

        return new TrainerExport.PokemonEntry(
            species, p.getLevel(), nature, ability, heldItem, ivs, evs, moves);
    }

    private static int ivStat(IVs ivs, com.cobblemon.mod.common.api.pokemon.stats.Stat stat) {
        try { Integer v = ivs.get(stat); return v != null ? v : 0; } catch (Exception e) { return 0; }
    }

    private static int evStat(EVs evs, com.cobblemon.mod.common.api.pokemon.stats.Stat stat) {
        try { Integer v = evs.get(stat); return v != null ? v : 0; } catch (Exception e) { return 0; }
    }
}
