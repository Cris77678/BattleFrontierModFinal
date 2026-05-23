package com.tuservidor.battlefrontier.model;

import java.util.List;

/**
 * Full trainer definition that maps 1:1 to CobblemonNPCs trainers.yml format.
 * Lombok-free: explicit getters/setters for GSON + PartyExporter compatibility.
 */
public class TrainerExport {

    private String trainerId;
    private String trainerName;
    private String battleDialogue;
    private String defeatDialogue;
    private double cooldownHours;
    private String skin;
    private List<PokemonEntry> pokemonTeam;
    private RewardEntry rewards;

    public String getTrainerId()        { return trainerId; }
    public void   setTrainerId(String v){ this.trainerId = v; }
    public String getTrainerName()        { return trainerName; }
    public void   setTrainerName(String v){ this.trainerName = v; }
    public String getBattleDialogue()        { return battleDialogue; }
    public void   setBattleDialogue(String v){ this.battleDialogue = v; }
    public String getDefeatDialogue()        { return defeatDialogue; }
    public void   setDefeatDialogue(String v){ this.defeatDialogue = v; }
    public double getCooldownHours()        { return cooldownHours; }
    public void   setCooldownHours(double v){ this.cooldownHours = v; }
    public String getSkin()        { return skin; }
    public void   setSkin(String v){ this.skin = v; }
    public List<PokemonEntry> getPokemonTeam()          { return pokemonTeam; }
    public void               setPokemonTeam(List<PokemonEntry> v){ this.pokemonTeam = v; }
    public RewardEntry getRewards()          { return rewards; }
    public void        setRewards(RewardEntry v){ this.rewards = v; }

    // ── PokemonEntry ──────────────────────────────────────────────────────────

    public static class PokemonEntry {
        private String species;
        private int    level;
        private String nature;
        private String ability;
        private String heldItem;
        private Ivs    ivs;
        private Evs    evs;
        private List<String> moves;

        public PokemonEntry() {}
        public PokemonEntry(String species, int level, String nature, String ability,
                            String heldItem, Ivs ivs, Evs evs, List<String> moves) {
            this.species  = species; this.level    = level;
            this.nature   = nature;  this.ability  = ability;
            this.heldItem = heldItem; this.ivs     = ivs;
            this.evs      = evs;     this.moves    = moves;
        }

        public String getSpecies()  { return species; }
        public int    getLevel()    { return level; }
        public String getNature()   { return nature; }
        public String getAbility()  { return ability; }
        public String getHeldItem() { return heldItem; }
        public Ivs    getIvs()      { return ivs; }
        public Evs    getEvs()      { return evs; }
        public List<String> getMoves() { return moves; }
    }

    // ── Ivs ───────────────────────────────────────────────────────────────────

    public static class Ivs {
        private int hp, atk, def, spa, spd, spe;

        public Ivs() {}
        public Ivs(int hp, int atk, int def, int spa, int spd, int spe) {
            this.hp=hp; this.atk=atk; this.def=def;
            this.spa=spa; this.spd=spd; this.spe=spe;
        }

        public int getHp()  { return hp; }
        public int getAtk() { return atk; }
        public int getDef() { return def; }
        public int getSpa() { return spa; }
        public int getSpd() { return spd; }
        public int getSpe() { return spe; }
    }

    // ── Evs ───────────────────────────────────────────────────────────────────

    public static class Evs {
        private int hp, atk, def, spa, spd, spe;

        public Evs() {}
        public Evs(int hp, int atk, int def, int spa, int spd, int spe) {
            this.hp=hp; this.atk=atk; this.def=def;
            this.spa=spa; this.spd=spd; this.spe=spe;
        }

        public int getHp()  { return hp; }
        public int getAtk() { return atk; }
        public int getDef() { return def; }
        public int getSpa() { return spa; }
        public int getSpd() { return spd; }
        public int getSpe() { return spe; }
    }

    // ── RewardEntry ───────────────────────────────────────────────────────────

    public static class RewardEntry {
        private List<ItemReward> items;
        private List<String>     commands;

        public RewardEntry() {}
        public RewardEntry(List<ItemReward> items, List<String> commands) {
            this.items = items; this.commands = commands;
        }

        public List<ItemReward> getItems()    { return items; }
        public List<String>     getCommands() { return commands; }

        public static class ItemReward {
            private String item;
            private int    count;

            public ItemReward() {}
            public ItemReward(String item, int count) { this.item=item; this.count=count; }

            public String getItem()  { return item; }
            public int    getCount() { return count; }
        }
    }
}
