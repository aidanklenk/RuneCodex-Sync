package com.runecodex.sync;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Quest;
import net.runelite.api.Skill;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.ScriptID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneScapeProfileType;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.client.task.Schedule;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.LinkBrowser;
import net.runelite.client.util.Text;
import net.runelite.http.api.loottracker.LootRecordType;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

@Slf4j
@PluginDescriptor(
	name = "RuneCodex Sync",
	description = "Look things up on RuneCodex, and send your bank, levels, quests and loot to your account there",
	tags = {"runecodex", "wiki", "bank", "quests", "loot", "sync"}
)
public class RuneCodexSyncPlugin extends Plugin
{
	private static final String URL = "https://runecodex.wiki/api/sync-game";
	private static final String KILLS_URL = "https://runecodex.wiki/api/kills";
	/** Opens the page with that in-game ID, or searches for the name if there is none. */
	private static final String LOOKUP_URL = "https://runecodex.wiki/osrs/go?";
	/** How long kills are added up before the totals are shared. */
	private static final long SHARE_EVERY_MS = 10 * 60_000;
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
	private static final String CODE_KEY = "code"; // per character
	private static final String ASKED_KEY = "asked"; // per character
	private static final String ADD_KEY = "add"; // per character: the player said yes to adding it with another's code
	private static final String NOT_ADDED_KEY = "notAdded"; // per character: the code the site wouldn't add it to
	private static final String OWNER_KEY = "tokenOwner"; // whose code is in the settings box
	/** Game ticks between checks of levels, quests and diaries (about a minute). */
	private static final int CHECK_TICKS = 100;
	/** How long changes gather before they are sent. A closed bank or a logout goes sooner. */
	private static final long SEND_EVERY_MS = 5 * 60_000;
	/** XP alone waits this long: it rides along with the next level, bank visit, drop or logout. */
	private static final long XP_EVERY_MS = 30 * 60_000;
	/** Quests are read when quest points change, and otherwise once in this many checks (about 50 minutes). */
	private static final int QUEST_CHECKS = 30;
	/** Runs once per obtained item when Search is pressed in the collection log. */
	private static final int COLLECTION_SEARCH_ITEM = 4100;
	/** Finished combat achievements, 32 to a number, in the order of the tasks' own IDs. */
	private static final int[] COMBAT_TASKS = {
		VarPlayerID.CA_TASK_COMPLETED_0, VarPlayerID.CA_TASK_COMPLETED_1, VarPlayerID.CA_TASK_COMPLETED_2,
		VarPlayerID.CA_TASK_COMPLETED_3, VarPlayerID.CA_TASK_COMPLETED_4, VarPlayerID.CA_TASK_COMPLETED_5,
		VarPlayerID.CA_TASK_COMPLETED_6, VarPlayerID.CA_TASK_COMPLETED_7, VarPlayerID.CA_TASK_COMPLETED_8,
		VarPlayerID.CA_TASK_COMPLETED_9, VarPlayerID.CA_TASK_COMPLETED_10, VarPlayerID.CA_TASK_COMPLETED_11,
		VarPlayerID.CA_TASK_COMPLETED_12, VarPlayerID.CA_TASK_COMPLETED_13, VarPlayerID.CA_TASK_COMPLETED_14,
		VarPlayerID.CA_TASK_COMPLETED_15, VarPlayerID.CA_TASK_COMPLETED_16, VarPlayerID.CA_TASK_COMPLETED_17,
		VarPlayerID.CA_TASK_COMPLETED_18, VarPlayerID.CA_TASK_COMPLETED_19, VarPlayerID.CA_TASK_COMPLETED_20
	};
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
	/** Ticks after login before the game's values can be trusted. */
	private static final int LOGIN_TICKS = 8;

	// Karamja easy, medium and hard are older than the rest and are read their own way: see karamja().
	private static final Map<String, Integer> DIARIES = diaries();

	@Inject
	private Client client;
	@Inject
	private ClientThread clientThread;
	@Inject
	private RuneCodexSyncConfig config;
	@Inject
	private ConfigManager configManager;
	@Inject
	private OkHttpClient http;
	@Inject
	private Gson gson;
	@Inject
	private ItemManager itemManager;
	@Inject
	private ChatMessageManager chat;
	@Inject
	private ScheduledExecutorService executor;
	@Inject
	private ClientToolbar clientToolbar;

