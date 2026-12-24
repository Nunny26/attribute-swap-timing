package dev.swaptiming;

import dev.swaptiming.config.SwapConfig;
import dev.swaptiming.input.PressTimed;
import dev.swaptiming.timing.SwapTiming;
import dev.swaptiming.timing.SwapTracker;
import dev.swaptiming.timing.SwapType;
import java.util.Optional;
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
	/** Clicking again this soon after a message does not replace it with "Not Charged". */
	private static final int REPEAT_CLICK_TICKS = 10;

	/** The server accepts a stab this many ticks before the spear is fully charged. */
	private static final int SERVER_LENIENCY_TICKS = 4;

	private static SwapConfig config;
	private static ItemRules rules;
	private static SwapTracker tracker;
	private static ItemStack lastTickItem = ItemStack.EMPTY;
	private static int ticksSinceMessage;

	private SwapHooks() {
	}

	static void loadConfig() {
		config = SwapConfig.load();
		rules = new ItemRules(config);
		tracker = new SwapTracker(config.detectionWindowMs, config.lungeWindowMs);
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
		ticksSinceMessage++;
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
		if (!config.enabled) {
			return;
		}

		ItemStack spear = player.getMainHandItem();

		if (rules.isLungeSpear(spear)) {
			int rechargeTicks = (int) Math.ceil(neededChargeTicks(spear, spear)) - SERVER_LENIENCY_TICKS;
			showLunge(tracker.lungeSent(rechargeTicks, attackNanos()), lungeBlocker(player));
		} else if (wouldStabEntity(player)) {
			onAttack(player);
		}
	}

	public static void onAttackRefused(Player player) {
		if (!config.enabled) {
			return;
		}

		if (!rules.isLungeSpear(player.getMainHandItem())) {
			if (wouldStabEntity(player)) {
				tracker.attackRefused(attackNanos()).ifPresent(SwapHooks::show);
			}

			return;
		}

		if (tracker.refusedDespiteTiming()) {
			showNotCharged(ticksUntilCharged(player, lastTickItem));
			return;
		}

		Optional<SwapTiming> timing = tracker.attackRefused(attackNanos());

		if (timing.isPresent()) {
			show(timing.get());
		} else if (ticksSinceMessage > REPEAT_CLICK_TICKS) {
			showNotCharged(ticksUntilCharged(player, player.getMainHandItem()));
		}
	}

	public static void onAttackWhileUsingItem(Player player) {
		if (config.enabled && rules.isLungeSpear(player.getMainHandItem())) {
			tracker.refusedDespiteTiming();
			show("No Lunge (using an item)", ChatFormatting.RED);
		}
	}

	/** Why a stab that goes through would still not lunge, or null. Mirrors the conditions of the enchantment. */
	private static String lungeBlocker(Player player) {
		if (!player.getFoodData().hasEnoughFood() && !player.getAbilities().mayfly) {
			return "low food";
		} else if (player.isInWater()) {
			return "in water";
		} else if (player.isPassenger()) {
			return "riding";
		} else if (player.isFallFlying()) {
			return "gliding";
		}

		return null;
	}

	/**
	 * Ticks until the held spear can stab on the charge of the given item. The player's attack speed comes from the
	 * server and lags behind by the ping, so this uses the item's own. Zero or less means only that update is missing.
	 */
	private static int ticksUntilCharged(Player player, ItemStack chargedItem) {
		float elapsed = player.getAttackStrengthScale(0.0F) * player.getCurrentItemAttackStrengthDelay();
		return (int) Math.ceil(neededChargeTicks(player.getMainHandItem(), chargedItem) - elapsed);
	}

	/** Slightly rounded down, because attack speeds are floats and 19 ticks can come out as 19.0000003. */
	private static double neededChargeTicks(ItemStack spear, ItemStack chargedItem) {
		return spear.getOrDefault(DataComponents.MINIMUM_ATTACK_CHARGE, 0.0F) * rules.chargeTicks(chargedItem) - 0.001;
	}

	/** For normal spears the server picks the targets along a line, so look for one here. A lunge needs none. */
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

	private static void showLunge(Optional<SwapTiming> timing, String blocker) {
		if (blocker == null || timing.isPresent() && !isPerfect(timing.get())) {
			timing.ifPresent(SwapHooks::show);
			return;
		}

		String reason = "No Lunge (" + blocker + ")";
		show(timing.map(swap -> swap.describe(config.perfectToleranceTicks) + " - " + reason).orElse(reason), ChatFormatting.RED);
	}

	private static boolean isPerfect(SwapTiming timing) {
		return timing.verdict(config.perfectToleranceTicks) == SwapTiming.Verdict.PERFECT;
	}

	private static void show(SwapTiming timing) {
		show(timing.describe(config.perfectToleranceTicks), isPerfect(timing) ? ChatFormatting.GREEN : missColor(timing.offsetTicks()));
	}

	private static void showNotCharged(int ticksLeft) {
		String reason = ticksLeft <= 0 ? "waiting for server" : ticksLeft + (ticksLeft == 1 ? " tick left" : " ticks left");
		show("Lunge Not Charged (" + reason + ")", missColor(ticksLeft));
	}

	private static ChatFormatting missColor(int ticks) {
		return Math.abs(ticks) <= config.nearMissTicks ? ChatFormatting.YELLOW : ChatFormatting.RED;
	}

	private static void show(String message, ChatFormatting color) {
		ticksSinceMessage = 0;
		Minecraft.getInstance().gui.setOverlayMessage(Component.literal(message).withStyle(color), false);
	}
}
