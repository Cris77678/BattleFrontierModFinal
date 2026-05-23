package com.tuservidor.battlefrontier.arena;

import com.tuservidor.battlefrontier.BattleFrontier;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manager singleton para arenas del Frente de Batalla.
 *
 * DISEÑO DE HILOS:
 *  - El mapa interno usa ConcurrentHashMap — lecturas siempre seguras.
 *  - Mutaciones (create, delete, update estado de ocupación) deben hacerse
 *    desde el MAIN THREAD del servidor para garantizar consistencia.
 *  - El guardado siempre se delega a FrontierArenaStorage.saveAsync() (ASYNC).
 *
 * Uso típico:
 *   // Main thread:
 *   FrontierArena arena = FrontierArenaManager.findAvailable();
 *   arena.occupy(playerUuid);
 *   FrontierArenaManager.save(); // dispara async internamente
 */
public class FrontierArenaManager {

    // nombre → arena (ConcurrentHashMap para lecturas sin lock)
    private static final ConcurrentHashMap<String, FrontierArena> arenas = new ConcurrentHashMap<>();

    // ── Ciclo de vida ─────────────────────────────────────────────────────────

    /**
     * Carga arenas desde disco. Llamar UNA vez en SERVER_STARTED.
     * Main thread (startup, antes de aceptar jugadores).
     */
    public static void load() {
        List<FrontierArena> loaded = FrontierArenaStorage.load();
        arenas.clear();
        for (FrontierArena a : loaded) {
            if (a.getName() != null) arenas.put(a.getName().toLowerCase(), a);
        }
        BattleFrontier.LOGGER.info("[ArenaManager] {} arenas cargadas.", arenas.size());
    }

    /** Dispara un guardado asíncrono del estado actual. */
    public static void save() {
        // Pasar snapshot para evitar ConcurrentModificationException durante serialización
        FrontierArenaStorage.saveAsync(new ArrayList<>(arenas.values()));
    }

    // ── CRUD ──────────────────────────────────────────────────────────────────

    /** Crea y registra una nueva arena. Main thread. */
    public static FrontierArena create(String name, UUID ownerUuid) {
        if (arenas.containsKey(name.toLowerCase())) return null; // ya existe
        FrontierArena arena = new FrontierArena();
        arena.setName(name);
        arena.setOwnerUuid(ownerUuid);
        arenas.put(name.toLowerCase(), arena);
        save();
        BattleFrontier.LOGGER.info("[ArenaManager] Arena '{}' creada por {}.", name, ownerUuid);
        return arena;
    }

    /** Elimina una arena. Main thread. */
    public static boolean delete(String name) {
        FrontierArena removed = arenas.remove(name.toLowerCase());
        if (removed != null) {
            save();
            BattleFrontier.LOGGER.info("[ArenaManager] Arena '{}' eliminada.", name);
            return true;
        }
        return false;
    }

    /**
     * Re-inserta una arena existente (con nombre ya cambiado) en el mapa interno.
     * Usar solo para renombramiento. Main thread.
     */
    public static void reinsert(FrontierArena arena) {
        if (arena.getName() != null) {
            arenas.put(arena.getName().toLowerCase(), arena);
        }
    }

    // ── Consultas ─────────────────────────────────────────────────────────────

    public static FrontierArena get(String name) {
        return name == null ? null : arenas.get(name.toLowerCase());
    }

    public static Collection<FrontierArena> all() {
        return Collections.unmodifiableCollection(arenas.values());
    }

    public static int count() { return arenas.size(); }

    /**
     * Devuelve la primera arena ACTIVE disponible.
     * Si hay varias, preferir la que no tenga jugador asignado (menos entropía).
     */
    public static Optional<FrontierArena> findAvailable() {
        return arenas.values().stream()
            .filter(a -> a.getStatus() == FrontierArena.Status.ACTIVE)
            .filter(a -> a.validate() == null) // solo válidas
            .findFirst();
    }

    /**
     * Devuelve arena asignada a un jugador específico (por UUID).
     * Permite que un jugador siempre use "su" arena si está configurado así.
     */
    public static Optional<FrontierArena> findByOwner(UUID ownerUuid) {
        return arenas.values().stream()
            .filter(a -> ownerUuid.equals(a.getOwnerUuid()))
            .findFirst();
    }

    /**
     * Devuelve la arena que está siendo usada por un jugador.
     */
    public static Optional<FrontierArena> findByCurrentPlayer(UUID playerUuid) {
        return arenas.values().stream()
            .filter(a -> playerUuid.equals(a.getCurrentPlayerUuid()))
            .findFirst();
    }

    /** Libera la arena del jugador (llamar al terminar/abortar sesión). Main thread. */
    public static void releaseArena(UUID playerUuid) {
        findByCurrentPlayer(playerUuid).ifPresent(arena -> {
            arena.release();
            save();
            BattleFrontier.LOGGER.info("[ArenaManager] Arena '{}' liberada por {}.", arena.getName(), playerUuid);
        });
    }

    /** Verifica si existe al menos una arena válida y activa. */
    public static boolean hasAnyAvailable() {
        return arenas.values().stream()
            .anyMatch(a -> a.getStatus() == FrontierArena.Status.ACTIVE && a.validate() == null);
    }
}
