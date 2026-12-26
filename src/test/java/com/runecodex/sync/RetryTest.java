package com.runecodex.sync;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class RetryTest
{
	@Test
	public void theWaitDoublesUpToHalfAnHour()
	{
		assertEquals(60_000, Retry.waitMs(1, null));
		assertEquals(120_000, Retry.waitMs(2, null));
		assertEquals(480_000, Retry.waitMs(4, null));
		assertEquals(Retry.LONGEST_MS, Retry.waitMs(6, null));
		assertEquals(Retry.LONGEST_MS, Retry.waitMs(500, null));
		assertEquals(60_000, Retry.waitMs(0, null));
	}

	@Test
	public void theSitesOwnWaitIsUsedWhenLonger()
	{
		assertEquals(300_000, Retry.waitMs(1, "300"));
		assertEquals(60_000, Retry.waitMs(1, "5"));
		assertEquals(Retry.LONGEST_ASKED_MS, Retry.waitMs(1, "999999"));
		assertEquals(60_000, Retry.waitMs(1, "Wed, 21 Oct 2026 07:28:00 GMT"));
		assertEquals(60_000, Retry.waitMs(1, "-5"));
	}
}
