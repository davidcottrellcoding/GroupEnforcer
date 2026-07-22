package com.groupenforcer;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

/**
 * All settings here are <b>personal</b> -- they live in your own RuneLite config and affect only your
 * client. The one thing shared across the group is the marked-items list itself.
 */
@ConfigGroup(GroupEnforcerConfig.GROUP)
public interface GroupEnforcerConfig extends Config
{
	String GROUP = "groupenforcer";

	@ConfigSection(
		name = "Logout warning",
		description = "What happens when you try to log out still holding marked items",
		position = 0
	)
	String warningsSection = "warnings";

	@ConfigSection(
		name = "What counts",
		description = "Which places a marked item can be before the plugin complains",
		position = 1
	)
	String scopeSection = "scope";

	@ConfigSection(
		name = "Highlighting",
		description = "How marked items are drawn in your bank and inventory",
		position = 2
	)
	String highlightSection = "highlight";

	@ConfigSection(
		name = "Helpers",
		description = "The deposit checklist and bank tag",
		position = 3
	)
	String helpersSection = "helpers";

	@ConfigSection(
		name = "Group sync",
		description = "Sharing the marked list with the rest of your group",
		position = 4,
		closedByDefault = true
	)
	String syncSection = "sync";

	// -------------------------------------------------------------------------------------------
	// Logout warning
	// -------------------------------------------------------------------------------------------

	@ConfigItem(
		keyName = "warnOnLogoutAttempt",
		name = "Warn on logout",
		description = "When you click Logout or the world switcher while holding marked items, warn you. "
			+ "This never blocks the logout -- the plugin does not interfere with your actions.",
		position = 0,
		section = warningsSection
	)
	default boolean warnOnLogoutAttempt()
	{
		return true;
	}

	@ConfigItem(
		keyName = "warnOnWorldHop",
		name = "Warn on world hop",
		description = "Also warn when switching worlds while holding marked items. Hopping keeps you "
			+ "logged in, so you can turn this off to only be nagged on a real logout.",
		position = 1,
		section = warningsSection
	)
	default boolean warnOnWorldHop()
	{
		return true;
	}