	private SyncPanel panel;
	private NavigationButton navButton;

	private final Pending pending = new Pending();
	private final Kills kills = new Kills();
	private volatile long lastShared = System.currentTimeMillis();
	private final Map<String, Integer> sentLevels = new LinkedHashMap<>();
	private final Map<String, String> sentQuests = new LinkedHashMap<>();
	private final Map<String, String> sentDiaries = new LinkedHashMap<>();
	private final Map<String, Integer> sentTasks = new LinkedHashMap<>();
	/** Who is logged in, with their code. Null until their name is known. */
	private volatile Codes.Character character;
	private volatile boolean sending;
	/** Set when the server rejects the link, until the settings change. */
	private volatile boolean rejected;
	private volatile long waitUntil;
	private volatile boolean sendSoon;
	private volatile long lastSent;
	private int ticksToCheck = LOGIN_TICKS;
	private List<Upload.Item> bankSeen;
	/** A mark of the last bank queued, so one that hasn't changed isn't sent again. */
	private Long sentBank;
	private int lastQp = -1;
	private int questChecks;
	/** Uploads in a row the site couldn't take: each one waits longer before the next try. */
	private volatile int failures;
	private volatile boolean toldRefused;
	/** Rounds left in which "Sync now" is still waiting for something to send. */
	private volatile int asked;

