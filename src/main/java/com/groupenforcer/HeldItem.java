package com.groupenforcer;

import java.util.EnumMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A marked item the player is currently holding, and where. This is what the overlay and panel render
 * when the plugin is complaining at you.
 */
public class HeldItem
{
	private final MarkedItem marked;
	private final EnumMap<ItemLocation, Integer> quantities;

	public HeldItem(MarkedItem marked, EnumMap<ItemLocation, Integer> quantities)
	{
		this.marked = marked;
		this.quantities = quantities;
	}

	public MarkedItem getMarked()
	{
		return marked;
	}

	public Map<ItemLocation, Integer> getQuantities()
	{
		return quantities;
	}

	public int getTotalQuantity()
	{
		return quantities.values().stream().mapToInt(Integer::intValue).sum();
	}

	/** e.g. "Inventory, Equipped" -- the locations, in enum order, that hold this item. */
	public String describeLocations()
	{
		return quantities.keySet().stream()
			.map(ItemLocation::getDisplayName)
			.collect(Collectors.joining(", "));
	}

	@Override
	public String toString()
	{
		return marked.getName() + " x" + getTotalQuantity() + " (" + describeLocations() + ")";
	}
}
