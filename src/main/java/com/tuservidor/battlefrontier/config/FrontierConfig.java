package com.tuservidor.battlefrontier.config;

import com.google.gson.GsonBuilder;
import com.tuservidor.battlefrontier.BattleFrontier;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.LinkedHashMap;

/**
 * Configuración del Frente de Batalla — frontier.json
 *
 * BUGFIX v25:
 *  - StarterPokemon ahora incluye "ivs" y "evs" correctamente en el JSON.
 *  - Constructor sin evs/ivs inicializa mapas vacíos (nunca null).
 *  - reload() repara configs antiguas sin evs/ivs.
 *  - Los equipos de ejemplo muestran el formato de evs correcto.
 */
public class FrontierConfig {

    private static final String PATH = "config/battlefrontier/frontier.json";

    private int totalRounds = 7;

    private List<StarterTeam> starterTeams = List.of(
        new StarterTeam("Equipo Fuego", List.of(
            new StarterPokemon("cobblemon:charizard", 100,
                List.of("flamethrower","air_slash","dragon_claw","fire_spin"),
                new LinkedHashMap<>(Map.of("special-attack",252,"speed",252,"hp",4)),
                new LinkedHashMap<>()),
            new StarterPokemon("cobblemon:arcanine",  100,
                List.of("flare_blitz","extreme_speed","crunch","wild_charge"),
                new LinkedHashMap<>(Map.of("attack",252,"speed",252,"hp",4)),
                new LinkedHashMap<>()),
            new StarterPokemon("cobblemon:magmortar", 100,
                List.of("fire_blast","thunderbolt","focus_blast","psychic"),
                new LinkedHashMap<>(Map.of("special-attack",252,"speed",252,"hp",4)),
                new LinkedHashMap<>())
        )),
        new StarterTeam("Equipo Agua", List.of(
            new StarterPokemon("cobblemon:blastoise", 100,
                List.of("surf","ice_beam","flash_cannon","rapid_spin"),
                new LinkedHashMap<>(Map.of("special-attack",252,"speed",252,"hp",4)),
                new LinkedHashMap<>()),
            new StarterPokemon("cobblemon:vaporeon",  100,
                List.of("scald","ice_beam","shadow_ball","wish"),
                new LinkedHashMap<>(Map.of("hp",252,"defence",128,"special-defence",128)),
                new LinkedHashMap<>()),
            new StarterPokemon("cobblemon:starmie",   100,
                List.of("surf","psychic","thunderbolt","ice_beam"),
                new LinkedHashMap<>(Map.of("special-attack",252,"speed",252,"hp",4)),
                new LinkedHashMap<>())
        )),
        new StarterTeam("Equipo Planta", List.of(
            new StarterPokemon("cobblemon:venusaur",  100,
                List.of("sludge_bomb","giga_drain","synthesis","earthquake"),
                new LinkedHashMap<>(Map.of("special-attack",252,"speed",128,"hp",128)),
                new LinkedHashMap<>()),
            new StarterPokemon("cobblemon:leafeon",   100,
                List.of("leaf_blade","x_scissor","synthesis","quick_attack"),
                new LinkedHashMap<>(Map.of("attack",252,"speed",252,"hp",4)),
                new LinkedHashMap<>()),
            new StarterPokemon("cobblemon:roserade",  100,
                List.of("sludge_bomb","giga_drain","shadow_ball","spikes"),
                new LinkedHashMap<>(Map.of("special-attack",252,"speed",252,"hp",4)),
                new LinkedHashMap<>())
        ))
    );

    private List<String> trainerPool = List.of();

    private Map<String, String> npcMegaStones = new LinkedHashMap<>(Map.of(
        "mega_showdown:charizardite_x",  "mega_evolution=mega-x",
        "mega_showdown:charizardite_y",  "mega_evolution=mega-y",
        "mega_showdown:blazikenite",     "mega_evolution=mega",
        "mega_showdown:garchompite",     "mega_evolution=mega",
        "mega_showdown:gengarite",       "mega_evolution=mega",
        "mega_showdown:lucarionite",     "mega_evolution=mega",
        "mega_showdown:absolite",        "mega_evolution=mega",
        "mega_showdown:alakazite",       "mega_evolution=mega"
    ));

