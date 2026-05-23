package com.tuservidor.battlefrontier.round;

import com.tuservidor.battlefrontier.BattleFrontier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.nio.file.*;
import java.util.UUID;

/**
 * Guarda y restaura el inventario completo del jugador.
 *
 * Usa el mismo patrón que Minecraft usa internamente para guardar
 * el inventario del jugador en playerdata/<uuid>.dat:
 *   - save:    ItemStack.save(registryAccess) → CompoundTag
 *   - restore: ItemStack.parseOptional(registryAccess, tag)
 *
 * El método saveOptional tenía bugs con DataComponents en 1.21 —
 * save() garantiza que el tag siempre tiene datos válidos.
 *
 * Almacenamiento: config/battlefrontier/inventories/<uuid>.dat
 */
public class InventoryBackup {

    private static final String DIR = "config/battlefrontier/inventories/";

    // ── Guardar ───────────────────────────────────────────────────────────────

    /**
     * Guarda el inventario actual del jugador en disco y limpia el inventario.
     * Llamar ANTES de dar el ítem de salida.
     */
    public static void save(ServerPlayer player) {
        UUID uuid = player.getUUID();
        try {
            Files.createDirectories(Path.of(DIR));

            CompoundTag root = new CompoundTag();
            root.putInt("DataVersion",
                net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion());

            var inv = player.getInventory();
            ListTag items = new ListTag();

            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.isEmpty()) continue;

                // Excluir el ítem de salida del Frontier
                if (isFrontierExitItem(stack)) {
                    BattleFrontier.LOGGER.info("[Frontier] Slot {} contiene bf_exit_item — excluido del backup", i);
                    continue;
                }

                // Usar save() — método interno de Minecraft para serializar ItemStack.
                // Más robusto que saveOptional() con DataComponents en 1.21.
                CompoundTag entry = new CompoundTag();
                entry.putInt("Slot", i);
                CompoundTag itemTag = (CompoundTag) stack.save(player.registryAccess());
                entry.put("Item", itemTag);
                items.add(entry);
            }
            root.put("Items", items);

            NbtIo.writeCompressed(root, Path.of(DIR + uuid + ".dat"));
            BattleFrontier.LOGGER.info("[Frontier] Inventario guardado para {} ({} slots)", uuid, items.size());

            // Limpiar inventario tras guardar
            inv.clearContent();

        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Error guardando inventario de {}", uuid, e);
        }
    }

    // ── Restaurar ─────────────────────────────────────────────────────────────

    /**
     * Restaura el inventario guardado. Limpia el inventario SÓLO si el archivo
     * existe y es válido — evita borrar el inventario por un error de lectura.
     */
    public static void restore(ServerPlayer player) {
        UUID uuid = player.getUUID();
        Path file = Path.of(DIR + uuid + ".dat");

        if (!Files.exists(file)) {
            BattleFrontier.LOGGER.warn("[Frontier] No hay backup de inventario para {} — nada que restaurar", uuid);
            return;
        }

        try {
            CompoundTag root = NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            ListTag items = root.getList("Items", 10); // 10 = TAG_Compound

            if (items.isEmpty()) {
                // El backup existe pero estaba vacío (inventario vacío al entrar)
                BattleFrontier.LOGGER.info("[Frontier] Backup de {} estaba vacío — limpiando inventario", uuid);
                player.getInventory().clearContent();
                Files.deleteIfExists(file);
                return;
            }

            // Parsear todos los items PRIMERO — si falla alguno, mejor saberlo
            // antes de limpiar el inventario actual.
            var parsedItems = new java.util.ArrayList<SlotItem>();
            int parseErrors = 0;
            for (int i = 0; i < items.size(); i++) {
                CompoundTag entry = items.getCompound(i);
                int slot = entry.getInt("Slot");
                CompoundTag itemTag = entry.getCompound("Item");

                if (itemTag.isEmpty()) { parseErrors++; continue; }

                // parseOptional es seguro — devuelve EMPTY si el tag es inválido
                ItemStack stack = ItemStack.parseOptional(player.registryAccess(), itemTag);

                if (stack.isEmpty()) { parseErrors++; continue; }

                // Nunca restaurar el ítem de salida
                if (isFrontierExitItem(stack)) {
                    BattleFrontier.LOGGER.warn("[Frontier] bf_exit_item en backup de {} — descartado", uuid);
                    continue;
                }

                if (slot >= 0 && slot < player.getInventory().getContainerSize()) {
                    parsedItems.add(new SlotItem(slot, stack));
                }
            }

            if (parseErrors > 0) {
                BattleFrontier.LOGGER.warn("[Frontier] {} items no pudieron parsearse del backup de {}", parseErrors, uuid);
            }

            // Solo ahora limpiamos el inventario — ya sabemos que tenemos datos válidos
            player.getInventory().clearContent();

            for (SlotItem si : parsedItems) {
                player.getInventory().setItem(si.slot, si.stack);
            }

            BattleFrontier.LOGGER.info("[Frontier] Inventario restaurado para {} ({}/{} items)",
                uuid, parsedItems.size(), items.size());
            Files.deleteIfExists(file);

        } catch (Exception e) {
            BattleFrontier.LOGGER.error("[Frontier] Error restaurando inventario de {} — inventario NO borrado", uuid, e);
            // NO llamamos clearContent() aquí — si falló la lectura, el jugador
            // conserva lo que tenga en el inventario en este momento.
        }
    }

    // ── Utilidades ────────────────────────────────────────────────────────────

    public static boolean exists(UUID uuid) {
        return Files.exists(Path.of(DIR + uuid + ".dat"));
    }

    public static void delete(UUID uuid) {
        try { Files.deleteIfExists(Path.of(DIR + uuid + ".dat")); }
        catch (Exception ignored) {}
    }

    private static boolean isFrontierExitItem(ItemStack stack) {
        try {
            var customData = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            return customData != null
                && customData.copyTag().getBoolean(
                    com.tuservidor.battlefrontier.item.FrontierExitItem.TAG_KEY);
        } catch (Exception e) {
            return false;
        }
    }

    private record SlotItem(int slot, ItemStack stack) {}
}
