package org.librehaptics.minecraft.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.librehaptics.minecraft.LibreHapticsMod;
import org.librehaptics.minecraft.haptics.PlayerHapticsController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks food &amp; potion consumption completion and client-side damage events strictly for the local player.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Inject(method = "completeUsingItem", at = @At("HEAD"))
    private void librehaptics$onCompleteUsingItem(CallbackInfo ci) {
        try {
            if (!((Object) this instanceof LocalPlayer self)) {
                return;
            }
            if (self != Minecraft.getInstance().player) {
                return;
            }
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            ItemStack using = self.getUseItem();
            if (!using.isEmpty()) {
                ctrl.onConsumeComplete(self, using.copy());
            }
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("LivingEntity.completeUsingItem", t);
        }
    }

    @Inject(method = "handleDamageEvent", at = @At("HEAD"))
    private void librehaptics$onLivingHandleDamageEvent(DamageSource source, CallbackInfo ci) {
        try {
            if (!((Object) this instanceof LocalPlayer self)) {
                return;
            }
            if (self != Minecraft.getInstance().player) {
                return;
            }
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            ctrl.onDamageEventPacket(self, source, source != null ? source.getSourcePosition() : null);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("LivingEntity.handleDamageEvent", t);
        }
    }
}
