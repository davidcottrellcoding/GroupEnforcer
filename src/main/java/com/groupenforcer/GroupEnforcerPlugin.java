package com.groupenforcer;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemContainer;
import net.runelite.api.KeyCode;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.ScriptID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.RuneLite;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import net.runelite.client.Notifier;

@Slf4j
@PluginDescriptor(
	name = "Group Enforcer",
	description = "Warns you when you try to log out still holding items your group keeps in group storage",
	tags = {"group", "ironman", "gim", "storage", "shared"}
)
public class GroupEnforcerPlugin extends Plugin
{
	/** The "Loading..." / "Saving..." modal group storage uses; its text is child 1. */
	private static final int LOADING_ICON_MODAL_TEXT_CHILD = 1;

	/** {@code VarbitID.IRONMAN} values for the three group ironman variants. */
	private static final int ACCOUNT_TYPE_GIM = 4;
	private static final int ACCOUNT_TYPE_HARDCORE_GIM = 5;
	private static final int ACCOUNT_TYPE_UNRANKED_GIM = 6;

	private static final String CACHE_DIR = "groupenforcer";
	private static final String CACHE_FILE = "list.json";

	/**
	 * Interfaces whose item widgets offer "Mark for storage": inventory (including the bank-side and
	 * group-storage-side variants the game swaps in), the bank, worn equipment, and the group storage
	 * chest itself -- the natural place to decide what belongs there.
	 */
	private static final Set<Integer> MARKABLE_INTERFACES = Set.of(
		InterfaceID.INVENTORY, InterfaceID.BANKSIDE, InterfaceID.BANKMAIN, InterfaceID.WORNITEMS,
		InterfaceID.SHARED_BANK, InterfaceID.SHARED_BANK_SIDE);

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private GroupEnforcerConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private Notifier notifier;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	@Inject
	private ListSyncService syncService;

	@Inject
	private HeldItemScanner scanner;

	@Inject
	private GroupStorageSnapshot storageSnapshot;

	@Inject
	private GroupEnforcerOverlay overlay;

	@Inject
	private MarkedItemOverlay markedItemOverlay;

	@Inject
	private DepositChecklistOverlay depositChecklistOverlay;

	@Inject
	private BankTagSync bankTagSync;

	/** Item ids currently written into the bank tag, so removals can be untagged. */
	private Set<Integer> taggedItemIds = new LinkedHashSet<>();

	/** The (normalised) tag name those ids were written under, so a rename can clean up after itself. */
	private String appliedTagName = "";

	private GroupEnforcerPanel panel;
	private NavigationButton navButton;
	private ScheduledFuture<?> pollTask;

	private volatile MarkedList markedList = new MarkedList();
	private volatile List<HeldItem> heldItems = Collections.emptyList();

	/** Whether the bank has been opened this session, so the panel can admit when its view is partial. */
	private volatile boolean bankKnown;

	/** Suppress repeat nags within the same logout attempt burst. */
	private long lastWarningMillis;
	private static final long WARNING_COOLDOWN_MS = 3000;

	/** Logout clicks intercepted so far in the current confirmation sequence. */
	private int confirmClicks;

	/**
	 * Local player name, cached on the client thread. Mutations are replayed on sync worker threads on
	 * push conflicts, and touching {@link Client} there is not allowed.
	 */
	private volatile String localPlayerName = "unknown";

