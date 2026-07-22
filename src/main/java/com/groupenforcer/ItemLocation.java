package com.groupenforcer;

/**
 * Where a marked item was found on the player. These are the three containers that count as "on my
 * person" -- anything here should have gone into group storage before logging out.
 */
public enum ItemLocation
{
	INVENTORY("Inventory"),
	EQUIPMENT("Equipped"),
	BANK("Your bank");

	private final String displayName;

	ItemLocation(String displayName)
	{
		this.displayName = displayName;
	}

	public String getDisplayName()
	{
		return displayName;
	}
}
