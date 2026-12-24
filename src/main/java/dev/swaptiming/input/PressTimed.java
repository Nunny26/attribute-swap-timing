package dev.swaptiming.input;

/** Implemented by every {@code KeyMapping} to remember when it was pressed, not when the game acted on it. */
public interface PressTimed {
	void swaptiming$stampPress(long nanos);

	long swaptiming$pressNanos();

	/** Whether a press is waiting for the game to act on it. */
	boolean swaptiming$isWaiting();
}
