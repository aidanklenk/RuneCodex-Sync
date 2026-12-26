package com.runecodex.sync;

import com.google.gson.Gson;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class KillsTest
{
	@Test
	public void addsUpKillsAndForgetsThemOnceTaken()
	{
		Kills k = new Kills();
		Map<Integer, Long> both = new HashMap<>();
		both.put(526, 1L);
		both.put(995, 30L);
		k.add("Goblin", 2, both);
		k.add("Goblin", 2, Collections.singletonMap(526, 1L));
		k.add("Goblin", 5, Collections.singletonMap(526, 1L));
		Kills.Report r = k.take();
		assertEquals(2, r.monsters.size());
		assertEquals(2, r.monsters.get(0).kills);
		assertEquals("{\"v\":1,\"monsters\":[{\"name\":\"Goblin\",\"level\":2,\"kills\":2,\"drops\":["
			+ "{\"id\":995,\"times\":1,\"qty\":30},{\"id\":526,\"times\":2,\"qty\":2}]},"
			+ "{\"name\":\"Goblin\",\"level\":5,\"kills\":1,\"drops\":[{\"id\":526,\"times\":1,\"qty\":1}]}]}",
			new Gson().toJson(r).replace("{\"id\":526,\"times\":2,\"qty\":2},{\"id\":995,\"times\":1,\"qty\":30}",
				"{\"id\":995,\"times\":1,\"qty\":30},{\"id\":526,\"times\":2,\"qty\":2}"));
		assertNull(k.take());
	}

	@Test
	public void groupBossesAreLeftOut()
	{
		Kills k = new Kills();
		k.add("Nex", 1001, java.util.Collections.singletonMap(995, 1000L));
		k.add("The Nightmare", 814, java.util.Collections.singletonMap(995, 1000L));
		org.junit.Assert.assertNull(k.take());
		k.add("Abyssal demon", 124, java.util.Collections.singletonMap(592, 1L));
		org.junit.Assert.assertEquals(1, k.take().monsters.size());
		org.junit.Assert.assertFalse(Kills.counts(null));
		org.junit.Assert.assertTrue(Kills.counts("Phosani's Nightmare"));
	}
}