	@Range(max = 5)
	@ConfigItem(
		keyName = "logoutConfirmAttempts",
		name = "Clicks to confirm",
		description = "Intercept this many logout clicks before letting one through, so a reflex logout "
			+ "does not slip past the warning. 0 means never intercept. You can always log out by "
			+ "clicking again -- this is a confirmation, not a lock.",
		position = 2,
		section = warningsSection
	)
	default int logoutConfirmAttempts()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "showOverlay",
		name = "On-screen banner",
		description = "Show a banner naming the items. It appears only after a logout attempt, not during "
			+ "normal play.",
		position = 3,
		section = warningsSection
	)
	default boolean showOverlay()
	{
		return true;
	}

	@Range(min = 2, max = 30)
	@ConfigItem(
		keyName = "warningSeconds",
		name = "Banner duration (s)",
		description = "How long the banner stays on screen. It also disappears as soon as you have stored "
			+ "everything.",
		position = 4,
		section = warningsSection
	)
	default int warningSeconds()
	{
		return 8;
	}

	@ConfigItem(
		keyName = "chatMessageOnLogoutAttempt",
		name = "Chat message",
		description = "Print the list of items you are still holding to the game chat",
		position = 5,
		section = warningsSection
	)
	default boolean chatMessageOnLogoutAttempt()
	{
		return true;
	}

	@ConfigItem(
		keyName = "notifyOnLogoutAttempt",
		name = "Desktop notification",
		description = "Fire a RuneLite notification, so it reaches you even if the client is not focused",
		position = 6,
		section = warningsSection
	)
	default boolean notifyOnLogoutAttempt()
	{
		return true;
	}

	// -------------------------------------------------------------------------------------------
	// What counts
	// -------------------------------------------------------------------------------------------

	@ConfigItem(
		keyName = "warnInventory",
		name = "Inventory",
		description = "Count marked items carried in your inventory",
		position = 0,
		section = scopeSection
	)
	default boolean warnInventory()
	{
		return true;
	}

	@ConfigItem(
		keyName = "warnEquipment",
		name = "Worn equipment",
		description = "Count marked items you have equipped",
		position = 1,
		section = scopeSection
	)
	default boolean warnEquipment()
	{
		return true;
	}

	@ConfigItem(
		keyName = "warnBank",
		name = "Personal bank",
		description = "Count marked items sitting in your own bank. Your bank can only be read after you "
			+ "have opened it at least once in a session.",
		position = 2,
		section = scopeSection
	)
	default boolean warnBank()
	{
		return true;
	}

	// -------------------------------------------------------------------------------------------
	// Highlighting
	// -------------------------------------------------------------------------------------------

	@ConfigItem(
		keyName = "highlightMarkedItems",
		name = "Highlight marked items",
		description = "Draw attention to marked items wherever they appear",
		position = 0,
		section = highlightSection
	)
	default boolean highlightMarkedItems()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightStyle",
		name = "Style",
		description = "How the highlight is drawn",
		position = 1,
		section = highlightSection
	)
	default HighlightStyle highlightStyle()
	{
		return HighlightStyle.BOX;
	}

	@Alpha
	@ConfigItem(
		keyName = "highlightColor",
		name = "Colour",
		description = "Colour of the highlight",
		position = 2,
		section = highlightSection
	)
	default Color highlightColor()
	{
		return new Color(0xE4, 0x3B, 0x3B, 220);
	}

	@ConfigItem(
		keyName = "highlightInBank",
		name = "In bank",
		description = "Highlight marked items in your bank",
		position = 3,
		section = highlightSection
	)
	default boolean highlightInBank()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightInInventory",
		name = "In inventory",
		description = "Highlight marked items in your inventory",
		position = 4,
		section = highlightSection
	)
	default boolean highlightInInventory()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightInEquipment",
		name = "In equipment",
		description = "Highlight marked items in your worn equipment panel",
		position = 5,
		section = highlightSection
	)
	default boolean highlightInEquipment()
	{
		return true;
	}

	// -------------------------------------------------------------------------------------------
	// Helpers
	// -------------------------------------------------------------------------------------------

	@ConfigItem(
		keyName = "showDepositChecklist",
		name = "Deposit checklist",
		description = "While the group storage chest is open, list the marked items you still need to "
			+ "deposit. Entries disappear as you deposit them.",
		position = 0,
		section = helpersSection
	)
	default boolean showDepositChecklist()
	{
		return true;
	}

	@ConfigItem(
		keyName = "bankTagEnabled",
		name = "Keep a bank tag",
		description = "Mirror the marked list into a RuneLite bank tag, so you can filter your bank to "
			+ "just these items. Requires the built-in Bank Tags plugin.",
		position = 1,
		section = helpersSection
	)
	default boolean bankTagEnabled()
	{
		return true;
	}

	@ConfigItem(
		keyName = "bankTagName",
		name = "Bank tag name",
		description = "Search your bank for tag:<name> to show only the marked items",
		position = 2,
		section = helpersSection
	)
	default String bankTagName()
	{
		return "gim";
	}

	// -------------------------------------------------------------------------------------------
	// Group sync
	// -------------------------------------------------------------------------------------------

	@ConfigItem(
		keyName = "syncEnabled",
		name = "Enable group sync",
		description = "Share the marked list with your group through a private GitHub repository. "
			+ "While off, the list is local to this client only.",
		position = 0,
		section = syncSection,
		warning = "Enabling this submits your IP address to GitHub, a 3rd-party server not controlled or "
			+ "verified by the RuneLite developers. Your access token is stored unencrypted in your "
			+ "RuneLite config."
	)
	default boolean syncEnabled()
	{
		return false;
	}

	@ConfigItem(
		keyName = "groupKey",
		name = "Group key",
		description = "Paste the key one of your group members generated. This fills in the repo and "
			+ "token below, so you only have to get one field right.",
		position = 1,
		section = syncSection,
		secret = true
	)
	default String groupKey()
	{
		return "";
	}

	@ConfigItem(
		keyName = "repoOwner",
		name = "Repo owner",
		description = "GitHub user or organisation that owns the private list repo. Ignored when a group "
			+ "key is set.",
		position = 2,
		section = syncSection
	)
	default String repoOwner()
	{
		return "";
	}

	@ConfigItem(
		keyName = "repoName",
		name = "Repo name",
		description = "Name of the private repo holding list.json. Ignored when a group key is set.",
		position = 3,
		section = syncSection
	)
	default String repoName()
	{
		return "";
	}

	@ConfigItem(
		keyName = "repoPath",
		name = "File path",
		description = "Path to the list file inside the repo. Ignored when a group key is set.",
		position = 4,
		section = syncSection
	)
	default String repoPath()
	{
		return "list.json";
	}

	@ConfigItem(
		keyName = "githubToken",
		name = "Access token",
		description = "Fine-grained personal access token with Contents: read and write on that one repo. "
			+ "Ignored when a group key is set.",
		position = 5,
		section = syncSection,
		secret = true
	)
	default String githubToken()
	{
		return "";
	}

	@Range(min = 15, max = 600)
	@ConfigItem(
		keyName = "pollSeconds",
		name = "Poll interval (s)",
		description = "How often to check GitHub for changes pushed by other members",
		position = 6,
		section = syncSection
	)
	default int pollSeconds()
	{
		return 60;
	}
}
