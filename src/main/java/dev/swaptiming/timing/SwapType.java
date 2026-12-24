package dev.swaptiming.timing;

public enum SwapType {
	/** Not an attribute swap. */
	NONE,
	/** From a fast item to a weapon. Needs a hit on an entity. */
	WEAPON,
	/** From any item to a spear with Lunge. Works without a target, because the lunge itself is the goal. */
	LUNGE
}
