package com.tuservidor.battlefrontier.mixin;

import com.tuservidor.battlefrontier.round.FrontierSession;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepta TODOS los comandos de jugadores con sesión activa en el Frente de Batalla.
 * Solo se permite: /frontier (para poder salir), /f (alias de frontier si existe).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class CommandBlockMixin {

    @Shadow
    public ServerPlayer player;

    /**
     * Whitelist: solo se permite el comando raíz "frontier".
     * Todos sus subcomandos (gui, start, leave, info) son parte de él — el root
     * token es siempre "frontier", así que basta con comprobar ese.
     */
    private static final java.util.Set<String> ALLOWED = java.util.Set.of("frontier");

    @Inject(method = "handleChatCommand", at = @At("HEAD"), cancellable = true)
    private void bf_blockCommand(net.minecraft.network.protocol.game.ServerboundChatCommandPacket packet,
                                  CallbackInfo ci) {
        interceptCommand(packet.command(), ci);
    }

    private void interceptCommand(String command, CallbackInfo ci) {
        if (player == null) return;
        if (!FrontierSession.has(player.getUUID())) return;

        // Extraer el root token — el string ya viene sin el "/" inicial en 1.21
        String cmd = command.trim().toLowerCase();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        String root = cmd.split("\\s+")[0];

        if (!ALLOWED.contains(root)) {
            player.sendSystemMessage(Component.literal(
                "§c[Frente de Batalla] §7No puedes usar comandos durante una sesión activa."));
            ci.cancel();
        }
    }
}
