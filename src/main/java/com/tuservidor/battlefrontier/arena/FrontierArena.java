package com.tuservidor.battlefrontier.arena;

import java.time.Instant;
import java.util.UUID;

/**
 * Representa una arena individual del Frente de Batalla.
 * Sin Lombok — getters/setters explícitos para máxima compatibilidad con javac.
 */
public class FrontierArena {

    public enum Status {
        INACTIVE,
        ACTIVE,
        IN_USE
    }

    // ── Identidad ─────────────────────────────────────────────────────────────
    private String  name;
    private UUID    ownerUuid;

    // ── Dimensión ─────────────────────────────────────────────────────────────
    private String  worldKey;

    // ── Posiciones jugador ────────────────────────────────────────────────────
    private double  playerSpawnX, playerSpawnY, playerSpawnZ;
    private float   playerSpawnYaw, playerSpawnPitch;

    // ── Posición NPC ──────────────────────────────────────────────────────────
    private double  npcSpawnX, npcSpawnY, npcSpawnZ;
    private float   npcSpawnYaw;

    // ── Centro ────────────────────────────────────────────────────────────────
    private double  centerX, centerY, centerZ;

    // ── Zona de confinamiento ─────────────────────────────────────────────────
    private double  corner1X, corner1Y, corner1Z;
    private double  corner2X, corner2Y, corner2Z;

    // ── Entrenador y estado ───────────────────────────────────────────────────
    private String  assignedTrainerId;
    private Status  status = Status.INACTIVE;
    private UUID    currentPlayerUuid;

    // ── Metadatos ─────────────────────────────────────────────────────────────
    private long    createdEpoch = Instant.now().getEpochSecond();

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public String getName()           { return name; }
    public void   setName(String v)   { this.name = v; }

    public UUID   getOwnerUuid()      { return ownerUuid; }
    public void   setOwnerUuid(UUID v){ this.ownerUuid = v; }

    public String getWorldKey()       { return worldKey; }
    public void   setWorldKey(String v){ this.worldKey = v; }

    public double getPlayerSpawnX()   { return playerSpawnX; }
    public void   setPlayerSpawnX(double v){ this.playerSpawnX = v; }
    public double getPlayerSpawnY()   { return playerSpawnY; }
    public void   setPlayerSpawnY(double v){ this.playerSpawnY = v; }
    public double getPlayerSpawnZ()   { return playerSpawnZ; }
    public void   setPlayerSpawnZ(double v){ this.playerSpawnZ = v; }
    public float  getPlayerSpawnYaw() { return playerSpawnYaw; }
    public void   setPlayerSpawnYaw(float v){ this.playerSpawnYaw = v; }
    public float  getPlayerSpawnPitch(){ return playerSpawnPitch; }
    public void   setPlayerSpawnPitch(float v){ this.playerSpawnPitch = v; }

    public double getNpcSpawnX()      { return npcSpawnX; }
    public void   setNpcSpawnX(double v){ this.npcSpawnX = v; }
    public double getNpcSpawnY()      { return npcSpawnY; }
    public void   setNpcSpawnY(double v){ this.npcSpawnY = v; }
    public double getNpcSpawnZ()      { return npcSpawnZ; }
    public void   setNpcSpawnZ(double v){ this.npcSpawnZ = v; }
    public float  getNpcSpawnYaw()    { return npcSpawnYaw; }
    public void   setNpcSpawnYaw(float v){ this.npcSpawnYaw = v; }

    public double getCenterX()        { return centerX; }
    public void   setCenterX(double v){ this.centerX = v; }
    public double getCenterY()        { return centerY; }
    public void   setCenterY(double v){ this.centerY = v; }
    public double getCenterZ()        { return centerZ; }
    public void   setCenterZ(double v){ this.centerZ = v; }

    public double getCorner1X()       { return corner1X; }
    public void   setCorner1X(double v){ this.corner1X = v; }
    public double getCorner1Y()       { return corner1Y; }
    public void   setCorner1Y(double v){ this.corner1Y = v; }
    public double getCorner1Z()       { return corner1Z; }
    public void   setCorner1Z(double v){ this.corner1Z = v; }
    public double getCorner2X()       { return corner2X; }
    public void   setCorner2X(double v){ this.corner2X = v; }
    public double getCorner2Y()       { return corner2Y; }
    public void   setCorner2Y(double v){ this.corner2Y = v; }
    public double getCorner2Z()       { return corner2Z; }
    public void   setCorner2Z(double v){ this.corner2Z = v; }

