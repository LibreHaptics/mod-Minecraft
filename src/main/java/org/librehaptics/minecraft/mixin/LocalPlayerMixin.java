package org.librehaptics.minecraft.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.librehaptics.minecraft.LibreHapticsMod;
import org.librehaptics.minecraft.haptics.PlayerHapticsController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks local player health drops and entity status bytes (equipment break / shield events).
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {

    @Inject(method = "hurtTo", at = @At("HEAD"))
    private void librehaptics$onHurtTo(float health, CallbackInfo ci) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            LocalPlayer self = (LocalPlayer) (Object) this;
            if (self != Minecraft.getInstance().player) return;
            ctrl.onPlayerHurtTo(self, health);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("LocalPlayer.hurtTo", t);
        }
    }

    @Inject(method = "handleEntityEvent", at = @At("HEAD"))
    private void librehaptics$onHandleEntityEvent(byte id, CallbackInfo ci) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            LocalPlayer self = (LocalPlayer) (Object) this;
            if (self != Minecraft.getInstance().player) return;
            ctrl.onLocalPlayerEntityEvent(self, id);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("LocalPlayer.handleEntityEvent", t);
        }
    }
}
