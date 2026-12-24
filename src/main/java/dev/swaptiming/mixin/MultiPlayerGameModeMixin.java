package dev.swaptiming.mixin;

import dev.swaptiming.SwapHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.PiercingWeapon;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The three places where the packets that decide an attribute swap are sent. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	/** The slot the server currently knows about. */
	@Shadow
	private int carriedIndex;

	/** ServerboundSetCarriedItemPacket. Runs only when the slot really changed, just before the old one is forgotten. */
	@Inject(
			method = "ensureHasSentCarriedItem",
			at = @At(
					value = "FIELD",
					target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;carriedIndex:I",
					opcode = Opcodes.PUTFIELD))
	private void swaptiming$onSlotPacket(CallbackInfo ci) {
		Inventory inventory = minecraft.player.getInventory();
		SwapHooks.onSlotPacket(inventory, carriedIndex, inventory.getSelectedSlot());
	}

	/** ServerboundInteractPacket (attack). Runs after the slot packet and before the attack packet. */
	@Inject(
			method = "attack",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;ensureHasSentCarriedItem()V",
					shift = At.Shift.AFTER))
	private void swaptiming$onAttack(Player player, Entity target, CallbackInfo ci) {
		SwapHooks.onAttack(player);
	}

	/** ServerboundPlayerActionPacket (STAB), which spears send instead of the attack packet. */
	@Inject(
			method = "piercingAttack",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;ensureHasSentCarriedItem()V",
					shift = At.Shift.AFTER))
	private void swaptiming$onStab(PiercingWeapon weapon, CallbackInfo ci) {
		SwapHooks.onStab(minecraft.player);
	}
}
