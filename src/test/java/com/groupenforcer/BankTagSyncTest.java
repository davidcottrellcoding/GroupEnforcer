package com.groupenforcer;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class BankTagSyncTest
{
	private static final int BANDOS_CHESTPLATE = 11832;
	private static final int DRAGON_WARHAMMER = 13576;

	private Map<Integer, String> store;
	private BankTagSync sync;

	/** Stands in for the Bank Tags config, so these tests need no client and no ConfigManager. */
	private class FakeStore extends BankTagSync
	{
		FakeStore()
		{
			super(null);
		}

		@Override
		String readRaw(int itemId)
		{
			return store.get(itemId);
		}

		@Override
		void writeRaw(int itemId, String value)
		{
			store.put(itemId, value);
		}

		@Override
		void deleteRaw(int itemId)
		{
			store.remove(itemId);
		}
	}

	@Before
	public void setUp()
	{
		store = new HashMap<>();
		sync = new FakeStore();
	}

	private static MarkedList listOf(int... ids)
	{
		return new MarkedList(
			Arrays.stream(ids)
				.mapToObj(id -> new MarkedItem(id, 1, "Item " + id, null))
				.collect(Collectors.toList()),
			"tester", 0L);
	}

	@Test
	public void tagsEveryMarkedItem()
	{
		Set<Integer> tagged = sync.apply("gim", listOf(BANDOS_CHESTPLATE, DRAGON_WARHAMMER),
			Collections.emptySet());

		assertEquals("gim", store.get(BANDOS_CHESTPLATE));
		assertEquals("gim", store.get(DRAGON_WARHAMMER));
		assertEquals(new LinkedHashSet<>(Arrays.asList(BANDOS_CHESTPLATE, DRAGON_WARHAMMER)), tagged);
	}

	@Test
	public void preservesTagsTheUserAlreadyHadOnAnItem()
	{
		store.put(BANDOS_CHESTPLATE, "raids,pvm");

		sync.apply("gim", listOf(BANDOS_CHESTPLATE), Collections.emptySet());

		assertEquals("raids,pvm,gim", store.get(BANDOS_CHESTPLATE));
	}

	@Test
	public void unmarkingRemovesOnlyOurTag()
	{
		store.put(BANDOS_CHESTPLATE, "raids,gim,pvm");

		// Item was tagged last round, but is no longer on the list.
		sync.apply("gim", listOf(), Collections.singleton(BANDOS_CHESTPLATE));

		assertEquals("raids,pvm", store.get(BANDOS_CHESTPLATE));
	}

	@Test
	public void removingTheLastTagClearsTheKeyEntirely()
	{
		store.put(BANDOS_CHESTPLATE, "gim");

		sync.apply("gim", listOf(), Collections.singleton(BANDOS_CHESTPLATE));

		assertNull("a stale empty key would leave a phantom entry in Bank Tags",
			store.get(BANDOS_CHESTPLATE));
	}

	@Test
	public void reapplyingIsIdempotent()
	{
		Set<Integer> first = sync.apply("gim", listOf(BANDOS_CHESTPLATE), Collections.emptySet());
		sync.apply("gim", listOf(BANDOS_CHESTPLATE), first);

		assertEquals("gim", store.get(BANDOS_CHESTPLATE));
	}

	@Test
	public void clearRemovesTheTagFromEverything()
	{
		store.put(BANDOS_CHESTPLATE, "gim,raids");
		store.put(DRAGON_WARHAMMER, "gim");

		sync.clear("gim", new LinkedHashSet<>(Arrays.asList(BANDOS_CHESTPLATE, DRAGON_WARHAMMER)));

		assertEquals("raids", store.get(BANDOS_CHESTPLATE));
		assertNull(store.get(DRAGON_WARHAMMER));
	}

	@Test
	public void tagNamesAreNormalised()
	{
		assertEquals("gim", BankTagSync.normalise("  GIM  "));
		// A comma would split into two tags and corrupt the Bank Tags value.
		assertEquals("gimstuff", BankTagSync.normalise("gim,stuff"));
		assertEquals("", BankTagSync.normalise(null));
	}

	@Test
	public void emptyTagNameIsIgnoredRatherThanWritingGarbage()
	{
		Set<Integer> tagged = sync.apply("   ", listOf(BANDOS_CHESTPLATE), Collections.emptySet());

		assertEquals(Collections.emptySet(), tagged);
		assertNull(store.get(BANDOS_CHESTPLATE));
	}
}
