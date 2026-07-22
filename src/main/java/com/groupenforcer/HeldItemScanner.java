package com.groupenforcer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.game.ItemManager;

/**
 * Works out which marked items the player is currently holding in their inventory, equipment, or personal
 * bank -- i.e. which ones failed to make it into group storage.
 *
 * <p>This deliberately never consults group storage. That container is only populated while the chest
 * interface is open and goes stale the moment another member touches it, so "is it on me?" is the only
 * question that can be answered reliably at logout time.
 */
@Singleton
public class HeldItemScanner
{
	private final Client client;
	private final ItemManager itemManager;

	@Inject
	private HeldItemScanner(Client client, ItemManager itemManager)
	{
		this.client = client;
		this.itemManager = itemManager;
	}

	/**
	 * Must be called on the client thread -- {@link ItemManager} and {@code ItemComposition} lookups are
	 * not thread safe.
	 *
	 * @param locations which places count as "still on me"; anything not listed is not even read
	 */
	public List<HeldItem> scan(MarkedList markedList, Set<ItemLocation> locations)
	{
		if (markedList.isEmpty() || locations.isEmpty())
		{
			return new ArrayList<>();
		}

		Map<ItemLocation, Map<Integer, Integer>> counts = new EnumMap<>(ItemLocation.class);

		if (locations.contains(ItemLocation.INVENTORY))
		{
			counts.put(ItemLocation.INVENTORY, countItems(inventoryContainer(), resolver()));
		}
		if (locations.contains(ItemLocation.EQUIPMENT))
		{
			counts.put(ItemLocation.EQUIPMENT, countContainer(InventoryID.WORN));
		}
		if (locations.contains(ItemLocation.BANK))
		{
			counts.put(ItemLocation.BANK, countContainer(InventoryID.BANK));
		}

		return match(markedList, counts);
	}

	/** True once the player has opened their bank this session, making bank contents readable. */
	public boolean isBankKnown()
	{
		return client.getItemContainer(InventoryID.BANK) != null;
	}

	/**
	 * While the group storage chest is open the game mirrors your inventory into a separate temporary
	 * container and stops updating the normal one, so depositing an item would not show up. Prefer the
	 * mirror when it exists, which is what makes the deposit checklist tick off live.
	 */
	@Nullable
	private ItemContainer inventoryContainer()
	{
		ItemContainer mirrored = client.getItemContainer(InventoryID.INV_PLAYER_TEMP);
		return mirrored != null && client.getWidget(InterfaceID.SharedBank.ITEMS) != null
			? mirrored
			: client.getItemContainer(InventoryID.INV);
	}

	private Map<Integer, Integer> countContainer(int containerId)
	{
		return countItems(client.getItemContainer(containerId), resolver());
	}

	private ItemResolver resolver()
	{
		return new ItemResolver()
		{
			@Override
			public int canonicalize(int itemId)
			{
				return itemManager.canonicalize(itemId);
			}

			@Override
			public boolean isPlaceholder(int itemId)
			{
				return itemManager.getItemComposition(itemId).getPlaceholderTemplateId() != -1;
			}
		};
	}

	static Map<Integer, Integer> countItems(@Nullable ItemContainer container, ItemResolver resolver)
	{
		return countItems(container == null ? null : container.getItems(), resolver);
	}

	/**
	 * Sum items by canonical item id, dropping empty slots and bank placeholders. Takes the raw array
	 * rather than the container so it can be tested with plain {@link Item} instances -- no client and no
	 * mocking framework required.
	 */
	static Map<Integer, Integer> countItems(@Nullable Item[] items, ItemResolver resolver)
	{
		Map<Integer, Integer> counts = new HashMap<>();
		if (items == null)
		{
			return counts;
		}

		for (Item item : items)
		{
			if (item == null)
			{
				continue;
			}

			int id = item.getId();
			int quantity = item.getQuantity();
			// Sparse containers use -1 (and occasionally 0) for empty slots.
			if (id <= 0 || quantity <= 0)
			{
				continue;
			}

			if (resolver.isPlaceholder(id))
			{
				continue;
			}

			counts.merge(resolver.canonicalize(id), quantity, Integer::sum);
		}

		return counts;
	}

	/**
	 * Intersect the marked list with what was found in each container. Package-private for testing.
	 */
	static List<HeldItem> match(MarkedList markedList, Map<ItemLocation, Map<Integer, Integer>> counts)
	{
		List<HeldItem> held = new ArrayList<>();

		for (MarkedItem marked : markedList.getItems())
		{
			EnumMap<ItemLocation, Integer> found = new EnumMap<>(ItemLocation.class);

			for (ItemLocation location : ItemLocation.values())
			{
				Map<Integer, Integer> inLocation = counts.get(location);
				if (inLocation == null)
				{
					continue;
				}
				Integer quantity = inLocation.get(marked.getId());
				if (quantity != null && quantity > 0)
				{
					found.put(location, quantity);
				}
			}

			if (!found.isEmpty())
			{
				held.add(new HeldItem(marked, found));
			}
		}

		return held;
	}
}
