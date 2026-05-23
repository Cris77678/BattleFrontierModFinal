package com.tuservidor.battlefrontier.arena;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.tuservidor.battlefrontier.BattleFrontier;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Capa de persistencia para arenas del Frente de Batalla.
 *
 * DISEÑO DE HILOS:
 *  - load()  → llamar en main thread al iniciar el servidor (startup única vez, bloqueante corto).
 *  - save()  → siempre async (BattleFrontier.runAsync). NUNCA bloquear el main thread.
 *  - El acceso a los datos en memoria lo gestiona FrontierArenaManager con su propia sincronización.
 *
 * Formato: config/battlefrontier/arenas.json  (array JSON de FrontierArena)
 */
public class FrontierArenaStorage {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Path.of("config/battlefrontier/arenas.json");

    // Bandera dirty: si hay un save en progreso y llega otro, lo marca como pendiente
    private static final AtomicBoolean saveInProgress = new AtomicBoolean(false);
    private static final AtomicBoolean savePending    = new AtomicBoolean(false);

    /**
     * Carga arenas desde disco. Debe llamarse UNA vez en startup (main thread aceptable
     * porque ocurre antes de que el servidor acepte jugadores).
     *
     * @return lista de arenas (puede estar vacía, nunca null)
     */
    public static List<FrontierArena> load() {
        if (!Files.exists(FILE)) {
            BattleFrontier.LOGGER.info("[ArenaStorage] arenas.json no existe — comenzando vacío.");
            return new ArrayList<>();
        }
        try {
            String json = Files.readString(FILE);
            Type listType = new TypeToken<List<FrontierArena>>() {}.getType();
            List<FrontierArena> loaded = GSON.fromJson(json, listType);
            if (loaded == null) loaded = new ArrayList<>();
            // Sanear estados: si quedó IN_USE de un crash anterior, resetear a ACTIVE
            for (FrontierArena a : loaded) {
                if (a.getStatus() == FrontierArena.Status.IN_USE) {
                    a.release();
                    BattleFrontier.LOGGER.warn("[ArenaStorage] Arena '{}' estaba IN_USE al cargar — reseteada a ACTIVE.", a.getName());
                }
            }
            BattleFrontier.LOGGER.info("[ArenaStorage] Cargadas {} arenas.", loaded.size());
            return loaded;
        } catch (IOException e) {
            BattleFrontier.LOGGER.error("[ArenaStorage] Error leyendo arenas.json — comenzando vacío.", e);
            return new ArrayList<>();
        }
    }

    // ── Guardado async ────────────────────────────────────────────────────────

    /**
     * Guarda la lista de arenas a disco de forma asíncrona.
     * Si hay un guardado en progreso, marca uno pendiente para ejecutarse
     * al terminar — así nunca se pierde el último estado.
     *
     * ASYNC WORKER THREAD — nunca llamar I/O en main thread.
     *
     * @param arenas snapshot de la lista (debe ser una copia para thread safety)
     */
    public static void saveAsync(List<FrontierArena> arenas) {
        // Capturar snapshot inmediatamente para que sea el estado más reciente
        List<FrontierArena> snapshot = new ArrayList<>(arenas);

        if (!saveInProgress.compareAndSet(false, true)) {
            // Ya hay un guardado en vuelo — marcar como pendiente con el snapshot actual
            savePending.set(true);
            BattleFrontier.LOGGER.debug("[ArenaStorage] Guardado marcado como pendiente.");
            return;
        }

        BattleFrontier.runAsync(() -> doSave(snapshot, arenas));
    }

    private static void doSave(List<FrontierArena> snapshot, List<FrontierArena> source) {
        try {
            Files.createDirectories(FILE.getParent());
            String json = GSON.toJson(snapshot);
            // Escritura atómica: escribir en tmp y renombrar
            Path tmp = FILE.resolveSibling("arenas.json.tmp");
            Files.writeString(tmp, json, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            BattleFrontier.LOGGER.debug("[ArenaStorage] {} arenas guardadas.", snapshot.size());
        } catch (IOException e) {
            BattleFrontier.LOGGER.error("[ArenaStorage] Error guardando arenas.json", e);
        } finally {
            saveInProgress.set(false);
            // Si había un guardado pendiente, ejecutarlo ahora con estado fresco
            if (savePending.compareAndSet(true, false)) {
                BattleFrontier.LOGGER.debug("[ArenaStorage] Ejecutando guardado pendiente.");
                saveAsync(source);
            }
        }
    }
}
