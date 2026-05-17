package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.*;
import gg.theapex.core.listeners.EventListener;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.SpawnRegionUtil;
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

    private void startAutoScheduler() {
        if (autoScheduleTask != null) {
            autoScheduleTask.cancel();
            autoScheduleTask = null;
        }
        nextAutoScheduleEpochMs = 0L;
        if (!autoScheduleEnabled) return;

        final long periodTicks = autoScheduleInterval * 1200L;
        nextAutoScheduleEpochMs = System.currentTimeMillis() + periodTicks * 50L;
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

        String[] allModes = {"TDM", "FFA", "SUMO", "SPLEEF", "OITC", "BLOCKPARTY", "PARKOUR", "REDROVER"};
        List<String> validModes = new ArrayList<>();

        for (String m : allModes) {
            if (!getMaps(m).isEmpty()) {
                validModes.add(m);
            }
        }

        if (validModes.isEmpty()) {
            plugin.getLogger().warning("[EventManager] Auto-schedule could not host event: no maps configured.");
            return;
        }

        String selectedMode = validModes.get(ThreadLocalRandom.current().nextInt(validModes.size()));
        List<String> maps = getMaps(selectedMode);
        String selectedMap = maps.get(ThreadLocalRandom.current().nextInt(maps.size()));

        GameEvent event = null;
        if (selectedMode.equals("TDM")) event = new TDMEvent(plugin, this, selectedMap);
        else if (selectedMode.equals("FFA")) event = new FFAEvent(plugin, this, selectedMap);
        else if (selectedMode.equals("SUMO")) event = new SumoEvent(plugin, this, selectedMap);
        else if (selectedMode.equals("SPLEEF")) event = new SpleefEvent(plugin, this, selectedMap);
        else if (selectedMode.equals("OITC")) event = new OITCEvent(plugin, this, selectedMap, plugin.getConfig().getInt("events.oitc.target_kills", 20));
        else if (selectedMode.equals("BLOCKPARTY")) event = new BlockPartyEvent(plugin, this, selectedMap);
        else if (selectedMode.equals("PARKOUR")) event = new ParkourEvent(plugin, this, selectedMap);
        else if (selectedMode.equals("REDROVER")) event = new RedRoverEvent(plugin, this, selectedMap);

        if (event != null) {
            String key = "events." + selectedMode.toLowerCase();
            event.setMinPlayers(plugin.getConfig().getInt(key + ".min_players", 2));
            event.setMaxPlayers(plugin.getConfig().getInt(key + ".max_players", 50));
            hostEvent(event);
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

        String mapName = event.getMapName() == null ? "Global" : event.getMapName();
        int minP = event.getMinPlayers();
        int maxP = event.getMaxPlayers();
        BroadcastUtil.frame(
                "&6&lMINIGAME &8| &e&l" + event.getName(),
                "&7Map &8> &f" + mapName + " &8| &7Roster &8> &f" + minP + "&8/&f" + maxP + " &7players to start",
                "&aStand at spawn, then run &f/event join &ato enter the lobby."
        );

        TextComponent join = new TextComponent("");
        String joinLegacy = ChatUtil.color("  &8[ &6&lCLICK HERE TO JOIN &8] &7| &f/event join");
        for (BaseComponent part : TextComponent.fromLegacyText(joinLegacy)) {
            join.addExtra(part);
        }
        join.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event join"));
        join.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color("&7Join the mini game lobby\n&8* &7Must be at &fspawn\n&8* &7Not in &fcombat")).create()));

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(join);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 2f, 2f);
        }
    }

    public void startEvent() {
        if (currentEvent == null || isRunning) return;
        cancelIdleTask();
        this.isRunning = true;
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
        String name = currentEvent.getName();

        try { currentEvent.onStop(); } catch (Exception ignored) {}
        this.currentEvent = null;
        this.isRunning = false;

        for (UUID uuid : new HashSet<>(players)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) leaveEvent(p);
        }
        for (UUID uuid : new HashSet<>(spectators)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) stopSpectating(p);
        }

        players.clear();
        spectators.clear();
        stopScheduler();

        BroadcastUtil.inline("&e" + name + " &7has ended. &8(" + reason + "&8)");
    }

    public void joinEvent(Player p) {
        if (currentEvent == null) { p.sendMessage(ChatUtil.color("&c&l! &7No mini game running.")); return; }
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
        restorePlayer(p);

        // Guarantee we never restore a SPECTATOR gamemode back to the world
        if (p.getGameMode() == GameMode.SPECTATOR) {
            p.setGameMode(GameMode.SURVIVAL);
        }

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
    public void giveToken(Player p, int amount) {
        if (amount <= 0) return;
        plugin.getStatsManager().addStat(p.getUniqueId(), "tokens", amount);

        if (players.contains(p.getUniqueId())) {
            pendingEventKeys.merge(p.getUniqueId(), amount, Integer::sum);
            return;
        }

        giveEventKeysNow(p, amount);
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
    }

    public void loadLocations() {
        if (!file.exists()) { try { file.createNewFile(); } catch (IOException ignored) {} }
        eventConfig = YamlConfiguration.loadConfiguration(file);
    }

    private void save() { try { eventConfig.save(file); } catch (IOException e) { e.printStackTrace(); } }
    public void broadcast(String msg) { for (UUID uuid : players) { Player p = Bukkit.getPlayer(uuid); if (p != null) p.sendMessage(ChatUtil.color(msg)); } }
    public void broadcastJoinMessage() { if (currentEvent != null) hostEvent(currentEvent); }
    public boolean isEventRunning() { return isRunning; }
    public GameEvent getCurrentEvent() { return currentEvent; }
    public Set<UUID> getPlayers() { return players; }
    public boolean isPlayerInEvent(Player p) { return players.contains(p.getUniqueId()); }
    public boolean isSpectating(Player p) { return spectators.contains(p.getUniqueId()); }
    public boolean consumeSkipNextRespawnKit(UUID uuid) { return skipNextRespawnKit.remove(uuid); }
}