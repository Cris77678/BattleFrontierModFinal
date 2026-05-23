package com.tuservidor.battlefrontier.util;

import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/**
 * Genera lore completo para un Pokémon en español:
 * nivel, naturaleza, habilidad, objeto, movimientos, IVs, EVs.
 */
public class PokemonLore {

    // ── Traducción de naturalezas ──────────────────────────────────────────────

    private static final java.util.Map<String, String> NATURALEZAS = java.util.Map.ofEntries(
        java.util.Map.entry("hardy",    "Fuerte"),
        java.util.Map.entry("lonely",   "Solitaria"),
        java.util.Map.entry("brave",    "Audaz"),
        java.util.Map.entry("adamant",  "Firme"),
        java.util.Map.entry("naughty",  "Pícara"),
        java.util.Map.entry("bold",     "Osada"),
        java.util.Map.entry("docile",   "Dócil"),
        java.util.Map.entry("relaxed",  "Plácida"),
        java.util.Map.entry("impish",   "Agitada"),
        java.util.Map.entry("lax",      "Floja"),
        java.util.Map.entry("timid",    "Miedosa"),
        java.util.Map.entry("hasty",    "Activa"),
        java.util.Map.entry("serious",  "Seria"),
        java.util.Map.entry("jolly",    "Alegre"),
        java.util.Map.entry("naive",    "Ingenua"),
        java.util.Map.entry("modest",   "Modesta"),
        java.util.Map.entry("mild",     "Afable"),
        java.util.Map.entry("quiet",    "Mansa"),
        java.util.Map.entry("bashful",  "Tímida"),
        java.util.Map.entry("rash",     "Alocada"),
        java.util.Map.entry("calm",     "Serena"),
        java.util.Map.entry("gentle",   "Amable"),
        java.util.Map.entry("sassy",    "Grosera"),
        java.util.Map.entry("careful",  "Cauta"),
        java.util.Map.entry("quirky",   "Rara")
    );

    // ── Traducción de movimientos ──────────────────────────────────────────────
    // Mapa limitado a los movimientos más comunes usados en el Frente de Batalla

