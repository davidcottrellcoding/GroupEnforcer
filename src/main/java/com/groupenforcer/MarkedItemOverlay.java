package com.groupenforcer;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/**
 * Draws attention to marked items wherever they show up -- bank, inventory, worn equipment -- so they are
 * obvious at a glance instead of something you have to remember.
 *
 * <p>Purely visual. The plugin never clicks, withdraws, or deposits anything on your behalf; automating
 * those actions would mean sending game actions the player did not make.
 */
public class MarkedItemOverlay extends WidgetItemOverlay
{
	/** How translucent the fill is, relative to the configured colour's own alpha. */
	private static final int FILL_ALPHA = 60;
	private static final int UNDERLINE_HEIGHT = 2;

	private final GroupEnforcerPlugin plugin;
	private final ItemManager itemManager;

	@Inject
	private MarkedItemOverlay(GroupEnforcerPlugin plugin, ItemManager itemManager)
	{
		this.plugin = plugin;
		this.itemManager = itemManager;
		showOnBank();
		showOnInventory();
		showOnEquipment();
	}

	@Override
	public void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem widget)
	{
		GroupEnforcerConfig config = plugin.getConfig();
		if (!config.highlightMarkedItems() || !isEnabledFor(widget, config))
		{
			return;
		}

		Map<Integer, MarkedItem> marked = plugin.getMarkedList().byId();
		// Match the canonical id so a noted stack highlights the same as the real item.
		if (marked.isEmpty() || !marked.containsKey(itemManager.canonicalize(itemId)))
		{
			return;
		}

		Rectangle bounds = widget.getCanvasBounds();
		Color color = config.highlightColor();

		switch (config.highlightStyle())
		{
			case BOX:
				graphics.setColor(color);
				graphics.draw(bounds);
				break;

			case FILLED_BOX:
				graphics.setColor(fill(color));
				graphics.fill(bounds);
				graphics.setColor(color);
				graphics.draw(bounds);
				break;

			case UNDERLINE:
				graphics.setColor(color);
				graphics.fillRect(bounds.x, bounds.y + bounds.height - UNDERLINE_HEIGHT,
					bounds.width, UNDERLINE_HEIGHT);
				break;

			case TINT:
				graphics.setColor(fill(color));
				graphics.fill(bounds);
				break;
		}
	}

	/** Respect the per-panel toggles, which need the interface the item widget lives in. */
	private boolean isEnabledFor(WidgetItem item, GroupEnforcerConfig config)
	{
		Widget widget = item.getWidget();
		if (widget == null)
		{
			return true;
		}

		switch (WidgetUtil.componentToInterface(widget.getId()))
		{
			case InterfaceID.BANKMAIN:
				return config.highlightInBank();
			case InterfaceID.INVENTORY:
				return config.highlightInInventory();
			case InterfaceID.WORNITEMS:
				return config.highlightInEquipment();
			default:
				// Inventory is re-parented into other interfaces (bank, deposit box, group storage).
				// Treat those as inventory rather than silently dropping the highlight.
				return config.highlightInInventory();
		}
	}

	private static Color fill(Color color)
	{
		return new Color(color.getRed(), color.getGreen(), color.getBlue(),
			Math.min(color.getAlpha(), FILL_ALPHA));
	}
}
