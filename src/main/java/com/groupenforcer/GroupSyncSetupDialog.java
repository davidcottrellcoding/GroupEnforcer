package com.groupenforcer;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.LinkBrowser;

/**
 * One-time guided setup for the member founding the group's sync. The GitHub steps happen in the
 * browser -- the plugin never sees a GitHub password, only the finished token. Finishing verifies the
 * details against GitHub, creates {@code list.json} (seeded with anything already marked locally), and
 * hands over to the Copy-key dialog so the rest of the group only has to paste one string.
 */
class GroupSyncSetupDialog extends JDialog
{
	private static final String NEW_REPO_URL = "https://github.com/new";
	private static final String NEW_TOKEN_URL = "https://github.com/settings/personal-access-tokens/new";

	private final GroupEnforcerPlugin plugin;

	/** Run after a fully successful setup -- shows the Copy-key dialog. */
	private final Runnable onComplete;

	private final JTextField ownerField = new JTextField(18);
	private final JTextField repoField = new JTextField("gim-list", 18);
	private final JPasswordField tokenField = new JPasswordField(18);
	private final JButton finishButton = new JButton("Verify & finish");
	private final JLabel problemLabel = new JLabel(" ");

	GroupSyncSetupDialog(Window owner, GroupEnforcerPlugin plugin, Runnable onComplete)
	{
		super(owner, "Set up group sync", ModalityType.APPLICATION_MODAL);
		this.plugin = plugin;
		this.onComplete = onComplete;

		setLayout(new BorderLayout());
		add(buildContent(), BorderLayout.CENTER);
		add(buildButtons(), BorderLayout.SOUTH);
		pack();
		setResizable(false);
	}

	private JPanel buildContent()
	{
		JPanel content = new JPanel();
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		content.setBorder(BorderFactory.createEmptyBorder(12, 14, 4, 14));

		content.add(smallText("One member does this once. Everyone else just pastes the key<br>"
			+ "you get at the end. GitHub opens in your browser -- the plugin<br>"
			+ "never sees your GitHub password."));
		content.add(Box.createVerticalStrut(10));

		content.add(stepHeader("Step 1 -- Create a private repository"));
		content.add(smallText("Name it anything (e.g. <b>gim-list</b>) and set it to <b>Private</b>.<br>"
			+ "Leave everything else empty."));
		content.add(linkRow("Open github.com/new", NEW_REPO_URL));
		content.add(Box.createVerticalStrut(10));

		content.add(stepHeader("Step 2 -- Create a fine-grained access token"));
		content.add(smallText("Under <b>Only select repositories</b>, pick the repo from step 1.<br>"
			+ "Under <b>Repository permissions</b>, set <b>Contents</b> to <b>Read and write</b>.<br>"
			+ "Pick a long expiry -- sync stops for the whole group when it expires.<br>"
			+ "Copy the token when GitHub shows it."));
		content.add(linkRow("Open token settings", NEW_TOKEN_URL));
		content.add(Box.createVerticalStrut(10));

		content.add(stepHeader("Step 3 -- Enter the details"));
		content.add(fieldGrid());
		content.add(Box.createVerticalStrut(6));

		problemLabel.setFont(FontManager.getRunescapeSmallFont());
		problemLabel.setForeground(ColorScheme.PROGRESS_ERROR_COLOR);
		content.add(problemLabel);

		return content;
	}

	private JPanel fieldGrid()
	{
		JPanel grid = new JPanel(new GridBagLayout());
		GridBagConstraints c = new GridBagConstraints();
		c.anchor = GridBagConstraints.WEST;
		c.insets = new Insets(2, 0, 2, 6);

		c.gridx = 0;
		c.gridy = 0;
		grid.add(new JLabel("Repo owner"), c);
		c.gridx = 1;
		ownerField.setToolTipText("Your GitHub username");
		grid.add(ownerField, c);

		c.gridx = 0;
		c.gridy = 1;
		grid.add(new JLabel("Repo name"), c);
		c.gridx = 1;
		grid.add(repoField, c);

		c.gridx = 0;
		c.gridy = 2;
		grid.add(new JLabel("Access token"), c);
		c.gridx = 1;
		grid.add(tokenField, c);

		JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		left.add(grid);
		return left;
	}

	private JPanel buildButtons()
	{
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 8));

		JButton cancel = new JButton("Cancel");
		cancel.addActionListener(e -> dispose());
		buttons.add(cancel);

		finishButton.setToolTipText("Check the details against GitHub, create the list file, and get "
			+ "your group key");
		finishButton.addActionListener(e -> verifyAndFinish());
		buttons.add(finishButton);

		return buttons;
	}

	private void verifyAndFinish()
	{
		GroupCredentials credentials = new GroupCredentials(
			ownerField.getText(), repoField.getText(), "list.json",
			new String(tokenField.getPassword()));

		if (!credentials.isComplete())
		{
			problemLabel.setText("Fill in the owner, repo name, and token first.");
			pack();
			return;
		}

		busy("Checking GitHub...");
		plugin.testCredentials(credentials,
			() -> SwingUtilities.invokeLater(() -> createList(credentials)),
			error -> SwingUtilities.invokeLater(() -> fail(error)));
	}

	private void createList(GroupCredentials credentials)
	{
		busy("Creating list.json...");
		plugin.applyManualSetup(credentials);
		plugin.pushInitialList(
			() -> SwingUtilities.invokeLater(() ->
			{
				dispose();
				onComplete.run();
			}),
			error -> SwingUtilities.invokeLater(() -> fail(error)));
	}

	private void busy(String message)
	{
		finishButton.setEnabled(false);
		finishButton.setText(message);
		problemLabel.setText(" ");
	}

	private void fail(String message)
	{
		finishButton.setEnabled(true);
		finishButton.setText("Verify & finish");
		problemLabel.setText("<html>" + message + "</html>");
		pack();
	}

	private static JLabel stepHeader(String text)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeBoldFont());
		return label;
	}

	private static JLabel smallText(String html)
	{
		JLabel label = new JLabel("<html>" + html + "</html>");
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return label;
	}

	private static JPanel linkRow(String text, String url)
	{
		JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
		JButton button = new JButton(text);
		button.setToolTipText(url);
		button.addActionListener(e -> LinkBrowser.browse(url));
		row.add(button);
		return row;
	}
}
