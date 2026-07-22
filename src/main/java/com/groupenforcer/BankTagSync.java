package com.groupenforcer;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.client.config.ConfigManager;

/**
 * Mirrors the marked list into a RuneLite <b>bank tag</b>, so typing {@code tag:gim} in your bank search
 * filters it to exactly the marked items.
 *
 * <p>This piggybacks on the built-in Bank Tags plugin by writing the tag config it already reads, rather
 * than reimplementing bank filtering. Nothing is clicked on the player's behalf -- the search is still
 * something they type.
 */
@Singleton
public class BankTagSync
{
	/** Config written by RuneLite's Bank Tags plugin: group "banktags", key "item_&lt;id&gt;". */
	private static final String BANKTAGS_GROUP = "banktags";
	private static final String ITEM_KEY_PREFIX = "item_";

	private final ConfigManager configManager;

	@Inject
	BankTagSync(ConfigManager configManager)
	{
		this.configManager = configManager;
	}

	/**
	 * Make the given tag contain exactly the marked items: tag everything on the list, and untag anything
	 * that used to be on it. Other tags on those items are preserved.
	 *
	 * @param tag       tag name, e.g. "gim"
	 * @param list      current marked list
	 * @param previous  ids that were tagged last time, so removals can be cleaned up
	 * @return the ids now tagged, to pass back as {@code previous} next time
	 */
	public Set<Integer> apply(String tag, MarkedList list, Set<Integer> previous)
	{
		String normalised = normalise(tag);
		if (normalised.isEmpty())
		{
			return previous;
		}

		Set<Integer> current = new LinkedHashSet<>(list.byId().keySet());

		for (Integer id : current)
		{
			addTag(id, normalised);
		}

		for (Integer id : previous)
		{
			if (!current.contains(id))
			{
				removeTag(id, normalised);
			}
		}

		return current;
	}

	/** Drop the tag from every item that currently carries it, e.g. when the feature is switched off. */
	public void clear(String tag, Set<Integer> tagged)
	{
		String normalised = normalise(tag);
		if (normalised.isEmpty())
		{
			return;
		}

		for (Integer id : tagged)
		{
			removeTag(id, normalised);
		}
	}

	private void addTag(int itemId, String tag)
	{
		Set<String> tags = readTags(itemId);
		if (tags.add(tag))
		{
			writeTags(itemId, tags);
		}
	}

	private void removeTag(int itemId, String tag)
	{
		Set<String> tags = readTags(itemId);
		if (tags.remove(tag))
		{
			writeTags(itemId, tags);
		}
	}

	private Set<String> readTags(int itemId)
	{
		String raw = readRaw(itemId);
		if (raw == null || raw.isEmpty())
		{
			return new LinkedHashSet<>();
		}

		return Arrays.stream(raw.split(","))
			.map(String::trim)
			.filter(s -> !s.isEmpty())
			.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	private void writeTags(int itemId, Set<String> tags)
	{
		if (tags.isEmpty())
		{
			// Leaving an empty value behind would show as a phantom entry in Bank Tags.
			deleteRaw(itemId);
		}
		else
		{
			writeRaw(itemId, String.join(",", tags));
		}
	}

	// The raw config accessors are isolated here so tests can substitute a plain map. ConfigManager has
	// four overloads of setConfiguration, which makes it painful to mock directly.

	@Nullable
	String readRaw(int itemId)
	{
		return configManager.getConfiguration(BANKTAGS_GROUP, ITEM_KEY_PREFIX + itemId);
	}

	void writeRaw(int itemId, String value)
	{
		configManager.setConfiguration(BANKTAGS_GROUP, ITEM_KEY_PREFIX + itemId, value);
	}

	void deleteRaw(int itemId)
	{
		configManager.unsetConfiguration(BANKTAGS_GROUP, ITEM_KEY_PREFIX + itemId);
	}

	/** Bank Tags stores tags lower-case and comma-separated, so a comma in a tag name would corrupt it. */
	static String normalise(@Nullable String tag)
	{
		if (tag == null)
		{
			return "";
		}
		return tag.trim().toLowerCase(Locale.ROOT).replace(",", "");
	}
}