    private int roundForScaledLevel        = 8;
    private int levelScaled                = 120;
    private int maxLegendariesInRentalTeam = 2;
    private FrontierZone zone              = null;
    private int cooldownDaysAfterCompletion = 3;

    private List<String> completionCommands = List.of(
        "give {player} minecraft:diamond 5",
        "give {player} minecraft:emerald 3"
    );

    private String prefix        = "&7[&6Frente de Batalla&7] ";
    private String msgStart      = "%prefix% &a¡Frente de Batalla iniciado! Elige tu equipo.";
    private String msgRoundStart = "%prefix% &eRonda &6%round%&e/&6%total%&e — Rival: &e%trainer%&7.";
    private String msgRoundWin   = "%prefix% &a¡Ronda &6%round% &asuperada! Elige un Pokémon del rival.";
    private String msgRoundLoss  = "%prefix% &c¡Perdiste en ronda &6%round%&c! Racha eliminada.";
    private String msgCompleted  = "%prefix% &6&l¡%player% completó el Frente en %total% rondas!";
    private String msgCooldown   = "%prefix% &cYa completaste el frente. Vuelve en &e%days% día(s)&c.";
    private String msgAlreadyIn  = "%prefix% &cYa tienes una sesión activa.";
    private String msgNotIn      = "%prefix% &cNo estás en el Frente de Batalla.";
    private String msgAborted    = "%prefix% &7Sesión cancelada. Tu equipo fue restaurado.";
    private String msgNoTrainers = "%prefix% &cNo hay entrenadores en el pool. Revisa frontier.json.";

    // ── Getters / Setters ─────────────────────────────────────────────────────
    public int getTotalRounds()                        { return totalRounds; }
    public void setTotalRounds(int v)                  { this.totalRounds = v; }
    public List<StarterTeam> getStarterTeams()         { return starterTeams; }
    public void setStarterTeams(List<StarterTeam> v)   { this.starterTeams = v; }
    public List<String> getTrainerPool()               { return trainerPool; }
    public void setTrainerPool(List<String> v)         { this.trainerPool = v; }
    public Map<String, String> getNpcMegaStones()      { return npcMegaStones; }
    public void setNpcMegaStones(Map<String,String> v) { this.npcMegaStones = v; }
    public int getRoundForScaledLevel()                { return roundForScaledLevel; }
    public void setRoundForScaledLevel(int v)          { this.roundForScaledLevel = v; }
    public int getLevelScaled()                        { return levelScaled; }
    public void setLevelScaled(int v)                  { this.levelScaled = v; }
    public int getMaxLegendariesInRentalTeam()         { return maxLegendariesInRentalTeam; }
    public void setMaxLegendariesInRentalTeam(int v)   { this.maxLegendariesInRentalTeam = v; }
    public FrontierZone getZone()                      { return zone; }
    public void setZone(FrontierZone v)                { this.zone = v; }
    public int getCooldownDaysAfterCompletion()        { return cooldownDaysAfterCompletion; }
    public void setCooldownDaysAfterCompletion(int v)  { this.cooldownDaysAfterCompletion = v; }
    public List<String> getCompletionCommands()        { return completionCommands; }
    public void setCompletionCommands(List<String> v)  { this.completionCommands = v; }
    public String getPrefix()              { return prefix; }
    public void   setPrefix(String v)      { this.prefix = v; }
    public String getMsgStart()            { return msgStart; }
    public void   setMsgStart(String v)    { this.msgStart = v; }
    public String getMsgRoundStart()       { return msgRoundStart; }
    public void   setMsgRoundStart(String v){ this.msgRoundStart = v; }
    public String getMsgRoundWin()         { return msgRoundWin; }
    public void   setMsgRoundWin(String v) { this.msgRoundWin = v; }
    public String getMsgRoundLoss()        { return msgRoundLoss; }
    public void   setMsgRoundLoss(String v){ this.msgRoundLoss = v; }
    public String getMsgCompleted()        { return msgCompleted; }
    public void   setMsgCompleted(String v){ this.msgCompleted = v; }
    public String getMsgCooldown()         { return msgCooldown; }
    public void   setMsgCooldown(String v) { this.msgCooldown = v; }
    public String getMsgAlreadyIn()        { return msgAlreadyIn; }
    public void   setMsgAlreadyIn(String v){ this.msgAlreadyIn = v; }
    public String getMsgNotIn()            { return msgNotIn; }
    public void   setMsgNotIn(String v)    { this.msgNotIn = v; }
    public String getMsgAborted()          { return msgAborted; }
    public void   setMsgAborted(String v)  { this.msgAborted = v; }
    public String getMsgNoTrainers()       { return msgNoTrainers; }
    public void   setMsgNoTrainers(String v){ this.msgNoTrainers = v; }

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static FrontierConfig INSTANCE;
    public static FrontierConfig get() { if (INSTANCE == null) reload(); return INSTANCE; }

