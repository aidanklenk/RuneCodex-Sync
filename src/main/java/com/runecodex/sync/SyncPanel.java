package com.runecodex.sync;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.LinkBrowser;

/** The side panel: when the account was last synced, a button to sync now, and a way to the site. */
class SyncPanel extends PluginPanel
{
	private final JLabel status = new JLabel("Nothing sent yet.");
	private final JButton add = new JButton();

	SyncPanel(Runnable syncNow, Runnable addCharacter)
	{
		setLayout(new BorderLayout(0, 8));
		setBorder(new EmptyBorder(10, 10, 10, 10));

		JLabel title = new JLabel("RuneCodex Sync");
		title.setForeground(Color.WHITE);
		title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));
		status.setForeground(ColorScheme.LIGHT_GRAY_COLOR);

		JPanel top = new JPanel(new GridLayout(0, 1, 0, 6));
		top.add(title);
		top.add(status);

		JButton now = new JButton("Sync now");
		now.addActionListener(e -> syncNow.run());
		JButton site = new JButton("Open RuneCodex");
		site.addActionListener(e -> LinkBrowser.browse("https://runecodex.wiki/osrs"));

		JPanel buttons = new JPanel(new GridLayout(0, 1, 0, 6));
		add.setVisible(false);
		add.addActionListener(e -> addCharacter.run());
		buttons.add(add);
		buttons.add(now);
		buttons.add(site);

		JPanel all = new JPanel(new BorderLayout(0, 10));
		all.add(top, BorderLayout.NORTH);
		all.add(buttons, BorderLayout.CENTER);
		add(all, BorderLayout.NORTH);
	}

	/** Must be called on the Swing thread. */
	void status(String text)
	{
		status.setText(text);
	}

	/** Offers to add the character that is logged in, or takes the offer away with null. Swing thread only. */
	void offer(String name)
	{
		add.setText(name == null ? "" : "Add " + name + " to RuneCodex");
		add.setVisible(name != null);
		revalidate();
	}

	/** The sidebar icon: the site's silver R on navy, drawn here so the plugin ships no picture files. */
	static BufferedImage icon()
	{
		BufferedImage image = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setColor(new Color(0x0e1420));
		g.fillRoundRect(0, 0, 24, 24, 6, 6);
		g.setColor(new Color(0xd5dbe4));
		g.setFont(new Font(Font.SERIF, Font.BOLD, 19));
		int width = g.getFontMetrics().stringWidth("R");
		g.drawString("R", (24 - width) / 2, 19);
		g.dispose();
		return image;
	}
}
