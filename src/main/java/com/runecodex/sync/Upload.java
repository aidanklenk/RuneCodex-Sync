package com.runecodex.sync;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One request body. Null fields are left out of the JSON. */
class Upload
{
	static class Item
	{
		final int id;
		final long qty;

		Item(int id, long qty)
		{
			this.id = id;
			this.qty = qty;
		}
	}

	static class Loot
	{
		final String source;
		final List<Item> items;
		final long at;

		Loot(String source, List<Item> items, long at)
		{
			this.source = source;
			this.items = items;
			this.at = at;
		}
	}

	/** A short mark that changes whenever the items do, to tell whether a bank is worth sending again. */
	static long mark(List<Item> bank, List<Item> carried)
	{
		long h = 17;
		for (List<Item> list : java.util.Arrays.asList(bank, carried))
		{
			h = h * 31 + list.size();
			for (Item i : list)
			{
				h = h * 31 + i.id;
				h = h * 31 + i.qty;
			}
		}
		return h;
	}

	String rsName;
	/** The game's fixed ID for the character, so the site keeps one record through a name change. */
	String characterId;
	final String source = "runelite";
	List<Item> bank;
	/** Worn and in the backpack, sent with the bank. */
	List<Item> carried;
	Map<String, Integer> levels;
	Map<String, String> quests;
	Map<String, String> diaries;
	/** Finished combat achievements as the game keeps them: 32 to a number, a bit for each. */
	Map<String, Integer> combatTasks;
	List<Item> collectionLog;
	List<Loot> lootEvents;
}

/** What is waiting to be sent. Newer values replace older ones; loot queues up. */
class Pending
{
	static final int MAX_LOOT = 500;
	static final int LOOT_PER_UPLOAD = 200;

	private List<Upload.Item> bank;
	private List<Upload.Item> carried;
	private final Map<String, Integer> levels = new LinkedHashMap<>();
	private boolean leveled;
	private final Map<String, String> quests = new LinkedHashMap<>();
	private final Map<String, String> diaries = new LinkedHashMap<>();
	private final Map<String, Integer> combatTasks = new LinkedHashMap<>();
	private final Map<Integer, Upload.Item> log = new LinkedHashMap<>();
	private final List<Upload.Loot> loot = new ArrayList<>();

	synchronized void bank(List<Upload.Item> items, List<Upload.Item> carriedItems)
	{
		bank = items;
		carried = carriedItems;
	}

	/** @param levelUp a skill went up a level, rather than only gaining XP */
	synchronized void levels(Map<String, Integer> values, boolean levelUp)
	{
		levels.putAll(values);
		leveled |= levelUp && !values.isEmpty();
	}

	/** Only XP has changed: nothing a player would look for on the site yet, so it can wait for the next real change. */
	synchronized boolean onlyXp()
	{
		return bank == null && !leveled && !levels.isEmpty() && quests.isEmpty() && diaries.isEmpty() && combatTasks.isEmpty() && log.isEmpty() && loot.isEmpty();
	}

	synchronized boolean isEmpty()
	{
		return bank == null && levels.isEmpty() && quests.isEmpty() && diaries.isEmpty() && combatTasks.isEmpty() && log.isEmpty() && loot.isEmpty();
	}

	synchronized void quests(Map<String, String> values)
	{
		quests.putAll(values);
	}

	synchronized void diaries(Map<String, String> values)
	{
		diaries.putAll(values);
	}

	synchronized void combatTasks(Map<String, Integer> values)
	{
		combatTasks.putAll(values);
	}

	synchronized void collectionLog(List<Upload.Item> items)
	{
		items.forEach(i -> log.put(i.id, i));
	}

	synchronized void loot(Upload.Loot event)
	{
		loot.add(event);
		trimLoot();
	}

	/** Removes and returns the next upload, or null if there's nothing to send. */
	synchronized Upload take(String rsName)
	{
		if (bank == null && levels.isEmpty() && quests.isEmpty() && diaries.isEmpty() && combatTasks.isEmpty() && log.isEmpty() && loot.isEmpty())
		{
			return null;
		}
		Upload u = new Upload();
		u.rsName = rsName;
		u.bank = bank;
		u.carried = carried;
		bank = null;
		carried = null;
		u.levels = drain(levels);
		leveled = false;
		u.quests = drain(quests);
		u.diaries = drain(diaries);
		u.combatTasks = drain(combatTasks);
		if (!log.isEmpty())
		{
			u.collectionLog = new ArrayList<>(log.values());
			log.clear();
		}
		if (!loot.isEmpty())
		{
			List<Upload.Loot> head = loot.subList(0, Math.min(LOOT_PER_UPLOAD, loot.size()));
			u.lootEvents = new ArrayList<>(head);
			head.clear();
		}
		return u;
	}

	/** Puts a failed upload back, without overwriting anything newer. */
	synchronized void restore(Upload u)
	{
		if (bank == null)
		{
			bank = u.bank;
			carried = u.carried;
		}
		if (u.levels != null)
		{
			u.levels.forEach(levels::putIfAbsent);
			leveled = true; // it was worth sending once, so it still is
		}
		if (u.quests != null)
		{
			u.quests.forEach(quests::putIfAbsent);
		}
		if (u.diaries != null)
		{
			u.diaries.forEach(diaries::putIfAbsent);
		}
		if (u.combatTasks != null)
		{
			u.combatTasks.forEach(combatTasks::putIfAbsent);
		}
		if (u.collectionLog != null)
		{
			u.collectionLog.forEach(i -> log.putIfAbsent(i.id, i));
		}
		if (u.lootEvents != null)
		{
			loot.addAll(0, u.lootEvents);
			trimLoot();
		}
	}

	synchronized void clear()
	{
		bank = null;
		carried = null;
		levels.clear();
		leveled = false;
		quests.clear();
		diaries.clear();
		combatTasks.clear();
		log.clear();
		loot.clear();
	}

	private void trimLoot()
	{
		while (loot.size() > MAX_LOOT)
		{
			loot.remove(0);
		}
	}

	private static <V> Map<String, V> drain(Map<String, V> from)
	{
		if (from.isEmpty())
		{
			return null;
		}
		Map<String, V> out = new LinkedHashMap<>(from);
		from.clear();
		return out;
	}
}
