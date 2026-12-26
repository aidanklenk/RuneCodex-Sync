package com.runecodex.sync;

/** How long to wait before sending again after the site couldn't take an upload. */
final class Retry
{
	static final long FIRST_MS = 60_000;
	static final long LONGEST_MS = 30 * 60_000;
	static final long LONGEST_ASKED_MS = 60 * 60_000;

	private Retry()
	{
	}

	/**
	 * One minute after the first failure, doubling each time up to half an hour. If the site
	 * says how long to wait (its Retry-After header, in seconds), that is used when it is longer.
	 *
	 * @param failures how many times in a row sending has failed, counting this one
	 * @param retryAfter the Retry-After header, or null
	 */
	static long waitMs(int failures, String retryAfter)
	{
		long wait = Math.min(LONGEST_MS, FIRST_MS << Math.max(0, Math.min(failures - 1, 10)));
		if (retryAfter != null && retryAfter.matches("\\d{1,6}"))
		{
			wait = Math.max(wait, Math.min(LONGEST_ASKED_MS, Long.parseLong(retryAfter) * 1000));
		}
		return wait;
	}
}
