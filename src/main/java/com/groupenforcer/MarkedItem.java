package com.groupenforcer;

import java.util.Objects;

/**
 * One entry on the group's shared marked-items list: an item that is supposed to live in group storage
 * rather than on any individual member.
 *
 * <p>{@code id} is always a canonical item id (unnoted, non-placeholder) as produced by
 * {@code ItemManager#canonicalize}, so that carrying a noted stack still counts as holding the item.
 */
public class MarkedItem
{
	/** Canonical item id. */
	private int id;

	/**
	 * How many the group expects to be in storage. Holding fewer than this on your person is still a
	 * violation of any amount &gt; 0 -- quantity is what the panel displays and what the group agreed on,
	 * the warning triggers on holding <i>any</i> quantity.
	 */
	private int qty;

	/** Item name at the time it was added, for display and so the list is readable on GitHub. */
	private String name;

	/** Optional free-text note from whoever added it ("for ToB only"). */
	private String note;

	public MarkedItem()
	{
		// for Gson
	}

	public MarkedItem(int id, int qty, String name, String note)
	{
		this.id = id;
		this.qty = qty;
		this.name = name;
		this.note = note;
	}

	public int getId()
	{
		return id;
	}

	public int getQty()
	{
		return qty;
	}

	public void setQty(int qty)
	{
		this.qty = qty;
	}

	public String getName()
	{
		return name == null ? "Item " + id : name;
	}

	public void setName(String name)
	{
		this.name = name;
	}

	public String getNote()
	{
		return note;
	}

	public void setNote(String note)
	{
		this.note = note;
	}

	@Override
	public boolean equals(Object o)
	{
		if (this == o)
		{
			return true;
		}
		if (!(o instanceof MarkedItem))
		{
			return false;
		}
		MarkedItem other = (MarkedItem) o;
		return id == other.id
			&& qty == other.qty
			&& Objects.equals(name, other.name)
			&& Objects.equals(note, other.note);
	}

	@Override
	public int hashCode()
	{
		return Objects.hash(id, qty, name, note);
	}

	@Override
	public String toString()
	{
		return getName() + " x" + qty + " (" + id + ")";
	}
}
