package com.groupenforcer;

import java.util.Collections;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GroupStorageSnapshotTest
{
	private static final int SHARK = 385;

	@Test
	public void stagedContentsAreNotVisibleUntilCommitted()
	{
		GroupStorageSnapshot snapshot = new GroupStorageSnapshot();
		snapshot.stage(Collections.singletonMap(SHARK, 10));

		assertFalse("dragging items around must not count as saved", snapshot.isKnown());
		assertNull(snapshot.getCommitted());
		assertEquals(0, snapshot.quantityOf(SHARK));
	}

	@Test
	public void commitPublishesTheStagedView()
	{
		GroupStorageSnapshot snapshot = new GroupStorageSnapshot();
		snapshot.stage(Collections.singletonMap(SHARK, 10));

		assertTrue(snapshot.commit(1000L));
		assertTrue(snapshot.isKnown());
		assertEquals(10, snapshot.quantityOf(SHARK));
		assertEquals(500L, snapshot.getAgeMillis(1500L));
	}

	@Test
	public void commitWithNothingStagedIsANoOp()
	{
		GroupStorageSnapshot snapshot = new GroupStorageSnapshot();

		assertFalse(snapshot.commit(1000L));
		assertFalse(snapshot.isKnown());
		assertEquals(-1, snapshot.getAgeMillis(1000L));
	}

	@Test
	public void aRolledBackEditDoesNotOverwriteTheLastSavedView()
	{
		GroupStorageSnapshot snapshot = new GroupStorageSnapshot();
		snapshot.stage(Collections.singletonMap(SHARK, 10));
		snapshot.commit(1000L);

		// Player opens the chest, drags things around, then closes without saving.
		snapshot.stage(Collections.singletonMap(SHARK, 0));

		assertEquals("uncommitted edits must not change what we report", 10, snapshot.quantityOf(SHARK));
	}

	@Test
	public void commitConsumesTheStagedView()
	{
		GroupStorageSnapshot snapshot = new GroupStorageSnapshot();
		snapshot.stage(Collections.singletonMap(SHARK, 10));
		snapshot.commit(1000L);

		// e.g. the "Saving..." modal is still up on the next game tick, or reappears much later.
		assertFalse("nothing newly staged -- there is nothing to commit again", snapshot.commit(5000L));
		assertEquals("the timestamp must still be from the real commit",
			4000L, snapshot.getAgeMillis(5000L));
		assertEquals(10, snapshot.quantityOf(SHARK));
	}

	@Test
	public void clearForgetsEverything()
	{
		GroupStorageSnapshot snapshot = new GroupStorageSnapshot();
		snapshot.stage(Collections.singletonMap(SHARK, 10));
		snapshot.commit(1000L);

		snapshot.clear();

		assertFalse(snapshot.isKnown());
		assertEquals(0, snapshot.quantityOf(SHARK));
	}
}
