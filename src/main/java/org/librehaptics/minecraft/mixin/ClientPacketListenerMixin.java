package org.librehaptics.minecraft.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
//? if >=1.21.5 {
/*import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;
*///?}
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
//? if >=26.2 {
/*import net.minecraft.world.entity.EntityTypes;
*///?} else {
import net.minecraft.world.entity.EntityType;
//?}
import net.minecraft.world.phys.Vec3;
import org.librehaptics.minecraft.LibreHapticsMod;
import org.librehaptics.minecraft.haptics.PlayerHapticsController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks network game events on the client thread for directional damage sources, explosions,
 * nearby lightning bolts, Totem of Undying activation, and (on MC 1.21.5+) shield block sounds.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void librehaptics$onDamageEvent(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null) return;

            // Strict local-player guard
            if (packet.entityId() != player.getId()) {
                return;
            }
            DamageSource source = packet.getSource(level);
            Vec3 srcPos = packet.sourcePosition().orElse(source != null ? source.getSourcePosition() : null);
            ctrl.onDamageEventPacket(player, source, srcPos);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("ClientPacketListener.handleDamageEvent", t);
        }
    }

    @Inject(method = "handleExplosion", at = @At("TAIL"))
    private void librehaptics$onExplosion(ClientboundExplodePacket packet, CallbackInfo ci) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return;
            //? if >=1.21.2 {
            Vec3 center = packet.center();
            //?} else {
            /*Vec3 center = new Vec3(packet.getX(), packet.getY(), packet.getZ());
            *///?}
            ctrl.onExplosion(player, center);
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("ClientPacketListener.handleExplosion", t);
        }
    }

    @Inject(method = "handleAddEntity", at = @At("TAIL"))
    private void librehaptics$onAddEntity(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        try {
            //? if >=26.2 {
            /*if (packet.getType() != EntityTypes.LIGHTNING_BOLT) {
            *///?} else {
            if (packet.getType() != EntityType.LIGHTNING_BOLT) {
            //?}
                return;
            }
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return;
            ctrl.onLightningSpawn(player, packet.getX(), packet.getY(), packet.getZ());
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("ClientPacketListener.handleAddEntity", t);
        }
    }

    @Inject(method = "handleEntityEvent", at = @At("TAIL"))
    private void librehaptics$onEntityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        try {
            //? if >=1.21.2 {
            byte totemEvent = EntityEvent.PROTECTED_FROM_DEATH;
            //?} else {
            /*byte totemEvent = EntityEvent.TALISMAN_ACTIVATE;
            *///?}
            if (packet.getEventId() != totemEvent) {
                return;
            }
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null) return;
            Entity target = packet.getEntity(level);
            if (target == player) {
                ctrl.onLocalPlayerEntityEvent(player, packet.getEventId());
            }
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("ClientPacketListener.handleEntityEvent", t);
        }
    }

    //? if >=1.21.5 {
    /*@Inject(method = "handleSoundEvent", at = @At("TAIL"))
    private void librehaptics$onSoundEvent(ClientboundSoundPacket packet, CallbackInfo ci) {
        try {
            PlayerHapticsController ctrl = LibreHapticsMod.getController();
            if (ctrl == null) return;
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return;
            boolean blocked = packet.getSound().value().equals(SoundEvents.SHIELD_BLOCK.value());
            boolean broken = !blocked && packet.getSound().value().equals(SoundEvents.SHIELD_BREAK.value());
            if (!blocked && !broken) {
                return;
            }
            double dx = packet.getX() - player.getX();
            double dy = packet.getY() - player.getY();
            double dz = packet.getZ() - player.getZ();
            boolean holdingShield = player.isBlocking()
                    || player.getMainHandItem().is(Items.SHIELD)
                    || player.getOffhandItem().is(Items.SHIELD);
            if ((dx * dx + dy * dy + dz * dz) <= 6.25 && holdingShield) {
                ctrl.onShieldBlock(player, broken);
            }
        } catch (Throwable t) {
            LibreHapticsMod.logHookError("ClientPacketListener.handleSoundEvent", t);
        }
    }
    *///?}
}