    public String getAssignedTrainerId()         { return assignedTrainerId; }
    public void   setAssignedTrainerId(String v) { this.assignedTrainerId = v; }

    public Status getStatus()         { return status; }
    public void   setStatus(Status v) { this.status = v; }

    public UUID   getCurrentPlayerUuid()       { return currentPlayerUuid; }
    public void   setCurrentPlayerUuid(UUID v) { this.currentPlayerUuid = v; }

    public long   getCreatedEpoch()        { return createdEpoch; }
    public void   setCreatedEpoch(long v)  { this.createdEpoch = v; }

    // ── Validación ────────────────────────────────────────────────────────────

    public String validate() {
        if (name == null || name.isBlank())         return "Falta nombre de arena";
        if (worldKey == null || worldKey.isBlank())  return "Falta dimensión (worldKey)";
        if (!hasPlayerSpawn())                       return "Falta spawn del jugador";
        if (!hasNpcSpawn())                          return "Falta spawn del NPC";
        return null;
    }

    public boolean hasPlayerSpawn() {
        return playerSpawnY != 0 || playerSpawnX != 0 || playerSpawnZ != 0;
    }

    public boolean hasNpcSpawn() {
        return npcSpawnY != 0 || npcSpawnX != 0 || npcSpawnZ != 0;
    }

    public boolean hasZone() {
        return (corner1X != corner2X) || (corner1Z != corner2Z);
    }

    public boolean isOccupied() {
        return status == Status.IN_USE && currentPlayerUuid != null;
    }

    public boolean isInZone(double x, double y, double z) {
        if (!hasZone()) return true;
        double minX = Math.min(corner1X, corner2X), maxX = Math.max(corner1X, corner2X);
        double minY = Math.min(corner1Y, corner2Y), maxY = Math.max(corner1Y, corner2Y);
        double minZ = Math.min(corner1Z, corner2Z), maxZ = Math.max(corner1Z, corner2Z);
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    // ── Ciclo de vida ─────────────────────────────────────────────────────────

    public void occupy(UUID playerUuid) {
        this.currentPlayerUuid = playerUuid;
        this.status = Status.IN_USE;
    }

    public void release() {
        this.currentPlayerUuid = null;
        this.status = Status.ACTIVE;
    }

    // ── Helpers de spawn ──────────────────────────────────────────────────────

    public net.minecraft.world.phys.Vec3 getPlayerSpawnVec() {
        return new net.minecraft.world.phys.Vec3(playerSpawnX, playerSpawnY, playerSpawnZ);
    }

    public net.minecraft.world.phys.Vec3 getNpcSpawnVec() {
        return new net.minecraft.world.phys.Vec3(npcSpawnX, npcSpawnY, npcSpawnZ);
    }

    public void setPlayerSpawnFrom(net.minecraft.server.level.ServerPlayer p) {
        playerSpawnX = p.getX(); playerSpawnY = p.getY(); playerSpawnZ = p.getZ();
        playerSpawnYaw = p.getYRot(); playerSpawnPitch = p.getXRot();
        worldKey = p.level().dimension().location().toString();
    }

    public void setNpcSpawnFrom(net.minecraft.server.level.ServerPlayer p) {
        npcSpawnX = p.getX(); npcSpawnY = p.getY(); npcSpawnZ = p.getZ();
        npcSpawnYaw = p.getYRot();
        if (worldKey == null) worldKey = p.level().dimension().location().toString();
    }

    public void setCenterFrom(net.minecraft.server.level.ServerPlayer p) {
        centerX = p.getX(); centerY = p.getY(); centerZ = p.getZ();
    }

    public void setCorner1From(net.minecraft.server.level.ServerPlayer p) {
        corner1X = p.getX(); corner1Y = p.getY(); corner1Z = p.getZ();
    }

    public void setCorner2From(net.minecraft.server.level.ServerPlayer p) {
        corner2X = p.getX(); corner2Y = p.getY(); corner2Z = p.getZ();
    }
}
