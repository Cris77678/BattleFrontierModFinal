package com.tuservidor.battlefrontier.gui;

import com.tuservidor.battlefrontier.BattleFrontier;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Listener de chat para capturar input de texto en flujos de GUI admin.
 *
 * Patrón:
 *   1. Admin cierra GUI y el código llama FrontierAdminChatListener.awaitName(admin, callback).
 *   2. El siguiente mensaje del admin en el chat (que no empiece con /) es capturado.
 *   3. Se llama callback.accept(texto) en el main thread del servidor.
 *   4. El mensaje es cancelado (no se muestra al chat público).
 *
 * DISEÑO DE HILOS:
 *  - awaitName() → cualquier hilo (solo modifica ConcurrentHashMap).
 *  - El listener de chat es llamado por Fabric en el server thread.
 *  - El callback se ejecuta en main thread — seguro para abrir GUIs y teleportar.
 *
 * Registro: llamar FrontierAdminChatListener.register() una vez en onInitializeServer().
 */
public class FrontierAdminChatListener {

    // uuid → callback pendiente para el próximo mensaje del admin
    private static final ConcurrentHashMap<UUID, Consumer<String>> pending = new ConcurrentHashMap<>();

    /**
     * Registra el listener en el evento de chat de Fabric.
     * Llamar UNA vez en BattleFrontier.onInitializeServer().
     */
    public static void register() {
        // ALLOW_CHAT_MESSAGE se dispara cuando el servidor está a punto de procesar el mensaje.
        // Retornar false cancela la difusión del mensaje al chat público.
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            UUID uuid = sender.getUUID();
            Consumer<String> callback = pending.remove(uuid);
            if (callback == null) return true; // sin pendiente — dejar pasar normal

            String text = message.decoratedContent().getString().trim();
            // Ejecutar callback en main thread con el texto del mensaje
            BattleFrontier.SERVER.execute(() -> {
                try {
                    callback.accept(text);
                } catch (Exception e) {
                    BattleFrontier.LOGGER.error("[AdminChatListener] Error en callback de chat para {}", uuid, e);
                    sender.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "§c[Frente] Error procesando input. Intenta de nuevo."));
                }
            });
            return false; // cancelar — el texto es input del admin, no chat público
        });
        BattleFrontier.LOGGER.info("[AdminChatListener] Registrado.");
    }

    /**
     * Registra un callback que será invocado con el próximo mensaje de chat del jugador.
     *
     * @param admin    El administrador que está ingresando texto.
     * @param callback Se llama en main thread con el texto que el admin escriba.
     *                 Recibe "cancel" si el admin escribe "cancel".
     */
    public static void awaitName(ServerPlayer admin, Consumer<String> callback) {
        pending.put(admin.getUUID(), callback);
    }

    /** Cancela cualquier espera pendiente del admin (p.ej. al desconectarse). */
    public static void cancel(UUID uuid) {
        pending.remove(uuid);
    }

    /** Devuelve true si hay una espera pendiente para el jugador. */
    public static boolean hasPending(UUID uuid) {
        return pending.containsKey(uuid);
    }
}
