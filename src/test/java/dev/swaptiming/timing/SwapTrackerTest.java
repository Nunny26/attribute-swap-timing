package dev.swaptiming.timing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class SwapTrackerTest {
	private static final int WEAPON_SLOT = 1;

	private final SwapTracker tracker = new SwapTracker(200, 1000);

	@Test
	void swapAndAttackInTheSameTickIsPerfect() {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(14));
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
		assertTiming(SwapType.WEAPON, 0, 14, tracker.attackSent(false, ms(0)));
	}

	@Test
	void hotbarKeyOneTickBeforeTheAttackIsStillPerfect() {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.endTick();

		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
		assertTiming(SwapType.WEAPON, 0, -42, tracker.attackSent(false, ms(42)));
	}

	@Test
	void scrollOneTickBeforeTheAttackIsTooEarly() {
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
		tracker.endTick();

		tracker.startTick();
		assertTiming(SwapType.WEAPON, -1, -42, tracker.attackSent(false, ms(42)));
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
		assertTiming(SwapType.WEAPON, 1, 55, tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
	}

	@Test
	void scrollRightAfterTheAttackBelongsToTheNextTick() {
		tracker.startTick();
		assertNothing(tracker.attackSent(true, ms(0)));
		tracker.endTick();

		tracker.slotChanged(WEAPON_SLOT, ms(20));
		tracker.startTick();
		assertTiming(SwapType.WEAPON, 1, 20, tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
	}

	@Test
	void refusedSpearAttackDoesNotGetTheExtraTick() {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.endTick();

		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
		assertTiming(SwapType.WEAPON, -1, -42, tracker.attackRefused(ms(42)));
	}

	@Test
	void pairsOutsideTheWindowAreIgnored() {
		tracker.startTick();
		tracker.attackSent(true, ms(0));
		tracker.endTick();

		skipTicks(3);
		tracker.slotChanged(WEAPON_SLOT, ms(201));
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
	}

	@Test
	void ineligibleSwapsAreIgnoredAndForgetTheLastSwap() {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON);
		tracker.slotChanged(0, ms(5));
		assertNothing(tracker.swapSent(0, SwapType.NONE));
		assertNothing(tracker.attackSent(true, ms(10)));
	}

	@Test
	void slotChangesMadeByTheServerAreIgnored() {
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
		assertNothing(tracker.attackSent(false, ms(0)));
	}

	@Test
	void attacksWithASlowItemCannotBecomeTooSlow() {
		tracker.startTick();
		tracker.attackSent(false, ms(0));
		tracker.endTick();

		tracker.slotChanged(WEAPON_SLOT, ms(40));
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
	}

	@Test
	void aCloserAttackReplacesTheResultAndFurtherOnesDoNot() {
		tracker.startTick();
		tracker.attackSent(true, ms(0));
		tracker.endTick();

		tracker.slotChanged(WEAPON_SLOT, ms(30));
		tracker.startTick();
		assertTiming(SwapType.WEAPON, 1, 30, tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
		assertTiming(SwapType.WEAPON, 0, -10, tracker.attackSent(false, ms(40)));
		tracker.endTick();

		tracker.startTick();
		assertNothing(tracker.attackSent(false, ms(90)));
	}

	@Test
	void messagesMatchTheRequestedFormat() {
		assertEquals("Perfect Swap (0 ticks / 14ms)", new SwapTiming(SwapType.WEAPON, 0, 14).describe(0));
		assertEquals("Too Early (-1 tick / -42ms)", new SwapTiming(SwapType.WEAPON, -1, -42).describe(0));
		assertEquals("Too Slow (+2 ticks / +105ms)", new SwapTiming(SwapType.WEAPON, 2, 105).describe(0));
		assertEquals("Perfect Lunge Swap (0 ticks / -8ms)", new SwapTiming(SwapType.LUNGE, 0, -8).describe(0));
		assertEquals("Lunge Too Early (-1 tick / -42ms)", new SwapTiming(SwapType.LUNGE, -1, -42).describe(0));
		assertEquals("Lunge Too Slow (+2 ticks / +105ms)", new SwapTiming(SwapType.LUNGE, 2, 105).describe(0));
	}

	@Test
	void clickThatHitsNothingBeforeALungeSwapIsTooSlow() {
		missThenSwap();
		assertTiming(SwapType.LUNGE, 1, 30, tracker.swapSent(WEAPON_SLOT, SwapType.LUNGE));
	}

	@Test
	void clickThatHitsNothingBeforeAWeaponSwapIsIgnored() {
		missThenSwap();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.WEAPON));
	}

	@Test
	void hitWithASlowItemBeforeALungeSwapIsIgnored() {
		tracker.startTick();
		tracker.attackSent(false, ms(0));
		tracker.endTick();

		tracker.slotChanged(WEAPON_SLOT, ms(30));
		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.LUNGE));
	}

	@Test
	void lungeSwapsUseTheirOwnWindow() {
		lungeKeyThenSkip(10);
		tracker.startTick();
		assertTiming(SwapType.LUNGE, -11, -550, tracker.attackRefused(ms(550)));
		assertNothing(tracker.attackRefused(ms(1001)));
	}

	@Test
	void lungeOnTheSpearsOwnChargeIsNotASwap() {
		lungeKeyThenSkip(14);
		tracker.startTick();
		assertNothing(tracker.lungeSent(14, ms(750)));
	}

	@Test
	void lungeTheServerWillRejectIsTooEarly() {
		lungeKeyThenSkip(13);
		tracker.startTick();
		assertTiming(SwapType.LUNGE, -13, -700, tracker.lungeSent(14, ms(700)));
	}

	@Test
	void swapRefusedDespiteItsTimingIsNotGradedAgain() {
		tracker.startTick();
		tracker.attackMissed(ms(0));
		tracker.endTick();

		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(50));
		assertTrue(tracker.refusedDespiteTiming());
		tracker.endTick();

		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.LUNGE));
		assertFalse(tracker.refusedDespiteTiming());
		assertNothing(tracker.attackRefused(ms(100)));
	}

	@Test
	void scrolledSwapCanBeRefusedDespiteItsTiming() {
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.startTick();
		tracker.swapSent(WEAPON_SLOT, SwapType.LUNGE);
		assertTrue(tracker.refusedDespiteTiming());
	}

	/** Leaves the tracker the given number of ticks after the tick that sent the slot packet. */
	private void lungeKeyThenSkip(int ticks) {
		tracker.startTick();
		tracker.slotChanged(WEAPON_SLOT, ms(0));
		tracker.endTick();

		tracker.startTick();
		assertNothing(tracker.swapSent(WEAPON_SLOT, SwapType.LUNGE));
		tracker.endTick();
		skipTicks(ticks - 1);
	}

	private void missThenSwap() {
		tracker.startTick();
		tracker.attackMissed(ms(0));
		tracker.endTick();

		tracker.slotChanged(WEAPON_SLOT, ms(30));
		tracker.startTick();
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

	private static void assertTiming(SwapType type, int ticks, long ms, Optional<SwapTiming> actual) {
		assertEquals(Optional.of(new SwapTiming(type, ticks, ms)), actual);
	}

	private static void assertNothing(Optional<SwapTiming> actual) {
		assertEquals(Optional.empty(), actual);
	}
}
