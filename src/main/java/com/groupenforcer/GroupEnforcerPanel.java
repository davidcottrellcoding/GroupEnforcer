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

		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));

		JButton refresh = new JButton("Refresh");
		refresh.setToolTipText("Pull the latest list from the group repo");
		refresh.addActionListener(e -> plugin.pullNow());
		buttons.add(refresh);

		JButton copyKey = new JButton("Copy key");
		copyKey.setToolTipText("<html>Copy a group key to your clipboard for your group members.<br>"
			+ "<b>The key contains your access token</b> -- share it only with your group.</html>");
		copyKey.addActionListener(e -> copyKey());
		buttons.add(copyKey);

		JButton pasteKey = new JButton("Paste key");
		pasteKey.setToolTipText("Apply a group key someone sent you, from your clipboard");
		pasteKey.addActionListener(e -> pasteKey());
		buttons.add(pasteKey);

		footer.add(buttons);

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

		listContainer.revalidate();
		listContainer.repaint();
	}

	private JPanel buildRow(MarkedItem marked, HeldItem heldItem)
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));

		JLabel icon = new JLabel();
		itemManager.getImage(marked.getId(), marked.getQty(), marked.getQty() > 1)
			.addTo(icon);
		row.add(icon, BorderLayout.WEST);

		JPanel text = new JPanel(new GridLayout(2, 1));
		JLabel name = new JLabel(marked.getName());
		name.setForeground(heldItem == null ? CLEAR : HELD);
		text.add(name);

		JLabel detail = new JLabel(heldItem == null
			? "not on you"
			: heldItem.describeLocations() + " x" + heldItem.getTotalQuantity());
		detail.setFont(FontManager.getRunescapeSmallFont());
		detail.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		text.add(detail);
		row.add(text, BorderLayout.CENTER);

		JButton remove = new JButton("x");
		remove.setToolTipText("Remove from the group's list");
		remove.setPreferredSize(new Dimension(24, 24));
		remove.addActionListener(e -> removeItem(marked.getId()));
		row.add(remove, BorderLayout.EAST);

		return row;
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
