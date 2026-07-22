package com.groupenforcer;

import java.util.Objects;

/**
 * Everything needed to reach the group's shared list: which repo holds it and the token to read and
 * write it. Either typed in field by field, or unpacked from a {@link GroupKey}.
 */
public class GroupCredentials
{
	private final String owner;
	private final String repo;
	private final String path;
	private final String token;

	public GroupCredentials(String owner, String repo, String path, String token)
	{
		this.owner = trim(owner);
		this.repo = trim(repo);
		this.path = trim(path).isEmpty() ? "list.json" : trim(path);
		this.token = trim(token);
	}

	private static String trim(String value)
	{
		return value == null ? "" : value.trim();
	}

	public String getOwner()
	{
		return owner;
	}

	public String getRepo()
	{
		return repo;
	}

	public String getPath()
	{
		return path;
	}

	public String getToken()
	{
		return token;
	}

	/** True when all the parts needed to make a request are present. */
	public boolean isComplete()
	{
		return !owner.isEmpty() && !repo.isEmpty() && !token.isEmpty();
	}

	@Override
	public boolean equals(Object o)
	{
		if (this == o)
		{
			return true;
		}
		if (!(o instanceof GroupCredentials))
		{
			return false;
		}
		GroupCredentials other = (GroupCredentials) o;
		return owner.equals(other.owner)
			&& repo.equals(other.repo)
			&& path.equals(other.path)
			&& token.equals(other.token);
	}

	@Override
	public int hashCode()
	{
		return Objects.hash(owner, repo, path, token);
	}

	@Override
	public String toString()
	{
		// Never let the token reach a log line.
		return "GroupCredentials{" + owner + "/" + repo + "/" + path + "}";
	}
}
