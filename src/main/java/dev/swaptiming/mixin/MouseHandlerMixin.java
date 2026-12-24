package dev.swaptiming.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.swaptiming.SwapHooks;
import net.minecraft.client.MouseHandler;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	/** Scroll wheel. Runs between ticks, as soon as the wheel moves. */
	@WrapOperation(
			method = "onScroll",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V"))
	private void swaptiming$onHotbarScroll(Inventory inventory, int slot, Operation<Void> original) {
		int oldSlot = inventory.getSelectedSlot();
		original.call(inventory, slot);

		if (oldSlot != slot) {
			SwapHooks.onHotbarScroll(slot);
		}
	}
}