    // ── Trainer pool ──────────────────────────────────────────────────────────
    public List<String> getEffectiveTrainerPool() {
        java.nio.file.Path trainersDir = java.nio.file.Path.of("config/battlefrontier/trainers");
        if (!java.nio.file.Files.exists(trainersDir)) return List.of();
        try {
            java.util.List<String> ids = new java.util.ArrayList<>();
            try (var stream = java.nio.file.Files.list(trainersDir)) {
                stream.filter(p -> p.toString().endsWith(".yml"))
                      .forEach(file -> {
                          try (java.io.Reader r = java.nio.file.Files.newBufferedReader(file)) {
                              org.yaml.snakeyaml.Yaml yaml = new org.yaml.snakeyaml.Yaml(
                                  new org.yaml.snakeyaml.constructor.SafeConstructor(
                                      new org.yaml.snakeyaml.LoaderOptions()));
                              Object root = yaml.load(r);
                              if (root instanceof java.util.Map<?,?> m) {
                                  Object trainers = m.get("trainers");
                                  if (trainers instanceof java.util.List<?> list) {
                                      for (Object entry : list) {
                                          if (entry instanceof java.util.Map<?,?> tm) {
                                              Object id = tm.get("trainer_id");
                                              if (id != null) ids.add(id.toString());
                                          }
                                      }
                                  }
                              }
                          } catch (Exception e) {
                              BattleFrontier.LOGGER.warn("[Frontier] Could not read trainer file {}: {}", file, e.getMessage());
                          }
                      });
            }
            return ids;
        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Failed to load trainer pool", e);
            return List.of();
        }
    }

    // ── Reload / Save ─────────────────────────────────────────────────────────
    public static void reload() {
        var gson = new GsonBuilder().setPrettyPrinting().create();
        Path p = Path.of(PATH);
        try {
            Files.createDirectories(p.getParent());
            boolean isNew = !Files.exists(p);
            boolean needsRewrite = isNew;

            if (!isNew) {
                INSTANCE = gson.fromJson(Files.readString(p), FrontierConfig.class);
                if (INSTANCE == null) { INSTANCE = new FrontierConfig(); needsRewrite = true; }

                // Aplicar defaults para campos ausentes en configs antiguas
                if (INSTANCE.npcMegaStones == null || INSTANCE.npcMegaStones.isEmpty()) {
                    INSTANCE.npcMegaStones = new FrontierConfig().npcMegaStones; needsRewrite = true;
                }
                if (INSTANCE.starterTeams == null || INSTANCE.starterTeams.isEmpty()) {
                    INSTANCE.starterTeams = new FrontierConfig().starterTeams; needsRewrite = true;
                } else {
                    // BUGFIX: Reparar StarterPokemon con evs/ivs null en configs antiguas.
                    for (StarterTeam team : INSTANCE.starterTeams) {
                        if (team.getPokemon() == null) continue;
                        for (StarterPokemon sp : team.getPokemon()) {
                            if (sp.getEvs() == null) { sp.setEvs(new LinkedHashMap<>()); needsRewrite = true; }
                            if (sp.getIvs() == null) { sp.setIvs(new LinkedHashMap<>()); needsRewrite = true; }
                            if (sp.getMoves() == null) { sp.setMoves(List.of()); needsRewrite = true; }
                        }
                    }
                }
                if (INSTANCE.completionCommands == null) {
                    INSTANCE.completionCommands = new FrontierConfig().completionCommands; needsRewrite = true;
                }
                if (INSTANCE.trainerPool == null) {
                    INSTANCE.trainerPool = List.of(); needsRewrite = true;
                }
            } else {
                INSTANCE = new FrontierConfig();
            }

            // BUGFIX 10: Solo reescribir el JSON cuando es necesario (archivo nuevo
            // o campos faltantes). Nunca sobreescribir cambios manuales del admin
            // simplemente por reiniciar el servidor.
            if (needsRewrite) {
                Files.writeString(p, gson.toJson(INSTANCE));
                BattleFrontier.LOGGER.info("[Frontier] frontier.json {} con campos actualizados.",
                    isNew ? "creado" : "actualizado");
            }
        } catch (IOException e) {
            BattleFrontier.LOGGER.error("[Frontier] Failed to load config", e);
            INSTANCE = new FrontierConfig();
        }
    }

