package com.groupenforcer;

/** How marked items are drawn in the bank, inventory, and equipment panels. */
public enum HighlightStyle
{
	/** A square drawn around the item's slot. */
	BOX("Box"),
	/** A square with a translucent fill, for when a thin line is easy to miss. */
	FILLED_BOX("Filled box"),
	/** A bar under the item, which stays clear of the stack quantity text. */
	UNDERLINE("Underline"),
	/** Only tint the slot, with no border. */
	TINT("Tint only");

	private final String displayName;

	HighlightStyle(String displayName)
	{
		this.displayName = displayName;
	}

	@Override
	public String toString()
	{
		return displayName;
	}
}
