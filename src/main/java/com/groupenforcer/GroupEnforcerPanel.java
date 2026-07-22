package com.groupenforcer;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * Sidebar UI: the group's marked list, which entries you are personally holding, and how stale the group
 * storage snapshot is.
 */
public class GroupEnforcerPanel extends PluginPanel
{
	private static final Color HELD = new Color(0xE4, 0x3B, 0x3B);
	private static final Color CLEAR = new Color(0x4C, 0xAF, 0x50);

	private final GroupEnforcerPlugin plugin;
	private final ItemManager itemManager;

	private final JLabel statusLabel = new JLabel();
	private final JPanel listContainer = new JPanel();
	private final JLabel storageLabel = new JLabel();
	private final JLabel updatedLabel = new JLabel();
	private final JLabel bankLabel = new JLabel();

	/** Repopulated on every rebuild: setup-oriented buttons until sync works, sync buttons after. */
	private final JPanel buttonsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
	private final JButton setupButton = new JButton("Set up group sync");
	private final JButton refreshButton = new JButton("Refresh");
	private final JButton testButton = new JButton("Test");
	private final JButton copyKeyButton = new JButton("Copy key");
	private final JButton pasteKeyButton = new JButton("Paste key");

	GroupEnforcerPanel(GroupEnforcerPlugin plugin, ItemManager itemManager)
	{
		this.plugin = plugin;
		this.itemManager = itemManager;

		setLayout(new BorderLayout());
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

		add(buildHeader(), BorderLayout.NORTH);

		listContainer.setLayout(new BoxLayout(listContainer, BoxLayout.Y_AXIS));
		add(listContainer, BorderLayout.CENTER);

		add(buildFooter(), BorderLayout.SOUTH);

		rebuild();
	}

