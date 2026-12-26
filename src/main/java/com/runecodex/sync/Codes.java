package com.runecodex.sync;

import java.util.regex.Pattern;

/**
 * Which link code goes with which character. One code is enough: once it has worked for a
 * character, the others the player logs in to are sent with it too and the site adds them
 * to the same link. What worked is remembered for each character, so the settings box can
 * take another code without disturbing the rest.
 */
final class Codes
{
	private static final Pattern CODE = Pattern.compile("[0-9a-f]{32}");
	/** In front of a name in the box's owner: the code there turned out not to be theirs. */
	private static final String NOT = "!";

	/** A character and the code its data is sent with. Never changed, so an upload can hold on to it. */
	static final class Character
	{
		final String name;
		/** RuneLite's key for settings kept per character. */
		final String profile;
		/** Null when this character has no code: nothing private is collected or sent. */
		final String code;
		/** The code comes from the settings box and hasn't worked for this character yet. */
		final boolean untried;
		/** The code is one that worked for another character: this one is being added to its link. */
		final boolean adding;
		/** No code, but the box holds one that worked for another character: the player can add this one. */
		final boolean couldAdd;
		/** The game's fixed ID for the character, which a name change keeps. Set once, right after this is made. */
		String id;

		Character(String name, String profile, String code, boolean untried)
		{
			this(name, profile, code, untried, false, false);
		}

		Character(String name, String profile, String code, boolean untried, boolean adding, boolean couldAdd)
		{
			this.name = name;
			this.profile = profile;
			this.code = code;
			this.untried = untried;
			this.adding = adding;
			this.couldAdd = couldAdd;
		}

		Character withId(String id)
		{
			this.id = id;
			return this;
		}
	}

	private Codes()
	{
	}

	static boolean valid(String code)
	{
		return code != null && CODE.matcher(code).matches();
	}

	/**
	 * @param saved what is remembered for this character, or null
	 * @param box   what is in the settings box
	 * @param owner whose code the box holds: empty when it was just put there, a name once
	 *              it worked, or "!" and a name when it was refused for them
	 * @param share whether a code that worked for one character may be used to add this one
	 */
	static Character pick(String name, String profile, String saved, String box, String owner, boolean share)
	{
		String typed = box == null ? "" : box.trim();
		String whose = owner == null ? "" : owner;
		boolean known = valid(saved);
		if (known && typed.equals(saved))
		{
			return new Character(name, profile, saved, false);
		}
		// A code just put in is meant for whoever is logged in, even if they had one before.
		// One that was refused elsewhere is only tried where there is nothing better.
		boolean fresh = whose.isEmpty();
		boolean refusedHere = whose.equals(NOT + name);
		// It worked for somebody else: this character can join their link.
		boolean others = !fresh && !whose.startsWith(NOT) && !whose.equals(name);
		boolean mayTry = fresh || (!known && !refusedHere && (!others || share));
		if (valid(typed) && mayTry)
		{
			return new Character(name, profile, typed, true, !known && others, false);
		}
		return new Character(name, profile, known ? saved : null, false, false, valid(typed) && !known && others && !share);
	}

	static String refusedFor(String name)
	{
		return NOT + name;
	}
}
