package com.runecodex.sync;

import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

public class PendingTest
{
	@Test
	public void restoreKeepsNewerValues()
	{
		Pending p = new Pending();
		p.levels(Collections.singletonMap("Attack", 10), true);
		p.loot(new Upload.Loot("Goblin", Collections.singletonList(new Upload.Item(526, 1)), 1));
		Upload failed = p.take("Zezima");
		assertNull(p.take("Zezima"));
		p.levels(Collections.singletonMap("Attack", 20), true);
		p.restore(failed);
		Upload next = p.take("Zezima");
		assertEquals(Integer.valueOf(20), next.levels.get("Attack"));
		assertEquals(1, next.lootEvents.size());
	}

	@Test
	public void carriedItemsStayWithTheirBank()
	{
		Pending p = new Pending();
		p.bank(Collections.singletonList(new Upload.Item(995, 5)), Collections.singletonList(new Upload.Item(4151, 1)));
		Upload failed = p.take("Zezima");
		assertEquals(4151, failed.carried.get(0).id);
		p.bank(Collections.singletonList(new Upload.Item(995, 6)), Collections.emptyList());
		p.restore(failed);
		Upload next = p.take("Zezima");
		assertEquals(6, next.bank.get(0).qty);
		assertEquals(0, next.carried.size());
	}

	@Test
	public void xpAloneCanWaitButALevelCannot()
	{
		Pending p = new Pending();
		assertFalse(p.onlyXp()); // nothing at all isn't "only XP"
		p.levels(Collections.singletonMap("Mining", 1000), false);
		assertTrue(p.onlyXp());
		p.levels(Collections.singletonMap("Mining", 1200), true);
		assertFalse(p.onlyXp());
		p.take("Zezima");
		p.levels(Collections.singletonMap("Mining", 1300), false);
		assertTrue(p.onlyXp());
		p.loot(new Upload.Loot("Goblin", Collections.singletonList(new Upload.Item(526, 1)), 1));
		assertFalse(p.onlyXp());
	}

	@Test
	public void aFailedUploadIsStillWorthSendingSoon()
	{
		Pending p = new Pending();
		p.levels(Collections.singletonMap("Mining", 1200), true);
		Upload failed = p.take("Zezima");
		assertTrue(p.isEmpty());
		p.restore(failed);
		assertFalse(p.onlyXp());
		assertFalse(p.isEmpty());
	}

	@Test
	public void switchingCharacterTakesEverythingForTheOldOne()
	{
		Pending p = new Pending();
		p.levels(Collections.singletonMap("Attack", 10), true);
		p.quests(Collections.singletonMap("Cook's Assistant", "FINISHED"));
		Upload theirs = p.take("First");
		assertEquals("First", theirs.rsName);
		p.clear();
		assertNull(p.take("Second")); // nothing of the first character's is left for the second
	}

	@Test
	public void theBankMarkChangesOnlyWhenTheItemsDo()
	{
		java.util.List<Upload.Item> bank = java.util.Arrays.asList(new Upload.Item(995, 5), new Upload.Item(4151, 1));
		java.util.List<Upload.Item> same = java.util.Arrays.asList(new Upload.Item(995, 5), new Upload.Item(4151, 1));
		java.util.List<Upload.Item> worn = Collections.singletonList(new Upload.Item(1163, 1));
		assertEquals(Upload.mark(bank, worn), Upload.mark(same, worn));
		assertNotEquals(Upload.mark(bank, worn), Upload.mark(java.util.Arrays.asList(new Upload.Item(995, 6), new Upload.Item(4151, 1)), worn));
		assertNotEquals(Upload.mark(bank, worn), Upload.mark(bank, Collections.emptyList()));
		// An item moved from the bank to the backpack is a change too.
		assertNotEquals(Upload.mark(bank, worn), Upload.mark(Collections.singletonList(new Upload.Item(995, 5)), java.util.Arrays.asList(new Upload.Item(4151, 1), new Upload.Item(1163, 1))));
	}

	@Test
	public void combatTasksAreSentOnceAndSurviveAFailure()
	{
		Pending p = new Pending();
		p.combatTasks(Collections.singletonMap("3", 5));
		assertFalse(p.isEmpty());
		Upload failed = p.take("Zezima");
		assertEquals(Integer.valueOf(5), failed.combatTasks.get("3"));
		assertTrue(p.isEmpty());
		p.restore(failed);
		assertEquals(Integer.valueOf(5), p.take("Zezima").combatTasks.get("3"));
	}
}