	private JPanel buildHeader()
	{
		JPanel header = new JPanel();
		header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));

		JLabel title = new JLabel("Marked for group storage");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		header.add(title);

		updatedLabel.setFont(FontManager.getRunescapeSmallFont());
		updatedLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		header.add(updatedLabel);

		header.add(javax.swing.Box.createVerticalStrut(6));
		return header;
	}

	private JPanel buildFooter()
	{
		JPanel footer = new JPanel();
		footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));

		storageLabel.setFont(FontManager.getRunescapeSmallFont());
		storageLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		footer.add(storageLabel);

		bankLabel.setFont(FontManager.getRunescapeSmallFont());
		bankLabel.setForeground(ColorScheme.PROGRESS_INPROGRESS_COLOR);
		footer.add(bankLabel);

		statusLabel.setFont(FontManager.getRunescapeSmallFont());
		statusLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		footer.add(statusLabel);

		setupButton.setToolTipText("One-time guided setup: create the repo and token on GitHub, then "
			+ "get a key to share with your group");
		setupButton.addActionListener(e -> openSetupWizard());

		refreshButton.setToolTipText("Pull the latest list from the group repo");
		refreshButton.addActionListener(e -> plugin.pullNow());

		testButton.setToolTipText("Check that GitHub accepts the configured repo and token");
		testButton.addActionListener(e -> testConnection());

		copyKeyButton.setToolTipText("<html>Copy a group key to your clipboard for your group members.<br>"
			+ "<b>The key contains your access token</b> -- share it only with your group.</html>");
		copyKeyButton.addActionListener(e -> copyKey());

		pasteKeyButton.setToolTipText("Apply a group key someone sent you, from your clipboard");
		pasteKeyButton.addActionListener(e -> pasteKey());

		footer.add(buttonsPanel);

		JLabel hint = new JLabel("<html>Shift + right-click an item<br>to mark or unmark it.</html>");
		hint.setFont(FontManager.getRunescapeSmallFont());
		hint.setForeground(ColorScheme.MEDIUM_GRAY_COLOR);
		footer.add(hint);

		return footer;
	}

	/** Rebuild the item rows. Must be called on the EDT. */
	void rebuild()
	{
		listContainer.removeAll();

		MarkedList list = plugin.getMarkedList();
		List<HeldItem> held = plugin.getHeldItems();

		if (list.isEmpty())
		{
			JLabel empty = new JLabel("<html>Nothing marked yet.</html>");
			empty.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			listContainer.add(empty);
		}
		else
		{
			Map<Integer, HeldItem> heldById = new java.util.HashMap<>();
			for (HeldItem item : held)
			{
				heldById.put(item.getMarked().getId(), item);
			}

			for (MarkedItem marked : list.getItems())
			{
				listContainer.add(buildRow(marked, heldById.get(marked.getId())));
			}
		}

		updatedLabel.setText(describeLastUpdate(list));
		storageLabel.setText(describeStorage());
		// Be explicit that "not on you" is only a partial answer until the bank has been read.
		bankLabel.setText(plugin.getConfig().warnBank() && !plugin.isBankKnown()
			? "<html>Bank not opened yet -- open it<br>for a complete check.</html>"
			: "");

		updateButtons();

		listContainer.revalidate();
		listContainer.repaint();
	}

	/** Offer setup until sync is actually working; only then do sync actions make sense. */
	private void updateButtons()
	{
		buttonsPanel.removeAll();
		if (plugin.isSyncConfigured())
		{
			buttonsPanel.add(refreshButton);
			buttonsPanel.add(testButton);
			buttonsPanel.add(copyKeyButton);
			buttonsPanel.add(pasteKeyButton);
		}
		else
		{
			buttonsPanel.add(setupButton);
			buttonsPanel.add(pasteKeyButton);
		}
		buttonsPanel.revalidate();
		buttonsPanel.repaint();
	}

	private void openSetupWizard()
	{
		GroupSyncSetupDialog dialog = new GroupSyncSetupDialog(
			SwingUtilities.getWindowAncestor(this), plugin, this::copyKey);
		dialog.setLocationRelativeTo(this);
		dialog.setVisible(true);
	}

	private void testConnection()
	{
		setStatus("Testing sync...");
		plugin.testSync(
			() -> SwingUtilities.invokeLater(() ->
			{
				setStatus("Sync is working.");
				JOptionPane.showMessageDialog(this,
					"GitHub accepted the token and can see the repo.", "Group Enforcer",
					JOptionPane.INFORMATION_MESSAGE);
			}),
			error -> SwingUtilities.invokeLater(() ->
			{
				setStatus(" ");
				JOptionPane.showMessageDialog(this, error, "Sync problem",
					JOptionPane.WARNING_MESSAGE);
			}));
	}

	private JPanel buildRow(MarkedItem marked, HeldItem heldItem)
	{
		boolean hasNote = marked.getNote() != null && !marked.getNote().isEmpty();

		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, hasNote ? 54 : 40));

		JLabel icon = new JLabel();
		itemManager.getImage(marked.getId()).addTo(icon);
		row.add(icon, BorderLayout.WEST);

		JPanel text = new JPanel(new GridLayout(0, 1));
		JLabel name = new JLabel(marked.getName());
		name.setForeground(heldItem == null ? CLEAR : HELD);
		text.add(name);

		JLabel detail = new JLabel(heldItem == null
			? "not on you"
			: heldItem.describeLocations() + " x" + heldItem.getTotalQuantity());
		detail.setFont(FontManager.getRunescapeSmallFont());
		detail.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		text.add(detail);

		if (hasNote)
		{
			JLabel note = new JLabel(marked.getNote());
			note.setFont(FontManager.getRunescapeSmallFont());
			note.setForeground(ColorScheme.MEDIUM_GRAY_COLOR);
			note.setToolTipText(marked.getNote());
			text.add(note);
		}
		row.add(text, BorderLayout.CENTER);

		JPanel buttons = new JPanel(new GridLayout(1, 0, 2, 0));

		JButton editNote = new JButton("...");
		editNote.setToolTipText("Edit the note the whole group sees for this item");
		editNote.setPreferredSize(new Dimension(24, 24));
		editNote.addActionListener(e -> editNote(marked));
		buttons.add(editNote);

		JButton remove = new JButton("x");
		remove.setToolTipText("Remove from the group's list");
		remove.setPreferredSize(new Dimension(24, 24));
		remove.addActionListener(e -> removeItem(marked.getId()));
		buttons.add(remove);

		row.add(buttons, BorderLayout.EAST);

		return row;
	}

	private void editNote(MarkedItem marked)
	{
		String input = (String) JOptionPane.showInputDialog(this,
			"Note for " + marked.getName() + " (visible to the whole group):", "Edit note",
			JOptionPane.PLAIN_MESSAGE, null, null, marked.getNote() == null ? "" : marked.getNote());

		if (input == null)
		{
			return;
		}

		String note = input.trim().isEmpty() ? null : input.trim();
		plugin.mutateAndPush(current ->
		{
			List<MarkedItem> items = new ArrayList<>(current.getItems());
			items.replaceAll(item -> item.getId() == marked.getId()
				? new MarkedItem(item.getId(), item.getQty(), item.getName(), note)
				: item);
			return plugin.stamp(items);
		}, "note for " + marked.getName());
	}

	/**
	 * Generate a key and show it, rather than only copying silently -- a clipboard write with no visible
	 * result is indistinguishable from a broken button.
	 */
	private void copyKey()
	{
		String key;
		try
		{
			key = plugin.copyGroupKeyToClipboard();
		}
		catch (RuntimeException e)
		{
			JOptionPane.showMessageDialog(this, e.getMessage(), "Group Enforcer",
				JOptionPane.WARNING_MESSAGE);
			return;
		}

		JTextArea display = new JTextArea(key, 3, 28);
		display.setLineWrap(true);
		display.setWrapStyleWord(false);
		display.setEditable(false);
		display.selectAll();

		JOptionPane.showMessageDialog(this,
			new Object[]{
				"Copied to your clipboard. Send this to your group:",
				new JScrollPane(display),
				"They click \"Paste key\" in this panel.",
				" ",
				"This key contains your access token. Anyone who has it can",
				"write to your list repo, so share it only with your group.",
			},
			"Group key", JOptionPane.INFORMATION_MESSAGE);
	}

	private void pasteKey()
	{
		String clipboard;
		try
		{
			clipboard = plugin.readClipboard();
		}
		catch (RuntimeException e)
		{
			JOptionPane.showMessageDialog(this, e.getMessage(), "Group Enforcer",
				JOptionPane.WARNING_MESSAGE);
			return;
		}

		// Pre-fill from the clipboard, but let them correct it in place rather than making them go and
		// re-copy if the paste came through mangled.
		String key = (String) JOptionPane.showInputDialog(this,
			"Paste the group key your group member sent you:", "Paste group key",
			JOptionPane.PLAIN_MESSAGE, null, null, clipboard.trim());

		if (key == null)
		{
			return;
		}

		try
		{
			plugin.applyGroupKey(key);
		}
		catch (RuntimeException e)
		{
			JOptionPane.showMessageDialog(this, e.getMessage(), "That key did not work",
				JOptionPane.WARNING_MESSAGE);
			return;
		}

		JOptionPane.showMessageDialog(this,
			"Group key applied and sync turned on.\nFetching your group's list now.",
			"Group Enforcer", JOptionPane.INFORMATION_MESSAGE);
	}

	private void removeItem(int itemId)
	{
		plugin.mutateAndPush(current ->
		{
			List<MarkedItem> items = new ArrayList<>(current.getItems());
			items.removeIf(item -> item.getId() == itemId);
			return plugin.stamp(items);
		}, "removal");
	}

	private String describeLastUpdate(MarkedList list)
	{
		if (list.getUpdatedAt() == 0)
		{
			return " ";
		}
		return "Updated by " + list.getUpdatedBy() + " " + ago(System.currentTimeMillis() - list.getUpdatedAt());
	}

	private String describeStorage()
	{
		GroupStorageSnapshot snapshot = plugin.getStorageSnapshot();
		if (!snapshot.isKnown())
		{
			return "Group storage: not seen this session";
		}
		return "Group storage seen " + ago(snapshot.getAgeMillis());
	}

	private static String ago(long millis)
	{
		long minutes = TimeUnit.MILLISECONDS.toMinutes(millis);
		if (minutes < 1)
		{
			return "just now";
		}
		if (minutes < 60)
		{
			return minutes + "m ago";
		}
		long hours = TimeUnit.MILLISECONDS.toHours(millis);
		if (hours < 24)
		{
			return hours + "h ago";
		}
		return TimeUnit.MILLISECONDS.toDays(millis) + "d ago";
	}

	/** Must be called on the EDT. */
	void setStatus(String status)
	{
		statusLabel.setText(status);
		statusLabel.setHorizontalAlignment(SwingConstants.LEFT);
	}
}
