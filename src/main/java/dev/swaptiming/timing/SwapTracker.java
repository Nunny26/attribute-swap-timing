package dev.swaptiming.timing;

import java.util.Optional;

/**
 * Pairs hotbar swaps with attacks and measures the gap between them. Has no Minecraft dependencies.
 *
 * <p>The server applies an item's attributes once per player tick, so an attribute swap works when the slot packet and
 * the attack packet are sent in the same client tick, slot packet first. Vanilla does not send the slot packet when the
 * slot changes. It sends it at the start of the next tick, or right before an attack. That gives each swap two ticks:
 *
 * <ul>
 *   <li>{@code appliedTick}: when the selected slot changed. Used when the attack came first.
 *   <li>{@code sentTick}: when the slot packet was sent. Used when the swap came first.
 * </ul>
 */
public final class SwapTracker {
	private final long windowNanos;
	private final long lungeWindowNanos;

	private int tick;
	private boolean insideTick;
	private SlotChange pendingChange;
	private Swap lastSwap;
	private Attack lastAttack;
	private Attack lastMiss;

	public SwapTracker(long windowMs, long lungeWindowMs) {
		this.windowNanos = windowMs * 1_000_000L;
		this.lungeWindowNanos = lungeWindowMs * 1_000_000L;
	}

	public void startTick() {
		tick++;
		insideTick = true;
	}

	public void endTick() {
		insideTick = false;
	}

	/** The player selected another hotbar slot. The server does not know yet. */
	public void slotChanged(int slot, long inputNanos) {
		// Scrolling happens between ticks, and the game acts on it in the tick that follows.
		int appliedTick = insideTick ? tick : tick + 1;
		pendingChange = new SlotChange(slot, appliedTick, inputNanos, false);
	}

	/** The slot packet is being sent. */
	public Optional<SwapTiming> swapSent(int slot, SwapType type) {
		SlotChange change = pendingChange;
		pendingChange = null;

		// Without a matching input the server moved the slot, not the player.
		if (type == SwapType.NONE || change == null || change.slot != slot) {
			lastSwap = null;
			return Optional.empty();
		}

		lastSwap = new Swap(type, change.appliedTick, tick, change.inputNanos);

		if (change.refused) {
			lastSwap.closest = 0;
		}

		Attack attack = attackMeantFor(lastSwap);

		if (attack == null || attack.tick >= lastSwap.appliedTick) {
			return Optional.empty();
		}

		return grade(lastSwap, attack, lastSwap.appliedTick - attack.tick);
	}

	/** The earlier attack that this swap may have been too slow for, or null. */
	private Attack attackMeantFor(Swap swap) {
		boolean missedLast = lastMiss != null && (lastAttack == null || lastMiss.tick > lastAttack.tick);

		if (swap.type == SwapType.LUNGE && missedLast) {
			return lastMiss;
		}

		return lastAttack != null && lastAttack.withFastItem ? lastAttack : null;
	}

	/**
	 * The attack packet is being sent. Any slot packet for the held item has already gone out.
	 *
	 * @param withFastItem whether the held item could be the first half of an attribute swap
	 */
	public Optional<SwapTiming> attackSent(boolean withFastItem, long inputNanos) {
		lastAttack = new Attack(tick, withFastItem, inputNanos);
		return lastSwap == null ? Optional.empty() : grade(lastSwap, lastAttack, lastSwap.sentTick - tick);
	}

	/** The player clicked with a normal item and hit no entity. Only lunge swaps care, since they need no target. */
	public void attackMissed(long inputNanos) {
		lastMiss = new Attack(tick, false, inputNanos);
	}

	/**
	 * A stab with a Lunge spear is being sent.
	 *
	 * @param rechargeTicks how long after the slot packet the server accepts a stab on the spear's own charge
	 */
	public Optional<SwapTiming> lungeSent(int rechargeTicks, long inputNanos) {
		if (lastSwap != null && tick - lastSwap.sentTick >= rechargeTicks) {
			// A normal lunge, not a badly timed swap.
			lastSwap = null;
		}

		return attackSent(false, inputNanos);
	}

	/**
	 * Call when the client refuses an attack, before {@link #attackRefused}. Returns true when the swap happened in this
	 * very tick, so its timing was right and something else is to blame. Such a swap is not graded again.
	 */
	public boolean refusedDespiteTiming() {
		if (!swappedThisTick()) {
			return false;
		}

		if (pendingChange != null) {
			pendingChange = new SlotChange(pendingChange.slot, pendingChange.appliedTick, pendingChange.inputNanos, true);
		} else {
			lastSwap.closest = 0;
		}

		return true;
	}

	private boolean swappedThisTick() {
		return pendingChange != null ? pendingChange.appliedTick == tick : lastSwap != null && lastSwap.appliedTick == tick;
	}

	/**
	 * The client refused to attack because the held weapon was not charged. Spears do this one tick after a swap, so
	 * they do not get the extra tick that the delayed slot packet gives other weapons.
	 */
	public Optional<SwapTiming> attackRefused(long inputNanos) {
		if (lastSwap == null || pendingChange != null || swappedThisTick()) {
			return Optional.empty();
		}

		return grade(lastSwap, new Attack(tick, false, inputNanos), lastSwap.appliedTick - tick);
	}

	/** Reports a pair only when it is closer than any pair already reported for the same swap or the same attack. */
	private Optional<SwapTiming> grade(Swap swap, Attack attack, int offsetTicks) {
		long offsetNanos = swap.inputNanos - attack.inputNanos;
		int distance = Math.abs(offsetTicks);

		long window = swap.type == SwapType.LUNGE ? lungeWindowNanos : windowNanos;

		if (Math.abs(offsetNanos) > window || distance >= swap.closest || distance >= attack.closest) {
			return Optional.empty();
		}

		swap.closest = distance;
		attack.closest = distance;
		return Optional.of(new SwapTiming(swap.type, offsetTicks, Math.round(offsetNanos / 1_000_000.0)));
	}

	private record SlotChange(int slot, int appliedTick, long inputNanos, boolean refused) {
	}

	private static final class Swap {
		private final SwapType type;
		private final int appliedTick;
		private final int sentTick;
		private final long inputNanos;
		private int closest = Integer.MAX_VALUE;

		private Swap(SwapType type, int appliedTick, int sentTick, long inputNanos) {
			this.type = type;
			this.appliedTick = appliedTick;
			this.sentTick = sentTick;
			this.inputNanos = inputNanos;
		}
	}

	private static final class Attack {
		private final int tick;
		private final boolean withFastItem;
		private final long inputNanos;
		private int closest = Integer.MAX_VALUE;

		private Attack(int tick, boolean withFastItem, long inputNanos) {
			this.tick = tick;
			this.withFastItem = withFastItem;
			this.inputNanos = inputNanos;
		}
	}
}
