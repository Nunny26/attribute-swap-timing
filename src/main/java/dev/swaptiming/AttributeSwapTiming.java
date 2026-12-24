package dev.swaptiming;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AttributeSwapTiming implements ClientModInitializer {
	public static final String MOD_ID = "attributeswaptiming";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitializeClient() {
		SwapHooks.loadConfig();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		KeyMapping toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.attributeswaptiming.toggle",
				InputConstants.UNKNOWN.getValue(),
				category));

		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> SwapHooks.startTick());
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			SwapHooks.endTick(minecraft);

			while (toggleKey.consumeClick()) {
				SwapHooks.toggle(minecraft);
			}
		});
	}
}