    private static final java.util.Map<String, String> MOVIMIENTOS = new java.util.HashMap<>();
    static {
        // Fuego
        MOVIMIENTOS.put("flamethrower",      "Lanzallamas");
        MOVIMIENTOS.put("fire_blast",        "Sofoco");
        MOVIMIENTOS.put("flare_blitz",       "Nitrocarga");
        MOVIMIENTOS.put("fire_spin",         "Remolino de Fuego");
        MOVIMIENTOS.put("overheat",          "Calcinación");
        MOVIMIENTOS.put("heat_wave",         "Vaho Cálido");
        MOVIMIENTOS.put("fire_fang",         "Colmillo Ígneo");
        MOVIMIENTOS.put("will-o-wisp",       "Fuego Fatuo");
        // Agua
        MOVIMIENTOS.put("surf",              "Surf");
        MOVIMIENTOS.put("scald",             "Escaldar");
        MOVIMIENTOS.put("hydro_pump",        "Hidrobomba");
        MOVIMIENTOS.put("waterfall",         "Cascada");
        MOVIMIENTOS.put("aqua_jet",          "Aqua Jet");
        MOVIMIENTOS.put("water_gun",         "Pistola Agua");
        MOVIMIENTOS.put("rain_dance",        "Danza Lluvia");
        // Planta
        MOVIMIENTOS.put("giga_drain",        "Megaagotar");
        MOVIMIENTOS.put("leaf_blade",        "Hoja Aguda");
        MOVIMIENTOS.put("leaf_storm",        "Tormenta de Hojas");
        MOVIMIENTOS.put("energy_ball",       "Bola de Energía");
        MOVIMIENTOS.put("solar_beam",        "Rayo Solar");
        MOVIMIENTOS.put("spore",             "Espora");
        MOVIMIENTOS.put("leech_seed",        "Parásemas");
        MOVIMIENTOS.put("synthesis",         "Síntesis");
        // Eléctrico
        MOVIMIENTOS.put("thunderbolt",       "Rayo");
        MOVIMIENTOS.put("thunder",           "Trueno");
        MOVIMIENTOS.put("thunder_wave",      "Onda Trueno");
        MOVIMIENTOS.put("wild_charge",       "Electrocañón");
        MOVIMIENTOS.put("volt_switch",       "Cambio Voltio");
        MOVIMIENTOS.put("discharge",         "Descarga");
        // Psíquico
        MOVIMIENTOS.put("psychic",           "Psíquico");
        MOVIMIENTOS.put("psycho_cut",        "Psicocorte");
        MOVIMIENTOS.put("zen_headbutt",      "Cabezazo Zen");
        MOVIMIENTOS.put("calm_mind",         "Mente en Blanco");
        MOVIMIENTOS.put("future_sight",      "Visión Futura");
        // Hielo
        MOVIMIENTOS.put("ice_beam",          "Rayo Hielo");
        MOVIMIENTOS.put("blizzard",          "Ventisca");
        MOVIMIENTOS.put("ice_punch",         "Puño Hielo");
        MOVIMIENTOS.put("freeze-dry",        "Frío Polar");
        MOVIMIENTOS.put("icicle_spear",      "Carámbano");
        // Lucha
        MOVIMIENTOS.put("close_combat",      "Combate");
        MOVIMIENTOS.put("focus_blast",       "Aura Mágica");
        MOVIMIENTOS.put("drain_punch",       "Puño Drenaje");
        MOVIMIENTOS.put("mach_punch",        "Puño Bala");
        MOVIMIENTOS.put("high_jump_kick",    "Patada Salto Hi");
        MOVIMIENTOS.put("bulk_up",           "Corpulencia");
        // Veneno
        MOVIMIENTOS.put("sludge_bomb",       "Bomba Lodo");
        MOVIMIENTOS.put("sludge_wave",       "Ola de Lodo");
        MOVIMIENTOS.put("poison_jab",        "Puya Nociva");
        MOVIMIENTOS.put("toxic_spikes",      "Púas Tóxicas");
        MOVIMIENTOS.put("toxic",             "Tóxico");
        // Tierra
        MOVIMIENTOS.put("earthquake",        "Terremoto");
        MOVIMIENTOS.put("earth_power",       "Poder Tierra");
        MOVIMIENTOS.put("edge_quake",        "Terrasismo");
        MOVIMIENTOS.put("thousand_arrows",   "Mil Flechas");
        MOVIMIENTOS.put("sand_stream",       "Sablón");
        // Roca
        MOVIMIENTOS.put("stone_edge",        "Canto Agudo");
        MOVIMIENTOS.put("stealth_rock",      "Trampa Rocas");
        MOVIMIENTOS.put("rock_slide",        "Avalancha");
        MOVIMIENTOS.put("head_smash",        "Golpe Cabezón");
        // Fantasma
        MOVIMIENTOS.put("shadow_ball",       "Bola Sombra");
        MOVIMIENTOS.put("shadow_claw",       "Garra Umbría");
        MOVIMIENTOS.put("hex",               "Maleficio");
        MOVIMIENTOS.put("shadow_sneak",      "Sombra Sigilo");
        // Dragón
        MOVIMIENTOS.put("dragon_claw",       "Garra Dragón");
        MOVIMIENTOS.put("dragon_dance",      "Danza Dragón");
        MOVIMIENTOS.put("draco_meteor",      "Dracometeoro");
        MOVIMIENTOS.put("outrage",           "Enfado");
        MOVIMIENTOS.put("dragon_pulse",      "Pulso Dragón");
        // Siniestro
        MOVIMIENTOS.put("crunch",            "Triturar");
        MOVIMIENTOS.put("dark_pulse",        "Pulso Umbrío");
        MOVIMIENTOS.put("sucker_punch",      "Golpe Bajo");
        MOVIMIENTOS.put("knock_off",         "Derribo");
        // Acero
        MOVIMIENTOS.put("iron_head",         "Cabeza de Hierro");
        MOVIMIENTOS.put("flash_cannon",      "Destello de Acero");
        MOVIMIENTOS.put("meteor_mash",       "Impacto Meteoro");
        MOVIMIENTOS.put("bullet_punch",      "Puño Bala");
        MOVIMIENTOS.put("iron_defense",      "Defensa Acerada");
        // Normal
        MOVIMIENTOS.put("extreme_speed",     "Velocidad Extrema");
        MOVIMIENTOS.put("return",            "Retribución");
        MOVIMIENTOS.put("hyper_voice",       "Hiperultrasonido");
        MOVIMIENTOS.put("rapid_spin",        "Giro Rápido");
        MOVIMIENTOS.put("body_slam",         "Placaje");
        MOVIMIENTOS.put("swords_dance",      "Danza Espada");
        MOVIMIENTOS.put("nasty_plot",        "Conspiración");
        MOVIMIENTOS.put("protect",           "Protección");
        MOVIMIENTOS.put("recover",           "Recuperación");
        MOVIMIENTOS.put("wish",              "Deseo");
        MOVIMIENTOS.put("hyper_beam",        "Hiperrayo");
        MOVIMIENTOS.put("explosion",         "Explosión");
        MOVIMIENTOS.put("self-destruct",     "Autodestrucción");
        // Hada
        MOVIMIENTOS.put("moonblast",         "Envite Lunar");
        MOVIMIENTOS.put("dazzling_gleam",    "Resplandor");
        MOVIMIENTOS.put("play_rough",        "Juego Brusco");
        MOVIMIENTOS.put("fairy_wind",        "Brisa Feérica");
        MOVIMIENTOS.put("misty_terrain",     "Terreno de Niebla");
        // Bicho
        MOVIMIENTOS.put("x_scissor",         "Tijera X");
        MOVIMIENTOS.put("u-turn",            "Ida y Vuelta");
        MOVIMIENTOS.put("bug_buzz",          "Canto Burbuja");
        MOVIMIENTOS.put("quiver_dance",      "Danza Aleteo");
        // Volador
        MOVIMIENTOS.put("air_slash",         "Tajo Aéreo");
        MOVIMIENTOS.put("brave_bird",        "Pájaro Osado");
        MOVIMIENTOS.put("hurricane",         "Huracán");
        MOVIMIENTOS.put("acrobatics",        "Acrobatismo");
        MOVIMIENTOS.put("roost",             "Picada");
        // Varios
        MOVIMIENTOS.put("spikes",            "Púas");
        MOVIMIENTOS.put("stealth_rock",      "Trampa Rocas");
        MOVIMIENTOS.put("defog",             "Antivaho");
        MOVIMIENTOS.put("trick_room",        "Espacio Raro");
        MOVIMIENTOS.put("tailwind",          "Viento Afín");
        MOVIMIENTOS.put("reflect",           "Reflejo");
        MOVIMIENTOS.put("light_screen",      "Pantalla de Luz");
        MOVIMIENTOS.put("taunt",             "Mofa");
        MOVIMIENTOS.put("encore",            "Repetición");
    }

