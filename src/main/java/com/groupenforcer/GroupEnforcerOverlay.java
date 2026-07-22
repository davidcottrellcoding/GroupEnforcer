package com.groupenforcer;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.ComponentConstants;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * The logout warning. Unlike most overlays this is <b>not</b> a persistent status display -- it only
 * appears for a few seconds after a logout attempt made while holding marked items, so it stays out of
 * the way during normal play. The sidebar panel is where you check status deliberately.
 */
public class GroupEnforcerOverlay extends OverlayPanel
{
	private static final Color ALERT = new Color(0xE4, 0x3B, 0x3B);
	private static final Color FLASH_BACKGROUND = new Color(0x80, 0x00, 0x00, 180);
	private static final long FLASH_MS = 2400;
	private static final long FLASH_PERIOD_MS = 400;

	private final GroupEnforcerPlugin plugin;

	/** Epoch millis at which the current warning stops being drawn. Zero means nothing to show. */
	private long visibleUntil;
	private long shownAt;

	@Inject
	private GroupEnforcerOverlay(GroupEnforcerPlugin plugin)
	{
		this.plugin = plugin;
		setPosition(OverlayPosition.TOP_CENTER);
		panelComponent.setPreferredSize(new Dimension(250, 0));
	}

	/** Show the warning, called when the player tries to log out while holding marked items. */
	void trigger()
	{
		shownAt = System.currentTimeMillis();
		visibleUntil = shownAt + (plugin.getConfig().warningSeconds() * 1000L);
	}

	/** Hide immediately -- used once the player is no longer holding anything marked. */
	void clear()
	{
		visibleUntil = 0;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		long now = System.currentTimeMillis();
		if (now > visibleUntil || !plugin.getConfig().showOverlay())
		{
			return null;
		}

		List<HeldItem> held = plugin.getHeldItems();
		if (held.isEmpty())
		{
			return null;
		}

		// Pulse for the first couple of seconds so it catches the eye, then settle down to readable.
		boolean flashing = now - shownAt < FLASH_MS && ((now / FLASH_PERIOD_MS) % 2 == 0);
		panelComponent.setBackgroundColor(flashing
			? FLASH_BACKGROUND
			: ComponentConstants.STANDARD_BACKGROUND_COLOR);

		panelComponent.getChildren().add(TitleComponent.builder()
			.text("Put these in group storage")
			.color(ALERT)
			.build());

		for (HeldItem item : held)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left(item.getMarked().getName() + " x" + item.getTotalQuantity())
				.right(item.describeLocations())
				.leftColor(Color.WHITE)
				.rightColor(ALERT)
				.build());

			String note = item.getMarked().getNote();
			if (note != null && !note.isEmpty())
			{
				panelComponent.getChildren().add(LineComponent.builder()
					.left("  " + note)
					.leftColor(Color.LIGHT_GRAY)
					.build());
			}
		}

		return super.render(graphics);
	}
}
