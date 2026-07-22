package com.groupenforcer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class GroupKeyTest
{
	private static final GroupCredentials CREDENTIALS =
		new GroupCredentials("davidc", "gim-list", "list.json", "github_pat_abc123");

	@Test
	public void roundTripsEveryField()
	{
		assertEquals(CREDENTIALS, GroupKey.decode(GroupKey.encode(CREDENTIALS)));
	}

	@Test
	public void keysAreRecognisablyPrefixed()
	{
		assertTrue(GroupKey.encode(CREDENTIALS).startsWith("GE1-"));
	}

	@Test
	public void survivesTheWhitespaceChatClientsAdd()
	{
		String key = GroupKey.encode(CREDENTIALS);
		String mangled = "  " + key.substring(0, 10) + "\n " + key.substring(10) + "\t";

		assertEquals(CREDENTIALS, GroupKey.decode(mangled));
	}

	@Test
	public void truncatedKeyIsRejectedWithAUsefulMessage()
	{
		String key = GroupKey.encode(CREDENTIALS);
		// Drop a chunk out of the middle of the payload, keeping the shape intact.
		String[] parts = key.split("-");
		String truncated = parts[0] + "-" + parts[1].substring(0, parts[1].length() - 4) + "-" + parts[2];

		try
		{
			GroupKey.decode(truncated);
			fail("expected a truncated key to be rejected");
		}
		catch (GroupKey.InvalidKeyException e)
		{
			assertTrue(e.getMessage(), e.getMessage().contains("incomplete or mistyped"));
		}
	}

	@Test
	public void singleCharacterTypoIsCaughtByTheChecksum()
	{
		String key = GroupKey.encode(CREDENTIALS);
		int index = key.length() - 10;
		char original = key.charAt(index);
		char swapped = original == 'a' ? 'b' : 'a';
		String typo = key.substring(0, index) + swapped + key.substring(index + 1);

		assertFalse(GroupKey.isValid(typo));
	}

	@Test
	public void garbageIsRejected()
	{
		assertFalse(GroupKey.isValid("hello"));
		assertFalse(GroupKey.isValid(""));
		assertFalse(GroupKey.isValid(null));
	}

	@Test
	public void unknownPrefixSuggestsAPluginUpdate()
	{
		String key = GroupKey.encode(CREDENTIALS);
		String futureVersion = "GE9" + key.substring(3);

		try
		{
			GroupKey.decode(futureVersion);
			fail("expected an unknown prefix to be rejected");
		}
		catch (GroupKey.InvalidKeyException e)
		{
			assertTrue(e.getMessage(), e.getMessage().contains("newer version"));
		}
	}

	@Test
	public void keyMissingATokenIsRejected()
	{
		String key = GroupKey.encode(new GroupCredentials("davidc", "gim-list", "list.json", ""));

		try
		{
			GroupKey.decode(key);
			fail("expected a tokenless key to be rejected");
		}
		catch (GroupKey.InvalidKeyException e)
		{
			assertTrue(e.getMessage(), e.getMessage().contains("access token"));
		}
	}

	@Test
	public void blankPathFallsBackToTheDefault()
	{
		GroupCredentials blankPath = new GroupCredentials("davidc", "gim-list", "  ", "tok");

		assertEquals("list.json", blankPath.getPath());
		assertEquals("list.json", GroupKey.decode(GroupKey.encode(blankPath)).getPath());
	}

	@Test
	public void tokenNeverAppearsInToString()
	{
		assertFalse(CREDENTIALS.toString().contains("github_pat_abc123"));
	}
}
