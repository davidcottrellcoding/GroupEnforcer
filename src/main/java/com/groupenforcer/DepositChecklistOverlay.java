package com.groupenforcer;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * While the group storage chest is open, lists the marked items you are still carrying. Entries drop off
 * as you deposit them, so the list emptying is the signal that you are done.
 */
public class DepositChecklistOverlay extends OverlayPanel
{
	private static final Color TODO = new Color(0xE4, 0x3B, 0x3B);
	private static final Color DONE = new Color(0x4C, 0xAF, 0x50);

	private final Client client;
	private final GroupEnforcerPlugin plugin;

	@Inject
	private DepositChecklistOverlay(Client client, GroupEnforcerPlugin plugin)
	{
		this.client = client;
		this.plugin = plugin;
		setPosition(OverlayPosition.TOP_LEFT);
		panelComponent.setPreferredSize(new Dimension(200, 0));
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!plugin.getConfig().showDepositChecklist() || !isStorageOpen())
		{
			return null;
		}

		if (plugin.getMarkedList().isEmpty())
		{
			return null;
		}

		List<HeldItem> held = plugin.getHeldItems();

		panelComponent.getChildren().add(TitleComponent.builder()
			.text(held.isEmpty() ? "All marked items stored" : "Still to deposit")
			.color(held.isEmpty() ? DONE : TODO)
			.build());

		for (HeldItem item : held)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left(item.getMarked().getName())
				.right("x" + item.getTotalQuantity())
				.leftColor(Color.WHITE)
				.rightColor(TODO)
				.build());
		}

		return super.render(graphics);
	}

	private boolean isStorageOpen()
	{
		return client.getWidget(InterfaceID.SharedBank.ITEMS) != null;
	}
}
