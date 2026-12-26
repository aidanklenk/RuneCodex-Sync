package com.runecodex.sync;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Totals of kills and drops for RuneCodex's own drop rates. Holds no name, account,
 * place or time: only how many of a monster died and how often each item dropped.
 */
class Kills
{
	/** Monsters in one report. More than this in ten minutes is not normal play. */
	static final int MAX_MONSTERS = 40;

	static class Drop
	{
		final int id;
		/** Kills that dropped it. */
		int times;
		/** Total amount over those kills. */
		long qty;

		Drop(int id)
		{
			this.id = id;
		}
	}

	static class Monster
	{
		final String name;
		final int level;
		int kills;
		final List<Drop> drops = new ArrayList<>();

		Monster(String name, int level)
		{
			this.name = name;
			this.level = level;
		}

		private Drop drop(int id)
		{
			for (Drop d : drops)
			{
				if (d.id == id)
				{
					return d;
				}
			}
			Drop d = new Drop(id);
			drops.add(d);
			return d;
		}
	}

	static class Report
	{
		final int v = 1;
		final List<Monster> monsters;

		Report(List<Monster> monsters)
		{
			this.monsters = monsters;
		}
	}

	private final Map<String, Monster> monsters = new LinkedHashMap<>();

	/**
	 * Bosses usually fought by a group, where only some of the players get loot from a kill.
	 * The client only hears about the kills that gave this player something, so their totals
	 * would make every drop look more common than it is. They are left out.
	 */
	private static final Set<String> SHARED = new HashSet<>(Arrays.asList(
		"nex", "the nightmare", "corporeal beast", "scurrius", "the hueycoatl", "yama",
		"branda the fire queen", "eldric the ice king", "zalcano"));

	static boolean counts(String name)
	{
		return name != null && !name.isEmpty() && !SHARED.contains(name.toLowerCase());
	}

	synchronized void add(String name, int level, Map<Integer, Long> items)
	{
		if (!counts(name))
		{
			return;
		}
		String key = name + '|' + level;
		if (!monsters.containsKey(key) && monsters.size() >= MAX_MONSTERS)
		{
			return;
		}
		Monster m = monsters.computeIfAbsent(key, k -> new Monster(name, level));
		m.kills++;
		items.forEach((id, qty) ->
		{
			Drop d = m.drop(id);
			d.times++;
			d.qty += qty;
		});
	}

	/** Removes and returns the totals so far, or null if there are none. */
	synchronized Report take()
	{
		if (monsters.isEmpty())
		{
			return null;
		}
		Report r = new Report(new ArrayList<>(monsters.values()));
		monsters.clear();
		return r;
	}

	synchronized void clear()
	{
		monsters.clear();
	}
}