    // ── Traducción de habilidades ──────────────────────────────────────────────

    private static final java.util.Map<String, String> HABILIDADES = new java.util.HashMap<>();
    static {
        HABILIDADES.put("blaze",            "Mar Llamas");
        HABILIDADES.put("torrent",          "Torrente");
        HABILIDADES.put("overgrow",         "Espesura");
        HABILIDADES.put("intimidate",       "Intimidación");
        HABILIDADES.put("levitate",         "Levitación");
        HABILIDADES.put("speed_boost",      "Impulso");
        HABILIDADES.put("drought",          "Sequía");
        HABILIDADES.put("drizzle",          "Llovizna");
        HABILIDADES.put("sand_stream",      "Chorro Arena");
        HABILIDADES.put("snow_warning",     "Nevada");
        HABILIDADES.put("natural_cure",     "Cura Natural");
        HABILIDADES.put("regenerator",      "Regeneración");
        HABILIDADES.put("magic_guard",      "Muro Mágico");
        HABILIDADES.put("protean",          "Multiescama");
        HABILIDADES.put("adaptability",     "Adaptación");
        HABILIDADES.put("technician",       "Tecnología");
        HABILIDADES.put("prankster",        "Bromista");
        HABILIDADES.put("unburden",         "Ligereza");
        HABILIDADES.put("huge_power",       "Gran Poder");
        HABILIDADES.put("pure_power",       "Poder Puro");
        HABILIDADES.put("swift_swim",       "Nado Rápido");
        HABILIDADES.put("chlorophyll",      "Clorofila");
        HABILIDADES.put("sand_rush",        "Corriente Arena");
        HABILIDADES.put("sturdy",           "Robustez");
        HABILIDADES.put("multiscale",       "Multiescama");
        HABILIDADES.put("magic_bounce",     "Rebote Mágico");
        HABILIDADES.put("wonder_guard",     "Guardia Mágica");
        HABILIDADES.put("moxie",            "Agallas");
        HABILIDADES.put("beast_boost",      "Impulso Bestia");
        HABILIDADES.put("soul_heart",       "Corazón Alma");
        HABILIDADES.put("guts",             "Agallas");
        HABILIDADES.put("sheer_force",      "Fuerza Bruta");
        HABILIDADES.put("iron_fist",        "Puño Férreo");
        HABILIDADES.put("pixilate",         "Pixilado");
        HABILIDADES.put("aerilate",         "Aerovolador");
        HABILIDADES.put("refrigerate",      "Frigorífico");
        HABILIDADES.put("galvanize",        "Galvanizado");
        HABILIDADES.put("tinted_lens",      "Lente Color");
        HABILIDADES.put("trace",            "Seguimiento");
        HABILIDADES.put("download",         "Descarga");
        HABILIDADES.put("analytic",         "Analítico");
        HABILIDADES.put("pressure",         "Presión");
        HABILIDADES.put("infiltrator",      "Infiltrado");
        HABILIDADES.put("shadow_tag",       "Sombra Trampa");
        HABILIDADES.put("arena_trap",       "Trampa Arena");
        HABILIDADES.put("contrary",         "Contraído");
        HABILIDADES.put("serene_grace",     "Gracia Serena");
        HABILIDADES.put("hustle",           "Entusiasmo");
        HABILIDADES.put("inner_focus",      "Foco Interior");
        HABILIDADES.put("synchronize",      "Sincronía");
        HABILIDADES.put("oblivious",        "Simpleza");
        HABILIDADES.put("compound_eyes",    "Ojo Compuesto");
        HABILIDADES.put("frisk",            "Cacheo");
        HABILIDADES.put("super_luck",       "Supersuerte");
        HABILIDADES.put("steadfast",        "Perseverancia");
        HABILIDADES.put("clear_body",       "Cuerpo Puro");
        HABILIDADES.put("own_tempo",        "Ritmo Propio");
        HABILIDADES.put("rock_head",        "Cabezadura");
        HABILIDADES.put("flame_body",       "Cuerpo Llama");
        HABILIDADES.put("static",           "Estática");
        HABILIDADES.put("thick_fat",        "Grasa Espesa");
        HABILIDADES.put("water_absorb",     "Absorbe Agua");
        HABILIDADES.put("volt_absorb",      "Absorbe Volt");
        HABILIDADES.put("flash_fire",       "Absorbe Fuego");
        HABILIDADES.put("sap_sipper",       "Come Hierba");
        HABILIDADES.put("storm_drain",      "Canal Agua");
        HABILIDADES.put("lightningrod",     "Pararrayos");
        HABILIDADES.put("motor_drive",      "Electromotor");
    }

