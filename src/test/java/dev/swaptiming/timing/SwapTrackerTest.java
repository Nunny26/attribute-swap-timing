package dev.swaptiming.timing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class SwapTrackerTest {
	private static final int WEAPON_SLOT = 1;

	private final SwapTracker tracker = new SwapTracker(200);

	@Test
	void swapAndAttackInTheSameTickIsPerfect() {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(14));
		assertNothing(tracker.swapSent(WEAPON_SLOT, true));
		assertTiming(0, 14, tracker.attackSent(false, ms(0)));
	}

	@Test
	void hotbarKeyOneTickBeforeTheAttackIsStillPerfect() {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.endTick();

		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, true));
		assertTiming(0, -42, tracker.attackSent(false, ms(42)));
	}

	@Test
	void scrollOneTickBeforeTheAttackIsTooEarly() {
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, true));
		tracker.endTick();

		tracker.startTick();
		assertTiming(-1, -42, tracker.attackSent(false, ms(42)));
	}

	@Test
	void hotbarKeyAfterTheAttackCountsFromWhenTheSlotChanged() {
		tracker.startTick();
		assertNothing(tracker.attackSent(true, ms(0)));
		tracker.endTick();

		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(55));
		tracker.endTick();

		tracker.startTick();
		assertTiming(1, 55, tracker.swapSent(WEAPON_SLOT, true));
	}

	@Test
	void scrollRightAfterTheAttackBelongsToTheNextTick() {
		tracker.startTick();
		assertNothing(tracker.attackSent(true, ms(0)));
		tracker.endTick();

		tracker.slotChanged(WEAPON_SLOT, ms(20));
		tracker.startTick();
		assertTiming(1, 20, tracker.swapSent(WEAPON_SLOT, true));
	}

	@Test
	void refusedSpearAttackDoesNotGetTheExtraTick() {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.endTick();

		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, true));
		assertTiming(-1, -42, tracker.attackRefused(ms(42)));
	}

	@Test
	void pairsOutsideTheWindowAreIgnored() {
		tracker.startTick();
		tracker.attackSent(true, ms(0));
		tracker.endTick();

		skipTicks(3);
		tracker.slotChanged(WEAPON_SLOT, ms(201));
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, true));
	}

	@Test
	void ineligibleSwapsAreIgnoredAndForgetTheLastSwap() {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.swapSent(WEAPON_SLOT, true);
		tracker.slotChanged(0, ms(5));
		assertNothing(tracker.swapSent(0, false));
		assertNothing(tracker.attackSent(true, ms(10)));
	}

	@Test
	void slotChangesMadeByTheServerAreIgnored() {
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, true));
		assertNothing(tracker.attackSent(false, ms(0)));
	}

	@Test
	void attacksWithASlowItemCannotBecomeTooSlow() {
		tracker.startTick();
		tracker.attackSent(false, ms(0));
		tracker.endTick();

		tracker.slotChanged(WEAPON_SLOT, ms(40));
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, true));
	}

	@Test
	void aCloserAttackReplacesTheResultAndFurtherOnesDoNot() {
		tracker.startTick();
		tracker.attackSent(true, ms(0));
		tracker.endTick();

		tracker.slotChanged(WEAPON_SLOT, ms(30));
		tracker.startTick();
		assertTiming(1, 30, tracker.swapSent(WEAPON_SLOT, true));
		assertTiming(0, -10, tracker.attackSent(false, ms(40)));
		tracker.endTick();

		tracker.startTick();
		assertNothing(tracker.attackSent(false, ms(90)));
	}

	@Test
	void messagesMatchTheRequestedFormat() {
		assertEquals("Perfect Swap (0 ticks / 14ms)", new SwapTiming(0, 14).describe(0));
		assertEquals("Too Early (-1 tick / -42ms)", new SwapTiming(-1, -42).describe(0));
		assertEquals("Too Slow (+2 ticks / +105ms)", new SwapTiming(2, 105).describe(0));
	}

	private void skipTicks(int count) {
		for (int i = 0; i < count; i++) {
			tracker.startTick();
			tracker.endTick();
		}
	}

	private static long ms(long value) {
		return value * 1_000_000L;
	}

	private static void assertTiming(int ticks, long ms, Optional<SwapTiming> actual) {
		assertEquals(Optional.of(new SwapTiming(ticks, ms)), actual);
	}

	private static void assertNothing(Optional<SwapTiming> actual) {
		assertEquals(Optional.empty(), actual);
	}
}
