package com.runecodex.sync;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CodesTest
{
	private static final String A = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
	private static final String B = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";

	private static Codes.Character pick(String name, String saved, String box, String owner)
	{
		return Codes.pick(name, "p", saved, box, owner, false);
	}

	@Test
	public void aNewCodeIsTriedForWhoeverIsOn()
	{
		Codes.Character c = pick("Main", null, " " + A + " ", null);
		assertEquals(A, c.code);
		assertTrue(c.untried);
		assertEquals(B, pick("Main", A, B, "").code); // replaces the one it had
	}

	@Test
	public void eachCharacterKeepsItsOwn()
	{
		// The box still holds the iron's code, which was linked last.
		assertEquals(A, pick("Main", A, B, "Iron").code);
		assertEquals(B, pick("Iron", B, B, "Iron").code);
		assertFalse(pick("Iron", B, B, "Iron").untried);
		// With "ask before adding" on, a third character is not sent with somebody else's until the player says so.
		assertNull(pick("Alt", null, B, "Iron").code);
	}

	@Test
	public void aRefusedCodeIsNotTriedThereAgain()
	{
		String owner = Codes.refusedFor("Main");
		assertNull(pick("Main", null, B, owner).code);
		assertEquals(A, pick("Main", A, B, owner).code);
		assertEquals(B, pick("Iron", null, B, owner).code); // pasted on the wrong character
		assertEquals(A, pick("Alt", A, B, owner).code);
	}

	@Test
	public void anythingElseIsNoCode()
	{
		assertNull(pick("Main", null, "", null).code);
		assertNull(pick("Main", "junk", "hello", null).code);
		assertNull(pick("Main", null, null, null).code);
	}

	@Test
	public void oneCodeCoversOtherCharacters()
	{
		// The code worked for Main; Alt logs in with nothing of its own.
		Codes.Character alt = Codes.pick("Alt", "p", null, A, "Main", true);
		assertEquals(A, alt.code);
		assertTrue(alt.untried);
		assertTrue(alt.adding);
		// Main itself is not "being added", and nor is whoever a new code is pasted for.
		assertFalse(Codes.pick("Main", "p", A, A, "Main", true).adding);
		assertFalse(Codes.pick("Alt", "p", null, A, "", true).adding);
		// A character with a code of its own keeps it.
		assertEquals(B, Codes.pick("Iron", "p", B, A, "Main", true).code);
	}

	@Test
	public void askingFirstOffersInsteadOfAdding()
	{
		Codes.Character alt = Codes.pick("Alt", "p", null, A, "Main", false);
		assertNull(alt.code);
		assertTrue(alt.couldAdd);
		assertFalse(Codes.pick("Alt", "p", null, "", "Main", false).couldAdd);
		assertFalse(Codes.pick("Alt", "p", null, A, Codes.refusedFor("Alt"), false).couldAdd);
	}

	@Test
	public void aCharacterTakenOffTheLinkIsNotTriedAgain()
	{
		assertNull(Codes.pick("Alt", "p", null, A, Codes.refusedFor("Alt"), true).code);
	}
}
