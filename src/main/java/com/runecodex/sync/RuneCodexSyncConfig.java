package com.runecodex.sync;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(RuneCodexSyncConfig.GROUP)
public interface RuneCodexSyncConfig extends Config
{
	String GROUP = "runecodexsync";

	@ConfigItem(
		keyName = "enabled",
		name = "Send data to RuneCodex",
		description = "Send your name, bank, worn and carried items, levels, quests, diaries, combat achievements and loot to runecodex.wiki",
		warning = "This sends your character name, bank, worn and carried items, skill XP, quest, diary and combat achievement progress and loot to runecodex.wiki, "
			+ "a third-party site not run by RuneLite. Your IP address is visible to that server.",
		position = 0
	)
	default boolean enabled()
	{
		return false;
	}

	@ConfigItem(
		keyName = "token",
		name = "Link token",
		description = "From the Sync from the game page on runecodex.wiki. Log in and paste the code here. One code is enough: "
			+ "other characters you log in to are added to it. Empty the box to disconnect the one you are on",
		secret = true,
		position = 1
	)
	default String token()
	{
		return "";
	}

	@ConfigItem(
		keyName = "shareDrops",
		name = "Share drops anonymously",
		description = "Help work out real drop rates: sends how many of each monster you killed and what dropped. No code needed",
		warning = "This sends totals of the monsters you kill and their drops to runecodex.wiki, a third-party site not run by "
			+ "RuneLite. Your character name is not sent. Your IP address is visible to that server.",
		position = 3
	)
	default boolean shareDrops()
	{
		return false;
	}

	@ConfigItem(
		keyName = "lookup",
		name = "Look up on right-click",
		description = "Adds \"Look up\" to monsters, items and objects, which opens their page on runecodex.wiki in your browser",
		position = 4
	)
	default boolean lookup()
	{
		return true;
	}

	@ConfigItem(
		keyName = "collectionLog",
		name = "Send collection log",
		description = "Also send your collection log. Open the log and press Search to send all of it. Needs a link token",
		position = 2
	)
	default boolean collectionLog()
	{
		return false;
	}

	@ConfigItem(
		keyName = "showPanel",
		name = "Show the side panel",
		description = "A small panel that says when your account was last synced, with a button to sync now",
		position = 5
	)
	default boolean showPanel()
	{
		return true;
	}

	@ConfigItem(
		keyName = "askBeforeAdding",
		name = "Ask before adding a character",
		description = "Once your code has worked, other characters you log in to are added to RuneCodex with it. "
			+ "Turn this on to be asked first, for example if someone else plays on this computer",
		position = 6
	)
	default boolean askBeforeAdding()
	{
		return false;
	}
}
