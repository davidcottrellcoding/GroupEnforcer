package com.groupenforcer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Packs the group's sync settings into a single string that one member generates and the rest paste in,
 * instead of everyone typing four fields correctly.
 *
 * <p>Format: {@code GE1-<payload>-<checksum>}, where payload is url-safe base64 of the four settings
 * joined by a unit separator, and checksum is the first six hex characters of its SHA-256. The checksum
 * exists so a truncated or mangled paste is rejected immediately with a clear message, rather than
 * looking configured and then failing on the first sync.
 *
 * <p>The payload is deliberately not JSON: the Plugin Hub forbids a plugin constructing its own
 * {@code Gson}, and threading the injected one into a static helper for four strings is not worth it.
 *
 * <p><b>This is encoding, not encryption.</b> Anyone holding the key can recover the access token inside
 * it. Treat a group key exactly as carefully as the token itself: if it leaks, rotate the token on GitHub
 * and issue a new key.
 */
public final class GroupKey
{
	private static final String PREFIX = "GE1";
	private static final String SEPARATOR = "-";
	private static final int CHECKSUM_LENGTH = 6;

	/** ASCII unit separator -- cannot occur in a GitHub owner, repo, path, or token. */
	private static final String FIELD_SEPARATOR = String.valueOf((char) 0x1F);
	private static final int FIELD_COUNT = 4;

	private GroupKey()
	{
	}

	/** Thrown when a pasted key is not usable. The message is written to be shown to the user. */
	public static class InvalidKeyException extends IllegalArgumentException
	{
		public InvalidKeyException(String message)
		{
			super(message);
		}
	}

	public static String encode(GroupCredentials credentials)
	{
		String joined = String.join(FIELD_SEPARATOR,
			credentials.getOwner(), credentials.getRepo(), credentials.getPath(),
			credentials.getToken());

		String payload = Base64.getUrlEncoder().withoutPadding()
			.encodeToString(joined.getBytes(StandardCharsets.UTF_8));

		return PREFIX + SEPARATOR + payload + SEPARATOR + checksum(payload);
	}

	/**
	 * @throws InvalidKeyException if the key is malformed, corrupted, or from a newer format
	 */
	public static GroupCredentials decode(String key)
	{
		if (key == null || key.trim().isEmpty())
		{
			throw new InvalidKeyException("No group key provided.");
		}

		// Chat clients love to wrap and pad pasted strings.
		String cleaned = key.trim().replaceAll("\\s", "");

		// The payload is url-safe base64, whose alphabet itself contains '-'. So the key cannot be
		// split on dashes: only the first (after the prefix) and the last (before the checksum) are
		// separators, and everything between them is payload.
		int first = cleaned.indexOf(SEPARATOR);
		int last = cleaned.lastIndexOf(SEPARATOR);
		if (first < 0 || last <= first)
		{
			throw new InvalidKeyException("That does not look like a group key -- it should look like "
				+ "GE1-xxxxx-yyyyyy.");
		}

		String prefix = cleaned.substring(0, first);
		String payload = cleaned.substring(first + 1, last);
		String suppliedChecksum = cleaned.substring(last + 1);

		if (!PREFIX.equals(prefix))
		{
			throw new InvalidKeyException("Unrecognised key format '" + prefix
				+ "'. You may need a newer version of the plugin.");
		}

		if (payload.isEmpty() || !checksum(payload).equalsIgnoreCase(suppliedChecksum))
		{
			throw new InvalidKeyException("This group key looks incomplete or mistyped. Copy the whole "
				+ "thing and paste it again.");
		}

		String decoded;
		try
		{
			decoded = new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8);
		}
		catch (IllegalArgumentException e)
		{
			throw new InvalidKeyException("This group key is corrupted and could not be read.");
		}

		// -1 keeps trailing empty fields, so a key with no token still splits into four and is reported
		// as missing a token rather than as corrupt.
		String[] fields = decoded.split(Pattern.quote(FIELD_SEPARATOR), -1);
		if (fields.length != FIELD_COUNT)
		{
			throw new InvalidKeyException("This group key is corrupted and could not be read.");
		}

		GroupCredentials credentials =
			new GroupCredentials(fields[0], fields[1], fields[2], fields[3]);

		if (!credentials.isComplete())
		{
			throw new InvalidKeyException("This group key is missing the repo or the access token.");
		}

		return credentials;
	}

	/** Whether a key parses, without throwing -- for cheap validity checks. */
	public static boolean isValid(String key)
	{
		try
		{
			decode(key);
			return true;
		}
		catch (InvalidKeyException e)
		{
			return false;
		}
	}

	private static String checksum(String payload)
	{
		try
		{
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));

			StringBuilder hex = new StringBuilder();
			for (int i = 0; hex.length() < CHECKSUM_LENGTH; i++)
			{
				hex.append(String.format("%02x", hash[i]));
			}
			return hex.substring(0, CHECKSUM_LENGTH);
		}
		catch (NoSuchAlgorithmException e)
		{
			// SHA-256 is required of every JRE.
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}
}
