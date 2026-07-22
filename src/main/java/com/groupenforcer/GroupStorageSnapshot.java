package com.groupenforcer;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import javax.inject.Singleton;

/**
 * Last known contents of the group's shared storage, for display only.
 *
 * <p>The group storage container ({@code InventoryID.INV_GROUP_TEMP}) is a <i>temporary</i> client-side
 * copy: while the chest is open every drag fires a change event, and those intermediate states can be
 * rolled back if the save fails. So changes are only <b>staged</b> here, and are promoted to the
 * committed snapshot when the plugin observes an authoritative moment -- a fresh interface build, or the
 * game's "Saving..." modal.
 *
 * <p>Even a committed snapshot goes stale silently, because another group member can change storage with
 * no notification to this client. Callers must surface {@link #getAgeMillis()} rather than presenting
 * this as current truth.
 */
@Singleton
public class GroupStorageSnapshot
{
	private Map<Integer, Integer> staged;
	private Map<Integer, Integer> committed;
	private long committedAt;

	/** Record an in-progress view of storage. Not visible to callers until committed. */
	public synchronized void stage(Map<Integer, Integer> contents)
	{
		staged = new HashMap<>(contents);
	}

	/**
	 * Promote the staged view to the committed snapshot.
	 *
	 * @param now epoch millis, passed in so this stays testable
	 * @return true if there was anything staged to commit
	 */
	public synchronized boolean commit(long now)
	{
		if (staged == null)
		{
			return false;
		}
		committed = staged;
		committedAt = now;
		// A commit consumes the staged view. Without this, a stale staged copy from a long-closed
		// chest could be re-committed later -- with a fresh timestamp -- by an unrelated modal.
		staged = null;
		return true;
	}

	/** Null until the chest has been opened and its contents committed at least once. */
	@Nullable
	public synchronized Map<Integer, Integer> getCommitted()
	{
		return committed == null ? null : Collections.unmodifiableMap(committed);
	}

	public synchronized boolean isKnown()
	{
		return committed != null;
	}

	/** How long ago the snapshot was taken, or -1 if we have never seen storage. */
	public synchronized long getAgeMillis(long now)
	{
		return committed == null ? -1 : now - committedAt;
	}

	public synchronized long getAgeMillis()
	{
		return getAgeMillis(System.currentTimeMillis());
	}

	public synchronized int quantityOf(int canonicalItemId)
	{
		if (committed == null)
		{
			return 0;
		}
		return committed.getOrDefault(canonicalItemId, 0);
	}

	public synchronized void clear()
	{
		staged = null;
		committed = null;
		committedAt = 0;
	}
}
