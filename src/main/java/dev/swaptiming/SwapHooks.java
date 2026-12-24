package dev.swaptiming;

import dev.swaptiming.config.SwapConfig;
import dev.swaptiming.input.PressTimed;
import dev.swaptiming.timing.SwapTiming;
import dev.swaptiming.timing.SwapTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.level.ClipContext;

/** Receives game events from the mixins, feeds them to the {@link SwapTracker} and shows the result. */
public final class SwapHooks {
	private static SwapConfig config;
	private static ItemRules rules;
	private static SwapTracker tracker;

	private SwapHooks() {
	}

	static void loadConfig() {
		config = SwapConfig.load();
		rules = new ItemRules(config);
		tracker = new SwapTracker(config.detectionWindowMs);
	}

	/** Rereads the file first, so edits made while the game is running take effect here. */
	static void toggle(Minecraft minecraft) {
		boolean enable = !config.enabled;
		loadConfig();
		config.enabled = enable;
		config.save();

		minecraft.gui.setOverlayMessage(
				Component.translatable(enable ? "attributeswaptiming.enabled" : "attributeswaptiming.disabled")
						.withStyle(enable ? ChatFormatting.GREEN : ChatFormatting.RED),
				false);
	}

	static void startTick() {
		tracker.startTick();
	}

	static void endTick() {
		tracker.endTick();
	}

	public static void onHotbarKey(KeyMapping key, int slot) {
		tracker.slotChanged(slot, pressNanos(key));
	}

	public static void onHotbarScroll(int slot) {
		tracker.slotChanged(slot, System.nanoTime());
	}

	public static void onSlotPacket(Inventory inventory, int oldSlot, int newSlot) {
		boolean eligible = config.enabled
				&& rules.isFastItem(inventory.getItem(oldSlot))
				&& rules.isTargetWeapon(inventory.getItem(newSlot));
		tracker.swapSent(newSlot, eligible).ifPresent(SwapHooks::show);
	}

	public static void onAttack(Player player) {
		if (config.enabled) {
			tracker.attackSent(rules.isFastItem(player.getMainHandItem()), attackNanos()).ifPresent(SwapHooks::show);
		}
	}

	/** Spears stab along a line and the server picks the targets, so check for one here before counting the attack. */
	public static void onStab(Player player) {
		if (config.enabled && wouldStabEntity(player)) {
			onAttack(player);
		}
	}

	public static void onAttackRefused(Player player) {
		if (config.enabled && wouldStabEntity(player)) {
			tracker.attackRefused(attackNanos()).ifPresent(SwapHooks::show);
		}
	}

	private static boolean wouldStabEntity(Player player) {
		return ProjectileUtil.getHitEntitiesAlong(
				player,
				player.entityAttackRange(),
				entity -> PiercingWeapon.canHitEntity(player, entity),
				ClipContext.Block.COLLIDER
		).map(block -> false, entities -> !entities.isEmpty());
	}

	private static long attackNanos() {
		return pressNanos(Minecraft.getInstance().options.keyAttack);
	}

	private static long pressNanos(KeyMapping key) {
		return ((PressTimed) key).swaptiming$pressNanos();
	}

	private static void show(SwapTiming timing) {
		ChatFormatting color;

		if (timing.verdict(config.perfectToleranceTicks) == SwapTiming.Verdict.PERFECT) {
			color = ChatFormatting.GREEN;
		} else if (Math.abs(timing.offsetTicks()) <= config.nearMissTicks) {
			color = ChatFormatting.YELLOW;
		} else {
			color = ChatFormatting.RED;
		}

		Component message = Component.literal(timing.describe(config.perfectToleranceTicks)).withStyle(color);
		Minecraft.getInstance().gui.setOverlayMessage(message, false);
	}
}
