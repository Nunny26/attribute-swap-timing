package dev.swaptiming.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.swaptiming.SwapHooks;
import dev.swaptiming.input.PressTimed;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow
	@Final
	public Options options;

	@Shadow
	public LocalPlayer player;

	/** Hotbar number keys. */
	@WrapOperation(
			method = "handleKeybinds",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V"))
	private void swaptiming$onHotbarKey(Inventory inventory, int slot, Operation<Void> original) {
		int oldSlot = inventory.getSelectedSlot();
		original.call(inventory, slot);

		if (oldSlot != slot) {
			SwapHooks.onHotbarKey(options.keyHotbarSlots[slot], slot);
		}
	}

	/** Vanilla throws away attack clicks while an item is in use. This is the check right before it does. */
	@ModifyExpressionValue(
			method = "handleKeybinds",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0))
	private boolean swaptiming$onUsingItem(boolean usingItem) {
		if (usingItem && ((PressTimed) options.keyAttack).swaptiming$isWaiting()) {
			SwapHooks.onAttackWhileUsingItem(player);
		}

		return usingItem;
	}

	/** Attacks that vanilla cancels because a spear is not charged. */
	@ModifyExpressionValue(
			method = "startAttack",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;cannotAttackWithItem(Lnet/minecraft/world/item/ItemStack;I)Z"))
	private boolean swaptiming$onAttackRefused(boolean refused) {
		if (refused) {
			SwapHooks.onAttackRefused(player);
		}

		return refused;
	}

	/** Clicks with anything but a spear end up here. Hits on an entity are recorded when their packet is sent. */
	@ModifyExpressionValue(
			method = "startAttack",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/HitResult;getType()Lnet/minecraft/world/phys/HitResult$Type;"))
	private HitResult.Type swaptiming$onSwing(HitResult.Type type) {
		if (type != HitResult.Type.ENTITY) {
			SwapHooks.onAttackMissed();
		}

		return type;
	}
}