    public String format(String msg, Object... kv) {
        msg = msg.replace("%prefix%", prefix);
        for (int i = 0; i + 1 < kv.length; i += 2)
            msg = msg.replace(String.valueOf(kv[i]), String.valueOf(kv[i + 1]));
        return colorize(msg);
    }

    private String colorize(String s) {
        return s.replace("&0","§0").replace("&1","§1").replace("&2","§2")
                .replace("&3","§3").replace("&4","§4").replace("&5","§5")
                .replace("&6","§6").replace("&7","§7").replace("&8","§8")
                .replace("&9","§9").replace("&a","§a").replace("&b","§b")
                .replace("&c","§c").replace("&d","§d").replace("&e","§e")
                .replace("&f","§f").replace("&l","§l").replace("&r","§r");
    }

    // ── Zone ──────────────────────────────────────────────────────────────────
    public boolean isInZone(net.minecraft.server.level.ServerPlayer player) {
        if (zone == null) return true;
        String worldKey = player.level().dimension().location().toString();
        return zone.contains(worldKey, player.getX(), player.getY(), player.getZ());
    }
    public void setZoneCorner1(net.minecraft.server.level.ServerPlayer player) {
        String w = player.level().dimension().location().toString();
        if (zone == null) zone = new FrontierZone(w,player.getX(),player.getY(),player.getZ(),0,0,0);
        else { zone.setWorld(w); zone.setX1(player.getX()); zone.setY1(player.getY()); zone.setZ1(player.getZ()); }
        save();
    }
    public void setZoneCorner2(net.minecraft.server.level.ServerPlayer player) {
        if (zone == null) zone = new FrontierZone(player.level().dimension().location().toString(),0,0,0,player.getX(),player.getY(),player.getZ());
        else { zone.setX2(player.getX()); zone.setY2(player.getY()); zone.setZ2(player.getZ()); }
        save();
    }
    public void clearZone() { zone = null; save(); }
    private void save() {
        BattleFrontier.runAsync(() -> {
            try {
                var gson = new com.google.gson.GsonBuilder().setPrettyPrinting().create();
                java.nio.file.Files.writeString(java.nio.file.Path.of(PATH), gson.toJson(this));
            } catch (java.io.IOException e) {
                BattleFrontier.LOGGER.error("[Frontier] Failed to save config", e);
            }
        });
    }

