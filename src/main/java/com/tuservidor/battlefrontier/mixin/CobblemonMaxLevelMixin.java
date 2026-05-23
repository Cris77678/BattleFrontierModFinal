package com.tuservidor.battlefrontier.mixin;

/**
 * Este mixin fue eliminado intencionalmente.
 *
 * El cap global de nivel de Cobblemon permanece en su valor original (100).
 * Los Pokémon de los NPCs del Frente de Batalla reciben su nivel directamente
 * via Pokemon#setLevel() en FrontierNpcSpawner#buildPokemon(), lo cual permite
 * niveles superiores a 100 sin afectar el cap del juego para los jugadores.
 *
 * El archivo se conserva vacío para no romper referencias en el build.
 */
public class CobblemonMaxLevelMixin {
    // Sin contenido — ver FrontierNpcSpawner.buildPokemon()
}

