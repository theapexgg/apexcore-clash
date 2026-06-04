package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.util.EventBonusLoot;
import gg.theapex.core.events.*;
import gg.theapex.core.listeners.EventListener;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GroundItemCleanupUtil;
import gg.theapex.core.utils.SpawnRegionUtil;
import gg.theapex.core.utils.TitleUtils;
import gg.theapex.core.data.Clan;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.potion.PotionEffect;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class EventManager {

    private static final int DEFAULT_WIN_MOBCOINS = 125;
    private static final double DEFAULT_MINIGAME_WIN_CLAN_POINTS = 100;
    /** Countdown marks that re-broadcast the join call (easy to miss the initial host message). */
    private static final int[] COUNTDOWN_JOIN_REMINDER_SECONDS = {60, 30};

    public static final class MinigameWinReward {
        public final double clanPoints;
        public final int mobCoins;

        public MinigameWinReward(double clanPoints, int mobCoins) {
            this.clanPoints = clanPoints;
            this.mobCoins = mobCoins;
        }

        public static final MinigameWinReward NONE = new MinigameWinReward(0, 0);
    }

    private final ApexCore plugin;
    private final File file;
    private FileConfiguration eventConfig;

    private GameEvent currentEvent;
    private boolean isRunning = false;
    private final Set<UUID> players = new HashSet<>();
    private final Set<UUID> spectators = new HashSet<>();

    private final Map<UUID, GameMode> previousGamemodes = new HashMap<>();
    private final Map<UUID, ItemStack[]> previousInventory = new HashMap<>();
    private final Map<UUID, ItemStack[]> previousArmor = new HashMap<>();
    private final Map<UUID, Integer> pendingEventKeys = new HashMap<>();
    private final Set<UUID> skipNextRespawnKit = new HashSet<>();

    private long lastBroadcast = 0;

    private boolean autoScheduleEnabled = false;
    private int autoScheduleInterval = 60;
    private BukkitTask autoScheduleTask;
    private BukkitTask idleCancelTask;

    /** Wall-clock estimate for the next auto-scheduler tick (mini game queue). */
    private volatile long nextAutoScheduleEpochMs = 0L;

    /** Pre-picked mode for the next auto-scheduled minigame (exposed to placeholders). */
    private volatile String nextScheduledMinigameMode = null;

    /** Suppresses per-player lobby leave broadcasts during {@link #endEvent} mass teardown. */
    private boolean suppressLobbyLeaveBroadcast = false;

    private static final String[] ALL_MINIGAME_MODES = {
            "TDM", "FFA", "SUMO", "SPLEEF", "OITC", "BLOCKPARTY", "REDROVER"
    };

    public EventManager(ApexCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "events.yml");
        load();
    }

    public void load() {
        registerListener();
        loadLocations();
        loadScheduleSettings();
    }

    public void registerListener() {
        PluginManager pluginManager = plugin.getServer().getPluginManager();
        EventListener listener = new EventListener();
        pluginManager.registerEvents(listener, plugin);
    }

    private void loadScheduleSettings() {
        autoScheduleEnabled = eventConfig.getBoolean("auto-schedule.enabled", false);
        autoScheduleInterval = eventConfig.getInt("auto-schedule.interval", 60);
        startAutoScheduler();
    }

    public void saveScheduleSettings() {
        eventConfig.set("auto-schedule.enabled", autoScheduleEnabled);
        eventConfig.set("auto-schedule.interval", autoScheduleInterval);
        save();
    }

    public void toggleAutoScheduler() {
        autoScheduleEnabled = !autoScheduleEnabled;
        saveScheduleSettings();
        startAutoScheduler();
    }

    public void cycleScheduleInterval() {
        if (autoScheduleInterval == 15) autoScheduleInterval = 30;
        else if (autoScheduleInterval == 30) autoScheduleInterval = 60;
        else if (autoScheduleInterval == 60) autoScheduleInterval = 120;
        else autoScheduleInterval = 15;
        saveScheduleSettings();
        startAutoScheduler();
    }

    public boolean isAutoScheduleEnabled() { return autoScheduleEnabled; }
    public int getAutoScheduleInterval() { return autoScheduleInterval; }

    /**
     * Millis until the next {@link #hostRandomEvent()} attempt from the auto scheduler,
     * or {@link Long#MAX_VALUE} if auto scheduling is off.
     * {@code 0} when a lobby or match is already active ({@link #getCurrentEvent()} non-null).
     */
    public long getMillisUntilNextAutoMiniGame() {
        if (!autoScheduleEnabled) return Long.MAX_VALUE;
        if (currentEvent != null) return 0L;
        if (nextAutoScheduleEpochMs <= 0L) return Long.MAX_VALUE;
        return Math.max(0L, nextAutoScheduleEpochMs - System.currentTimeMillis());
    }

    /**
     * Label for the minigame row in {@code %apex_events_upcoming_*%} placeholders.
     * Uses the live event name when a lobby/match is active; otherwise the pre-picked next mode.
     */
    public String getScheduledMinigameDisplayName() {
        if (currentEvent != null) return currentEvent.getName();
        if (nextScheduledMinigameMode != null) return minigameModeDisplayName(nextScheduledMinigameMode);
        return "Minigame";
    }

    private void pickNextScheduledMinigame() {
        nextScheduledMinigameMode = pickRandomValidMode();
    }

    private String pickRandomValidMode() {
        List<String> validModes = new ArrayList<>();
        for (String mode : ALL_MINIGAME_MODES) {
            if (!getMaps(mode).isEmpty()) validModes.add(mode);
        }
        if (validModes.isEmpty()) return null;
        return validModes.get(ThreadLocalRandom.current().nextInt(validModes.size()));
    }

    private static String minigameModeDisplayName(String mode) {
        if (mode == null) return "Minigame";
        switch (mode.toUpperCase(Locale.ROOT)) {
            case "TDM": return "Team Deathmatch";
            case "FFA": return "Free For All";
            case "SUMO": return "Sumo";
            case "SPLEEF": return "Spleef";
            case "OITC": return "One In The Chamber";
            case "BLOCKPARTY": return "Block Party";
            case "REDROVER": return "Red Rover";
            default: return "Minigame";
        }
    }

    private GameEvent createMinigameEvent(String selectedMode, String selectedMap) {
        if (selectedMode == null || selectedMap == null) return null;
        switch (selectedMode.toUpperCase(Locale.ROOT)) {
            case "TDM": return new TDMEvent(plugin, this, selectedMap);
            case "FFA": return new FFAEvent(plugin, this, selectedMap);
            case "SUMO": return new SumoEvent(plugin, this, selectedMap);
            case "SPLEEF": return new SpleefEvent(plugin, this, selectedMap);
            case "OITC":
                return new OITCEvent(plugin, this, selectedMap,
                        plugin.getConfig().getInt("events.oitc.target_kills", 20));
            case "BLOCKPARTY": return new BlockPartyEvent(plugin, this, selectedMap);
            case "REDROVER": return new RedRoverEvent(plugin, this, selectedMap);
            default: return null;
        }
    }

    private void startAutoScheduler() {
        if (autoScheduleTask != null) {
            autoScheduleTask.cancel();
            autoScheduleTask = null;
        }
        nextAutoScheduleEpochMs = 0L;
        nextScheduledMinigameMode = null;
        if (!autoScheduleEnabled) return;

        final long periodTicks = autoScheduleInterval * 1200L;
        nextAutoScheduleEpochMs = System.currentTimeMillis() + periodTicks * 50L;
        pickNextScheduledMinigame();
        autoScheduleTask = new BukkitRunnable() {
            @Override
            public void run() {
                nextAutoScheduleEpochMs = System.currentTimeMillis() + periodTicks * 50L;
                hostRandomEvent();
            }
        }.runTaskTimer(plugin, periodTicks, periodTicks);
    }

    public void hostRandomEvent() {
        if (currentEvent != null || isRunning) return;

        String selectedMode = nextScheduledMinigameMode;
        if (selectedMode == null || getMaps(selectedMode).isEmpty()) {
            selectedMode = pickRandomValidMode();
        }

        if (selectedMode == null) {
            plugin.getLogger().warning("[EventManager] Auto-schedule could not host event: no maps configured.");
            return;
        }

        List<String> maps = getMaps(selectedMode);
        String selectedMap = maps.get(ThreadLocalRandom.current().nextInt(maps.size()));
        GameEvent event = createMinigameEvent(selectedMode, selectedMap);

        if (event != null) {
            String key = "events." + selectedMode.toLowerCase();
            event.setMinPlayers(plugin.getConfig().getInt(key + ".min_players", 3));
            event.setMaxPlayers(plugin.getConfig().getInt(key + ".max_players", 50));
            hostEvent(event);
            pickNextScheduledMinigame();
        }
    }

    public void startEvent(GameEvent event) {
        hostEvent(event);
        startEvent();
    }

    public void hostEvent(GameEvent event) {
        if (currentEvent != null) endEvent("Overridden");
        this.currentEvent = event;
        this.isRunning = false;
        this.players.clear();
        cancelIdleTask();

        // Auto-cancel after 3 minutes if nobody has joined
        idleCancelTask = new BukkitRunnable() {
            @Override public void run() {
                if (!isRunning && players.isEmpty() && currentEvent != null) {
                    endEvent("No players joined in time.");
                }
            }
        }.runTaskLater(plugin, 20L * 180);

        if (System.currentTimeMillis() - lastBroadcast < 1000) return;
        lastBroadcast = System.currentTimeMillis();

        broadcastMinigameJoinCall(
                "&7Need &f" + event.getMinPlayers() + "+ &7to start &8| &7Must be at &fspawn &7— &6&ljoin below!",
                true
        );
    }

    public void startEvent() {
        if (currentEvent == null || isRunning) return;
        if (plugin.getQueueManager() != null) {
            plugin.getQueueManager().resetQueue();
        }
        cancelIdleTask();
        this.isRunning = true;
        announceMinigameStarting();
        plugin.getLogger().info("[EventManager] Starting event " + currentEvent.getName() + " on map " + currentEvent.getMapName());
        currentEvent.onStart();

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!isRunning || currentEvent == null) {
                    this.cancel();
                    return;
                }
                try {
                    currentEvent.tick();
                } catch (Exception e) {
                    plugin.getLogger().severe("[EventManager] Event tick failed for " + currentEvent.getName() + ": " + e.getMessage());
                    e.printStackTrace();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void cancelIdleTask() {
        if (idleCancelTask != null) {
            idleCancelTask.cancel();
            idleCancelTask = null;
        }
    }

    public void endEvent(String reason) {
        cancelIdleTask();
        if (currentEvent == null) return;
        GameEvent endingEvent = currentEvent;
        String name = endingEvent.getName();
        String endingMap = endingEvent.getMapName();

        try { endingEvent.onStop(); } catch (Exception ignored) {}
        this.currentEvent = null;
        this.isRunning = false;

        cleanupArenaGround(endingEvent, endingMap);

        suppressLobbyLeaveBroadcast = true;
        try {
            for (UUID uuid : new HashSet<>(players)) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) leaveEvent(p);
            }
        } finally {
            suppressLobbyLeaveBroadcast = false;
        }
        for (UUID uuid : new HashSet<>(spectators)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) stopSpectating(p);
        }

        players.clear();
        spectators.clear();
        stopScheduler();

        if (isMinigameCancellationReason(reason)) {
            announceMinigameCancelled(name, reason);
            return;
        }

        BroadcastUtil.inline("&e" + name + " &7has ended. &8(" + reason + "&8)");
    }

    /** Server-wide countdown tick — e.g. {@code STARTS IN 1 MINUTE}. */
    public void announceMinigameCountdown(int secondsLeft) {
        if (isCountdownJoinReminder(secondsLeft)) {
            String timeLabel = formatCountdownTimeReadable(secondsLeft);
            broadcastMinigameJoinCall(
                    "&e&lSTARTS IN &f&l" + timeLabel.toUpperCase(Locale.ROOT) + " &8(&6click to join&8)",
                    false
            );
            nudgeNonLobbyJoinActionBar("&6&lMINIGAME &8» &eStarting in &f" + timeLabel + " &8— &6/event join");
        } else {
            broadcastClickableJoinLine(
                    "&6&lMINIGAME &8» &e&lSTARTS IN " + formatCountdownTime(secondsLeft) + " &8(&6click&8)",
                    "&6&lClick to join\n&7Runs &f/event join&7.\n&8* &7Must be at &fspawn\n&8* &7Not in &fcombat"
            );
        }
        playMinigameCountdownSound(secondsLeft);
    }

    /** Server-wide when lobby countdown stops but the mini game stays open. */
    public void announceMinigameCountdownCancelled(String detail) {
        ApexTheme.line("&6&lMINIGAME &8| &cCountdown cancelled &8— &7" + detail);
    }

    /** Server-wide cancellation block when the lobby expires or is fully cancelled. */
    public void announceMinigameCancelled(String eventName, String detail) {
        ApexTheme.announce(
                "&6&lMINIGAME &8| &c&lCANCELLED",
                "&8| &7" + eventName,
                "&8| &c" + formatCancellationDetail(detail)
        );
    }

    /** Server-wide message when the match actually begins. */
    public void announceMinigameStarting() {
        if (currentEvent == null) return;
        ApexTheme.announce(
                "&a&lMINIGAME &8» &f" + currentEvent.getName() + " &a&lSTARTED",
                "&8| &7Good luck. Type &f/event leave &7to exit."
        );
    }

    /** Lobby-only chat for players already in the queue. */
    public void broadcastToLobby(String msg) {
        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.sendMessage(ChatUtil.color(msg));
        }
    }

    /** @deprecated Use {@link #broadcastToLobby(String)} — name was misleading (not server-wide). */
    public void broadcast(String msg) {
        broadcastToLobby(msg);
    }

    private static String formatCountdownTime(int seconds) {
        return "&f&l" + formatCountdownTimeReadable(seconds).toUpperCase();
    }

    private static String formatCountdownTimeReadable(int seconds) {
        if (seconds >= 60 && seconds % 60 == 0) {
            int minutes = seconds / 60;
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        return seconds + (seconds == 1 ? " second" : " seconds");
    }

    private static boolean isCountdownJoinReminder(int secondsLeft) {
        for (int mark : COUNTDOWN_JOIN_REMINDER_SECONDS) {
            if (secondsLeft == mark) return true;
        }
        return false;
    }

    /**
     * High-visibility join broadcast: clickable headline, reward info, clickable join line, alert sound.
     *
     * @param includeLobbyInJoinClick when false, players already in the lobby skip the extra join button
     */
    public void broadcastMinigameJoinCall(String footerLine, boolean includeLobbyInJoinClick) {
        if (currentEvent == null) return;

        GameEvent event = currentEvent;
        String mapName = event.getMapName() == null ? "Global" : event.getMapName();
        int current = players.size();
        int maxP = event.getMaxPlayers();

        List<String> rewardLines = formatHostRewardPreviewLines(event);

        Bukkit.broadcastMessage("");
        broadcastClickableJoinLine(
                "&6&lMINIGAME &8» &e&l" + event.getName() + " &8- &6&lJOIN EVENT",
                "&6&lClick to join " + event.getName() + "\n&7Runs &f/event join&7."
        );
        Bukkit.broadcastMessage(ChatUtil.color("  &8| &7Map &f" + mapName
                + " &8| &7Players &f" + current + "&7/&f" + maxP));
        Bukkit.broadcastMessage(ChatUtil.color("  &8| " + rewardLines.get(0)));
        for (int i = 1; i < rewardLines.size(); i++) {
            Bukkit.broadcastMessage(ChatUtil.color("  &8|   " + rewardLines.get(i)));
        }
        broadcastClickableJoinLine(
                footerLine,
                "&6&lClick to join\n&7Runs &f/event join&7.\n&8* &7Must be at &fspawn\n&8* &7Not in &fcombat"
        );

        TextComponent join = createMinigameJoinClickComponent();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!includeLobbyInJoinClick && players.contains(p.getUniqueId())) continue;
            p.spigot().sendMessage(join);
        }
        Bukkit.broadcastMessage("");

        playMinigameJoinAlertSound();

        if (includeLobbyInJoinClick) {
            nudgeNonLobbyJoinActionBar("&6&lMINIGAME &8» &e" + event.getName() + " &8| &6/event join");
        }
    }

    private void broadcastClickableJoinLine(String rawLine, String hoverRaw) {
        TextComponent line = new TextComponent("");
        ClickEvent click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event join");
        HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color(hoverRaw)).create());
        for (BaseComponent part : TextComponent.fromLegacyText(ChatUtil.color("  " + rawLine))) {
            part.setClickEvent(click);
            part.setHoverEvent(hover);
            line.addExtra(part);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(line);
        }
    }

    private TextComponent createMinigameJoinClickComponent() {
        TextComponent join = new TextComponent("");
        String joinLegacy = ChatUtil.color("  &8[&6&lJOIN NOW&8] &7Click here or type &6/event join");
        ClickEvent click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event join");
        HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color(
                        "&6&lJoin the mini game lobby\n"
                                + "&8* &7Must be at &fspawn\n"
                                + "&8* &7Not in &fcombat\n"
                                + "&8* &7Winners earn &6Event Keys &7+ &6MobCoins &7+ &6Clan Points"))
                        .create());
        for (BaseComponent part : TextComponent.fromLegacyText(joinLegacy)) {
            part.setClickEvent(click);
            part.setHoverEvent(hover);
            join.addExtra(part);
        }
        return join;
    }

    private void nudgeNonLobbyJoinActionBar(String rawAmpersandLine) {
        String colored = ChatUtil.color(rawAmpersandLine);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (players.contains(p.getUniqueId())) continue;
            TitleUtils.sendActionBar(p, colored);
        }
    }

    private void playMinigameJoinAlertSound() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.6f);
            p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.35f, 1.4f);
        }
    }

    private static String formatCancellationDetail(String reason) {
        if (reason == null) return "The mini game was cancelled.";
        if ("No players joined in time.".equals(reason)) {
            return "Not enough players joined — the mini game was cancelled.";
        }
        return reason;
    }

    private static boolean isMinigameCancellationReason(String reason) {
        return "No players joined in time.".equals(reason);
    }

    private void playMinigameCountdownSound(int secondsLeft) {
        Sound sound = secondsLeft <= 5 ? Sound.NOTE_PLING : Sound.NOTE_STICKS;
        float pitch = secondsLeft <= 5 ? 1.2f : 0.8f + (0.4f * Math.min(1f, secondsLeft / 60f));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, 0.6f, pitch);
        }
    }

    public void joinEvent(Player p) {
        if (currentEvent == null) { p.sendMessage(ChatUtil.color("&c&l! &7No mini game running.")); return; }
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isInTournament(p)) {
            p.sendMessage(ChatUtil.color("&c&l! &7You cannot join a mini game while in a tournament."));
            return;
        }
        if (players.contains(p.getUniqueId())) { p.sendMessage(ChatUtil.color("&c&l! &7Already joined.")); return; }
        if (isRunning) { p.sendMessage(ChatUtil.color("&c&l! &7Match in progress.")); return; }
        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            p.sendMessage(ChatUtil.color("&6&lMINIGAME &8| &cYou cannot join while in combat."));
            return;
        }
        if (!SpawnRegionUtil.isInSpawn(p)) {
            p.sendMessage(ChatUtil.color("&6&lMINIGAME &8| &cYou must be at spawn to join a mini game."));
            return;
        }

        if (players.isEmpty()) cancelIdleTask();
        savePreviousState(p);
        players.add(p.getUniqueId());

        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.setHealth(20);
        p.setFoodLevel(20);

        String map = currentEvent.getMapName();
        if (map != null) {
            String modeKey = "tdm";
            String name = currentEvent.getName().toLowerCase();

            if (name.contains("sumo")) modeKey = "sumo";
            else if (name.contains("free")) modeKey = "ffa";
            else if (name.contains("spleef")) modeKey = "spleef";
            else if (name.contains("party")) modeKey = "blockparty";
            else if (name.contains("chamber") || name.contains("oitc")) modeKey = "oitc";
            else if (name.contains("parkour")) modeKey = "parkour";
            else if (name.contains("rover")) modeKey = "redrover";

            Location lobby = getLocation(modeKey, map, "lobby");
            if (lobby == null) lobby = getLocation("lobby", "main", "spawn");
            if (lobby != null) p.teleport(lobby.clone().add(0, 1, 0));
        }

        p.sendMessage(ChatUtil.color("&6&lMINIGAME &8| &aYou joined the lobby!"));
        plugin.getQueueManager().onPlayerJoin(p);
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(p, QuestType.PARTICIPATE_EVENTS, 1);
        }
    }

    public void leaveEvent(Player p) {
        if (!players.contains(p.getUniqueId())) return;

        if (currentEvent != null && isRunning) currentEvent.onPlayerQuit(p);

        players.remove(p.getUniqueId());
        // If event ends while the player is on a death screen, restoring right now can be lost
        // on the actual respawn tick. Defer finalization by 1 tick and skip respawn auto-kit once.
        if (p.isDead()) {
            skipNextRespawnKit.add(p.getUniqueId());
            p.spigot().respawn();
            Bukkit.getScheduler().runTaskLater(plugin, () -> finalizeLeaveEvent(p), 1L);
            return;
        }

        finalizeLeaveEvent(p);
    }

    private void finalizeLeaveEvent(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        restorePlayer(p);

        // Guarantee we never restore a SPECTATOR gamemode back to the world
        if (p.getGameMode() == GameMode.SPECTATOR) {
            p.setGameMode(GameMode.SURVIVAL);
        }

        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setFireTicks(0);

        Location spawn = getSpawn();
        if (spawn != null) p.teleport(spawn);
        else p.teleport(p.getWorld().getSpawnLocation());

        givePendingEventKeys(p);
        plugin.getQueueManager().onPlayerLeave(p);
    }


    public void startSpectating(Player p, Player target) {
        if (currentEvent == null || !isRunning) { p.sendMessage(ChatUtil.color("&c&l! &7No match active.")); return; }
        if (isPlayerInEvent(p)) { p.sendMessage(ChatUtil.color("&c&l! &7You are playing!")); return; }

        // Only allow spectating from spawn so players cannot use spectate to bypass world restrictions.
        Location spawn = getSpawn();
        if (spawn != null) {
            double dist = p.getLocation().distanceSquared(spawn);
            if (dist > 2500) { // 50 block radius
                p.sendMessage(ChatUtil.color("&c&l! &7You must be at spawn to spectate."));
                return;
            }
        }

        savePreviousState(p);
        spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(target.getLocation());
        p.sendMessage(ChatUtil.color("&6&lSPECTATE &8| &7Watching &f" + target.getName()
                + " &8| &7Type &f/event spectate leave &7to exit."));

        // Repeating actionbar reminder every 5 seconds.
        new BukkitRunnable() {
            @Override public void run() {
                if (!spectators.contains(p.getUniqueId()) || !p.isOnline()) { cancel(); return; }
                ActionBar.send(p, "&7Spectating &f" + target.getName() + " &8| &f/event spectate leave &7to exit");
            }
        }.runTaskTimer(plugin, 0L, 100L);
    }

    public void stopSpectating(Player p) {
        if (!spectators.contains(p.getUniqueId())) return;
        spectators.remove(p.getUniqueId());
        restorePlayer(p);
        Location spawn = getSpawn();
        if (spawn != null) p.teleport(spawn);
        p.sendMessage(ChatUtil.color("&6&lSPECTATE &8| &7Stopped watching."));
    }

    public void sendEventMessage(Player p, GameEvent e) {
        if (e != null) p.sendMessage(ChatUtil.color("&6&lMINIGAME &8| &7Current mini game: &e" + e.getName()));
    }

    private void savePreviousState(Player p) {
        // Guard: never overwrite a snapshot that hasn't been restored yet.
        // If the player somehow re-joins without leaving (e.g. rapid reconnect), keep the original snapshot.
        if (previousInventory.containsKey(p.getUniqueId())) return;

        previousGamemodes.put(p.getUniqueId(), p.getGameMode());

        // Deep-clone every slot so lobby inventory.clear() cannot corrupt the snapshot.
        ItemStack[] raw = p.getInventory().getContents();
        ItemStack[] cloned = new ItemStack[raw.length];
        for (int i = 0; i < raw.length; i++) cloned[i] = raw[i] != null ? raw[i].clone() : null;
        previousInventory.put(p.getUniqueId(), cloned);

        ItemStack[] rawArmor = p.getInventory().getArmorContents();
        ItemStack[] clonedArmor = new ItemStack[rawArmor.length];
        for (int i = 0; i < rawArmor.length; i++) clonedArmor[i] = rawArmor[i] != null ? rawArmor[i].clone() : null;
        previousArmor.put(p.getUniqueId(), clonedArmor);
    }

    public void stopScheduler() { if (plugin.getQueueManager() != null) plugin.getQueueManager().resetQueue(); }

    public void setGlobalSpawn(Location loc) {
        File spawnFile = new File(plugin.getDataFolder(), "spawn.yml");
        YamlConfiguration c = YamlConfiguration.loadConfiguration(spawnFile);
        c.set("spawn.world", loc.getWorld().getName());
        c.set("spawn.x", loc.getX());
        c.set("spawn.y", loc.getY());
        c.set("spawn.z", loc.getZ());
        c.set("spawn.yaw", loc.getYaw());
        c.set("spawn.pitch", loc.getPitch());
        try { c.save(spawnFile); } catch (IOException e) { e.printStackTrace(); }
    }

    public Location getSpawn() {
        File spawnFile = new File(plugin.getDataFolder(), "spawn.yml");
        if (spawnFile.exists()) {
            YamlConfiguration c = YamlConfiguration.loadConfiguration(spawnFile);
            if (c.contains("spawn.world")) {
                return new Location(Bukkit.getWorld(c.getString("spawn.world")),
                        c.getDouble("spawn.x"), c.getDouble("spawn.y"), c.getDouble("spawn.z"),
                        (float) c.getDouble("spawn.yaw"), (float) c.getDouble("spawn.pitch"));
            }
        }
        return (Bukkit.getWorld("world") != null) ? Bukkit.getWorld("world").getSpawnLocation() : null;
    }

    public void restorePlayer(Player p) {
        // Clear any active potion effects gained during the event (e.g. Strength from FFA/TDM kit)
        for (PotionEffect effect : p.getActivePotionEffects()) {
            p.removePotionEffect(effect.getType());
        }
        if (previousGamemodes.containsKey(p.getUniqueId())) p.setGameMode(previousGamemodes.remove(p.getUniqueId()));
        if (previousInventory.containsKey(p.getUniqueId())) {
            ItemStack[] saved = previousInventory.remove(p.getUniqueId());
            // Deep-clone on restore so the stored array cannot be mutated by future inventoryops
            ItemStack[] restore = new ItemStack[saved.length];
            for (int i = 0; i < saved.length; i++) restore[i] = saved[i] != null ? saved[i].clone() : null;
            p.getInventory().setContents(restore);
        }
        if (previousArmor.containsKey(p.getUniqueId())) {
            ItemStack[] savedArmor = previousArmor.remove(p.getUniqueId());
            ItemStack[] restoreArmor = new ItemStack[savedArmor.length];
            for (int i = 0; i < savedArmor.length; i++) restoreArmor[i] = savedArmor[i] != null ? savedArmor[i].clone() : null;
            p.getInventory().setArmorContents(restoreArmor);
        }
        p.updateInventory();
    }

    public void setLocation(String mode, String mapName, String type, Location loc) {
        String path = "locations." + mode.toLowerCase() + "." + mapName.toLowerCase() + "." + type.toLowerCase();
        eventConfig.set(path + ".world", loc.getWorld().getName());
        eventConfig.set(path + ".x", loc.getX());
        eventConfig.set(path + ".y", loc.getY());
        eventConfig.set(path + ".z", loc.getZ());
        eventConfig.set(path + ".yaw", loc.getYaw());
        eventConfig.set(path + ".pitch", loc.getPitch());
        save();
    }

    public Location getLocation(String mode, String mapName, String type) {
        String path = "locations." + mode.toLowerCase() + "." + mapName.toLowerCase() + "." + type.toLowerCase();
        if (!eventConfig.contains(path)) return null;
        String w = eventConfig.getString(path + ".world");
        if (w == null || Bukkit.getWorld(w) == null) return null;
        return new Location(Bukkit.getWorld(w),
                eventConfig.getDouble(path + ".x"), eventConfig.getDouble(path + ".y"), eventConfig.getDouble(path + ".z"),
                (float) eventConfig.getDouble(path + ".yaw"), (float) eventConfig.getDouble(path + ".pitch"));
    }

    public void removeMap(String mode, String mapName) {
        String path = "locations." + mode.toLowerCase() + "." + mapName.toLowerCase();
        eventConfig.set(path, null);
        save();
        loadLocations();
    }

    public void removeLocation(String mode, String mapName, String type) {
        String path = "locations." + mode.toLowerCase() + "." + mapName.toLowerCase() + "." + type.toLowerCase();
        eventConfig.set(path, null);
        save();
        loadLocations();
    }

    public List<String> getMaps(String mode) {
        List<String> maps = new ArrayList<>();
        if (eventConfig.contains("locations." + mode.toLowerCase())) {
            ConfigurationSection sec = eventConfig.getConfigurationSection("locations." + mode.toLowerCase());
            maps.addAll(sec.getKeys(false));
        }
        return maps;
    }

    /**
     * Gives the winner an Events Crate Key via CrateManager.
     * Falls back to a Nether Star if the crate system is unavailable.
     */
    public MinigameWinReward giveToken(Player p, int amount) {
        if (amount <= 0 || p == null) return MinigameWinReward.NONE;
        plugin.getStatsManager().addStat(p.getUniqueId(), "tokens", amount);

        double clanPointsApplied = 0;
        if (plugin.getClanManager() != null) {
            double clanPts = plugin.getConfig().getDouble("clan-points.minigame-win", DEFAULT_MINIGAME_WIN_CLAN_POINTS);
            if (clanPts > 0) {
                clanPointsApplied = plugin.getClanManager().awardClanPoints(p, clanPts, true, false, "minigame-win");
            }
        }

        int mobCoinsApplied = grantWinMobCoins(p, amount);

        if (players.contains(p.getUniqueId())) {
            pendingEventKeys.merge(p.getUniqueId(), amount, Integer::sum);
            return new MinigameWinReward(clanPointsApplied, mobCoinsApplied);
        }

        giveEventKeysNow(p, amount);
        return new MinigameWinReward(clanPointsApplied, mobCoinsApplied);
    }

    private boolean isTeamMinigame(GameEvent event) {
        return event instanceof TDMEvent || event instanceof RedRoverEvent;
    }

    private String formatHostRewardPreviewLine(GameEvent event) {
        int keys = 1;
        double clanPts = plugin.getConfig().getDouble("clan-points.minigame-win", DEFAULT_MINIGAME_WIN_CLAN_POINTS);
        int mobCoins = plugin.getConfig().getInt("events.settings.win-mobcoins", DEFAULT_WIN_MOBCOINS) * keys;
        String core = formatWinRewardLine(keys, clanPts, mobCoins);
        String label = isTeamMinigame(event) ? "&7Each winner &8» " : "&7Winner reward &8» ";
        return "&8| " + label + core.replace("&7Reward: ", "");
    }

    private List<String> formatHostRewardPreviewLines(GameEvent event) {
        int keys = 1;
        double clanPts = plugin.getConfig().getDouble("clan-points.minigame-win", DEFAULT_MINIGAME_WIN_CLAN_POINTS);
        int mobCoins = plugin.getConfig().getInt("events.settings.win-mobcoins", DEFAULT_WIN_MOBCOINS) * keys;

        List<String> lines = new ArrayList<>();
        lines.add(isTeamMinigame(event) ? "&7Each winner:" : "&7Rewards:");
        if (keys > 0) {
            lines.add("&8* &6×" + keys + (keys == 1 ? " Event Key" : " Event Keys"));
        }
        if (mobCoins > 0) {
            lines.add("&8* &6" + mobCoins + (mobCoins == 1 ? " MobCoin" : " MobCoins"));
        }
        if (clanPts > 0) {
            lines.add("&8* &6" + ClanManager.formatClanPoints(clanPts) + " Clan Points");
        }
        return lines;
    }

    private int grantWinMobCoins(Player player, int keyAmount) {
        int base = plugin.getConfig().getInt("events.settings.win-mobcoins", DEFAULT_WIN_MOBCOINS);
        int payout = base * Math.max(1, keyAmount);
        if (payout <= 0 || plugin.getMobCoinManager() == null) return 0;

        int before = plugin.getPlayerDataManager().getMobCoins(player.getUniqueId());
        plugin.getMobCoinManager().addMobCoins(player, payout);
        int after = plugin.getPlayerDataManager().getMobCoins(player.getUniqueId());
        return Math.max(0, after - before);
    }

    /** Formats {@code ×N Event Key(s) + mobcoins + clan points} for win broadcasts. */
    public String formatWinRewardLine(int keys, MinigameWinReward reward, String... extraParts) {
        return formatWinRewardLine(keys,
                reward != null ? reward.clanPoints : 0,
                reward != null ? reward.mobCoins : 0,
                extraParts);
    }

    public String formatWinRewardLine(int keys, double clanPointsApplied, int mobCoinsApplied, String... extraParts) {
        StringBuilder sb = new StringBuilder("&7Reward: ");
        boolean first = true;
        for (String part : extraParts) {
            if (part == null || part.isEmpty()) continue;
            if (!first) sb.append(" &8+ ");
            sb.append(part);
            first = false;
        }
        if (keys > 0) {
            if (!first) sb.append(" &8+ ");
            sb.append("&6×").append(keys).append(keys == 1 ? " Event Key" : " Event Keys");
            first = false;
        }
        if (mobCoinsApplied > 0) {
            if (!first) sb.append(" &8+ ");
            sb.append("&6").append(mobCoinsApplied).append(mobCoinsApplied == 1 ? " MobCoin" : " MobCoins");
            first = false;
        }
        if (clanPointsApplied > 0) {
            if (!first) sb.append(" &8+ ");
            sb.append("&6").append(ClanManager.formatClanPoints(clanPointsApplied)).append(" Clan Points");
        }
        return sb.toString();
    }

    public String formatPerPlayerWinRewardLine(int keys, MinigameWinReward rewardPerPlayer) {
        return formatWinRewardLine(keys, rewardPerPlayer).replace("&7Reward:", "&7Each winner:");
    }

    /** Server-wide win announcement for solo minigame winners. */
    public void announceMinigameWinner(String headline, String detailLine, int keys, MinigameWinReward reward, String... extraRewardParts) {
        List<String> body = new ArrayList<>();
        if (detailLine != null && !detailLine.isEmpty()) body.add(detailLine);
        body.add(formatWinRewardLine(keys, reward, extraRewardParts));
        BroadcastUtil.spaced(headline, body.toArray(new String[0]));
    }

    /** Server-wide win announcement for team minigames (TDM, Red Rover, etc.). */
    /** One roster line per winner: {@code &6Clan &fIGN} or {@code &fIGN} when not in a clan. */
    public List<String> formatMinigameWinnerRoster(Collection<UUID> winnerIds) {
        List<String> lines = new ArrayList<>();
        if (winnerIds == null) return lines;
        for (UUID uuid : winnerIds) {
            Player online = Bukkit.getPlayer(uuid);
            String name = online != null ? online.getName() : null;
            if (name == null) {
                try {
                    name = Bukkit.getOfflinePlayer(uuid).getName();
                } catch (Exception ignored) {
                    name = null;
                }
            }
            if (name == null) name = "?";
            Clan clan = plugin.getClanManager() != null ? plugin.getClanManager().getClanByPlayer(uuid) : null;
            if (clan != null) {
                lines.add("&6" + clan.getName() + " &f" + name);
            } else {
                lines.add("&f" + name);
            }
        }
        return lines;
    }

    public boolean isSuppressingLobbyLeaveBroadcast() {
        return suppressLobbyLeaveBroadcast;
    }

    /**
     * Loads {@code L1}..{@code Lmax} arena spawn locations for a mode/map (missing nodes skipped).
     */
    public List<Location> loadArenaSpawns(String mode, String mapName, int maxPoints) {
        List<Location> spawns = new ArrayList<>();
        if (mode == null || mapName == null || maxPoints < 1) return spawns;
        for (int i = 1; i <= maxPoints; i++) {
            Location loc = getLocation(mode, mapName, "L" + i);
            if (loc != null) spawns.add(loc);
        }
        return spawns;
    }

    public int getOitcMaxSpawnPoints() {
        int max = plugin.getConfig().getInt("events.oitc.max-spawn-points", 12);
        return Math.max(2, Math.min(32, max));
    }

    public static String[] buildOitcSpawnPointNames(int maxPoints) {
        String[] names = new String[maxPoints + 2];
        for (int i = 0; i < maxPoints; i++) {
            names[i] = "L" + (i + 1);
        }
        names[maxPoints] = "lobby";
        names[maxPoints + 1] = "spectator";
        return names;
    }

    private void cleanupArenaGround(GameEvent event, String mapName) {
        if (event == null || mapName == null) return;
        String modeKey = resolveLocationModeKey(event);
        if (modeKey == null) return;

        Location center = getLocation(modeKey, mapName, "lobby");
        if (center == null) {
            int maxL = "oitc".equals(modeKey)
                    ? getOitcMaxSpawnPoints()
                    : 4;
            List<Location> spawns = loadArenaSpawns(modeKey, mapName, maxL);
            if (!spawns.isEmpty()) center = spawns.get(0);
        }
        if (center == null) {
            center = getLocation(modeKey, mapName, "team1");
        }
        if (center != null) {
            GroundItemCleanupUtil.clearGroundItems(center, 96.0);
        }
    }

    private String resolveLocationModeKey(GameEvent event) {
        if (event == null) return null;
        String name = event.getName().toLowerCase(Locale.ROOT);
        if (name.contains("team") || name.contains("deathmatch")) return "tdm";
        if (name.contains("free")) return "ffa";
        if (name.contains("sumo")) return "sumo";
        if (name.contains("spleef")) return "spleef";
        if (name.contains("party")) return "blockparty";
        if (name.contains("chamber") || name.contains("oitc")) return "oitc";
        if (name.contains("parkour")) return "parkour";
        if (name.contains("rover")) return "redrover";
        return null;
    }

    public void announceTeamMinigameWin(String headline, String detailLine, int keysPerPlayer, MinigameWinReward rewardPerPlayer, String... extraBodyLines) {
        List<String> body = new ArrayList<>();
        if (detailLine != null && !detailLine.isEmpty()) body.add(detailLine);
        body.add(formatPerPlayerWinRewardLine(keysPerPlayer, rewardPerPlayer));
        for (String line : extraBodyLines) {
            if (line != null && !line.isEmpty()) body.add(line);
        }
        BroadcastUtil.spaced(headline, body.toArray(new String[0]));
    }

    /** Queue event keys for an offline player; delivered when they next log in. */
    public void queuePendingKeys(UUID uuid, int amount) {
        if (amount <= 0) return;
        pendingEventKeys.merge(uuid, amount, Integer::sum);
    }

    public void givePendingEventKeys(Player p) {
        Integer amount = pendingEventKeys.remove(p.getUniqueId());
        if (amount == null || amount <= 0) return;
        giveEventKeysNow(p, amount);
    }

    private void giveEventKeysNow(Player p, int amount) {
        if (plugin.getCrateManager() != null && plugin.getCrateManager().getCrate("event") != null) {
            plugin.getCrateManager().giveKey(p, "event", amount);
        } else {
            plugin.getLogger().warning("[EventManager] Missing event crate; using fallback token reward for " + p.getName());
            ItemStack token = new ItemStack(Material.NETHER_STAR, amount);
            ItemMeta meta = token.getItemMeta();
            meta.setDisplayName(ChatUtil.color("&6&lEvent Crate Key &8(Fallback)"));
            token.setItemMeta(meta);
            p.getInventory().addItem(token);
            p.sendMessage(ChatUtil.color("&6&lEVENT &8» &eReceived x" + amount + " Event Crate Key fallback."));
        }
        EventBonusLoot.rollMinigameWinBonus(plugin, p);
    }

    public void loadLocations() {
        if (!file.exists()) { try { file.createNewFile(); } catch (IOException ignored) {} }
        eventConfig = YamlConfiguration.loadConfiguration(file);
    }

    private void save() { try { eventConfig.save(file); } catch (IOException e) { e.printStackTrace(); } }
    public void broadcastJoinMessage() {
        if (currentEvent != null) {
            broadcastMinigameJoinCall(
                    "&7Must be at &fspawn &7— &6&ljoin below!",
                    true
            );
        }
    }
    public boolean isEventRunning() { return isRunning; }
    public GameEvent getCurrentEvent() { return currentEvent; }
    public Set<UUID> getPlayers() { return players; }
    public boolean isPlayerInEvent(Player p) { return players.contains(p.getUniqueId()); }
    public boolean isSpectating(Player p) { return spectators.contains(p.getUniqueId()); }
    public boolean consumeSkipNextRespawnKit(UUID uuid) { return skipNextRespawnKit.remove(uuid); }

    public void markSkipNextRespawnKit(UUID uuid) { skipNextRespawnKit.add(uuid); }
}