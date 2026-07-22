package com.groupenforcer;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Reads and writes the group's shared marked list as a single JSON file in a private GitHub repo, via
 * the Contents API.
 *
 * <p>Writes go through {@link #push(UnaryOperator, Runnable, Consumer)}, which takes a <i>mutation</i>
 * rather than a finished list. On a conflict (someone else pushed since we last read) the mutation is
 * simply replayed against the freshly-fetched list, so concurrent add/remove operations from different
 * group members compose instead of clobbering each other.
 *
 * <p>Every call uses {@link Call#enqueue}: RuneLite installs an interceptor that throws if an HTTP call
 * is made on the client thread or the EDT.
 */
@Slf4j
@Singleton
public class ListSyncService
{
	private static final String API_BASE = "https://api.github.com";
	private static final MediaType JSON = MediaType.get("application/json");
	private static final int MAX_PUSH_ATTEMPTS = 4;

	/**
	 * The list file says it was written in a newer format than this build understands. Refusing to read
	 * it matters most on push: an old client rewriting the file would silently strip the newer fields.
	 */
	static class NewerSchemaException extends RuntimeException
	{
		NewerSchemaException(int schema)
		{
			super("Your group's list uses a newer format (schema " + schema
				+ "). Update Group Enforcer to keep syncing.");
		}
	}

	private final OkHttpClient okHttpClient;
	private final Gson gson;
	private final GroupEnforcerConfig config;

	/** Blob SHA of the revision we last read, required by the Contents API to write safely. */
	private volatile String lastSha;

	/** ETag of the last successful GET, so unchanged polls come back as a cheap 304. */
	private volatile String lastEtag;

	@Inject
	private ListSyncService(OkHttpClient okHttpClient, Gson gson, GroupEnforcerConfig config)
	{
		this.okHttpClient = okHttpClient;
		this.gson = gson;
		this.config = config;
	}

	/**
	 * Where to sync to. A pasted group key wins over the individual fields, so a member who has been
	 * given a key does not also have to clear out whatever they typed before.
	 *
	 * @throws GroupKey.InvalidKeyException if a key is set but unusable
	 */
	public GroupCredentials credentials()
	{
		String key = config.groupKey();
		if (key != null && !key.trim().isEmpty())
		{
			return GroupKey.decode(key);
		}

		return new GroupCredentials(
			config.repoOwner(), config.repoName(), config.repoPath(), config.githubToken());
	}

	/** True when the user has filled in enough config for sync to be attempted at all. */
	public boolean isConfigured()
	{
		if (!config.syncEnabled())
		{
			return false;
		}

		try
		{
			return credentials().isComplete();
		}
		catch (GroupKey.InvalidKeyException e)
		{
			return false;
		}
	}

	/** Null when sync is ready, otherwise a message explaining what is wrong. */
	@Nullable
	public String configurationProblem()
	{
		if (!config.syncEnabled())
		{
			return "Group sync is turned off.";
		}

		try
		{
			return credentials().isComplete()
				? null
				: "Set a group key, or fill in the repo owner, name, and token.";
		}
		catch (GroupKey.InvalidKeyException e)
		{
			return e.getMessage();
		}
	}

	public void resetCachedRevision()
	{
		lastSha = null;
		lastEtag = null;
	}

	/**
	 * Fetch the current list.
	 *
	 * @param onChanged   called with the new list when the file has changed since the last fetch
	 * @param onUnchanged called instead when GitHub replied 304
	 * @param onError     called with a human-readable message on any failure
	 */
	public void fetch(Consumer<MarkedList> onChanged, @Nullable Runnable onUnchanged, Consumer<String> onError)
	{
		if (!isConfigured())
		{
			String problem = configurationProblem();
			onError.accept(problem == null ? "Group sync is not configured." : problem);
			return;
		}

		Request.Builder builder = new Request.Builder()
			.url(contentsUrl())
			.get();
		applyCommonHeaders(builder);

		String etag = lastEtag;
		if (etag != null)
		{
			builder.header("If-None-Match", etag);
		}

		okHttpClient.newCall(builder.build()).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				log.debug("group enforcer: list fetch failed", e);
				onError.accept("Could not reach GitHub: " + e.getMessage());
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (Response r = response)
				{
					if (r.code() == 304)
					{
						if (onUnchanged != null)
						{
							onUnchanged.run();
						}
						return;
					}

					if (!r.isSuccessful())
					{
						onError.accept(describeFailure(r));
						return;
					}

					ResponseBody body = r.body();
					if (body == null)
					{
						onError.accept("GitHub returned an empty response.");
						return;
					}

					JsonObject envelope = gson.fromJson(body.string(), JsonObject.class);
					lastSha = envelope.get("sha").getAsString();
					lastEtag = r.header("ETag");

					MarkedList list = decodeContents(envelope);
					onChanged.accept(list);
				}
				catch (NewerSchemaException e)
				{
					onError.accept(e.getMessage());
				}
				catch (JsonSyntaxException | IllegalStateException | IOException e)
				{
					log.debug("group enforcer: could not parse list", e);
					onError.accept("Could not parse the group list: " + e.getMessage());
				}
			}
		});
	}

	/**
	 * Apply {@code mutation} to the newest version of the list and write the result back, retrying
	 * against a re-read list if another member pushed in the meantime.
	 */
	public void push(UnaryOperator<MarkedList> mutation, Runnable onSuccess, Consumer<String> onError)
	{
		if (!isConfigured())
		{
			String problem = configurationProblem();
			onError.accept(problem == null ? "Group sync is not configured." : problem);
			return;
		}

		// Always start from a fresh read so the mutation applies to current state, not a stale cache.
		fetchForWrite(mutation, onSuccess, onError, 1);
	}

	private void fetchForWrite(UnaryOperator<MarkedList> mutation, Runnable onSuccess,
		Consumer<String> onError, int attempt)
	{
		Request.Builder builder = new Request.Builder().url(contentsUrl()).get();
		applyCommonHeaders(builder);

		okHttpClient.newCall(builder.build()).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				onError.accept("Could not reach GitHub: " + e.getMessage());
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (Response r = response)
				{
					MarkedList current;
					String sha;

					if (r.code() == 404)
					{
						// First ever push -- the file does not exist yet, so there is no sha to send.
						current = new MarkedList();
						sha = null;
					}
					else if (r.isSuccessful())
					{
						ResponseBody body = r.body();
						if (body == null)
						{
							onError.accept("GitHub returned an empty response.");
							return;
						}
						JsonObject envelope = gson.fromJson(body.string(), JsonObject.class);
						sha = envelope.get("sha").getAsString();
						current = decodeContents(envelope);
					}
					else
					{
						onError.accept(describeFailure(r));
						return;
					}

					MarkedList updated = mutation.apply(current);
					put(updated, sha, mutation, onSuccess, onError, attempt);
				}
				catch (NewerSchemaException e)
				{
					onError.accept(e.getMessage());
				}
				catch (JsonSyntaxException | IllegalStateException | IOException e)
				{
					onError.accept("Could not parse the group list: " + e.getMessage());
				}
			}
		});
	}

	private void put(MarkedList list, @Nullable String sha, UnaryOperator<MarkedList> mutation,
		Runnable onSuccess, Consumer<String> onError, int attempt)
	{
		String json = gson.toJson(list);
		String encoded = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));

		JsonObject payload = new JsonObject();
		payload.addProperty("message", "Update marked items"
			+ (list.getUpdatedBy() == null ? "" : " (" + list.getUpdatedBy() + ")"));
		payload.addProperty("content", encoded);
		if (sha != null)
		{
			payload.addProperty("sha", sha);
		}

		Request.Builder builder = new Request.Builder()
			.url(contentsUrl())
			.put(RequestBody.create(JSON, payload.toString()));
		applyCommonHeaders(builder);

		okHttpClient.newCall(builder.build()).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				onError.accept("Could not reach GitHub: " + e.getMessage());
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (Response r = response)
				{
					if (r.isSuccessful())
					{
						// Force the next poll to re-read; the sha and etag we hold are now stale.
						resetCachedRevision();
						onSuccess.run();
						return;
					}

					// 409 is the documented conflict code; GitHub also returns 422 for a stale sha.
					boolean conflict = r.code() == 409 || r.code() == 422;
					if (conflict && attempt < MAX_PUSH_ATTEMPTS)
					{
						log.debug("group enforcer: push conflict, retrying (attempt {})", attempt);
						fetchForWrite(mutation, onSuccess, onError, attempt + 1);
						return;
					}

					if (conflict)
					{
						onError.accept("Someone else kept pushing while we retried -- try again.");
						return;
					}

					onError.accept(describeFailure(r));
				}
			}
		});
	}

	private MarkedList decodeContents(JsonObject envelope)
	{
		// GitHub wraps base64 content at 60 chars; the MIME decoder tolerates the line breaks.
		String raw = envelope.get("content").getAsString();
		String json = new String(Base64.getMimeDecoder().decode(raw), StandardCharsets.UTF_8);
		MarkedList list = gson.fromJson(json, MarkedList.class);
		if (list != null && list.getSchema() > MarkedList.CURRENT_SCHEMA)
		{
			throw new NewerSchemaException(list.getSchema());
		}
		return list == null ? new MarkedList() : list;
	}

	/**
	 * Check that the token can see the repo at all, without touching the list file -- during first-time
	 * setup the file legitimately does not exist yet. Used by the setup wizard (with credentials that
	 * are not saved yet) and the panel's Test button.
	 */
	public void test(GroupCredentials credentials, Runnable onSuccess, Consumer<String> onError)
	{
		HttpUrl url = HttpUrl.get(API_BASE).newBuilder()
			.addPathSegment("repos")
			.addPathSegment(credentials.getOwner())
			.addPathSegment(credentials.getRepo())
			.build();

		Request.Builder builder = new Request.Builder().url(url).get();
		applyCommonHeaders(builder, credentials);

		okHttpClient.newCall(builder.build()).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				onError.accept("Could not reach GitHub: " + e.getMessage());
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (Response r = response)
				{
					if (r.isSuccessful())
					{
						onSuccess.run();
					}
					else if (r.code() == 404)
					{
						// For private repos GitHub answers 404, not 403, when the token has no access.
						onError.accept("GitHub cannot see that repo (404). Check the owner and name, "
							+ "and that the token was given access to this repository.");
					}
					else
					{
						onError.accept(describeFailure(r));
					}
				}
			}
		});
	}

	private HttpUrl contentsUrl()
	{
		return contentsUrl(credentials());
	}

	private HttpUrl contentsUrl(GroupCredentials credentials)
	{
		HttpUrl.Builder builder = HttpUrl.get(API_BASE).newBuilder()
			.addPathSegment("repos")
			.addPathSegment(credentials.getOwner())
			.addPathSegment(credentials.getRepo())
			.addPathSegment("contents");

		for (String segment : credentials.getPath().split("/"))
		{
			if (!segment.isEmpty())
			{
				builder.addPathSegment(segment);
			}
		}

		return builder.build();
	}

	private void applyCommonHeaders(Request.Builder builder)
	{
		applyCommonHeaders(builder, credentials());
	}

	private void applyCommonHeaders(Request.Builder builder, GroupCredentials credentials)
	{
		builder.header("Authorization", "Bearer " + credentials.getToken())
			.header("Accept", "application/vnd.github+json")
			.header("X-GitHub-Api-Version", "2022-11-28");
	}

	private static String describeFailure(Response response)
	{
		switch (response.code())
		{
			case 401:
				return "GitHub rejected the access token (401). Check it has not expired.";
			case 403:
				return "GitHub refused the request (403). Check the token has Contents: read and write.";
			case 404:
				return "List file not found (404). Check the repo owner, name, and file path.";
			default:
				return "GitHub returned HTTP " + response.code() + ".";
		}
	}
}