    // ── Traducción de ítems ────────────────────────────────────────────────────

    private static final java.util.Map<String, String> OBJETOS = new java.util.HashMap<>();
    static {
        OBJETOS.put("choice_band",       "Cinta Elegida");
        OBJETOS.put("choice_scarf",      "Pañuelo Elegido");
        OBJETOS.put("choice_specs",      "Gafas Elegidas");
        OBJETOS.put("life_orb",          "Orbe Vida");
        OBJETOS.put("focus_sash",        "Banda Focus");
        OBJETOS.put("leftovers",         "Restos");
        OBJETOS.put("black_sludge",      "Lodo Negro");
        OBJETOS.put("eviolite",          "Eviolita");
        OBJETOS.put("assault_vest",      "Chaleco Asalto");
        OBJETOS.put("rocky_helmet",      "Casco Rocoso");
        OBJETOS.put("flame_orb",         "Orbe Llama");
        OBJETOS.put("toxic_orb",         "Orbe Tóxico");
        OBJETOS.put("white_herb",        "Hierba Blanca");
        OBJETOS.put("power_herb",        "Hierba Poder");
        OBJETOS.put("lum_berry",         "Baya Zreza");
        OBJETOS.put("sitrus_berry",      "Baya Celsia");
        OBJETOS.put("salac_berry",       "Baya Salac");
        OBJETOS.put("petaya_berry",      "Baya Petaya");
        OBJETOS.put("liechi_berry",      "Baya Liechi");
        OBJETOS.put("apicot_berry",      "Baya Apicot");
        OBJETOS.put("custap_berry",      "Baya Custap");
        OBJETOS.put("weakness_policy",   "Política Debilidad");
        OBJETOS.put("throat_spray",      "Spray Garganta");
        OBJETOS.put("booster_energy",    "Energía Impulso");
        OBJETOS.put("wide_lens",         "Lente Ampliada");
        OBJETOS.put("scope_lens",        "Mira");
        OBJETOS.put("razor_claw",        "Garra Afilada");
        OBJETOS.put("light_clay",        "Arcilla Clara");
        OBJETOS.put("heat_rock",         "Roca Cálida");
        OBJETOS.put("damp_rock",         "Roca Húmeda");
        OBJETOS.put("smooth_rock",       "Roca Lisa");
        OBJETOS.put("icy_rock",          "Roca Glacial");
        OBJETOS.put("expert_belt",       "Cinturón Experto");
        OBJETOS.put("air_balloon",       "Globo Aéreo");
        OBJETOS.put("shed_shell",        "Caparazón");
        OBJETOS.put("safety_goggles",    "Gafas Seguridad");
    }