	@Provides
	GroupEnforcerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GroupEnforcerConfig.class);
	}

	@Override
	protected void startUp()
	{
		markedList = loadCachedList();

		if (config.bankTagEnabled())
		{
			// Assume everything on the cached list was tagged last session, so items the group removed
			// while this client was offline still get untagged once the first pull lands.
			taggedItemIds = new LinkedHashSet<>(markedList.byId().keySet());
		}

		panel = new GroupEnforcerPanel(this, itemManager);
		BufferedImage icon = ImageUtil.loadImageResource(getClass(), "/icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Group Enforcer")
			.icon(icon)
			.priority(6)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);

		overlayManager.add(overlay);
		overlayManager.add(markedItemOverlay);
		overlayManager.add(depositChecklistOverlay);

		refreshPanel();
		syncBankTag();
		schedulePolling();

		if (syncService.isConfigured())
		{
			pullNow();
		}
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		overlayManager.remove(markedItemOverlay);
		overlayManager.remove(depositChecklistOverlay);
		clientToolbar.removeNavigation(navButton);
		cancelPolling();

		heldItems = Collections.emptyList();
		storageSnapshot.clear();
		panel = null;
	}

	// -----------------------------------------------------------------------------------------------
	// Game events
	// -----------------------------------------------------------------------------------------------

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			// Containers and the storage snapshot belong to the session that just ended.
			heldItems = Collections.emptyList();
			storageSnapshot.clear();
			confirmClicks = 0;
			refreshPanel();
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		int id = event.getContainerId();

		if (id == InventoryID.INV || id == InventoryID.WORN || id == InventoryID.BANK
			|| id == InventoryID.INV_PLAYER_TEMP)
		{
			rescan();
		}
		else if (id == InventoryID.INV_GROUP_TEMP)
		{
			// Staged only -- these intermediate states can still be rolled back.
			storageSnapshot.stage(HeldItemScanner.countItems(event.getItemContainer(), itemResolver()));
		}
	}

	@Subscribe
	public void onScriptPostFired(ScriptPostFired event)
	{
		if (event.getScriptId() == ScriptID.GROUP_IRONMAN_STORAGE_BUILD)
		{
			// The interface just built from server data, so what is staged is authoritative.
			ItemContainer storage = client.getItemContainer(InventoryID.INV_GROUP_TEMP);
			if (storage != null)
			{
				storageSnapshot.stage(HeldItemScanner.countItems(storage, itemResolver()));
			}
			if (storageSnapshot.commit(System.currentTimeMillis()))
			{
				refreshPanel();
			}
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (client.getLocalPlayer() != null && client.getLocalPlayer().getName() != null)
		{
			localPlayerName = client.getLocalPlayer().getName();
		}

		// Group storage writes back through a "Saving..." modal; that is the moment our staged view
		// becomes what the group will actually see.
		Widget savingText = client.getWidget(InterfaceID.LOADING_ICON_MODAL, LOADING_ICON_MODAL_TEXT_CHILD);
		if (savingText != null && "saving...".equalsIgnoreCase(savingText.getText()))
		{
			if (storageSnapshot.commit(System.currentTimeMillis()))
			{
				refreshPanel();
			}
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		// Opening the logout tab or the world switcher is itself a statement of intent, and catches the
		// case where the player is about to click without us having to wait for the click.
		if (event.getGroupId() == InterfaceID.LOGOUT
			|| (event.getGroupId() == InterfaceID.WORLDSWITCHER && config.warnOnWorldHop()))
		{
			warnIfHolding();
		}
	}

	/**
	 * Handles logout-ish menu clicks.
	 *
	 * <p>With "clicks to confirm" at 0 -- the default -- this only observes: it warns and lets the click
	 * through untouched. Above 0 it consumes that many clicks first, turning logout into a
	 * click-again-to-confirm. That is a confirmation, not a lock: the player always gets through by
	 * clicking again, and the counter resets once nothing is owed.
	 */
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		Widget widget = event.getWidget();
		if (widget == null)
		{
			return;
		}

		int group = WidgetUtil.componentToInterface(widget.getId());
		if (group != InterfaceID.LOGOUT && group != InterfaceID.WORLDSWITCHER)
		{
			return;
		}

		// Within those interfaces, only the buttons that actually leave the world are interesting --
		// the child indices have shifted between client versions, so match on the option text instead.
		// Classified by text rather than by interface, because the world switcher panel has its own
		// Logout button: that click is a logout, not a hop.
		String option = Text.removeTags(event.getMenuOption());
		boolean isLogout = "Logout".equalsIgnoreCase(option);
		boolean isHop = "World Switcher".equalsIgnoreCase(option) || "Switch".equalsIgnoreCase(option);
		if (!isLogout && !isHop)
		{
			return;
		}

		if (isHop && !config.warnOnWorldHop())
		{
			return;
		}

		if (heldItems.isEmpty())
		{
			confirmClicks = 0;
			return;
		}

		int required = Math.max(0, config.logoutConfirmAttempts());
		if (required > 0 && confirmClicks < required)
		{
			confirmClicks++;
			event.consume();

			int remaining = required - confirmClicks;
			clientThread.invokeLater(() -> client.addChatMessage(ChatMessageType.GAMEMESSAGE, "",
				"Group Enforcer: hold on -- you still have group items. Click "
					+ (remaining == 0 ? "again" : remaining + " more times") + " to log out anyway.",
				null));

			warnIfHolding();
			return;
		}

		// Confirmed, or confirmation disabled: let it through, but still say something.
		confirmClicks = 0;
		warnIfHolding();
	}

	/**
	 * Shift + right-click an item in your inventory, bank, or worn equipment to add or remove it from the
	 * group's list. This only <i>adds</i> a client-side menu entry and never removes or reorders existing
	 * ones, and the action it performs is local -- nothing is sent to the game server.
	 */
	@Subscribe
	public void onMenuOpened(MenuOpened event)
	{
		if (!client.isKeyPressed(KeyCode.KC_SHIFT))
		{
			return;
		}

		for (MenuEntry entry : event.getMenuEntries())
		{
			Widget widget = entry.getWidget();
			if (widget == null || widget.getItemId() <= 0)
			{
				continue;
			}

			int group = WidgetUtil.componentToInterface(widget.getId());
			if (!MARKABLE_INTERFACES.contains(group))
			{
				continue;
			}

			addMarkMenuEntry(widget.getItemId());
			return;
		}
	}

	private void addMarkMenuEntry(int rawItemId)
	{
		int itemId = itemManager.canonicalize(rawItemId);
		String name = itemManager.getItemComposition(itemId).getName();
		boolean alreadyMarked = markedList.byId().containsKey(itemId);

		client.getMenu().createMenuEntry(-1)
			.setOption(alreadyMarked ? "Unmark for storage" : "Mark for storage")
			.setTarget("<col=ff9040>" + name + "</col>")
			.setType(MenuAction.RUNELITE)
			.onClick(e -> toggleMarked(itemId, name, alreadyMarked));
	}

	private void toggleMarked(int itemId, String name, boolean wasMarked)
	{
		mutateAndPush(current ->
		{
			List<MarkedItem> items = new ArrayList<>(current.getItems());
			items.removeIf(item -> item.getId() == itemId);
			if (!wasMarked)
			{
				items.add(new MarkedItem(itemId, 1, name, null));
			}
			return stamp(items);
		}, wasMarked ? "unmark of " + name : "mark of " + name);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!GroupEnforcerConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}

		if ("pollSeconds".equals(event.getKey()) || "syncEnabled".equals(event.getKey()))
		{
			schedulePolling();
		}

		if (event.getKey() != null && (event.getKey().startsWith("repo")
			|| "groupKey".equals(event.getKey()) || "githubToken".equals(event.getKey())))
		{
			// Pointing at a different list -- the cached sha and etag describe the old one.
			syncService.resetCachedRevision();
			pullNow();
		}

		// Changing what counts changes what is currently flagged.
		if (event.getKey() != null && event.getKey().startsWith("warn"))
		{
			rescan();
		}

		if (event.getKey() != null && event.getKey().startsWith("bankTag"))
		{
			syncBankTag();
		}
	}

	// -----------------------------------------------------------------------------------------------
	// Enforcement
	// -----------------------------------------------------------------------------------------------

	/**
	 * Recompute what the player is holding. Safe to call from any thread -- everything that touches the
	 * client, including the account-type check, happens inside the client thread callback.
	 */
	private void rescan()
	{
		clientThread.invokeLater(() ->
		{
			if (!isGroupIronman())
			{
				heldItems = Collections.emptyList();
				bankKnown = false;
			}
			else
			{
				heldItems = scanner.scan(markedList, enabledLocations());
				bankKnown = scanner.isBankKnown();
			}

			// Once everything is stored, drop any lingering logout warning rather than making the player
			// wait out its timer.
			if (heldItems.isEmpty())
			{
				overlay.clear();
				// Nothing owed any more, so the next logout should not have to be confirmed.
				confirmClicks = 0;
			}

			refreshPanel();
		});
	}

	/** The places this member has chosen to treat as "not stored yet". */
	private Set<ItemLocation> enabledLocations()
	{
		Set<ItemLocation> locations = EnumSet.noneOf(ItemLocation.class);
		if (config.warnInventory())
		{
			locations.add(ItemLocation.INVENTORY);
		}
		if (config.warnEquipment())
		{
			locations.add(ItemLocation.EQUIPMENT);
		}
		if (config.warnBank())
		{
			locations.add(ItemLocation.BANK);
		}
		return locations;
	}

	/**
	 * Keep the bank tag in step with the marked list, so bank filtering shows the right items.
	 * Synchronized because it is reached from sync callbacks, config changes, and startup alike.
	 */
	private synchronized void syncBankTag()
	{
		String tag = BankTagSync.normalise(config.bankTagName());
		boolean enabled = config.bankTagEnabled() && !tag.isEmpty();

		// If the tag was renamed or the feature switched off, remove our entries from the name we
		// actually wrote them under -- clearing under the *new* name would orphan the old tag forever.
		if (!appliedTagName.isEmpty() && (!enabled || !appliedTagName.equals(tag)))
		{
			bankTagSync.clear(appliedTagName, taggedItemIds);
			taggedItemIds = new LinkedHashSet<>();
			appliedTagName = "";
		}

		if (!enabled)
		{
			return;
		}

		taggedItemIds = bankTagSync.apply(tag, markedList, taggedItemIds);
		appliedTagName = tag;
	}

	private void warnIfHolding()
	{
		if (!config.warnOnLogoutAttempt() || heldItems.isEmpty())
		{
			return;
		}

		long now = System.currentTimeMillis();
		if (now - lastWarningMillis < WARNING_COOLDOWN_MS)
		{
			return;
		}
		lastWarningMillis = now;
		overlay.trigger();

		StringBuilder summary = new StringBuilder();
		for (HeldItem held : heldItems)
		{
			if (summary.length() > 0)
			{
				summary.append(", ");
			}
			summary.append(held.getMarked().getName())
				.append(" x").append(held.getTotalQuantity())
				.append(" (").append(held.describeLocations()).append(')');
		}

		String message = "Group Enforcer: these belong in group storage -- " + summary;

		if (config.chatMessageOnLogoutAttempt())
		{
			clientThread.invokeLater(
				() -> client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", message, null));
		}

		if (config.notifyOnLogoutAttempt())
		{
			notifier.notify(message);
		}
	}

	private boolean isGroupIronman()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return false;
		}
		int accountType = client.getVarbitValue(VarbitID.IRONMAN);
		return accountType == ACCOUNT_TYPE_GIM
			|| accountType == ACCOUNT_TYPE_HARDCORE_GIM
			|| accountType == ACCOUNT_TYPE_UNRANKED_GIM;
	}

	private ItemResolver itemResolver()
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

	// -----------------------------------------------------------------------------------------------
	// Sync
	// -----------------------------------------------------------------------------------------------

	private void schedulePolling()
	{
		cancelPolling();

		if (!config.syncEnabled())
		{
			return;
		}

		int seconds = Math.max(15, config.pollSeconds());
		pollTask = executor.scheduleWithFixedDelay(this::pullNow, seconds, seconds, TimeUnit.SECONDS);
	}

	private void cancelPolling()
	{
		if (pollTask != null)
		{
			pollTask.cancel(false);
			pollTask = null;
		}
	}

	/** Fetch the group's list. Safe to call from any thread; the HTTP call is always enqueued. */
	public void pullNow()
	{
		if (!syncService.isConfigured())
		{
			return;
		}

		syncService.fetch(
			list ->
			{
				markedList = list;
				saveCachedList(list);
				syncBankTag();
				rescan();
				refreshPanel();
				setPanelStatus("Synced.");
			},
			() -> setPanelStatus("Up to date."),
			this::setPanelStatus
		);
	}

	/**
	 * Apply a change to the group's list and push it. The change lands locally first, so the click takes
	 * effect instantly whether or not GitHub is reachable; the push then replays the same mutation
	 * against the server's copy, so two members editing at once do not clobber each other.
	 */
	public void mutateAndPush(UnaryOperator<MarkedList> mutation, String description)
	{
		MarkedList updated = mutation.apply(markedList);
		markedList = updated;
		// The caller is on the client thread or the EDT; neither should be doing file I/O.
		executor.execute(() -> saveCachedList(updated));
		syncBankTag();
		rescan();
		refreshPanel();

		if (!syncService.isConfigured())
		{
			setPanelStatus("Saved locally (group sync is off).");
			return;
		}

		setPanelStatus("Pushing " + description + "...");
		syncService.push(
			mutation,
			() ->
			{
				setPanelStatus("Pushed " + description + ".");
				pullNow();
			},
			error -> setPanelStatus("<html>Saved on this client, but not pushed: " + error
				+ " The next successful sync may undo it.</html>")
		);
	}

	/** Whether sync is on and has enough configuration to attempt requests. */
	public boolean isSyncConfigured()
	{
		return syncService.isConfigured();
	}

	/** Setup wizard: check credentials against GitHub before anything is saved. */
	public void testCredentials(GroupCredentials credentials, Runnable onSuccess, Consumer<String> onError)
	{
		syncService.test(credentials, onSuccess, onError);
	}

	/** Panel's Test button: check the currently-configured sync against GitHub. */
	public void testSync(Runnable onSuccess, Consumer<String> onError)
	{
		String problem = syncService.configurationProblem();
		if (problem != null)
		{
			onError.accept(problem);
			return;
		}
		syncService.test(syncService.credentials(), onSuccess, onError);
	}

	/**
	 * Setup wizard: store verified credentials and switch sync on. Any pasted group key is cleared,
	 * because a key takes precedence over the individual fields and would shadow these.
	 */
	public void applyManualSetup(GroupCredentials credentials)
	{
		configManager.setConfiguration(GroupEnforcerConfig.GROUP, "groupKey", "");
		configManager.setConfiguration(GroupEnforcerConfig.GROUP, "repoOwner", credentials.getOwner());
		configManager.setConfiguration(GroupEnforcerConfig.GROUP, "repoName", credentials.getRepo());
		configManager.setConfiguration(GroupEnforcerConfig.GROUP, "repoPath", credentials.getPath());
		configManager.setConfiguration(GroupEnforcerConfig.GROUP, "githubToken", credentials.getToken());
		configManager.setConfiguration(GroupEnforcerConfig.GROUP, "syncEnabled", true);
		syncService.resetCachedRevision();
	}

	/**
	 * Setup wizard: create (or update) {@code list.json}, seeding it with anything the founder marked
	 * locally before setting sync up, so their solo list becomes the group's starting list.
	 */
	public void pushInitialList(Runnable onSuccess, Consumer<String> onError)
	{
		syncService.push(current ->
		{
			List<MarkedItem> merged = new ArrayList<>(current.getItems());
			Map<Integer, MarkedItem> existing = current.byId();
			for (MarkedItem item : markedList.getItems())
			{
				if (!existing.containsKey(item.getId()))
				{
					merged.add(item);
				}
			}
			return stamp(merged);
		},
		() ->
		{
			pullNow();
			onSuccess.run();
		},
		onError);
	}

	/**
	 * Build a shareable group key from the current settings and put it on the clipboard.
	 *
	 * @return the key, so the caller can show it
	 * @throws IllegalStateException if there is nothing to build a key from; the message is user-facing
	 */
	public String copyGroupKeyToClipboard()
	{
		GroupCredentials credentials = syncService.credentials();

		if (!credentials.isComplete())
		{
			throw new IllegalStateException("There is nothing to share yet.\n\n"
				+ "Fill in Repo owner, Repo name, and Access token in the plugin settings under "
				+ "\"Group sync\", then copy a key.");
		}

		String key = GroupKey.encode(credentials);
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(key), null);
		return key;
	}

	/** Read whatever is on the clipboard as a group key. */
	public String readClipboard()
	{
		try
		{
			Object contents = Toolkit.getDefaultToolkit().getSystemClipboard()
				.getData(DataFlavor.stringFlavor);
			return contents == null ? "" : contents.toString();
		}
		catch (UnsupportedFlavorException | IOException | IllegalStateException e)
		{
			throw new IllegalStateException("Could not read your clipboard. Paste the key into the "
				+ "\"Group key\" box in the plugin settings instead.");
		}
	}

	/**
	 * Validate a pasted key and store it, switching sync on. Existing repo/token fields are left alone --
	 * the key takes precedence over them.
	 *
	 * @throws GroupKey.InvalidKeyException if the key is unusable; the message is user-facing
	 */
	public void applyGroupKey(String key)
	{
		// Throws with a specific message if the key is truncated, mistyped, or from a newer format.
		GroupKey.decode(key);

		configManager.setConfiguration(GroupEnforcerConfig.GROUP, "groupKey", key.trim()
			.replaceAll("\\s", ""));
		configManager.setConfiguration(GroupEnforcerConfig.GROUP, "syncEnabled", true);

		syncService.resetCachedRevision();
		pullNow();
	}

	/**
	 * Stamp the local player's name and the current time onto a list about to be pushed. Reads only the
	 * cached name, so it is safe to call from the sync threads that replay mutations on conflict.
	 */
	public MarkedList stamp(List<MarkedItem> items)
	{
		return new MarkedList(items, localPlayerName, System.currentTimeMillis());
	}

	// -----------------------------------------------------------------------------------------------
	// Local cache
	// -----------------------------------------------------------------------------------------------

	private Path cachePath()
	{
		return RuneLite.RUNELITE_DIR.toPath().resolve(CACHE_DIR).resolve(CACHE_FILE);
	}

	private MarkedList loadCachedList()
	{
		Path path = cachePath();
		if (!Files.exists(path))
		{
			return new MarkedList();
		}

		try
		{
			String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
			MarkedList list = gson.fromJson(json, MarkedList.class);
			return list == null ? new MarkedList() : list;
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("group enforcer: could not read cached list", e);
			return new MarkedList();
		}
	}

	private void saveCachedList(MarkedList list)
	{
		Path path = cachePath();
		try
		{
			Files.createDirectories(path.getParent());
			Files.write(path, gson.toJson(list).getBytes(StandardCharsets.UTF_8));
		}
		catch (IOException e)
		{
			log.warn("group enforcer: could not write cached list", e);
		}
	}

	// -----------------------------------------------------------------------------------------------
	// Accessors for the UI
	// -----------------------------------------------------------------------------------------------

	public MarkedList getMarkedList()
	{
		return markedList;
	}

	public List<HeldItem> getHeldItems()
	{
		return heldItems;
	}

	public GroupEnforcerConfig getConfig()
	{
		return config;
	}

	public GroupStorageSnapshot getStorageSnapshot()
	{
		return storageSnapshot;
	}

	public boolean isBankKnown()
	{
		return bankKnown;
	}

	/** Look up an item's canonical id and name for the panel's "add item" flow. */
	public void resolveItem(int rawItemId, java.util.function.BiConsumer<Integer, String> callback)
	{
		clientThread.invokeLater(() ->
		{
			int canonical = itemManager.canonicalize(rawItemId);
			String name = itemManager.getItemComposition(canonical).getName();
			SwingUtilities.invokeLater(() -> callback.accept(canonical, name));
		});
	}

	private void refreshPanel()
	{
		GroupEnforcerPanel current = panel;
		if (current != null)
		{
			SwingUtilities.invokeLater(current::rebuild);
		}
	}

	private void setPanelStatus(String status)
	{
		GroupEnforcerPanel current = panel;
		if (current != null)
		{
			SwingUtilities.invokeLater(() -> current.setStatus(status));
		}
	}

}
