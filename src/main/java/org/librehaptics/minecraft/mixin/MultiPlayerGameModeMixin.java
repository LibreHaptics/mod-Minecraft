package org.librehaptics.minecraft.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.librehaptics.minecraft.LibreHapticsMod;
import org.librehaptics.minecraft.haptics.PlayerHapticsController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks local player combat swings, block mining &amp; breaking, weapon firing, and item throws.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {

    @Unique
    private BlockState librehaptics$pendingBrokenState;

    @Inject(method = "attack", at = @At("HEAD"))
    private void librehaptics$onAttack(Player player, Entity target, CallbackInfo ci) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            LocalPlayer local = Minecraft.getInstance().player;
            if (local == null || player != local) return;
            ctrl.onMeleeAttack(local, target);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("MultiPlayerGameMode.attack", t);
        }
    }

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"))
    private void librehaptics$onContinueDestroyBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;
            ctrl.onMiningTick(mc.player, mc.level, pos);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("MultiPlayerGameMode.continueDestroyBlock", t);
        }
    }

    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void librehaptics$captureBlockBeforeDestroy(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        try {
            ClientLevel level = Minecraft.getInstance().level;
            librehaptics$pendingBrokenState = (level != null && pos != null) ? level.getBlockState(pos) : null;
        } catch (Throwable t) {
            librehaptics$pendingBrokenState = null;
            LibreHapticsMod.logHookError("MultiPlayerGameMode.destroyBlock.HEAD", t);
        }
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void librehaptics$onDestroyBlockReturn(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        BlockState state = librehaptics$pendingBrokenState;
        librehaptics$pendingBrokenState = null;
        try {
            if (!Boolean.TRUE.equals(cir.getReturnValue())) {
                return;
            }
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;
            ctrl.onBlockBroken(mc.player, mc.level, pos, state);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("MultiPlayerGameMode.destroyBlock.RETURN", t);
        }
    }

    @Inject(method = "useItem", at = @At("HEAD"))
    private void librehaptics$onUseItem(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            LocalPlayer local = Minecraft.getInstance().player;
            if (local == null || player != local) return;
            ctrl.onUseItem(local, hand);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("MultiPlayerGameMode.useItem", t);
        }
    }

    @Inject(method = "releaseUsingItem", at = @At("HEAD"))
    private void librehaptics$onReleaseUsingItem(Player player, CallbackInfo ci) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            LocalPlayer local = Minecraft.getInstance().player;
            if (local == null || player != local) return;
            ctrl.onReleaseUsingItem(local);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("MultiPlayerGameMode.releaseUsingItem", t);
        }
    }
}
