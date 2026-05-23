package com.tuservidor.battlefrontier.glow;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.tuservidor.battlefrontier.BattleFrontier;
import me.emafire003.dev.coloredglowlib.ColoredGlowLibMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Glow de color para el Frente de Batalla usando ColoredGlowLib.
 *
 * ColoredGlowLib funciona así:
 *  - Guarda el color por entidad en un Cardinal Component (AutoSyncedComponent)
 *    que se sincroniza al cliente automáticamente.
 *  - El mixin de CGL intercepta Entity.getTeamColorValue() en el cliente
 *    y devuelve el color del componente.
 *  - Esto funciona INDEPENDIENTEMENTE del scoreboard team de la entidad
 *    siempre que overrideTeamColors esté en true.
 *
 * Lo único que hay que hacer en el servidor:
 *  1. cgl.setColor(entity, "#RRGGBB")  → CGL sincroniza el color al cliente
 *  2. entity.setGlowingTag(true)       → activa el outline en el cliente
 *  3. MobEffects.GLOWING (opcional)    → outline grueso como respaldo
 *
 * NO se usan scoreboard teams para el color — CGL los reemplaza completamente.
 *
 * Colores:
 *  - Pokémon del NPC   → ROJO  #FF0000
 *  - Pokémon del jugador (rental) → AZUL #0055FF
 */
public class FrontierGlow {

    private static final String RED  = "#FF0000";
    private static final String BLUE = "#0055FF";
    private static final int INFINITE = Integer.MAX_VALUE;

    public static void ensureTeams(net.minecraft.server.MinecraftServer server) {
        // Habilitar overrideTeamColors para que CGL funcione aunque los Pokémon
        // estén en algún scoreboard team (Cobblemon los pone en teams durante la batalla)
        try {
            var cgl = ColoredGlowLibMod.getAPI();
            if (cgl != null) {
                cgl.setOverrideTeamColors(true);
                BattleFrontier.LOGGER.info("[Frontier] ColoredGlowLib listo — overrideTeamColors=true");
            } else {
                BattleFrontier.LOGGER.warn("[Frontier] ColoredGlowLib API null — ¿está el JAR en libs/?");
            }
        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Error inicializando ColoredGlowLib: {}", e.getMessage());
        }
    }

    // ── API pública ─────────────────────────────────────────────────────────────

    /**
     * Aplica outline ROJO a un Pokémon del NPC.
     * Solo actúa sobre PokemonEntity — el NPC entity mismo NO debe brillar.
     */
    public static void applyNpcGlow(Entity entity, ServerLevel level) {
        if (!(entity instanceof PokemonEntity)) return;
        applyGlow((LivingEntity) entity, RED);
    }

    /**
     * Aplica outline AZUL a un Pokémon rental del jugador.
     * Solo actúa sobre PokemonEntity.
     */
    public static void applyStolenGlow(Entity entity, ServerLevel level) {
        if (!(entity instanceof PokemonEntity)) return;
        applyGlow((LivingEntity) entity, BLUE);
    }

    /** Quita el outline de una entidad. */
    public static void removeGlow(Entity entity, ServerLevel level) {
        if (!(entity instanceof LivingEntity living)) return;
        try {
            var cgl = ColoredGlowLibMod.getAPI();
            if (cgl != null) {
                cgl.clearColor(entity, false);
            }
            living.removeEffect(MobEffects.GLOWING);
            entity.setGlowingTag(false);
        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] removeGlow error: {}", e.getMessage());
        }
    }

    // ── Interno ─────────────────────────────────────────────────────────────────

    private static void applyGlow(LivingEntity entity, String hexColor) {
        try {
            var cgl = ColoredGlowLibMod.getAPI();
            if (cgl == null) {
                BattleFrontier.LOGGER.warn("[Frontier] CGL API null — glow no aplicado a {}",
                    entity.getClass().getSimpleName());
                return;
            }

            // 1. Asignar color via CGL — se sincroniza automáticamente al cliente
            cgl.setColor(entity, hexColor);

            // 2. Activar el outline en el cliente (NBT Glowing flag → EntityData packet)
            entity.setGlowingTag(true);

            // 3. MobEffect GLOWING como respaldo (outline grueso)
            if (!entity.hasEffect(MobEffects.GLOWING)) {
                entity.addEffect(new MobEffectInstance(
                    MobEffects.GLOWING, INFINITE, 0, false, false, false));
            }

            BattleFrontier.LOGGER.info("[Frontier] Glow aplicado: {} color={}",
                entity.getClass().getSimpleName(), hexColor);

        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] applyGlow error: {}", e.getMessage());
        }
    }
}
