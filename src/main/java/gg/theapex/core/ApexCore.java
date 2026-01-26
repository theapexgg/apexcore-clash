package gg.theapex.core;

import gg.theapex.core.classes.*;
import gg.theapex.core.commands.*;
import gg.theapex.core.envoy.*;
import gg.theapex.core.events.*;
import gg.theapex.core.gui.*;
import gg.theapex.core.hooks.*;
import gg.theapex.core.listeners.*;
import gg.theapex.core.lottery.*;
import gg.theapex.core.managers.*;
import gg.theapex.core.menus.*;
import gg.theapex.core.tasks.*;
import gg.theapex.core.tournament.*;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import java.io.File;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ApexCore extends JavaPlugin {

    private static ApexCore instance;

    // Cache for instant last-location spawn
    // OPTIMIZATION: Use Generics for type safety
    private final ConcurrentHashMap<UUID, Location> cachedLastLocs = new ConcurrentHashMap<>();

    // Vault economy provider
    private Economy vaultEconomy;

    // --- Core Managers ---
    private PlayerDataManager playerDataManager;
    private SpawnManager spawnManager;
    private EconomyManager economyManager;
    private KitManager kitManager;
    private VaultManager vaultManager;
    private WarpManager warpManager;

    // --- Gameplay Managers ---
    private ClanManager clanManager;
    private CombatManager combatManager;
    private ShopManager shopManager;
    private AuctionManager auctionManager;
    private TradeManager tradeManager;
    private FishingManager fishingManager;
    private CoinflipManager coinflipManager;
    private RPSManager rpsManager;
    private NameMCManager nameMCManager;
    private InventoryManager inventoryManager;
    private AdminInventoryListener adminInventoryListener;
    private ParkourManager parkourManager;
    private CrateManager crateManager;
    private EnchantManager enchantManager;
    private OutpostManager outpostManager;
    private CombatWebManager combatWebManager;
    private CooldownManager cooldownManager;
    private ApexPassManager apexPassManager;
    private HeadMerchantManager headMerchantManager;
    private ItemManager itemManager;
    private VoteManager voteManager;
    private RepairManager repairManager;
    private SupplySignalManager supplySignalManager;
    private BountyManager bountyManager;
    private ShowcaseManager showcaseManager;
    private BardManager bardManager;
    private BalanceTopManager balanceTopManager;
    private DTBManager dtbManager;
    private GrindingMobManager grindingMobManager;
    private ChatFilterManager chatFilterManager;
    private ChatTagManager chatTagManager;
    private DuelManager duelManager;
    private FilterManager filterManager;
    private ApexEnvoy envoyManager;
    private TournamentManager tournamentManager; // Tournament System

    // --- Events & Visuals ---
    private TargetEventManager targetEventManager;
    private EventManager eventManager;
    private KothManager kothManager;
    private LeaderboardManager leaderboardManager;
    private ChatGameManager chatGameManager;
    private QuestManager questManager;
    private LotteryManager lotteryManager;
    private RetentionManager retentionManager;
    private StarMerchantManager starMerchantManager;

    // --- GUIs ---
    private WarpGUI warpGUI;
    private LeaderboardGUI leaderboardGUI;
    private RetentionGUI retentionGUI;

    // --- Listeners (Stored if access needed) ---
    private SpawnListener spawnListener;

    // --- State ---
    public Location gorlockSpawn;
    private BukkitTask nightVisionTask;
    private File warpsFile;
    private FileConfiguration warpsConfig;

    @Override
    public void onEnable() {
        instance = this;
        printStartupBanner();

        // 1. Dependency Checks
        if (!setupDependencies()) return;

        // 2. PlaceholderAPI Hook
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new gg.theapex.core.papi.ApexExpansion(this).register();
        }

        // 3. Initialize Managers
        initializeManagers();

        // 4. Configs & Data Loading
        saveDefaultConfig();
        loadWarpsConfig();
        loadLastLocsConfig();
        loadGorlockConfig();

        // 5. Schedules & Tasks
        scheduleGorlockEvents();
        startRecurringTasks();
        startAsyncDataSaveTask();

        // 6. Registration
        registerListeners();
        registerCommands();

        log("&aApexCore v" + getDescription().getVersion() + " initialized! Tournament System Ready!");
        log("&aEconomy: &f" + getEconomy().getName());

        // AUTO-START GRINDING MOBS (using your provided coords)
        if (grindingMobManager != null) {
            // 1. Ensure this matches your actual world name (check /worlds or server.properties)
            // Common names: "world", "Arena", "KitPvP"
            World world = Bukkit.getWorld("world_the_end");

            if (world != null) {
                // Updated "silvermite_spawn" coordinates
                Location min = new Location(world, -1031.0, 50.0, -1031.0);
                Location max = new Location(world, -967.0, 51.0, -969.0);
                grindingMobManager.startGrinding(min, max);
                log("&aGrinding Mobs: &fStarted in .");
            } else {
                log("&cGrinding Mobs: &4World not found! Check world name in ApexCore onEnable.");
            }
        }
    }

    @Override
    public void onDisable() {
        log("&c[Shutdown] Initiating ApexCore graceful shutdown...");

        if (clanManager != null) {
            log("&e[Shutdown] Saving Clan Data...");
            clanManager.saveAll();
        }

        // 1. Cancel Tasks First
        Bukkit.getScheduler().cancelTasks(this);

        // ✅ ADD THIS BLOCK: Proper Mob Cleanup
        if (grindingMobManager != null) {
            grindingMobManager.stopGrinding();
        }

        // 2. Shutdown Active Mechanics
        if (tradeManager != null) tradeManager.cancelAll();
        if (chatGameManager != null) chatGameManager.shutdown();
        if (kothManager != null) kothManager.shutdown();
        if (dtbManager != null && dtbManager.isActive()) dtbManager.forceStop();
        if (combatManager != null) combatManager.shutdown();
        if (nightVisionTask != null) nightVisionTask.cancel();

        // Coinflips
        if (coinflipManager != null) {
            coinflipManager.disable();
        }

        if (fishingManager != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                fishingManager.resetStreak(p);
            }
            fishingManager.captchaImmune.clear();
            fishingManager.fishStreak.clear();
            fishingManager.activeCaptchas.clear();
        }

        // 5. Cache Persist
        saveLastLocsConfig();

        // 3. Save Player Data (Synchronous for safety on shutdown)
        saveAllPlayerData();

        // 4. Save World/System Data
        if (outpostManager != null) outpostManager.saveOutposts();
        if (combatWebManager != null) combatWebManager.cleanup();
        if (warpManager != null) saveWarpsConfig();

        log("&cApexCore v" + getDescription().getVersion() + " disabled cleanly.");
    }

    // =========================================================================
    // INITIALIZATION
    // =========================================================================

    private boolean setupDependencies() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            log("&c[Critical] Vault not found! Disabling...");
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }

        if (!setupVaultEconomy()) {
            log("&c[Critical] Vault found but no Economy provider! Disabling...");
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }
        return true;
    }

    private void initializeManagers() {
        // Core
        this.playerDataManager = new PlayerDataManager(this);
        this.spawnListener = new SpawnListener(this);
        this.spawnManager = new SpawnManager(this);
        this.economyManager = new EconomyManager(this);
        this.kitManager = new KitManager(this);
        this.vaultManager = new VaultManager(this);
        this.warpManager = new WarpManager(this);

        // Gameplay
        this.tradeManager = new TradeManager(this);
        this.clanManager = new ClanManager(this);
        this.bardManager = new BardManager(this);
        this.coinflipManager = new CoinflipManager(this);
        this.rpsManager = new RPSManager(this);
        this.questManager = new QuestManager(this);
        this.bountyManager = new BountyManager(this);
        this.nameMCManager = new NameMCManager(this);
        this.filterManager = new FilterManager(this);
        this.inventoryManager = new InventoryManager();
        this.chatTagManager = new ChatTagManager(this);
        this.duelManager = new DuelManager(this);
        this.chatFilterManager = new ChatFilterManager(this);
        this.chatGameManager = new ChatGameManager(this);
        this.combatManager = new CombatManager(this);
        this.shopManager = new ShopManager(this);
        this.auctionManager = new AuctionManager(this);
        this.parkourManager = new ParkourManager(this);
        this.enchantManager = new EnchantManager(this);
        this.crateManager = new CrateManager(this);
        this.supplySignalManager = new SupplySignalManager(this);
        this.outpostManager = new OutpostManager(this);
        this.cooldownManager = new CooldownManager(this);
        this.fishingManager = new FishingManager(this);
        this.combatWebManager = new CombatWebManager(this);
        this.apexPassManager = new ApexPassManager(this);
        this.itemManager = new ItemManager(this);
        this.headMerchantManager = new HeadMerchantManager(this);
        this.voteManager = new VoteManager(this);
        this.envoyManager = new ApexEnvoy(this);
        this.repairManager = new RepairManager(this);
        this.showcaseManager = new ShowcaseManager(this);
        this.balanceTopManager = new BalanceTopManager(this);
        this.dtbManager = new DTBManager(this);
        this.grindingMobManager = new GrindingMobManager(this);
        this.tournamentManager = new TournamentManager(this); // Added TournamentManager
        this.starMerchantManager = new StarMerchantManager(this);

        // Events
        this.targetEventManager = new TargetEventManager(this);
        this.eventManager = new EventManager(this, targetEventManager);
        this.kothManager = new KothManager(this);
        this.lotteryManager = getConfig().getBoolean("lottery.enabled", true) ? new LotteryManager(this) : null;

        // Visuals/GUIs
        this.leaderboardManager = new LeaderboardManager(this);
        this.retentionManager = new RetentionManager(this);
        this.leaderboardGUI = new LeaderboardGUI(this);
        this.retentionGUI = new RetentionGUI(this);
        this.warpGUI = new WarpGUI(this);

        // Register Events internally
        eventManager.registerEvent(fishingManager.getFishingContest());
        eventManager.registerEvent(new KothEvent(this, getConfig().getInt("events.koth.duration", 5) * 60));
        eventManager.registerEvent(new DTBEvent(this));
    }

    private void startRecurringTasks() {
        // Run Fishing Contest every 2 hours
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!getFishingContest().isActive()) {
                    getFishingContest().start();
                }
            }
        }.runTaskTimer(this, 72000L, 144000L);

        new AutoBroadcastManager(this);
        new BoardTask(this).runTaskTimer(this, 0L, 40L);
        new EnchantTask(this).runTaskTimer(this, 20L, 60L);

        // ✅ NEW: Check portals every 10 ticks (0.5 seconds)
        new RegionPortalTask(this).runTaskTimer(this, 20L, 10L);
    }


    private void startAsyncDataSaveTask() {
        // Run every hour (20 * 60 * 60 ticks)
        long interval = 20L * 60 * 60;

        new BukkitRunnable() {
            @Override
            public void run() {
                // 1. SYNC: Collect data references
                List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());

                // 2. SYNC: Snapshot inventory contents to memory
                for (Player p : online) {
                    playerDataManager.saveInventoryToData(p);
                }

                // 3. ASYNC: Write to disk (IO Heavy)
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        for (Player p : online) {
                            playerDataManager.createBackup(p);
                        }
                        playerDataManager.cleanOldBackups();
                    }
                }.runTaskAsynchronously(ApexCore.this);

            }
        }.runTaskTimer(this, interval, interval);
    }

    // =========================================================================
    // REGISTRATION
    // =========================================================================

    private void registerListeners() {
        registerEvents(
                spawnListener,
                new JoinListener(this),
                new TradeListener(this),
                new DuelGUIListener(this),
                new ChatListener(this),
                new TagsGUIListener(this),
                new DuelListener(this),
                new KillListener(this),
                new VaultListener(this),
                new SupplyChestListener(this),
                new RespawnListener(this),
                new CoinflipGUI(this),
                new VotifierListener(this),
                new ShopListener(this),
                new ClanListener(this),
                new AuctionListener(this),
                new LeaderboardListener(this),
                new DonorFlightListener(this),
                new FishingListener(this),
                new FishingCaptchaListener(this),
                new FishMerchantProtectionListener(this),
                new QuestListener(this),
                new MerchantListener(headMerchantManager),
                this.adminInventoryListener = new AdminInventoryListener(this),
                new BountyListener(this),
                new CombatWebListener(this),
                new SupplySignalListener(this),
                new PlayerItemFilterListener(this),
                new NightVisionListener(this),
                new TournamentListener(this), // ADDED: Tournament Logic
                asListener(parkourManager),
                asListener(targetEventManager),
                asListener(combatManager),
                asListener(kitManager),
                itemManager,
                envoyManager,
                asListener(warpManager),
                warpGUI,
                new QuestGUI(this),
                new CombatMechanicsListener(this),
                new EnchantListListener(),
                new AnvilListener(this),
                new EnchantListener(this),
                new CombatEnchantListener(this),
                new BardListener(this),
                new CooldownListener(this),
                new GUIListener(this),
                new ApexPassMenu(this),
                new BlockListener(this),
                grindingMobManager,
                new CrateOpenGUI()
        );
    }

    private void registerCommands() {
        cmd("trade", new TradeCommand(this));
        cmd("help", new GuideCommand(this));
        cmd("stats", new StatsCommand(this));
        cmd("ndt", new NdtCommand(this));
        cmd("pv", new VaultCommand(this));
        cmd("spawn", new SpawnCommand(this));
        cmd("setspawn", new SetSpawnCommand(this));
        cmd("shop", new ShopCommand(this));
        cmd("tags", new TagsCommand(this));
        cmd("ah", new AuctionCommand(this));
        cmd("coinflip", new CoinflipCommand(this));
        cmd("rps", new RPSCommand(this));
        cmd("quests", new QuestCommand(this));
        cmd("namemc", new NameMCCommand(this));
        cmd("headmerchant", new HeadMerchantCommand(this));
        cmd("invsee", new InventoryAdminCommand(this));
        cmd("endersee", new InventoryAdminCommand(this));

        if (getCommand("envoy") != null) getCommand("envoy").setExecutor(envoyManager);
        if (getCommand("apexenvoy") != null) getCommand("apexenvoy").setExecutor(envoyManager);

        cmd("chat", new ChatFilterCommand(this));
        cmd("clan", new ClanCommand(this));
        cmd("duel", new DuelCommand(this));
        cmd("koth", new KothCommand(this));
        cmd("itemfilter", new FilterCommand(this));
        cmd("daily", new RetentionCommand(this));
        cmd("playtime", new RetentionCommand(this));
        cmd("rewards", new RetentionCommand(this));
        cmd("event", new EventCommand(this));
        cmd("giveitem", new GiveItemCommand(this));
        cmd("forcetarget", new ForceTargetCommand(this));
        cmd("crate", new CrateCommand(this));
        cmd("ct", new CombatTagCommand(this));
        cmd("combattag", new CombatTagCommand(this));
        cmd("setoutpost", new OutpostCommand(this));
        cmd("outpost", new OutpostCommand(this));
        cmd("bounty", new BountyCommand(this));
        cmd("warp", new WarpCommand(this));
        cmd("setwarp", new SetWarpCommand(this));
        cmd("vote", new VoteCommand(this));
        cmd("kit", new KitCommand(this));
        cmd("kits", new KitCommand(this));
        cmd("starmerchant", new StarMerchantCommand(this));
        cmd("duelclaim", new DuelClaimCommand(this));
        cmd("nightvision", new NightVisionCommand(this));
        cmd("fishingcontest", new FishingContestCommand(this));
        cmd("lottery", new LotteryCommand(this));
        cmd("fix", new FixCommand(this));
        cmd("parkour", parkourManager);
        cmd("enchants", new EnchantListCommand(this));
        cmd("ce", new EnchantAdminCommand(this));
        cmd("sellfish", new FishCommand(this));
        cmd("apexpass", new ApexPassCommand(this));
        cmd("giveflare", new SupplySignalCommand(this));
        cmd("keyall", new KeyAllCommand(crateManager));
        cmd("baltop", new BalanceTopCommand(this, getBalanceTopManager()));
        cmd("gorlock", new GorlockCommand(this));
        cmd("tournament", new TournamentCommand(this)); // ADDED: Tournament Command
    }

    // =========================================================================
    // PERSISTENCE & HELPERS
    // =========================================================================

    private void saveAllPlayerData() {
        if (playerDataManager != null && !Bukkit.getOnlinePlayers().isEmpty()) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                try {
                    UUID uuid = p.getUniqueId();
                    Location currentLoc = p.getLocation();
                    if (currentLoc.getWorld() != null && !currentLoc.getBlock().getType().isSolid()) {
                        cacheLastLoc(uuid, currentLoc);
                        playerDataManager.setLastLocation(uuid, currentLoc);
                    }
                    playerDataManager.saveInventoryToData(p);
                } catch (Exception e) {
                    getLogger().warning("Failed player save " + p.getName() + ": " + e.getMessage());
                }
            }
            playerDataManager.saveAll();
            log("&c[Shutdown] Saved " + Bukkit.getOnlinePlayers().size() + " players.");
        }
    }

    private void loadLastLocsConfig() {
        File file = new File(getDataFolder(), "lastlocs.yml");
        if (!file.exists()) return;

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        for (String key : cfg.getKeys(false)) {
            String raw = cfg.getString(key);
            if (raw == null) continue;
            String[] data = raw.split(":");
            if (data.length != 7) continue;

            World w = Bukkit.getWorld(data[1]);
            if (w == null) continue;

            try {
                cachedLastLocs.put(UUID.fromString(key),
                        new Location(w,
                                Double.parseDouble(data[2]),
                                Double.parseDouble(data[3]),
                                Double.parseDouble(data[4]),
                                Float.parseFloat(data[5]),
                                Float.parseFloat(data[6]))
                );
            } catch (Exception ignored) {}
        }
        log("&aLoaded " + cachedLastLocs.size() + " cached last locations.");
    }

    private void saveLastLocsConfig() {
        File file = new File(getDataFolder(), "lastlocs.yml");
        YamlConfiguration cfg = new YamlConfiguration();

        for (Map.Entry<UUID, Location> entry : cachedLastLocs.entrySet()) {
            Location loc = entry.getValue();
            if (loc == null || loc.getWorld() == null) continue;

            String value = loc.getWorld().getName() + ":" + loc.getX() + ":" + loc.getY() + ":" + loc.getZ() + ":" + loc.getYaw() + ":" + loc.getPitch();
            cfg.set(entry.getKey().toString(), value);
        }

        try {
            cfg.save(file);
        } catch (Exception e) {
            getLogger().severe("Failed to save lastlocs.yml: " + e.getMessage());
        }
    }

    private void loadGorlockConfig() {
        String worldName = getConfig().getString("gorlock.spawn.world", "world");
        double x = getConfig().getDouble("gorlock.spawn.x", -1772);
        double y = getConfig().getDouble("gorlock.spawn.y", 37);
        double z = getConfig().getDouble("gorlock.spawn.z", 377);

        World world = Bukkit.getWorld(worldName);
        if (world != null) {
            gorlockSpawn = new Location(world, x, y, z);
            log("&a[GORLOCK] Spawn loaded: " + worldName + " " + (int) x + ", " + (int) y + ", " + (int) z);
        } else {
            log("&c[GORLOCK] World '" + worldName + "' not found!");
        }
    }

    private void scheduleGorlockEvents() {
        if (gorlockSpawn == null) return;
        new BukkitRunnable() {
            @Override
            public void run() {
                if (getDtbManager().isActive()) return;

                List<String> times = getConfig().getStringList("gorlock.times");
                LocalTime now = LocalTime.now();

                for (String timeStr : times) {
                    try {
                        LocalTime scheduled = LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));
                        if (now.getHour() == scheduled.getHour() && now.getMinute() == scheduled.getMinute()) {
                            if (getEventManager().getEvent("Boss") != null) {
                                getEventManager().startEvent("Boss");
                            } else {
                                getDtbManager().startDTB(gorlockSpawn, "Gorlock");
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }
        }.runTaskTimer(this, 100L, 1200L);
    }

    private void loadWarpsConfig() {
        warpsFile = new File(getDataFolder(), "warps.yml");
        if (!warpsFile.exists()) {
            warpsFile.getParentFile().mkdirs();
            saveResource("warps.yml", false);
        }
        warpsConfig = YamlConfiguration.loadConfiguration(warpsFile);
    }

    public void saveWarpsConfig() {
        if (warpsConfig != null && warpsFile != null) {
            try { warpsConfig.save(warpsFile); } catch (Exception ignored) {}
        }
    }

    private void cmd(String name, org.bukkit.command.CommandExecutor executor) {
        PluginCommand c = getCommand(name);
        if (c != null) c.setExecutor(executor);
        else getLogger().warning("Command '/" + name + "' missing from plugin.yml");
    }

    private void registerEvents(Listener... listeners) {
        for (Listener l : listeners) {
            if (l != null) getServer().getPluginManager().registerEvents(l, this);
        }
    }

    private Listener asListener(Object obj) {
        return (obj instanceof Listener) ? (Listener) obj : null;
    }

    private boolean setupVaultEconomy() {
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) return false;
        vaultEconomy = rsp.getProvider();
        return vaultEconomy != null;
    }

    private void log(String message) {
        getServer().getConsoleSender().sendMessage(ChatColor.translateAlternateColorCodes('&', message));
    }

    private void printStartupBanner() {
        log("&e========================================");
        log("&6 THE APEX CORE &r- &aENABLED");
        log("&e Season 1: &fWinter Update");
        log("&e DTB Boss Events: &aREADY");
        log("&e========================================");
    }

    public long timeStringToTicks(String timeStr) {
        String[] parts = timeStr.split(":");
        if (parts.length != 2) return 0L;
        try {
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            int minutesFromMidnight = (hour * 60) + minute;
            long ticks = (minutesFromMidnight - 360) * 1000L / 60L;
            if (ticks < 0) ticks += 24000L;
            return ticks;
        } catch (NumberFormatException e) {
            getLogger().warning("Invalid time format: " + timeStr);
            return 0L;
        }
    }

    public long getTicksUntilTime(long targetTicks) {
        World world = Bukkit.getWorlds().get(0);
        if (world == null) return 0L;
        long currentTicks = world.getTime();
        long diff = targetTicks - currentTicks;
        if (diff < 0) diff += 24000L;
        return diff;
    }

    // =========================================================================
    // GETTERS
    // =========================================================================

    public static ApexCore getInstance() { return instance; }
    public ConcurrentHashMap<UUID, Location> getCachedLastLocs() { return cachedLastLocs; }
    public void cacheLastLoc(UUID uuid, Location loc) { cachedLastLocs.put(uuid, loc); }
    public Economy getEconomy() { return vaultEconomy; }

    // Core
    public PlayerDataManager getPlayerDataManager() { return playerDataManager; }
    public SpawnManager getSpawnManager() { return spawnManager; }
    public SpawnListener getSpawnListener() { return spawnListener; }
    public EconomyManager getEconomyManager() { return economyManager; }
    public KitManager getKitManager() { return kitManager; }
    public VaultManager getVaultManager() { return vaultManager; }
    public WarpManager getWarpManager() { return warpManager; }
    public FileConfiguration getWarpsConfig() { if (warpsConfig == null) loadWarpsConfig(); return warpsConfig; }

    // Gameplay
    public TradeManager getTradeManager() { return tradeManager; }
    public ClanManager getClanManager() { return clanManager; }
    public CombatManager getCombatManager() { return combatManager; }
    public ShopManager getShopManager() { return shopManager; }
    public AuctionManager getAuctionManager() { return auctionManager; }
    public FishingManager getFishingManager() { return fishingManager; }
    public FishingContest getFishingContest() { return fishingManager.getFishingContest(); }
    public CoinflipManager getCoinflipManager() { return coinflipManager; }
    public RPSManager getRPSManager() { return rpsManager; }
    public NameMCManager getNameMCManager() { return nameMCManager; }
    public InventoryManager getInventoryManager() { return inventoryManager; }
    public AdminInventoryListener getAdminInventoryListener() { return adminInventoryListener; }
    public ParkourManager getParkourManager() { return parkourManager; }
    public CrateManager getCrateManager() { return crateManager; }
    public EnchantManager getEnchantManager() { return enchantManager; }
    public OutpostManager getOutpostManager() { return outpostManager; }
    public CombatWebManager getCombatWebManager() { return combatWebManager; }
    public CooldownManager getCooldownManager() { return cooldownManager; }
    public ApexPassManager getApexPassManager() { return apexPassManager; }
    public HeadMerchantManager getHeadMerchantManager() { return headMerchantManager; }
    public ItemManager getItemManager() { return itemManager; }
    public VoteManager getVoteManager() { return voteManager; }
    public RepairManager getRepairManager() { return repairManager; }
    public SupplySignalManager getSupplySignalManager() { return supplySignalManager; }
    public BountyManager getBountyManager() { return bountyManager; }
    public ShowcaseManager getShowcaseManager() { return showcaseManager; }
    public BardManager getBardManager() { return bardManager; }
    public BalanceTopManager getBalanceTopManager() { return balanceTopManager; }
    public DTBManager getDtbManager() { return dtbManager; }
    public GrindingMobManager getGrindingMobManager() { return grindingMobManager; }
    public ChatFilterManager getChatFilterManager() { return chatFilterManager; }
    public ChatTagManager getChatTagManager() { return chatTagManager; }
    public DuelManager getDuelManager() { return duelManager; }
    public FilterManager getFilterManager() { return filterManager; }
    public ApexEnvoy getEnvoyManager() { return envoyManager; }
    public TournamentManager getTournamentManager() { return tournamentManager; } // ADDED

    // Events & Visuals
    public TargetEventManager getTargetEventManager() { return targetEventManager; }
    public EventManager getEventManager() { return eventManager; }
    public KothManager getKothManager() { return kothManager; }
    public LeaderboardManager getLeaderboardManager() { return leaderboardManager; }
    public ChatGameManager getChatGameManager() { return chatGameManager; }
    public QuestManager getQuestManager() { return questManager; }
    public LotteryManager getLotteryManager() { return lotteryManager; }
    public RetentionManager getRetentionManager() { return retentionManager; }
    public StarMerchantManager getStarMerchantManager() { return starMerchantManager; }

    // GUIs
    public WarpGUI getWarpGUI() { return warpGUI; }
    public LeaderboardGUI getLeaderboardGUI() { return leaderboardGUI; }
    public RetentionGUI getRetentionGUI() { return retentionGUI; }
}
