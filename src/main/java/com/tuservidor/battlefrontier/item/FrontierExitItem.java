package com.tuservidor.battlefrontier.item;

import com.tuservidor.battlefrontier.round.FrontierManager;
import com.tuservidor.battlefrontier.round.FrontierSession;
import com.tuservidor.battlefrontier.round.InventoryBackup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.UUID;

/**
 * Ítem de obsidiana que se da al jugador al entrar al Frente de Batalla.
 * Click derecho → llama a abortSession (que restaura inventario + equipo).
 * El tick watcher lo reinserta en slot 8 si desaparece.
 */
public class FrontierExitItem {

    public static final String TAG_KEY = "bf_exit_item";

    public static ItemStack create() {
        ItemStack stack = new ItemStack(Items.OBSIDIAN);
        stack.set(DataComponents.CUSTOM_NAME,
            Component.literal("§4§l✖ Salir del Frente de Batalla")
                .withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            (Component) Component.literal("§7Click derecho para §cabandonar§7 la sesión.")
                .withStyle(s -> s.withItalic(false)),
            (Component) Component.literal("§7Tu inventario y equipo serán restaurados.")
                .withStyle(s -> s.withItalic(false)),
            (Component) Component.literal("§8No se puede tirar, guardar ni intercambiar.")
                .withStyle(s -> s.withItalic(false))
        )));
        net.minecraft.nbt.CompoundTag exitTag = new net.minecraft.nbt.CompoundTag();
        exitTag.putBoolean(TAG_KEY, true);
        stack.set(DataComponents.CUSTOM_DATA,
            net.minecraft.world.item.component.CustomData.of(exitTag));
        return stack;
    }

    public static boolean is(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        return data.copyTag().getBoolean(TAG_KEY);
    }

    /** Da el ítem de salida al jugador en el slot 8 (último hotbar). */
    public static void give(ServerPlayer player) {
        // Si ya hay uno en el inventario, no duplicar
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (is(inv.getItem(i))) return;
        }
        inv.setItem(8, create());
    }

    /**
     * Click derecho con el ítem de salida. MAIN THREAD.
     * Delega todo a abortSession para que no haya doble-restauración de inventario.
     */
    public static void executeExit(ServerPlayer player) {
        UUID uuid = player.getUUID();
        FrontierSession session = FrontierSession.get(uuid);

        if (session == null) {
            // Sin sesión activa: solo restaurar si hay backup pendiente
            if (InventoryBackup.exists(uuid)) {
                InventoryBackup.restore(player);
                player.sendSystemMessage(Component.literal(
                    "§e[Frente de Batalla] §7Tu inventario fue restaurado."));
            } else {
                player.sendSystemMessage(Component.literal(
                    "§7[Frente de Batalla] No tienes una sesión activa."));
            }
            return;
        }

        // abortSession restaura inventario, equipo, libera arena y envía mensaje
        FrontierManager.abortSession(player, session);
    }
}
