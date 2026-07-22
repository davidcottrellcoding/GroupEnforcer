package com.groupenforcer;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Item;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HeldItemScannerTest
{
	private static final int BANDOS_CHESTPLATE = 11832;
	private static final int NOTED_BANDOS_CHESTPLATE = 11833;
	private static final int PLACEHOLDER_BANDOS_CHESTPLATE = 20000;
	private static final int SHARK = 385;

	/** Folds the noted and placeholder variants used above onto the canonical chestplate id. */
	private final ItemResolver resolver = new ItemResolver()
	{
		@Override
		public int canonicalize(int itemId)
		{
			if (itemId == NOTED_BANDOS_CHESTPLATE || itemId == PLACEHOLDER_BANDOS_CHESTPLATE)
			{
				return BANDOS_CHESTPLATE;
			}
			return itemId;
		}

		@Override
		public boolean isPlaceholder(int itemId)
		{
			return itemId == PLACEHOLDER_BANDOS_CHESTPLATE;
		}
	};

	private static Item[] itemsOf(int... idQuantityPairs)
	{
		Item[] items = new Item[idQuantityPairs.length / 2];
		for (int i = 0; i < items.length; i++)
		{
			items[i] = new Item(idQuantityPairs[i * 2], idQuantityPairs[i * 2 + 1]);
		}
		return items;
	}

	@Test
	public void nullContainerCountsNothing()
	{
		assertTrue(HeldItemScanner.countItems((Item[]) null, resolver).isEmpty());
	}

	@Test
	public void emptySlotsAreIgnored()
	{
		Map<Integer, Integer> counts = HeldItemScanner.countItems(
			itemsOf(-1, 0, SHARK, 3, 0, 5), resolver);

		assertEquals(Collections.singletonMap(SHARK, 3), counts);
	}

	@Test
	public void notedStackCountsAsTheRealItem()
	{
		Map<Integer, Integer> counts = HeldItemScanner.countItems(
			itemsOf(NOTED_BANDOS_CHESTPLATE, 2), resolver);

		assertEquals(Integer.valueOf(2), counts.get(BANDOS_CHESTPLATE));
	}

	@Test
	public void placeholdersAreNotHeld()
	{
		Map<Integer, Integer> counts = HeldItemScanner.countItems(
			itemsOf(PLACEHOLDER_BANDOS_CHESTPLATE, 1), resolver);

		assertTrue("a bank placeholder is an empty slot marker, not an item", counts.isEmpty());
	}

	@Test
	public void notedAndUnnotedStacksSumTogether()
	{
		Map<Integer, Integer> counts = HeldItemScanner.countItems(
			itemsOf(BANDOS_CHESTPLATE, 1, NOTED_BANDOS_CHESTPLATE, 4), resolver);

		assertEquals(Integer.valueOf(5), counts.get(BANDOS_CHESTPLATE));
	}

	@Test
	public void matchReportsEveryLocationHoldingAMarkedItem()
	{
		MarkedList list = new MarkedList(
			Arrays.asList(new MarkedItem(BANDOS_CHESTPLATE, 1, "Bandos chestplate", null)),
			"tester", 0L);

		Map<ItemLocation, Map<Integer, Integer>> counts = new EnumMap<>(ItemLocation.class);
		counts.put(ItemLocation.INVENTORY, mapOf(BANDOS_CHESTPLATE, 2));
		counts.put(ItemLocation.EQUIPMENT, mapOf(BANDOS_CHESTPLATE, 1));
		counts.put(ItemLocation.BANK, mapOf(SHARK, 100));

		List<HeldItem> held = HeldItemScanner.match(list, counts);

		assertEquals(1, held.size());
		assertEquals(3, held.get(0).getTotalQuantity());
		assertEquals("Inventory, Equipped", held.get(0).describeLocations());
	}

	@Test
	public void matchIsSilentWhenNothingIsHeld()
	{
		MarkedList list = new MarkedList(
			Arrays.asList(new MarkedItem(BANDOS_CHESTPLATE, 1, "Bandos chestplate", null)),
			"tester", 0L);

		Map<ItemLocation, Map<Integer, Integer>> counts = new EnumMap<>(ItemLocation.class);
		counts.put(ItemLocation.INVENTORY, mapOf(SHARK, 4));

		assertTrue(HeldItemScanner.match(list, counts).isEmpty());
	}

	@Test
	public void anItemInADisabledLocationIsInvisibleNotJustUnreported()
	{
		MarkedList list = new MarkedList(
			Arrays.asList(new MarkedItem(BANDOS_CHESTPLATE, 1, "Bandos chestplate", null)),
			"tester", 0L);

		// Player has turned off "personal bank", and the item is only in the bank.
		Map<ItemLocation, Map<Integer, Integer>> counts = new EnumMap<>(ItemLocation.class);
		counts.put(ItemLocation.INVENTORY, Collections.emptyMap());
		counts.put(ItemLocation.EQUIPMENT, Collections.emptyMap());

		assertTrue(HeldItemScanner.match(list, counts).isEmpty());
	}

	@Test
	public void disablingOneLocationStillReportsTheOthers()
	{
		MarkedList list = new MarkedList(
			Arrays.asList(new MarkedItem(BANDOS_CHESTPLATE, 1, "Bandos chestplate", null)),
			"tester", 0L);

		// Bank scanning off, but it is equipped -- that must still be flagged.
		Map<ItemLocation, Map<Integer, Integer>> counts = new EnumMap<>(ItemLocation.class);
		counts.put(ItemLocation.EQUIPMENT, mapOf(BANDOS_CHESTPLATE, 1));

		List<HeldItem> held = HeldItemScanner.match(list, counts);

		assertEquals(1, held.size());
		assertEquals("Equipped", held.get(0).describeLocations());
	}

	@Test
	public void bankIsIgnoredWhenNotScanned()
	{
		MarkedList list = new MarkedList(
			Arrays.asList(new MarkedItem(BANDOS_CHESTPLATE, 1, "Bandos chestplate", null)),
			"tester", 0L);

		// No BANK key at all -- this is what the scan looks like with "count your bank" turned off.
		Map<ItemLocation, Map<Integer, Integer>> counts = new EnumMap<>(ItemLocation.class);
		counts.put(ItemLocation.INVENTORY, Collections.emptyMap());

		assertTrue(HeldItemScanner.match(list, counts).isEmpty());
	}

	private static Map<Integer, Integer> mapOf(int id, int quantity)
	{
		Map<Integer, Integer> map = new HashMap<>();
		map.put(id, quantity);
		return map;
	}
}
