package dev.swaptiming.timing;

/**
 * How far a swap was from a valid attribute swap.
 *
 * @param type        what kind of swap was attempted
 * @param offsetTicks 0 when the attack used the old item's attributes with the new item; negative when the swap came
 *                    too early, positive when it came too late. The size is how many ticks the swap has to move.
 * @param offsetMs    time from the attack input to the swap input; negative when the swap input came first
 */
public record SwapTiming(SwapType type, int offsetTicks, long offsetMs) {
	public enum Verdict {
		TOO_EARLY("Too Early", "Lunge Too Early"),
		PERFECT("Perfect Swap", "Perfect Lunge Swap"),
		TOO_SLOW("Too Slow", "Lunge Too Slow");

		private final String label;
		private final String lungeLabel;

		Verdict(String label, String lungeLabel) {
			this.label = label;
			this.lungeLabel = lungeLabel;
		}
	}

	public Verdict verdict(int toleranceTicks) {
		if (Math.abs(offsetTicks) <= toleranceTicks) {
			return Verdict.PERFECT;
		}

		return offsetTicks < 0 ? Verdict.TOO_EARLY : Verdict.TOO_SLOW;
	}

	/** For example {@code Perfect Swap (0 ticks / 14ms)} or {@code Lunge Too Slow (+2 ticks / +105ms)}. */
	public String describe(int toleranceTicks) {
		Verdict verdict = verdict(toleranceTicks);
		String label = type == SwapType.LUNGE ? verdict.lungeLabel : verdict.label;
		String unit = Math.abs(offsetTicks) == 1 ? "tick" : "ticks";
		String ms = verdict == Verdict.PERFECT ? Long.toString(offsetMs) : signed(offsetMs);
		return "%s (%s %s / %sms)".formatted(label, signed(offsetTicks), unit, ms);
	}

	private static String signed(long value) {
		return value > 0 ? "+" + value : Long.toString(value);
	}
}
