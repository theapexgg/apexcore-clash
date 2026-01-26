package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public class OutpostManager {

    private final ApexCore plugin;
    private static OutpostManager instance;
    private final Map<String, Outpost> outposts = new HashMap<>();

    // --- PREFIX ---
    public static final String PREFIX = ChatColor.translateAlternateColorCodes('&', "&6&lOUTPOST &8» &7");

    // --- TIMERS ---
    private long nextDropTime = 0;
    private final long ARSENAL_INTERVAL = 81500L; // 10 Minutes (in ticks)

    private long nextMintTime = 0;
    private final long MINT_INTERVAL = 54000L; // 1 Hour (in ticks)

    private long nextForgeTime = 0;
    private final long FORGE_INTERVAL = 54000L; // 1 Hour (in ticks)

    private BukkitRunnable dripPointsTask;
    private static final long DRIP_POINTS_INTERVAL_TICKS = 1200L; // 60s

    private final Map<String, Long> outpostLocks = new HashMap<>();

    public OutpostManager(ApexCore plugin) {
        this.plugin = plugin;
        instance = this;
        loadOutposts();
        startTickTask();
        startArsenalTask();
        startDripPointsTask();
        startMintTask();
        startforgeTask();
    }

    public static OutpostManager getInstance() {
        return instance;
    }

    // ==========================================
    //              TAB LIST & INFO
    // ==========================================

    public String getStatus(String outpostId) {
        Outpost outpost = outposts.get(outpostId.toLowerCase());
        if (outpost == null) return "&cOffline";

        if (isContested(outpost)) {
            return "&eContested";
        }

        if (outpost.getController() != null) {
            Clan owner = plugin.getClanManager().getClanById(outpost.getController());
            return (owner != null) ? "&aOnline" : "&cOffline";
        }

        return "&cOffline";
    }

    public String getOutpostLine(String id) {
        Outpost op = getOutpost(id);
        if (op == null) return "&cOffline";
        String status = getStatus(id);
        if (status.equals("&aOnline") && op.getController() != null) {
            Clan c = plugin.getClanManager().getClanById(op.getController());
            if (c != null) status = "&a" + c.getName();
        }
        return "&e" + op.getDisplayName() + " &7- " + status;
    }

    private boolean isContested(Outpost outpost) {
        if (outpost.getController() != null && outpost.getCapTimer() < outpost.getMaxCapTime()) return true;
        if (outpost.getController() == null && outpost.getCapTimer() > 0) return true;
        return outpost.getCapper() != null;
    }

    // ==========================================
    //          MINT SUPPLY TASK
    // ==========================================

    private void startMintTask() {
        this.nextMintTime = System.currentTimeMillis() + (MINT_INTERVAL * 50);

        new BukkitRunnable() {
            @Override
            public void run() {
                triggerMintDeposit();
                nextMintTime = System.currentTimeMillis() + (MINT_INTERVAL * 50);
            }
        }.runTaskTimer(plugin, MINT_INTERVAL, MINT_INTERVAL);
    }

    public boolean triggerMintDeposit() {
        Outpost mint = outposts.get("mint");
        if (mint == null || mint.getController() == null) return false;

        Clan owner = plugin.getClanManager().getClanById(mint.getController());
        if (owner == null) return false;

        int amount = ThreadLocalRandom.current().nextInt(401, 951);

        owner.deposit(amount);
        plugin.getClanManager().saveClan(owner);

        for (Player p : owner.getOnlineMembers()) {
            p.sendMessage("");
            p.sendMessage(PREFIX + ChatColor.GREEN + ChatColor.BOLD.toString() + "MONEY REWARDS SECURED");
            p.sendMessage(PREFIX + ChatColor.GREEN + "$" + amount + ChatColor.GRAY + " deposited to " + ChatColor.GOLD + "Clan Bank" + ChatColor.GRAY + "!");
            p.sendMessage("");
            p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
        }
        return true;
    }

    // FORGE TASK
    private void startforgeTask() {
        this.nextForgeTime = System.currentTimeMillis() + (FORGE_INTERVAL * 50);

        new BukkitRunnable() {
            @Override
            public void run() {
                triggerForgeDrop();
                nextForgeTime = System.currentTimeMillis() + (FORGE_INTERVAL * 50);
            }
        }.runTaskTimer(plugin, FORGE_INTERVAL, FORGE_INTERVAL);
    }

    public boolean triggerForgeDrop() {
        Outpost forge = outposts.get("forge");
        if (forge == null || forge.getController() == null) return false;

        Clan owner = plugin.getClanManager().getClanById(forge.getController());
        if (owner == null) return false;

        List<ItemStack> loot = generateForgeDrop();
        depositToVault(owner, loot);

        for (Player p : owner.getOnlineMembers()) {
            p.sendMessage("");
            p.sendMessage(PREFIX + ChatColor.GREEN + ChatColor.BOLD + "CRATE KEYS SECURED");
            p.sendMessage(PREFIX + ChatColor.GRAY + "Loot from " + ChatColor.YELLOW + ChatColor.BOLD +  "The Forge" + ChatColor.GRAY + " sent to " + ChatColor.GOLD + "Clan Vault" + ChatColor.GRAY + "!");
            p.sendMessage("");
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        }
        return true;
    }


    // ==========================================
    //         ARSENAL SUPPLY TASK
    // ==========================================

    private void startArsenalTask() {
        this.nextDropTime = System.currentTimeMillis() + (ARSENAL_INTERVAL * 50);

        new BukkitRunnable() {
            @Override
            public void run() {
                triggerSupplyDrop();
                nextDropTime = System.currentTimeMillis() + (ARSENAL_INTERVAL * 50);
            }
        }.runTaskTimer(plugin, ARSENAL_INTERVAL, ARSENAL_INTERVAL);
    }

    // ==========================================
    //         DRIP SUPPLY TASK
    // ==========================================

    private void startDripPointsTask() {
        if (dripPointsTask != null) dripPointsTask.cancel();

        dripPointsTask = new BukkitRunnable() {
            @Override
            public void run() {
                Outpost drip = outposts.get("drip");
                if (drip == null) return;

                UUID controller = drip.getController();
                if (controller == null) return;

                Clan owner = plugin.getClanManager().getClanById(controller);
                if (owner == null) return;

                int base = 1;

                // +25% if they control shrine (4 -> 5 using integer cast)
                //Outpost shrine = outposts.get("shrine");
                //boolean shrineBonus = shrine != null && controller.equals(shrine.getController());
                int points = base;

                plugin.getClanManager().addCompetitivePoints(owner, points, true);
                plugin.getClanManager().saveClan(owner);
            }
        };

        dripPointsTask.runTaskTimer(plugin, DRIP_POINTS_INTERVAL_TICKS, DRIP_POINTS_INTERVAL_TICKS);
    }



    public String getTimeUntilDrop() {
        long diff = nextDropTime - System.currentTimeMillis();
        if (diff <= 0) return "Imminent";
        long min = TimeUnit.MILLISECONDS.toMinutes(diff);
        long sec = TimeUnit.MILLISECONDS.toSeconds(diff) % 60;
        return String.format("%dm %ds", min, sec);
    }

    public boolean triggerSupplyDrop() {
        Outpost arsenal = outposts.get("arsenal");
        if (arsenal == null || arsenal.getController() == null) return false;

        Clan owner = plugin.getClanManager().getClanById(arsenal.getController());
        if (owner == null) return false;

        List<ItemStack> loot = generateSupplyDrop();
        depositToVault(owner, loot);

        for (Player p : owner.getOnlineMembers()) {
            p.sendMessage("");
            p.sendMessage(PREFIX + ChatColor.GREEN + ChatColor.BOLD.toString() + "SUPPLY DROP SECURED");
            p.sendMessage(PREFIX + ChatColor.GRAY + "Loot from " + ChatColor.RED + "The Arsenal" + ChatColor.GRAY + " sent to " + ChatColor.GOLD + "Clan Vault" + ChatColor.GRAY + "!");
            p.sendMessage("");
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        }
        return true;
    }

    private ItemStack createEnchantedItem(Material mat, String name, Map<org.bukkit.enchantments.Enchantment, Integer> enchants) {
        ItemStack item = new ItemStack(mat, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        for (Map.Entry<org.bukkit.enchantments.Enchantment, Integer> entry : enchants.entrySet()) {
            meta.addEnchant(entry.getKey(), entry.getValue(), true);
        }
        item.setItemMeta(meta);
        return item;
    }


    private List<ItemStack> generateSupplyDrop() {
        List<ItemStack> items = new ArrayList<>();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        // --- GUARANTEED BASE LOOT ---
        // Essential for restocking teams after the fight
        items.add(createNamedItem(Material.DIAMOND, 1 + random.nextInt(16), 0, "&bDiamond"));

        // --- RANDOMIZED LOOT POOL ---
        int slots = 3 + random.nextInt(4); // 2 to 4 additional slots

        for (int i = 0; i < slots; i++) {
            int roll = random.nextInt(100);

            // 1. GOD APPLES (5%)
            if (roll < 5) {
                items.add(createNamedItem(Material.GOLDEN_APPLE, 1 + random.nextInt(2), 1, "&e&lEnchanted Golden Apple"));
            }
            // 2. HIGH TIER WEAPONS (15%) - Sharp 4 or Sharp 5
            else if (roll < 20) {
                boolean godRoll = random.nextInt(100) < 30; // 30% chance for Sharp 5 within this bracket
                Map<org.bukkit.enchantments.Enchantment, Integer> enchants = new HashMap<>();
                enchants.put(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, godRoll ? 5 : 4);
                enchants.put(org.bukkit.enchantments.Enchantment.DURABILITY, 3);

                items.add(createEnchantedItem(Material.DIAMOND_SWORD, godRoll ? "&c&lDiamond Sword" : "&c&lIDiamond Sword", enchants));
            }
            // 3. ARMOR SET PIECES (25%) - Prot 3, Unb 3
            else if (roll < 45) {
                Material[] pieces = {Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS};
                Material piece = pieces[random.nextInt(pieces.length)];

                Map<org.bukkit.enchantments.Enchantment, Integer> enchants = new HashMap<>();
                enchants.put(org.bukkit.enchantments.Enchantment.PROTECTION_ENVIRONMENTAL, 3);
                enchants.put(org.bukkit.enchantments.Enchantment.DURABILITY, 3);

                String name = "&f&lReinforced " + piece.toString().replace("DIAMOND_", "").replace("_", " ");
                items.add(createEnchantedItem(piece, name, enchants));
            }
            // 4. RARES & UTILITY (Remaining 55%)
            else if (roll < 50) {
                items.add(plugin.getItemManager().getSupplySignal());
            }
            else if (roll < 53) {
                items.add(plugin.getItemManager().getSupplySignal());
            }
            else if (roll < 60) {
                gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate("vote");
                if (crate != null) items.add(crate.getKeyItem().clone());
                else items.add(new ItemStack(Material.TRIPWIRE_HOOK));
            }
            else if (roll < 65) {
                gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate("kill");
                if (crate != null) items.add(crate.getKeyItem().clone());
            }
            else if (roll < 75) {
                items.add(plugin.getItemManager().getCombatWeb(1));
            }
            else {
                // Fallback: More webs or extra pearls
                items.add(plugin.getItemManager().getCombatWeb(1));
            }
        }

        return items;
    }

    private List<ItemStack> generateForgeDrop() {
        List<ItemStack> items = new ArrayList<>();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        // 1. BASE KEYS: 2-4 keys (Vote, Kill, Parkour ONLY)
        int keyAmount = 2 + random.nextInt(3); // 2, 3, or 4

        for (int i = 0; i < keyAmount; i++) {
            int roll = random.nextInt(100); // 0-99

            if (roll < 33) {
                // Vote Key (33%)
                gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate("vote");
                if (crate != null) items.add(crate.getKeyItem().clone());
            }
            else if (roll < 66) {
                // Kill Key (33%)
                gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate("kill");
                if (crate != null) items.add(crate.getKeyItem().clone());
            }
            else {
                // Parkour Key (34%)
                gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate("parkour");
                if (crate != null) items.add(crate.getKeyItem().clone());
            }
        }

        // 2. LUCKY ROLL: Legendary Key (1.25% chance)
        // Independent roll - can happen alongside Winter key
        if (random.nextDouble() < 0.0125) { // 1.25%
            gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate("event");
            if (crate != null) {
                items.add(crate.getKeyItem().clone());
                // Optional: Broadcast rare drop?
            }
        }

        // 3. LUCKY ROLL: Winter Key (0.7% chance)
        // Independent roll
        if (random.nextDouble() < 0.007) { // 0.7%
            gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate("winter");
            if (crate != null) {
                items.add(crate.getKeyItem().clone());
            }
        }

        return items;
    }


    private ItemStack createNamedItem(Material mat, int amount, int data, String name) {
        ItemStack item = new ItemStack(mat, amount, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createNamedPotion(Potion pot, int amount, String name) {
        ItemStack item = pot.toItemStack(amount);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private void depositToVault(Clan clan, List<ItemStack> items) {
        List<ItemStack> leftovers = clan.depositItems(items);
        if (!leftovers.isEmpty()) {
            for (ItemStack item : leftovers) clan.addPendingReward(item);
            clan.broadcast(PREFIX + "&c&lALERT: &7Clan Vault full! &e" + leftovers.size() + " Items &7moved to pending storage.");
            clan.broadcast(PREFIX + "&7Type &6/clan claimrewards &7to retrieve them.");
        }
        plugin.getClanManager().saveClan(clan);
    }

    // ==========================================
    //           CORE CAPTURE LOGIC
    // ==========================================

    private void startTickTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Outpost outpost : outposts.values()) {
                    tickOutpost(outpost);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L); // Run every 1 second (20 ticks)
    }

// [OutpostManager.java] - Updated tickOutpost method
// [OutpostManager.java] - Fixed tickOutpost logic

    private void tickOutpost(Outpost outpost) {
        // 0. LOCK CHECK
        if (outpostLocks.containsKey(outpost.getId())) {
            if (System.currentTimeMillis() < outpostLocks.get(outpost.getId())) {
                return; // Locked
            } else {
                outpostLocks.remove(outpost.getId()); // Expired
            }
        }

        // 1. First, find ALL players in the region
        List<Player> cappersInRegion = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isInRegion(p, outpost.getRegionName())) {
                cappersInRegion.add(p);
            }
        }

        boolean isContested = !cappersInRegion.isEmpty();

        // 2. Logic if NO ONE is in the region
        if (!isContested) {
            if (outpost.getController() != null) {
                // Owned -> Regenerate
                if (outpost.getCapTimer() < outpost.getMaxCapTime()) {
                    outpost.incrementCap();
                } else {
                    outpost.setCapTimer(outpost.getMaxCapTime());
                }
            } else {
                // Neutral -> Decay
                if (outpost.getCapTimer() > 0) {
                    outpost.decrementCap();
                    if (outpost.getCapTimer() <= 0) {
                        outpost.setCapper(null);
                        outpost.setCapTimer(0);
                    }
                }
            }
            return;
        }

        // 3. PLAYERS are in region - Calculate conflict
        int friendlyStrength = 0;
        int enemyStrength = 0;
        UUID controllerId = outpost.getController();

        for (Player p : cappersInRegion) {
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            if (clan == null) continue;

            if (controllerId != null) {
                // OWNED
                if (clan.getId().equals(controllerId)) {
                    friendlyStrength++;
                    TitleUtils.sendActionBar(p, ChatColor.GREEN + "Securing Outpost");
                } else {
                    enemyStrength++;
                    TitleUtils.sendActionBar(p, ChatColor.RED + "Neutralizing Outpost");
                }
            } else {
                // NEUTRAL
                if (outpost.getCapper() == null) {
                    outpost.setCapper(clan.getId());
                }

                if (clan.getId().equals(outpost.getCapper())) {
                    friendlyStrength++;
                    TitleUtils.sendActionBar(p, ChatColor.GREEN + "Capturing Outpost");
                } else {
                    enemyStrength++;
                    TitleUtils.sendActionBar(p, ChatColor.RED + "Contesting Outpost");
                }
            }
        }

        // 4. Apply Logic
        if (controllerId != null) {
            // OWNED LOGIC
            if (enemyStrength > friendlyStrength) {
                outpost.decrementCap();
                playTickSound(cappersInRegion, Sound.CLICK);

                // Check if neutralized
                if (outpost.getCapTimer() <= 0) {
                    neutralizeOutpost(outpost);
                }

            } else if (friendlyStrength > enemyStrength) {
                if (outpost.getCapTimer() < outpost.getMaxCapTime()) {
                    outpost.incrementCap();
                } else {
                    // QUEST HOOK
                    if (ThreadLocalRandom.current().nextInt(20) == 0) {
                        for (Player p : cappersInRegion) {
                            Clan c = plugin.getClanManager().getClanByPlayer(p);
                            if (c != null && c.getId().equals(controllerId)) {
                                plugin.getQuestManager().addProgress(p, gg.theapex.core.quests.QuestType.CLAN_DOMINANCE, 1);
                            }
                        }
                    }
                }
            }
        } else {
            // NEUTRAL LOGIC
            if (friendlyStrength > enemyStrength) {
                outpost.incrementCap();
                playTickSound(cappersInRegion, Sound.CLICK);

                // CAPTURE EVENT
                if (outpost.getCapTimer() >= outpost.getMaxCapTime()) {
                    // FIX: Use handleCapture instead of captureOutpost
                    Clan winner = plugin.getClanManager().getClanById(outpost.getCapper());
                    if (winner != null) {
                        Player capper = getAnyPlayerInRegion(outpost, winner);
                        handleCapture(outpost, winner, capper);

                        // LOCK LOGIC
                        long timeToDrop = this.nextDropTime - System.currentTimeMillis();
                        if (timeToDrop > 600000) {
                            outpostLocks.put(outpost.getId(), System.currentTimeMillis() + 420000L);
                            Bukkit.broadcastMessage(PREFIX + "Outpost is locked for 15 minutes!");
                        }
                    }
                }
            } else if (enemyStrength > friendlyStrength) {
                outpost.decrementCap();
            }
        }
    }



    private void playTickSound(List<Player> players, Sound sound) {
        for (Player p : players) {
            p.playSound(p.getLocation(), sound, 0.5f, 1.5f);
        }
    }

    private void checkCapCompletion(Outpost outpost) {
        // CASE 1: Captured (Timer hits Max)
        if (outpost.getCapTimer() >= outpost.getMaxCapTime()) {
            if (outpost.getController() == null && outpost.getCapper() != null) {
                // Neutral -> Captured
                Clan winner = plugin.getClanManager().getClanById(outpost.getCapper());
                Player capper = getAnyPlayerInRegion(outpost, winner);
                if (winner != null) {
                    handleCapture(outpost, winner, capper);
                }
            }
        }
        // CASE 2: Neutralized (Timer hits 0)
        else if (outpost.getCapTimer() <= 0) {
            if (outpost.getController() != null) {
                // Owned -> Neutral
                neutralizeOutpost(outpost);
            }
        }
    }

    private Player getAnyPlayerInRegion(Outpost outpost, Clan clan) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isInRegion(p, outpost.getRegionName())) {
                if (clan == null) return p;
                Clan c = plugin.getClanManager().getClanByPlayer(p);
                if (c != null && c.getId().equals(clan.getId())) return p;
            }
        }
        return null;
    }

    private void neutralizeOutpost(Outpost outpost) {
        UUID oldOwnerID = outpost.getController();
        outpost.setController(null);
        outpost.setCapTimer(0);
        outpost.setCapper(null);

        saveOutposts(); // Save state

        if (oldOwnerID != null) {
            Clan oldOwner = plugin.getClanManager().getClanById(oldOwnerID);
            if (oldOwner != null) {
                for (Player p : oldOwner.getOnlineMembers()) {
                    p.sendMessage(PREFIX + ChatColor.RED + "You have lost control of " + outpost.getDisplayName() + "!");
                    p.playSound(p.getLocation(), Sound.ANVIL_BREAK, 1f, 0.5f);
                }
            }
        }
        Bukkit.broadcastMessage(PREFIX + ChatColor.RED + ChatColor.BOLD + outpost.getDisplayName() + ChatColor.GRAY + " is now NEUTRAL!");
    }

    private void handleCapture(Outpost outpost, Clan clan, Player capper) {
        Bukkit.broadcastMessage(PREFIX + ChatColor.GOLD + clan.getName() + ChatColor.GRAY + " has captured " + ChatColor.RED + ChatColor.BOLD + outpost.getDisplayName() + ChatColor.GRAY + "!");

        Location fxLoc = (outpost.getCenterEffectLocation() != null) ? outpost.getCenterEffectLocation() : (capper != null ? capper.getLocation() : null);

        if (fxLoc != null && fxLoc.getWorld() != null) {
            fxLoc.getWorld().playSound(fxLoc, Sound.LEVEL_UP, 1f, 1f);
            fxLoc.getWorld().strikeLightningEffect(fxLoc);
        }

        outpost.setController(clan.getId());
        outpost.setCapper(null);
        outpost.setCapTimer(outpost.getMaxCapTime());
        saveOutposts();
    }

    public int getPercentage(Outpost outpost) {
        if (outpost.getMaxCapTime() == 0) return 0;
        return (int) (((double) outpost.getCapTimer() / outpost.getMaxCapTime()) * 100);
    }

    // --- UTILS ---
    private boolean isInRegion(Player p, String regionName) {
        RegionManager mgr = WGBukkit.getRegionManager(p.getWorld());
        if (mgr == null) return false;
        ApplicableRegionSet regions = mgr.getApplicableRegions(p.getLocation());
        for (ProtectedRegion r : regions) {
            if (r.getId().equalsIgnoreCase(regionName)) return true;
        }
        return false;
    }

    // ==========================================
    //       FIXED LOAD/SAVE LOGIC (SAFETY)
    // ==========================================

    private void loadOutposts() {
        createDefault("mint", "The Mint", 60);
        createDefault("forge", "The Forge", 60);
        createDefault("arsenal", "The Arsenal", 60);
        createDefault("shrine", "The Shrine", 60);

        // WARZONE DRIP OUTPOST (hidden from GUI)
        createDefault("drip", "DRIP", 60);
        Outpost drip = outposts.get("drip");
        if (drip != null) drip.setHidden(true);  // ← HERE

        // Load config overrides
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("outposts");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                if (outposts.containsKey(key)) {
                    Outpost op = outposts.get(key);
                    op.setRegionName(sec.getString(key + ".region"));

                    if (sec.contains(key + ".world")) {
                        String wName = sec.getString(key + ".world");
                        if (wName != null && Bukkit.getWorld(wName) != null) {
                            op.setCenterEffectLocation(new Location(
                                    Bukkit.getWorld(wName),
                                    sec.getDouble(key + ".x"), sec.getDouble(key + ".y"), sec.getDouble(key + ".z")
                            ));
                        }
                    }

                    String ownerStr = sec.getString(key + ".owner");
                    // Treat "None" or empty as null
                    if (ownerStr != null && !ownerStr.isEmpty() && !ownerStr.equalsIgnoreCase("None")) {
                        try {
                            op.setController(UUID.fromString(ownerStr));
                        } catch (IllegalArgumentException e) {
                            // Invalid UUID, ignore
                        }
                    }

                    if (op.getController() != null) op.setCapTimer(op.getMaxCapTime());
                }
            }
        }
    }

    public String getTimeUntilMintDrop() {
        long diff = nextMintTime - System.currentTimeMillis();
        if (diff <= 0) return "Imminent";
        long min = TimeUnit.MILLISECONDS.toMinutes(diff);
        long sec = TimeUnit.MILLISECONDS.toSeconds(diff) % 60;
        return String.format("%dm %ds", min, sec);
    }

    public String getTimeUntilForgeDrop() {
        long diff = nextForgeTime - System.currentTimeMillis();
        if (diff <= 0) return "Imminent";
        long min = TimeUnit.MILLISECONDS.toMinutes(diff);
        long sec = TimeUnit.MILLISECONDS.toSeconds(diff) % 60;
        return String.format("%dm %ds", min, sec);
    }

    public void saveOutposts() {
        for (Outpost op : outposts.values()) {
            String path = "outposts." + op.getId();
            plugin.getConfig().set(path + ".region", op.getRegionName());

            Location loc = op.getCenterEffectLocation();
            if (loc != null && loc.getWorld() != null) { // Fix NPE
                plugin.getConfig().set(path + ".world", loc.getWorld().getName());
                plugin.getConfig().set(path + ".x", loc.getX());
                plugin.getConfig().set(path + ".y", loc.getY());
                plugin.getConfig().set(path + ".z", loc.getZ());
            }

            if (op.getController() != null) plugin.getConfig().set(path + ".owner", op.getController().toString());
            else plugin.getConfig().set(path + ".owner", "None"); // Write "None" instead of null to be safe
        }
        plugin.saveConfig();
    }

    // [Rest of getters/helpers unchanged]
    private void createDefault(String id, String name, int time) {
        outposts.put(id, new Outpost(id, name, time));
    }
    public Collection<Outpost> getAll() { return outposts.values(); }
    public Clan getOutpostOwner(String outpostId) {
        Outpost op = outposts.get(outpostId.toLowerCase());
        if (op == null || op.getController() == null) return null;
        return plugin.getClanManager().getClanById(op.getController());
    }
    public boolean hasBuff(Player p, String outpostId) {
        Clan c = plugin.getClanManager().getClanByPlayer(p);
        if (c == null) return false;
        Clan owner = getOutpostOwner(outpostId);
        return owner != null && owner.getId().equals(c.getId());
    }
    public Outpost getOutpost(String id) { return outposts.get(id.toLowerCase()); }
    public Outpost getPlayerCappingOutpost(Player p) {
        for (Outpost op : outposts.values()) {
            if (op.getRegionName() == null) continue;
            if (isInRegion(p, op.getRegionName())) return op;
        }
        return null;
    }
    public void setOutpostRegion(String id, String regionName, Location center) {
        Outpost op = outposts.get(id.toLowerCase());
        if (op != null) {
            op.setRegionName(regionName);
            op.setCenterEffectLocation(center);
            saveOutposts();
        }
    }
}