    // ── API pública ────────────────────────────────────────────────────────────

    /**
     * Genera y aplica lore completo en español a un ItemStack de sprite de Pokémon.
     * Incluye: nivel, naturaleza, habilidad, objeto, movimientos, IVs, EVs.
     */
    public static void applyTo(ItemStack sprite, Pokemon pokemon, String extraLine) {
        List<String> lore = buildLore(pokemon, extraLine);
        sprite.set(DataComponents.LORE, new ItemLore(
            lore.stream()
                .map(l -> (Component) Component.literal(l).withStyle(s -> s.withItalic(false)))
                .toList()
        ));
    }

    public static List<String> buildLore(Pokemon pokemon, String extraLine) {
        List<String> lore = new ArrayList<>();

        // Nivel
        lore.add("§7Nivel: §f" + pokemon.getLevel());

        // Naturaleza
        String natKey = pokemon.getNature().getName().getPath().toLowerCase();
        String natEs  = NATURALEZAS.getOrDefault(natKey, capitalize(natKey));
        lore.add("§7Naturaleza: §f" + natEs);

        // Habilidad
        String abilKey = pokemon.getAbility().getName().toLowerCase().replace(" ", "_");
        String abilEs  = HABILIDADES.getOrDefault(abilKey, capitalize(pokemon.getAbility().getName()));
        lore.add("§7Habilidad: §f" + abilEs);

        // Objeto
        var heldItem = pokemon.heldItem();
        if (!heldItem.isEmpty()) {
            String itemKey = net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(heldItem.getItem()).getPath();
            String itemEs = OBJETOS.getOrDefault(itemKey, capitalize(itemKey.replace("_", " ")));
            lore.add("§7Objeto: §e" + itemEs);
        }

        // Movimientos
        List<String> moveNames = new ArrayList<>();
        pokemon.getMoveSet().forEach(m -> {
            if (m == null) return;
            String key = m.getName().toLowerCase().replace(" ", "_");
            moveNames.add(MOVIMIENTOS.getOrDefault(key, capitalize(m.getName().replace("_", " "))));
        });
        if (!moveNames.isEmpty()) {
            lore.add("§7Movimientos:");
            lore.add("§f  " + String.join(", ", moveNames));
        }

        // IVs
        var ivs = pokemon.getIvs();
        if (ivs != null) {
            int hp  = safe(ivs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.HP));
            int atk = safe(ivs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.ATTACK));
            int def = safe(ivs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.DEFENCE));
            int spa = safe(ivs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_ATTACK));
            int spd = safe(ivs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_DEFENCE));
            int spe = safe(ivs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.SPEED));
            lore.add("§7IVs: §b" + hp + "§8/§b" + atk + "§8/§b" + def
                   + "§8/§b" + spa + "§8/§b" + spd + "§8/§b" + spe);
            lore.add("§8  PS/At/Df/SpA/SpD/Ve");
        }

        // EVs
        var evs = pokemon.getEvs();
        if (evs != null) {
            int hp  = safe(evs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.HP));
            int atk = safe(evs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.ATTACK));
            int def = safe(evs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.DEFENCE));
            int spa = safe(evs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_ATTACK));
            int spd = safe(evs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.SPECIAL_DEFENCE));
            int spe = safe(evs.get(com.cobblemon.mod.common.api.pokemon.stats.Stats.SPEED));
            // Solo mostrar EVs no-cero para no llenar el lore
            List<String> nonZero = new ArrayList<>();
            if (hp  > 0) nonZero.add("§aPS§f:" + hp);
            if (atk > 0) nonZero.add("§aAt§f:" + atk);
            if (def > 0) nonZero.add("§aDf§f:" + def);
            if (spa > 0) nonZero.add("§aSpA§f:" + spa);
            if (spd > 0) nonZero.add("§aSpD§f:" + spd);
            if (spe > 0) nonZero.add("§aVe§f:" + spe);
            if (!nonZero.isEmpty()) {
                lore.add("§7EVs: " + String.join(" §8| ", nonZero));
            } else {
                lore.add("§7EVs: §8Sin distribución");
            }
        }

        lore.add("");
        if (extraLine != null && !extraLine.isEmpty()) {
            // Soportar múltiples líneas separadas por \n en el extraLine
            for (String line : extraLine.split("\\\\n|\n")) {
                if (!line.isEmpty()) lore.add(line);
            }
        }

        return lore;
    }

    private static int safe(Integer v) { return v != null ? v : 0; }

    public static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }

    public static String getNatureEs(String key) {
        return NATURALEZAS.getOrDefault(key.toLowerCase(), capitalize(key));
    }
}
