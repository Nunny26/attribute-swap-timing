package dev.swaptiming;

import dev.swaptiming.config.SwapConfig;
import dev.swaptiming.input.PressTimed;
import dev.swaptiming.timing.SwapTiming;
import dev.swaptiming.timing.SwapTracker;
import dev.swaptiming.timing.SwapType;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.level.ClipContext;

/** Receives game events from the mixins, feeds them to the {@link SwapTracker} and shows the result. */
public final class SwapHooks {
	private static SwapConfig config;
	private static ItemRules rules;
	private static SwapTracker tracker;
	private static ItemStack lastTickItem = ItemStack.EMPTY;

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

	static void endTick(Minecraft minecraft) {
		tracker.endTick();
		lastTickItem = minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getMainHandItem();
	}

	public static void onHotbarKey(KeyMapping key, int slot) {
		tracker.slotChanged(slot, pressNanos(key));
	}

	public static void onHotbarScroll(int slot) {
		tracker.slotChanged(slot, System.nanoTime());
	}

	public static void onSlotPacket(Inventory inventory, int oldSlot, int newSlot) {
		SwapType type = config.enabled
				? rules.classify(inventory.getItem(oldSlot), inventory.getItem(newSlot))
				: SwapType.NONE;
		tracker.swapSent(newSlot, type).ifPresent(SwapHooks::show);
	}

	public static void onAttack(Player player) {
		if (config.enabled) {
			tracker.attackSent(rules.isFastItem(player.getMainHandItem()), attackNanos()).ifPresent(SwapHooks::show);
		}
	}

	public static void onAttackMissed() {
		tracker.attackMissed(attackNanos());
	}

	public static void onStab(Player player) {
		if (config.enabled && stabMatters(player)) {
			onAttack(player);
		}
	}

	public static void onAttackRefused(Player player) {
		if (!config.enabled || !stabMatters(player)) {
			return;
		}

		if (rules.isLungeSpear(player.getMainHandItem()) && tracker.swappedThisTick()) {
			showNotCharged(ticksUntilCharged(player));
		} else {
			tracker.attackRefused(attackNanos()).ifPresent(SwapHooks::show);
		}
	}

	/** A lunge needs no target. For other spears the server picks the targets along a line, so look for one here. */
	private static boolean stabMatters(Player player) {
		return rules.isLungeSpear(player.getMainHandItem()) || wouldStabEntity(player);
	}

	/**
	 * Ticks until the item swapped from would have been charged. The player's attack speed comes from the server and
	 * lags behind by the ping, so this uses the item's own speed. Zero or less means only that update is missing.
	 */
	private static int ticksUntilCharged(Player player) {
		float needed = player.getMainHandItem().getOrDefault(DataComponents.MINIMUM_ATTACK_CHARGE, 0.0F);
		float elapsed = player.getAttackStrengthScale(0.0F) * player.getCurrentItemAttackStrengthDelay();
		return (int) Math.ceil(needed * rules.chargeTicks(lastTickItem) - elapsed - 0.001);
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
		boolean perfect = timing.verdict(config.perfectToleranceTicks) == SwapTiming.Verdict.PERFECT;
		show(timing.describe(config.perfectToleranceTicks), perfect ? ChatFormatting.GREEN : missColor(timing.offsetTicks()));
	}

	/** The swap was on time, but the old item had not recharged, so there was no attack. */
	private static void showNotCharged(int ticksLeft) {
		String reason = ticksLeft <= 0 ? "waiting for server" : ticksLeft + (ticksLeft == 1 ? " tick left" : " ticks left");
		show("Lunge Not Charged (" + reason + ")", missColor(ticksLeft));
	}

	private static ChatFormatting missColor(int ticks) {
		return Math.abs(ticks) <= config.nearMissTicks ? ChatFormatting.YELLOW : ChatFormatting.RED;
	}

	private static void show(String message, ChatFormatting color) {
		Minecraft.getInstance().gui.setOverlayMessage(Component.literal(message).withStyle(color), false);
	}
}
