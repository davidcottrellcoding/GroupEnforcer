package com.groupenforcer;

/**
 * The two pieces of item metadata the scan needs, behind an interface so the matching logic can be unit
 * tested without a running client.
 */
public interface ItemResolver
{
	/**
	 * Fold a raw item id to its canonical form: noted stacks become the unnoted item, bank placeholders
	 * become the real item. Backed by {@code ItemManager#canonicalize} in the real client.
	 */
	int canonicalize(int itemId);

	/**
	 * True if this id is a bank placeholder. Placeholders are empty slot markers, not items you are
	 * actually holding, so they must never trigger a warning.
	 */
	boolean isPlaceholder(int itemId);
}
