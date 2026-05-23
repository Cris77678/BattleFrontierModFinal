package com.tuservidor.battlefrontier.export;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.battlefrontier.model.TrainerExport;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ExportSession {

    private static final ConcurrentHashMap<UUID, ExportSession> sessions = new ConcurrentHashMap<>();

    private final UUID         playerUuid;
    private       TrainerExport draft;
    // Lista de Pokemon reales para mostrar sprites en la GUI
    private       List<Pokemon> realPokemon;

    public ExportSession(UUID playerUuid, TrainerExport draft, List<Pokemon> realPokemon) {
        this.playerUuid   = playerUuid;
        this.draft        = draft;
        this.realPokemon  = realPokemon != null ? realPokemon : List.of();
    }

    public UUID          getPlayerUuid()  { return playerUuid; }
    public TrainerExport getDraft()       { return draft; }
    public void          setDraft(TrainerExport d) { this.draft = d; }
    public List<Pokemon> getRealPokemon() { return realPokemon; }

    public static ExportSession start(UUID uuid, TrainerExport draft, List<Pokemon> realPokemon) {
        ExportSession s = new ExportSession(uuid, draft, realPokemon);
        sessions.put(uuid, s);
        return s;
    }

    /** Compatibilidad — sin Pokemon reales */
    public static ExportSession start(UUID uuid, TrainerExport draft) {
        return start(uuid, draft, List.of());
    }

    public static ExportSession get(UUID uuid)   { return sessions.get(uuid); }
    public static void          clear(UUID uuid) { sessions.remove(uuid); }
}
