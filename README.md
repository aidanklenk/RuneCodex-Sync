# RuneCodex Sync (RuneLite external plugin)

Sends the logged-in character's data to `https://runecodex.wiki/api/sync-game`
using a link token made on `/osrs/link`.

| Sent | When |
| --- | --- |
| Bank items (ids and quantities), and what is worn and in the backpack | the bank is closed, if anything changed since it was last sent |
| Skill XP, quest states, achievement diary tiers, finished combat achievements | after login, then changes |
| Loot (source, items, time) | on Loot Tracker's `LootReceived` |
| Collection log: all of it when you press Search in the log, otherwise the pages you open | only with "Send collection log" on |

Without a token, and only with "Share drops anonymously" on (off by default):
totals of the monsters killed and their drops, every ten minutes, to
`https://runecodex.wiki/api/kills`. No name, account, place or time is sent.

Those totals only hold kills that dropped something to this player, because that is all the
client is told about. So bosses usually fought in a group are left out (`Kills.SHARED`), and
the site should only work out rates for monsters that always drop something.

"Look up on right-click" adds a menu option to monsters, items and objects that
opens their RuneCodex page in the browser, by in-game ID for monsters and items
(`/osrs/go?item=4151&q=Abyssal+whip`) and by name for objects. It never acts in game.

Changes gather for five minutes and go in one request; closing the bank or
logging out sends them within ten seconds. XP on its own waits up to thirty minutes and
goes with the next level, bank visit, drop or logout. Quests are read when quest points
change, and in full about every fifty minutes. Closing the client, or switching character,
sends what is waiting first. If the site can't be reached the wait doubles from one minute
up to thirty, or follows the site's `Retry-After`.

The side panel (it can be hidden in the settings) says when the account was last synced
and has a "Sync now" button.

Nothing in the table is sent unless "Send data to RuneCodex" is on (it shows a warning and is
off by default) and a token has been pasted in the settings. One token is enough: once it has
worked for a character, every other character logged in on this RuneLite is sent with it, and the
site adds them to the same link (a chat line says so each time one is added). With "Ask before
adding a character" on, a new character is only added after the player presses the button for it in
the side panel. A character taken off the link on the site is not added back. Each upload carries
the game's fixed ID for the character (`Client.getAccountHash()`; the site stores only a hash of
it), so a name change keeps the same record. A character can still be given a token of its own.
Temporary worlds (Leagues, Deadman, beta,
speedrunning) are skipped. No input is automated and no reflection is used.
Karamja easy, medium and hard are read from their task counts and reward varbits (`karamja()`).

## Build and test

Java 17 or newer (tested on Java 25) and `./gradlew`, or `gradlew.bat` on Windows:

```sh
./gradlew build  # compiles and runs the unit tests
./gradlew run    # starts RuneLite with the plugin (sign in with a Jagex account:
                 # https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts)
```

To test against another server, change `URL` in `RuneCodexSyncPlugin` locally.
