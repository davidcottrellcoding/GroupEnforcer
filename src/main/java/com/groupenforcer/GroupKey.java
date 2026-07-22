package com.groupenforcer;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * Packs the group's sync settings into a single string that one member generates and the rest paste in,
 * instead of everyone typing four fields correctly.
 *
 * <p>Format: {@code GE1-<payload>-<checksum>}, where payload is url-safe base64 of a small JSON object
 * and checksum is the first six hex characters of its SHA-256. The checksum exists so a truncated or
 * mangled paste is rejected immediately with a clear message, rather than looking configured and then
 * failing on the first sync.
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

	private static final Gson GSON = new Gson();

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
		JsonObject json = new JsonObject();
		json.addProperty("o", credentials.getOwner());
		json.addProperty("r", credentials.getRepo());
		json.addProperty("p", credentials.getPath());
		json.addProperty("t", credentials.getToken());

		String payload = Base64.getUrlEncoder().withoutPadding()
			.encodeToString(json.toString().getBytes(StandardCharsets.UTF_8));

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

		String[] parts = cleaned.split(SEPARATOR);
		if (parts.length != 3)
		{
			throw new InvalidKeyException("That does not look like a group key -- it should look like "
				+ "GE1-xxxxx-yyyyyy.");
		}

		if (!PREFIX.equals(parts[0]))
		{
			throw new InvalidKeyException("Unrecognised key format '" + parts[0]
				+ "'. You may need a newer version of the plugin.");
		}

		String payload = parts[1];
		if (!checksum(payload).equalsIgnoreCase(parts[2]))
		{
			throw new InvalidKeyException("This group key looks incomplete or mistyped. Copy the whole "
				+ "thing and paste it again.");
		}

		JsonObject json;
		try
		{
			String decoded = new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8);
			json = GSON.fromJson(decoded, JsonObject.class);
		}
		catch (IllegalArgumentException | JsonSyntaxException e)
		{
			throw new InvalidKeyException("This group key is corrupted and could not be read.");
		}

		if (json == null)
		{
			throw new InvalidKeyException("This group key is corrupted and could not be read.");
		}

		GroupCredentials credentials = new GroupCredentials(
			string(json, "o"), string(json, "r"), string(json, "p"), string(json, "t"));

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

	private static String string(JsonObject json, String member)
	{
		return json.has(member) && !json.get(member).isJsonNull()
			? json.get(member).getAsString()
			: "";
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