    // ── Inner classes ─────────────────────────────────────────────────────────
    public static class FrontierZone {
        private String world;
        private double x1,y1,z1,x2,y2,z2;
        public FrontierZone(){}
        public FrontierZone(String w,double x1,double y1,double z1,double x2,double y2,double z2){
            this.world=w;this.x1=x1;this.y1=y1;this.z1=z1;this.x2=x2;this.y2=y2;this.z2=z2;
        }
        public String getWorld(){return world;} public void setWorld(String v){this.world=v;}
        public double getX1(){return x1;} public void setX1(double v){this.x1=v;}
        public double getY1(){return y1;} public void setY1(double v){this.y1=v;}
        public double getZ1(){return z1;} public void setZ1(double v){this.z1=v;}
        public double getX2(){return x2;} public void setX2(double v){this.x2=v;}
        public double getY2(){return y2;} public void setY2(double v){this.y2=v;}
        public double getZ2(){return z2;} public void setZ2(double v){this.z2=v;}
        public boolean contains(String w,double x,double y,double z){
            if(!this.world.equals(w))return false;
            return x>=Math.min(x1,x2)&&x<=Math.max(x1,x2)
                &&y>=Math.min(y1,y2)&&y<=Math.max(y1,y2)
                &&z>=Math.min(z1,z2)&&z<=Math.max(z1,z2);
        }
    }

    public static class StarterTeam {
        private String name;
        private List<StarterPokemon> pokemon;
        public StarterTeam(){this.name="";this.pokemon=List.of();}
        public StarterTeam(String name,List<StarterPokemon> pokemon){this.name=name;this.pokemon=pokemon;}
        public String getName(){return name;} public void setName(String v){this.name=v;}
        public List<StarterPokemon> getPokemon(){return pokemon;}
        public void setPokemon(List<StarterPokemon> v){this.pokemon=v;}
    }

    /**
     * Configuración de un Pokémon en el equipo inicial del jugador.
     *
     * Formato en frontier.json:
     * {
     *   "species": "cobblemon:charizard",
     *   "level": 100,
     *   "moves": ["flamethrower", "air_slash", "dragon_claw", "fire_spin"],
     *   "evs": { "special-attack": 252, "speed": 252, "hp": 4 },
     *   "ivs": {}   <- vacío = todos perfectos (31). Especifica solo los que difieren.
     * }
     *
     * Claves EV/IV válidas (acepta variantes):
     *   hp, attack, defence/defense, special-attack/spatk/spa,
     *   special-defence/special-defense/spdef/spd, speed/spe
     */
    public static class StarterPokemon {
        private String species;
        private int    level;
        private List<String> moves;
        /** EVs del Pokémon. Vacío o null → todos los EVs a 0. Max 252 por stat, 510 total. */
        private Map<String, Integer> evs;
        /** IVs del Pokémon. Vacío o null → todos los IVs a 31 (perfectos). */
        private Map<String, Integer> ivs;

        // BUGFIX: Constructor vacío nunca deja evs/ivs null
        public StarterPokemon() {
            this.species = "cobblemon:pikachu";
            this.level   = 100;
            this.moves   = List.of();
            this.evs     = new LinkedHashMap<>();
            this.ivs     = new LinkedHashMap<>();
        }

        public StarterPokemon(String species, int level, List<String> moves,
                              Map<String,Integer> evs, Map<String,Integer> ivs) {
            this.species = species;
            this.level   = level;
            this.moves   = moves != null ? moves : List.of();
            this.evs     = evs  != null ? new LinkedHashMap<>(evs)  : new LinkedHashMap<>();
            this.ivs     = ivs  != null ? new LinkedHashMap<>(ivs)  : new LinkedHashMap<>();
        }

        /** Constructor de compatibilidad sin evs/ivs */
        public StarterPokemon(String species, int level, List<String> moves) {
            this(species, level, moves, null, null);
        }

        public String getSpecies()                { return species; }
        public void   setSpecies(String v)        { this.species = v; }
        public int    getLevel()                  { return level; }
        public void   setLevel(int v)             { this.level = v; }
        public List<String> getMoves()            { return moves != null ? moves : List.of(); }
        public void setMoves(List<String> v)      { this.moves = v; }
        public Map<String,Integer> getEvs()       { return evs != null ? evs : new LinkedHashMap<>(); }
        public void setEvs(Map<String,Integer> v) { this.evs = v != null ? v : new LinkedHashMap<>(); }
        public Map<String,Integer> getIvs()       { return ivs != null ? ivs : new LinkedHashMap<>(); }
        public void setIvs(Map<String,Integer> v) { this.ivs = v != null ? v : new LinkedHashMap<>(); }
    }
}
