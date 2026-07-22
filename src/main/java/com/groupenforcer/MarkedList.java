package com.groupenforcer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The shared marked-items list, as stored in {@code list.json} in the group's private GitHub repo.
 *
 * <p>This is the wire format -- keep it stable. {@code schema} exists so a future format change can be
 * detected rather than silently mis-parsed by an older client.
 */
public class MarkedList
{
	public static final int CURRENT_SCHEMA = 1;

	private int schema = CURRENT_SCHEMA;

	/** Who pushed this revision, for the panel's "last updated by" line. */
	private String updatedBy;

	/** Epoch millis of the last push. */
	private long updatedAt;

	private List<MarkedItem> items = new ArrayList<>();

	public MarkedList()
	{
	}

	public MarkedList(List<MarkedItem> items, String updatedBy, long updatedAt)
	{
		this.items = new ArrayList<>(items);
		this.updatedBy = updatedBy;
		this.updatedAt = updatedAt;
	}

	public int getSchema()
	{
		return schema;
	}

	public String getUpdatedBy()
	{
		return updatedBy;
	}

	public long getUpdatedAt()
	{
		return updatedAt;
	}

	public List<MarkedItem> getItems()
	{
		return items == null ? Collections.emptyList() : items;
	}

	/** Canonical id -&gt; entry, for fast lookup during the held-item scan. */
	public Map<Integer, MarkedItem> byId()
	{
		Map<Integer, MarkedItem> map = new LinkedHashMap<>();
		for (MarkedItem item : getItems())
		{
			map.put(item.getId(), item);
		}
		return map;
	}

	public boolean isEmpty()
	{
		return getItems().isEmpty();
	}
}