	@Provides
	RuneCodexSyncConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(RuneCodexSyncConfig.class);
	}

	@Override
	protected void startUp()
	{
		clientThread.invokeLater(this::reset);
		panel = new SyncPanel(this::syncNow, this::addCharacter);
		navButton = NavigationButton.builder()
			.tooltip("RuneCodex Sync")
			.icon(SyncPanel.icon())
			.priority(9)
			.panel(panel)
			.build();
		if (config.showPanel())
		{
			clientToolbar.addNavigation(navButton);
		}
	}

	@Override
	protected void shutDown()
	{
		pending.clear();
		kills.clear();
		clientThread.invokeLater(this::reset);
		clientToolbar.removeNavigation(navButton);
		navButton = null;
		panel = null;
	}

	private void reset()
	{
		sentLevels.clear();
		sentQuests.clear();
		sentDiaries.clear();
		sentTasks.clear();
		bankSeen = null;
		sentBank = null;
		lastQp = -1;
		questChecks = 0;
		rejected = false;
		waitUntil = 0;
		failures = 0;
		ticksToCheck = LOGIN_TICKS;
	}

	/** The panel's button: read everything now and send it without waiting. */
	private void syncNow()
	{
		Codes.Character c = character;
		if (!config.enabled() || c == null || c.code == null)
		{
			status(config.enabled() ? "Log in to a linked character first." : "Turn on syncing in the plugin's settings first.");
			return;
		}
		waitUntil = 0;
		sendSoon = true;
		asked = 2; // the game is read on the next tick, which may land just after the next round
		clientThread.invokeLater(() ->
		{
			ticksToCheck = 0;
			lastQp = -1; // read the quests too
		});
		status("Sending…");
	}

	private void status(String text)
	{
		SyncPanel p = panel;
		if (p != null)
		{
			SwingUtilities.invokeLater(() -> p.status(text));
		}
	}

	/** Leagues, Deadman, beta and other temporary worlds are a different character. */
	private boolean collecting()
	{
		Codes.Character c = character;
		return config.enabled() && c != null && c.code != null && normalWorld();
	}

	private boolean normalWorld()
	{
		return RuneScapeProfileType.getCurrent(client) == RuneScapeProfileType.STANDARD;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		// Codes the plugin saves itself also arrive here: only the player's own changes matter.
		if (!RuneCodexSyncConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		switch (event.getKey())
		{
			case "shareDrops":
				if (!config.shareDrops())
				{
					kills.clear();
				}
				break;
			case "askBeforeAdding":
				startAgain();
				break;
			case "token":
				configManager.unsetConfiguration(RuneCodexSyncConfig.GROUP, OWNER_KEY);
				Codes.Character c = character;
				if (config.token().trim().isEmpty() && c != null)
				{
					configManager.unsetConfiguration(RuneCodexSyncConfig.GROUP, c.profile, CODE_KEY);
				}
				startAgain();
				break;
			case "enabled":
				startAgain();
				break;
			case "showPanel":
				if (navButton != null)
				{
					if (config.showPanel())
					{
						clientToolbar.addNavigation(navButton);
					}
					else
					{
						clientToolbar.removeNavigation(navButton);
					}
				}
				break;
			default:
		}
	}

	private void startAgain()
	{
		pending.clear();
		clientThread.invokeLater(() ->
		{
			character = null;
			reset();
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			sendSoon = true;
		}
		if (event.getGameState() == GameState.LOGGING_IN || event.getGameState() == GameState.HOPPING)
		{
			ticksToCheck = LOGIN_TICKS;
			bankSeen = null;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (!config.enabled() || client.getLocalPlayer() == null || client.getLocalPlayer().getName() == null || !normalWorld())
		{
			return;
		}
		String name = client.getLocalPlayer().getName().replace('\u00a0', ' ');
		if (character == null || !name.equals(character.name))
		{
			String profile = configManager.getRSProfileKey();
			if (profile == null)
			{
				return;
			}
			// Another character: what was queued for the last one goes out now, under their own
			// code, and nothing of theirs is left to go out as this one's.
			Codes.Character last = character;
			if (last != null && last.code != null && !last.untried && !rejected)
			{
				Upload theirs = pending.take(last.name);
				if (theirs != null)
				{
					http.newCall(request(last, theirs)).enqueue(QUIET);
				}
			}
			pending.clear();
			reset();
			long fixed = client.getAccountHash();
			character = identify(name, profile).withId(fixed == -1 ? null : Long.toString(fixed));
			lastSent = 0; // their first upload needn't wait
			offer(character.couldAdd ? name : null);
			if (character.code == null)
			{
				askForCode(character);
			}
		}
		if (character.code == null)
		{
			return;
		}
		if (--ticksToCheck > 0)
		{
			return;
		}
		ticksToCheck = CHECK_TICKS;

		Map<String, Integer> levels = new LinkedHashMap<>();
		for (Skill skill : Skill.values())
		{
			levels.put(skill.getName(), client.getSkillExperience(skill));
		}
		// A new level (or the first reading) is worth sending soon; XP alone can wait.
		boolean levelUp = false;
		for (Map.Entry<String, Integer> e : levels.entrySet())
		{
			Integer was = sentLevels.get(e.getKey());
			levelUp |= was == null || Experience.getLevelForXp(was) != Experience.getLevelForXp(e.getValue());
		}
		pending.levels(changed(levels, sentLevels), levelUp);

		// Reading a quest runs a game script, and there are over 200: only when quest points
		// have moved, with a full look now and then for quests that were merely started.
		int qp = client.getVarpValue(VarPlayerID.QP);
		if (qp != lastQp || --questChecks <= 0)
		{
			lastQp = qp;
			questChecks = QUEST_CHECKS;
			Map<String, String> quests = new LinkedHashMap<>();
			for (Quest quest : Quest.values())
			{
				quests.put(quest.getName(), quest.getState(client).name());
			}
			pending.quests(changed(quests, sentQuests));
		}

		Map<String, String> diaries = new LinkedHashMap<>();
		DIARIES.forEach((diary, varbit) ->
			diaries.put(diary, client.getVarbitValue(varbit) > 0 ? "FINISHED" : "NOT_STARTED"));
		diaries.put("Karamja Easy", karamja(VarbitID.ATJUN_EASY_DONE, VarbitID.KARAMJA_EASY_COUNT, 10));
		diaries.put("Karamja Medium", karamja(VarbitID.ATJUN_MED_DONE, VarbitID.KARAMJA_MED_COUNT, 19));
		diaries.put("Karamja Hard", karamja(VarbitID.ATJUN_HARD_DONE, VarbitID.KARAMJA_HARD_COUNT, 10));
		pending.diaries(changed(diaries, sentDiaries));

		Map<String, Integer> tasks = new LinkedHashMap<>();
		for (int i = 0; i < COMBAT_TASKS.length; i++)
		{
			int bits = client.getVarpValue(COMBAT_TASKS[i]);
			if (bits != 0)
			{
				tasks.put(Integer.toString(i), bits);
			}
		}
		pending.combatTasks(changed(tasks, sentTasks));
	}

	/** Karamja's first three tiers: finished when every task is done, or the reward has been claimed (2). */
	private String karamja(int done, int count, int tasks)
	{
		return client.getVarbitValue(done) == 2 || client.getVarbitValue(count) >= tasks ? "FINISHED" : "NOT_STARTED";
	}

	private Codes.Character identify(String name, String profile)
	{
		boolean share = !config.askBeforeAdding()
			|| configManager.getConfiguration(RuneCodexSyncConfig.GROUP, profile, ADD_KEY) != null;
		// A code the site wouldn't add this character to (it was taken off the link there) is not tried for it again.
		String box = config.token();
		String notAdded = configManager.getConfiguration(RuneCodexSyncConfig.GROUP, profile, NOT_ADDED_KEY);
		if (box != null && box.trim().equals(notAdded))
		{
			box = "";
		}
		return Codes.pick(name, profile,
			configManager.getConfiguration(RuneCodexSyncConfig.GROUP, profile, CODE_KEY),
			box,
			configManager.getConfiguration(RuneCodexSyncConfig.GROUP, OWNER_KEY),
			share);
	}

	/** The panel's "Add ... to RuneCodex" button: the player's yes for the character that is on. */
	private void addCharacter()
	{
		Codes.Character c = character;
		if (c == null || !c.couldAdd)
		{
			return;
		}
		configManager.setConfiguration(RuneCodexSyncConfig.GROUP, c.profile, ADD_KEY, "yes");
		offer(null);
		startAgain();
	}

	private void offer(String name)
	{
		SyncPanel p = panel;
		if (p != null)
		{
			SwingUtilities.invokeLater(() -> p.offer(name));
		}
	}

	/** Said once for each character, ever: someone may not want this one synced. */
	private void askForCode(Codes.Character c)
	{
		if (configManager.getConfiguration(RuneCodexSyncConfig.GROUP, c.profile, ASKED_KEY) == null)
		{
			configManager.setConfiguration(RuneCodexSyncConfig.GROUP, c.profile, ASKED_KEY, "yes");
			say(c.couldAdd
				? "RuneCodex Sync: " + c.name + " isn't on RuneCodex yet. To add it, press \"Add " + c.name + " to RuneCodex\" in the RuneCodex side panel."
				: "RuneCodex Sync: " + c.name + " isn't linked. To sync it, make a code on runecodex.wiki and paste it in the plugin's settings.");
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.BANK && collecting())
		{
			bankSeen = items(event.getItemContainer());
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		if (event.getGroupId() == InterfaceID.BANKMAIN && bankSeen != null && collecting())
		{
			List<Upload.Item> carried = new ArrayList<>();
			for (int id : new int[]{InventoryID.WORN, InventoryID.INV})
			{
				ItemContainer container = client.getItemContainer(id);
				if (container != null)
				{
					carried.addAll(items(container));
				}
			}
			// The same bank and gear as last time needn't be sent again.
			long mark = Upload.mark(bankSeen, carried);
			if (sentBank == null || sentBank != mark)
			{
				pending.bank(bankSeen, carried);
				sentBank = mark;
				sendSoon = true;
			}
			bankSeen = null;
		}
	}

	private List<Upload.Item> items(ItemContainer container)
	{
		Map<Integer, Long> total = new LinkedHashMap<>();
		for (Item item : container.getItems())
		{
			// Skip empty slots and placeholders.
			if (item.getId() < 0 || item.getQuantity() <= 0
				|| itemManager.getItemComposition(item.getId()).getPlaceholderTemplateId() != -1)
			{
				continue;
			}
			total.merge(itemManager.canonicalize(item.getId()), (long) item.getQuantity(), Long::sum);
		}
		List<Upload.Item> out = new ArrayList<>();
		total.forEach((id, qty) -> out.add(new Upload.Item(id, qty)));
		return out;
	}

	@Subscribe
	public void onLootReceived(LootReceived event)
	{
		// One kill at a time: some events cover several, which can't be told apart.
		if (config.shareDrops() && event.getType() == LootRecordType.NPC && event.getAmount() == 1 && normalWorld())
		{
			Map<Integer, Long> dropped = new LinkedHashMap<>();
			for (ItemStack stack : event.getItems())
			{
				dropped.merge(itemManager.canonicalize(stack.getId()), (long) stack.getQuantity(), Long::sum);
			}
			kills.add(event.getName(), event.getCombatLevel(), dropped);
		}
		// Loot from another player carries that player's name: nothing about other players is ever sent.
		if (!collecting() || event.getType() == LootRecordType.PLAYER)
		{
			return;
		}
		List<Upload.Item> items = new ArrayList<>();
		for (ItemStack stack : event.getItems())
		{
			items.add(new Upload.Item(itemManager.canonicalize(stack.getId()), stack.getQuantity()));
		}
		if (!items.isEmpty())
		{
			pending.loot(new Upload.Loot(event.getName(), items, System.currentTimeMillis()));
		}
	}

	/** Adds "Look up" for the monster, item or object under the cursor. Only ever opens a web page. */
	@Subscribe
	public void onMenuOpened(MenuOpened event)
	{
		if (!config.lookup())
		{
			return;
		}
		Map<String, String> found = new LinkedHashMap<>();
		Map<String, String> ids = new LinkedHashMap<>();
		MenuEntry[] entries = event.getMenuEntries();
		for (int i = entries.length - 1; i >= 0 && found.size() < 3; i--)
		{
			String name = nameOf(entries[i]);
			if (name != null && !name.isEmpty() && !"null".equals(name) && !found.containsKey(name))
			{
				found.put(name, entries[i].getTarget());
				ids.put(name, idOf(entries[i]));
			}
		}
		found.forEach((name, target) -> client.getMenu().createMenuEntry(1)
			.setOption("Look up")
			.setTarget(target)
			.setType(MenuAction.RUNELITE)
			.onClick(e -> LinkBrowser.browse(LOOKUP_URL + ids.get(name) + "q=" + URLEncoder.encode(name, StandardCharsets.UTF_8))));
	}

	/** "item=4151&" or "npc=415&": the in-game ID, which names one page where a name can match several. Empty for objects. */
	private String idOf(MenuEntry entry)
	{
		switch (entry.getType())
		{
			case EXAMINE_NPC:
				return entry.getNpc() == null ? "" : "npc=" + entry.getNpc().getId() + "&";
			case EXAMINE_OBJECT:
				return "";
			case EXAMINE_ITEM_GROUND:
				return "item=" + itemManager.canonicalize(entry.getIdentifier()) + "&";
			default:
				return entry.getItemId() > 0 ? "item=" + itemManager.canonicalize(entry.getItemId()) + "&" : "";
		}
	}

	/** The thing an Examine option is about, or null. Players have none, so they are never looked up. */
	private String nameOf(MenuEntry entry)
	{
		switch (entry.getType())
		{
			case EXAMINE_NPC:
				return entry.getNpc() == null || entry.getNpc().getName() == null ? null : Text.removeTags(entry.getNpc().getName());
			case EXAMINE_OBJECT:
				ObjectComposition object = client.getObjectDefinition(entry.getIdentifier());
				if (object.getImpostorIds() != null)
				{
					object = object.getImpostor();
				}
				return object == null ? null : Text.removeTags(object.getName());
			case EXAMINE_ITEM_GROUND:
				return itemName(entry.getIdentifier());
			default:
				return "Examine".equals(entry.getOption()) && entry.getItemId() > 0 ? itemName(entry.getItemId()) : null;
		}
	}

	private String itemName(int id)
	{
		return Text.removeTags(itemManager.getItemComposition(itemManager.canonicalize(id)).getMembersName());
	}

	/**
	 * Pressing Search in the collection log makes the game run this script once for every item
	 * the player has, so the whole log can be read without opening each page.
	 */
	@Subscribe
	public void onScriptPreFired(ScriptPreFired event)
	{
		if (event.getScriptId() != COLLECTION_SEARCH_ITEM || !config.collectionLog() || !collecting() || event.getScriptEvent() == null)
		{
			return;
		}
		Object[] args = event.getScriptEvent().getArguments();
		if (args == null || args.length < 2 || !(args[1] instanceof Integer) || (int) args[1] <= 0)
		{
			return;
		}
		int quantity = args.length > 2 && args[2] instanceof Integer ? Math.max(1, (int) args[2]) : 1;
		pending.collectionLog(List.of(new Upload.Item((int) args[1], quantity)));
	}

	@Subscribe
	public void onScriptPostFired(ScriptPostFired event)
	{
		if (event.getScriptId() != ScriptID.COLLECTION_DRAW_LIST || !config.collectionLog() || !collecting())
		{
			return;
		}
		Widget list = client.getWidget(InterfaceID.Collection.ITEMS_CONTENTS);
		if (list == null || list.getDynamicChildren() == null)
		{
			return;
		}
		List<Upload.Item> items = new ArrayList<>();
		for (Widget item : list.getDynamicChildren())
		{
			// Items not yet obtained are drawn faded.
			if (item.getItemId() > 0 && item.getOpacity() == 0 && !item.isSelfHidden())
			{
				items.add(new Upload.Item(item.getItemId(), Math.max(1, item.getItemQuantity())));
			}
		}
		pending.collectionLog(items);
	}

	/** Sends whatever has queued up: every five minutes, or within ten seconds of a bank visit or logout. */
	@Schedule(period = 10, unit = ChronoUnit.SECONDS, asynchronous = true)
	public void flush()
	{
		Codes.Character from = character;
		if (from == null || from.code == null || sending || rejected || !config.enabled() || System.currentTimeMillis() < waitUntil)
		{
			return;
		}
		if (!sendSoon && System.currentTimeMillis() - lastSent < (pending.onlyXp() ? XP_EVERY_MS : SEND_EVERY_MS))
		{
			return;
		}
		sendSoon = false;
		Upload upload = pending.take(from.name);
		if (upload == null)
		{
			if (asked > 0)
			{
				if (--asked == 0)
				{
					status("Nothing new to send.");
				}
				else
				{
					sendSoon = true;
				}
			}
			return;
		}
		asked = 0;
		lastSent = System.currentTimeMillis();
		sending = true;
		http.newCall(request(from, upload)).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				log.debug("RuneCodex upload failed", e);
				retry(from, upload, null);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				boolean again = false;
				String retryAfter = null;
				try (Response r = response)
				{
					if (r.code() == 429 || r.code() >= 500)
					{
						again = true;
						retryAfter = r.header("Retry-After");
						return;
					}
					failures = 0;
					if (r.code() == 401 || r.code() == 409)
					{
						refused(from, upload, r.code() == 401, r.code() == 409 ? reason(r) : null);
					}
					else if (r.isSuccessful())
					{
						if (from.untried)
						{
							remember(from);
						}
						status("Last synced at " + LocalTime.now().format(CLOCK) + ".");
					}
					else
					{
						turnedAway(r.code());
					}
				}
				finally
				{
					// Always, even if something above threw: otherwise nothing would ever be sent again.
					if (again)
					{
						retry(from, upload, retryAfter);
					}
					else
					{
						sending = false;
					}
				}
			}
		});
	}

	private Request request(Codes.Character from, Upload upload)
	{
		upload.characterId = from.id;
		return new Request.Builder()
			.url(URL)
			.header("Authorization", "Bearer " + from.code)
			.post(RequestBody.create(JSON, gson.toJson(upload)))
			.build();
	}

	/** For an upload that is sent once and not followed up. */
	private static final Callback QUIET = new Callback()
	{
		@Override
		public void onFailure(Call call, IOException e)
		{
			log.debug("RuneCodex upload failed", e);
		}

		@Override
		public void onResponse(Call call, Response response)
		{
			response.close();
		}
	};

	/** The site's own sentence for why a code doesn't fit, if it gave one we can show. */
	private String reason(Response r)
	{
		try
		{
			Reason said = r.body() == null ? null : gson.fromJson(r.peekBody(2000).charStream(), Reason.class);
			String text = said == null || said.error == null ? "" : Text.removeTags(said.error).trim();
			return text.startsWith("This link") && text.length() <= 160 ? text : null;
		}
		catch (IOException | RuntimeException e)
		{
			return null;
		}
	}

	private static class Reason
	{
		String error;
	}

	/**
	 * The site wouldn't take an upload and trying the same one again won't help (too big, or
	 * a shape it doesn't know). Said once; and once, everything is read and sent afresh,
	 * in case it was that upload alone.
	 */
	private void turnedAway(int code)
	{
		log.warn("RuneCodex rejected an upload: {}", code);
		status("The site refused an upload (error " + code + ").");
		if (toldRefused)
		{
			return;
		}
		toldRefused = true;
		say("RuneCodex Sync: the site refused an upload (error " + code + "). If this keeps happening, update the plugin.");
		clientThread.invokeLater(() ->
		{
			sentLevels.clear();
			sentQuests.clear();
			sentDiaries.clear();
			sentTasks.clear();
			sentBank = null;
			lastQp = -1;
		});
	}

	/** Closing the client: what is waiting goes out first, briefly, so the last few minutes aren't lost. */
	@Subscribe
	public void onClientShutdown(ClientShutdown event)
	{
		Codes.Character from = character;
		if (from == null || from.code == null || from.untried || rejected || sending || !config.enabled())
		{
			return;
		}
		Upload last = pending.take(from.name);
		if (last == null)
		{
			return;
		}
		Request request = request(from, last);
		OkHttpClient quick = http.newBuilder().callTimeout(4, TimeUnit.SECONDS).build();
		event.waitFor(executor.submit(() ->
		{
			try (Response r = quick.newCall(request).execute())
			{
				log.debug("RuneCodex last upload: {}", r.code());
			}
			catch (IOException e)
			{
				log.debug("RuneCodex last upload failed", e);
			}
		}));
	}

	/** Shares the totals so far, if the player turned that on. Carries no token and no name. */
	@Schedule(period = 60, unit = ChronoUnit.SECONDS, asynchronous = true)
	public void share()
	{
		if (!config.shareDrops() || System.currentTimeMillis() - lastShared < SHARE_EVERY_MS)
		{
			return;
		}
		lastShared = System.currentTimeMillis();
		Kills.Report report = kills.take();
		if (report == null)
		{
			return;
		}
		Request request = new Request.Builder()
			.url(KILLS_URL)
			.post(RequestBody.create(JSON, gson.toJson(report)))
			.build();
		http.newCall(request).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				// Not sent again: it may have arrived, and counting kills twice is worse than losing some.
				log.debug("RuneCodex drop report failed", e);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				response.close();
			}
		});
	}

	/** The code worked: keep it for this character, whatever goes in the settings box next. */
	private void remember(Codes.Character c)
	{
		configManager.setConfiguration(RuneCodexSyncConfig.GROUP, c.profile, CODE_KEY, c.code);
		configManager.setConfiguration(RuneCodexSyncConfig.GROUP, OWNER_KEY, c.name);
		if (character == c)
		{
			character = new Codes.Character(c.name, c.profile, c.code, false).withId(c.id);
			say(c.adding
				? "RuneCodex Sync: added " + c.name + " to your RuneCodex accounts. Not wanted? Open it on runecodex.wiki, Sync from the game, and stop syncing it."
				: "RuneCodex Sync: " + c.name + " is linked.");
		}
	}

	/** @param gone the code no longer exists, rather than belonging to another character */
	private void refused(Codes.Character c, Upload upload, boolean gone, String why)
	{
		if (c.adding)
		{
			// The code still works for the others: only this character is kept off it.
			configManager.setConfiguration(RuneCodexSyncConfig.GROUP, c.profile, NOT_ADDED_KEY, c.code);
		}
		else if (c.untried)
		{
			configManager.setConfiguration(RuneCodexSyncConfig.GROUP, OWNER_KEY, Codes.refusedFor(c.name));
		}
		else if (gone)
		{
			configManager.unsetConfiguration(RuneCodexSyncConfig.GROUP, c.profile, CODE_KEY);
		}
		if (character != c)
		{
			return; // they have moved on to another character
		}
		say(gone
			? "RuneCodex Sync: the code for " + c.name + " no longer works. Make a new one on runecodex.wiki."
			: why != null
				? "RuneCodex Sync: " + why
				: "RuneCodex Sync: that code can't be used for " + c.name + ". Make it a code of its own on runecodex.wiki.");
		status(gone ? "The code no longer works." : "That code can't be used for this character.");
		Codes.Character next = identify(c.name, c.profile).withId(c.id);
		if (next.code != null && !next.code.equals(c.code))
		{
			// The code it had before is still good.
			character = next;
			pending.restore(upload);
			sendSoon = true;
			return;
		}
		rejected = true;
		pending.clear();
	}

	private void retry(Codes.Character from, Upload upload, String retryAfter)
	{
		Codes.Character now = character;
		// Only while the same character is on: otherwise it would go out under the wrong name.
		if (now != null && now.name.equals(from.name))
		{
			pending.restore(upload);
			sendSoon = true;
			waitUntil = System.currentTimeMillis() + Retry.waitMs(++failures, retryAfter);
			status("Couldn't reach the site. Trying again later.");
		}
		sending = false;
	}

	private void say(String message)
	{
		chat.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(message)
			.build());
	}

	/** The entries that differ from what was last queued, which it then remembers. */
	private static <V> Map<String, V> changed(Map<String, V> now, Map<String, V> last)
	{
		Map<String, V> out = new LinkedHashMap<>();
		now.forEach((key, value) ->
		{
			if (!value.equals(last.get(key)))
			{
				out.put(key, value);
			}
		});
		last.putAll(out);
		return out;
	}

	private static Map<String, Integer> diaries()
	{
		Map<String, Integer> m = new LinkedHashMap<>();
		add(m, "Ardougne", VarbitID.ARDOUGNE_DIARY_EASY_COMPLETE, VarbitID.ARDOUGNE_DIARY_MEDIUM_COMPLETE,
			VarbitID.ARDOUGNE_DIARY_HARD_COMPLETE, VarbitID.ARDOUGNE_DIARY_ELITE_COMPLETE);
		add(m, "Falador", VarbitID.FALADOR_DIARY_EASY_COMPLETE, VarbitID.FALADOR_DIARY_MEDIUM_COMPLETE,
			VarbitID.FALADOR_DIARY_HARD_COMPLETE, VarbitID.FALADOR_DIARY_ELITE_COMPLETE);
		add(m, "Wilderness", VarbitID.WILDERNESS_DIARY_EASY_COMPLETE, VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE,
			VarbitID.WILDERNESS_DIARY_HARD_COMPLETE, VarbitID.WILDERNESS_DIARY_ELITE_COMPLETE);
		add(m, "Western Provinces", VarbitID.WESTERN_DIARY_EASY_COMPLETE, VarbitID.WESTERN_DIARY_MEDIUM_COMPLETE,
			VarbitID.WESTERN_DIARY_HARD_COMPLETE, VarbitID.WESTERN_DIARY_ELITE_COMPLETE);
		add(m, "Kandarin", VarbitID.KANDARIN_DIARY_EASY_COMPLETE, VarbitID.KANDARIN_DIARY_MEDIUM_COMPLETE,
			VarbitID.KANDARIN_DIARY_HARD_COMPLETE, VarbitID.KANDARIN_DIARY_ELITE_COMPLETE);
		add(m, "Varrock", VarbitID.VARROCK_DIARY_EASY_COMPLETE, VarbitID.VARROCK_DIARY_MEDIUM_COMPLETE,
			VarbitID.VARROCK_DIARY_HARD_COMPLETE, VarbitID.VARROCK_DIARY_ELITE_COMPLETE);
		add(m, "Desert", VarbitID.DESERT_DIARY_EASY_COMPLETE, VarbitID.DESERT_DIARY_MEDIUM_COMPLETE,
			VarbitID.DESERT_DIARY_HARD_COMPLETE, VarbitID.DESERT_DIARY_ELITE_COMPLETE);
		add(m, "Morytania", VarbitID.MORYTANIA_DIARY_EASY_COMPLETE, VarbitID.MORYTANIA_DIARY_MEDIUM_COMPLETE,
			VarbitID.MORYTANIA_DIARY_HARD_COMPLETE, VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE);
		add(m, "Fremennik", VarbitID.FREMENNIK_DIARY_EASY_COMPLETE, VarbitID.FREMENNIK_DIARY_MEDIUM_COMPLETE,
			VarbitID.FREMENNIK_DIARY_HARD_COMPLETE, VarbitID.FREMENNIK_DIARY_ELITE_COMPLETE);
		add(m, "Lumbridge & Draynor", VarbitID.LUMBRIDGE_DIARY_EASY_COMPLETE, VarbitID.LUMBRIDGE_DIARY_MEDIUM_COMPLETE,
			VarbitID.LUMBRIDGE_DIARY_HARD_COMPLETE, VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE);
		add(m, "Kourend & Kebos", VarbitID.KOUREND_DIARY_EASY_COMPLETE, VarbitID.KOUREND_DIARY_MEDIUM_COMPLETE,
			VarbitID.KOUREND_DIARY_HARD_COMPLETE, VarbitID.KOUREND_DIARY_ELITE_COMPLETE);
		m.put("Karamja Elite", VarbitID.KARAMJA_DIARY_ELITE_COMPLETE);
		return m;
	}

	private static void add(Map<String, Integer> m, String area, int easy, int medium, int hard, int elite)
	{
		m.put(area + " Easy", easy);
		m.put(area + " Medium", medium);
		m.put(area + " Hard", hard);
		m.put(area + " Elite", elite);
	}
}
