package com.tuservidor.battlefrontier.round;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.battlefrontier.config.FrontierConfig;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sesión activa de un jugador en el Frente de Batalla.
 * Sin Lombok — getters/setters explícitos.
 */
public class FrontierSession {

    public enum State {
        CHOOSING_STARTER, ROUND_ACTIVE, CHOOSING_STEAL, CHOOSING_REPLACE, COMPLETED, FAILED
    }

    private static final ConcurrentHashMap<UUID, FrontierSession> sessions = new ConcurrentHashMap<>();

    private final UUID   playerUuid;
    private int          currentRound = 1;
    private State        state        = State.CHOOSING_STARTER;
    private List<Pokemon> rentalTeam  = new ArrayList<>();
    private List<Pokemon> lastNpcTeam = new ArrayList<>();
    private String       currentTrainerId;
    private String       lastTrainerId;
    private UUID         activeNpcEntityUuid;
    private Pokemon      pendingSteal;
    private List<Pokemon> savedParty  = new ArrayList<>();

    public FrontierSession(UUID playerUuid) {
        this.playerUuid = playerUuid;
    }

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public UUID          getPlayerUuid()              { return playerUuid; }
    public int           getCurrentRound()            { return currentRound; }
    public void          setCurrentRound(int v)       { this.currentRound = v; }
    public State         getState()                   { return state; }
    public void          setState(State v)            { this.state = v; }
    public List<Pokemon> getRentalTeam()              { return rentalTeam; }
    public void          setRentalTeam(List<Pokemon> v){ this.rentalTeam = v; }
    public List<Pokemon> getLastNpcTeam()             { return lastNpcTeam; }
    public void          setLastNpcTeam(List<Pokemon> v){ this.lastNpcTeam = v; }
    public String        getCurrentTrainerId()        { return currentTrainerId; }
    public void          setCurrentTrainerId(String v){ this.currentTrainerId = v; }
    public String        getLastTrainerId()           { return lastTrainerId; }
    public void          setLastTrainerId(String v)   { this.lastTrainerId = v; }
    public UUID          getActiveNpcEntityUuid()     { return activeNpcEntityUuid; }
    public void          setActiveNpcEntityUuid(UUID v){ this.activeNpcEntityUuid = v; }
    public Pokemon       getPendingSteal()            { return pendingSteal; }
    public void          setPendingSteal(Pokemon v)   { this.pendingSteal = v; }
    public List<Pokemon> getSavedParty()              { return savedParty; }
    public void          setSavedParty(List<Pokemon> v){ this.savedParty = v; }

    // ── Static factory / registry ─────────────────────────────────────────────

    public static FrontierSession start(UUID uuid) {
        FrontierSession s = new FrontierSession(uuid);
        sessions.put(uuid, s);
        return s;
    }

    public static FrontierSession get(UUID uuid)   { return sessions.get(uuid); }
    public static boolean has(UUID uuid)           { return sessions.containsKey(uuid); }
    public static void remove(UUID uuid)           { sessions.remove(uuid); }
    public static Collection<FrontierSession> all(){ return sessions.values(); }

    public static FrontierSession getByNpc(UUID npcUuid) {
        for (FrontierSession s : sessions.values())
            if (npcUuid.equals(s.activeNpcEntityUuid)) return s;
        return null;
    }

    public static FrontierSession getByTrainer(String trainerId) {
        for (FrontierSession s : sessions.values())
            if (trainerId.equals(s.currentTrainerId)) return s;
        return null;
    }

    // ── Game logic helpers ────────────────────────────────────────────────────

    public int getTotalRounds()  { return FrontierConfig.get().getTotalRounds(); }
    public boolean isLastRound() { return currentRound >= getTotalRounds(); }

    public void advanceRound() {
        currentRound++;
        activeNpcEntityUuid = null;
        lastTrainerId = currentTrainerId;
        currentTrainerId = null;
        lastNpcTeam.clear();
        pendingSteal = null;
    }
}
