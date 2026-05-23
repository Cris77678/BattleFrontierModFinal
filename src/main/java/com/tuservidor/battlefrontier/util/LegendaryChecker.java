package com.tuservidor.battlefrontier.util;

import com.cobblemon.mod.common.pokemon.Pokemon;

import java.util.List;

/**
 * Clasifica Pokémon en categorías especiales usando los labels de Cobblemon.
 *
 * Categorías (mutuamente excluyentes para el límite del Frente):
 *   - LEGENDARY    → label "legendary"
 *   - MYTHICAL     → label "mythical"
 *   - ULTRA_BEAST  → label "ultra_beast"
 *   - SUB_LEGENDARY→ label "sub_legendary"
 *   - PARADOX      → label "paradox"
 *
 * Regla del Frente: solo UN Pokémon de categoría especial por equipo rental.
 * Cada categoría cuenta por separado — no se pueden mezclar tipos especiales.
 */
public class LegendaryChecker {

    public enum Category {
        LEGENDARY("legendary"),
        MYTHICAL("mythical"),
        ULTRA_BEAST("ultra_beast"),
        SUB_LEGENDARY("sub_legendary"),
        PARADOX("paradox"),
        NONE("");

        public final String label;
        Category(String label) { this.label = label; }
    }

    /**
     * Devuelve la categoría especial del Pokémon, o NONE si es normal.
     */
    public static Category getCategory(Pokemon pokemon) {
        if (pokemon == null) return Category.NONE;
        try {
            var labels = pokemon.getSpecies().getLabels();
            for (Category cat : Category.values()) {
                if (cat == Category.NONE) continue;
                if (labels.contains(cat.label)) return cat;
            }
        } catch (Exception ignored) {}
        return Category.NONE;
    }

    /**
     * True si el Pokémon pertenece a CUALQUIER categoría especial.
     */
    public static boolean isSpecial(Pokemon pokemon) {
        return getCategory(pokemon) != Category.NONE;
    }

    /**
     * @deprecated Usa isSpecial() — mantenido para compatibilidad con código existente.
     */
    @Deprecated
    public static boolean isLegendary(Pokemon pokemon) {
        return isSpecial(pokemon);
    }

    /**
     * True si añadir este Pokémon al equipo violaría la regla de 1 especial por categoría.
     *
     * La regla: el equipo no puede tener más de un Pokémon de cada categoría especial,
     * ni mezclar categorías distintas. En la práctica: si ya hay algún especial,
     * no se puede añadir otro especial de ningún tipo.
     *
     * @param candidate    El Pokémon que se quiere añadir.
     * @param currentTeam  El equipo rental actual (sin el candidato).
     */
    public static boolean wouldViolateLimit(Pokemon candidate, List<Pokemon> currentTeam) {
        Category candidateCat = getCategory(candidate);
        if (candidateCat == Category.NONE) return false; // Normal → siempre permitido

        // El candidato es especial: verificar si ya hay algún especial en el equipo
        for (Pokemon p : currentTeam) {
            if (p != null && isSpecial(p)) return true; // Ya hay uno → bloqueado
        }
        return false;
    }

    /**
     * Devuelve el nombre en español de la categoría para mostrar en el GUI.
     */
    public static String getCategoryDisplayName(Category cat) {
        return switch (cat) {
            case LEGENDARY   -> "Legendario";
            case MYTHICAL    -> "Mítico";
            case ULTRA_BEAST -> "Ultra Ente";
            case SUB_LEGENDARY -> "Sub-legendario";
            case PARADOX     -> "Paradoja";
            case NONE        -> "";
        };
    }

    /**
     * Cuenta cuántos Pokémon especiales hay en el equipo.
     * @deprecated Usa wouldViolateLimit() para decisiones de UI.
     */
    @Deprecated
    public static int countLegendaries(List<Pokemon> team) {
        int count = 0;
        for (Pokemon p : team) {
            if (p != null && isSpecial(p)) count++;
        }
        return count;
    }
}
