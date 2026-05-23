package com.tuservidor.battlefrontier.mixin;

import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.tuservidor.battlefrontier.npc.FrontierNpcSpawner;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bloquea TODO daño a los NPCs del Frente de Batalla (tag bf_frontier).
 * setInvulnerable(true) no es suficiente — jugadores en creative pueden
 * seguir golpeando al NPC y causar bugs en la batalla activa.
 */
@Mixin(LivingEntity.class)
public abstract class NpcInvulnerableMixin {

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void bf_blockFrontierNpcDamage(DamageSource source, float amount,
                                            CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof NPCEntity npc
                && npc.getTags().contains(FrontierNpcSpawner.FRONTIER_TAG)) {
            cir.setReturnValue(false);
        }
    }
}
