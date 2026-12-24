package dev.swaptiming.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.swaptiming.input.PressTimed;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stamps the real time of each key or mouse press, for the millisecond offset. */
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin implements PressTimed {
	@Shadow
	private int clickCount;

	@Unique
	private long swaptiming$pressNanos;

	@Shadow
	private static void forAllKeyMappings(InputConstants.Key key, Consumer<KeyMapping> action) {
		throw new AssertionError();
	}

	@Inject(method = "click", at = @At("HEAD"))
	private static void swaptiming$onClick(InputConstants.Key key, CallbackInfo ci) {
		long now = System.nanoTime();
		forAllKeyMappings(key, mapping -> ((PressTimed) mapping).swaptiming$stampPress(now));
	}

	@Override
	public void swaptiming$stampPress(long nanos) {
		// With several presses waiting for the next tick, the first one is what the game acts on.
		if (clickCount == 0) {
			swaptiming$pressNanos = nanos;
		}
	}

	@Override
	public long swaptiming$pressNanos() {
		return swaptiming$pressNanos;
	}

	@Override
	public boolean swaptiming$isWaiting() {
		return clickCount > 0;
	}
}
