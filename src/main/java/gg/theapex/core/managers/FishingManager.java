package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.FishingContest;
import gg.theapex.core.listeners.FishMerchantProtectionListener;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class FishingManager {

    private final ApexCore plugin;
    private final FishingContest contest;
    private final Random random = new Random();

    // --- CAPTCHA & ANTI-BOT SYSTEM ---
    public final Set<UUID> captchaImmune = new HashSet<>();
    public final Map<UUID, Integer> fishStreak = new HashMap<>();
    private final Map<UUID, Integer> streakThresholds = new HashMap<>(); // Dynamic 10-12 limit
    public final Map<UUID, String> activeCaptchas = new HashMap<>();
    private final Map<UUID, BukkitTask> captchaTimeouts = new HashMap<>();

    // Ban System
    private final Map<UUID, Long> bannedPlayers = new HashMap<>();

    // Merchant Enforcer
    private Villager merchant;
    private Location merchantLock;
    private BukkitTask merchantLockTask;

    public FishingManager(ApexCore plugin) {
        this.plugin = plugin;
        int fishingDuration = plugin.getConfig().getInt("events.fishingcontest.duration", 11 * 60);
        this.contest = new FishingContest(plugin, fishingDuration);
    }

    public FishingContest getFishingContest() {
        return contest;
    }

    // --- BAN SYSTEM ---

    public boolean isBanned(Player player) {
        if (!bannedPlayers.containsKey(player.getUniqueId())) return false;
        long releaseTime = bannedPlayers.get(player.getUniqueId());
        if (System.currentTimeMillis() > releaseTime) {
            bannedPlayers.remove(player.getUniqueId());
            return false;
        }
        return true;
    }

    public long getBanTimeLeft(Player player) {
        if (!bannedPlayers.containsKey(player.getUniqueId())) return 0;
        return (bannedPlayers.get(player.getUniqueId()) - System.currentTimeMillis()) / 1000;
    }

    public void applyBan(Player player, int minutes, String reason) {
        bannedPlayers.put(player.getUniqueId(), System.currentTimeMillis() + (minutes * 60 * 1000L));
        failCaptchaCleanup(player);
        player.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "FISHING BAN! " + ChatColor.RED + reason);
        player.playSound(player.getLocation(), Sound.ANVIL_LAND, 1f, 0.5f);
    }

    // --- CAPTCHA SYSTEM ---

    public boolean isCaptchaActive(Player player) {
        return activeCaptchas.containsKey(player.getUniqueId());
    }

    public void handleCatch(Player player) {
        if (isCaptchaActive(player)) return;
        if (captchaImmune.contains(player.getUniqueId())) return;

        UUID uuid = player.getUniqueId();

        // Initialize dynamic threshold if missing (10-12 fish)
        if (!streakThresholds.containsKey(uuid)) {
            streakThresholds.put(uuid, ThreadLocalRandom.current().nextInt(17, 28));
        }

        int currentStreak = fishStreak.getOrDefault(uuid, 0) + 1;
        int target = streakThresholds.get(uuid);

        if (currentStreak >= target) {
            startCaptcha(player);
        } else {
            fishStreak.put(uuid, currentStreak);
        }
    }

    public void startCaptcha(Player player) {
        // 3-Char Code: Easier for humans, hard for simple macros
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            code.append(chars.charAt(random.nextInt(chars.length())));
        }
        String captchaCode = code.toString();

        activeCaptchas.put(player.getUniqueId(), captchaCode);

        // 20 Second Timeout -> Ban
        BukkitTask timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (activeCaptchas.containsKey(player.getUniqueId())) {
                applyBan(player, 3, "Failed to solve captcha in time.");
            }
        }, 20 * 20L);

        captchaTimeouts.put(player.getUniqueId(), timeoutTask);

        player.sendMessage("");
        player.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "FISHING VERIFICATION");
        player.sendMessage(ChatColor.GRAY + "Type " + ChatColor.YELLOW + ChatColor.BOLD + captchaCode + ChatColor.GRAY + " in chat to continue.");
        player.sendMessage(ChatColor.RED + "You have 20 seconds.");
        player.sendMessage("");
    }

    public boolean checkCaptchaAnswer(Player player, String message) {
        if (!activeCaptchas.containsKey(player.getUniqueId())) return false;

        String expected = activeCaptchas.get(player.getUniqueId());

        if (message.equalsIgnoreCase(expected)) {
            passCaptcha(player);
            player.sendMessage(ChatColor.GREEN + "Captcha passed! You can continue fishing.");
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 2.0f);
            return true;
        } else {
            // Wrong Answer -> Ban
            applyBan(player, 3, "Incorrect captcha solution.");
            return true;
        }
    }

    private void passCaptcha(Player player) {
        UUID uuid = player.getUniqueId();
        activeCaptchas.remove(uuid);
        fishStreak.remove(uuid);
        streakThresholds.put(uuid, ThreadLocalRandom.current().nextInt(10, 13)); // New Random Threshold

        BukkitTask task = captchaTimeouts.remove(uuid);
        if (task != null) task.cancel();
    }

    private void failCaptchaCleanup(Player player) {
        UUID uuid = player.getUniqueId();
        activeCaptchas.remove(uuid);
        fishStreak.remove(uuid);

        BukkitTask task = captchaTimeouts.remove(uuid);
        if (task != null) task.cancel();
    }

    public void resetStreak(Player player) {
        UUID uuid = player.getUniqueId();
        fishStreak.remove(uuid);
        activeCaptchas.remove(uuid);
        captchaImmune.remove(uuid);

        BukkitTask task = captchaTimeouts.remove(uuid);
        if (task != null) task.cancel();
    }

    // --- MERCHANT SPAWNING ---

    public void spawnMerchant(Location loc) {
        if (merchant != null && !merchant.isDead()) {
            merchant.remove();
        }

        World world = loc.getWorld();
        merchant = (Villager) world.spawnEntity(loc, EntityType.VILLAGER);
        merchant.setCustomName(ChatColor.translateAlternateColorCodes('&', "&e&lFish Merchant"));
        merchant.setCustomNameVisible(true);
        merchant.setRemoveWhenFarAway(false);
        merchant.setProfession(Villager.Profession.BUTCHER);
        merchant.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, Integer.MAX_VALUE, 255, false, false));

        this.merchantLock = loc.clone();
        FishMerchantProtectionListener listener = new FishMerchantProtectionListener(plugin);
        listener.freezeMerchant(merchant);

        ensureMerchantLockTask();
    }

    private void ensureMerchantLockTask() {
        if (merchantLockTask != null) return;

        merchantLockTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (merchant == null || merchantLock == null || !merchant.isValid() || merchant.isDead()) {
                if (merchantLockTask != null) {
                    merchantLockTask.cancel();
                    merchantLockTask = null;
                }
                return;
            }

            Location current = merchant.getLocation();
            if (current.distanceSquared(merchantLock) > 0.05) {
                Location target = merchantLock.clone();
                target.setYaw(current.getYaw());
                target.setPitch(current.getPitch());
                merchant.teleport(target);
                merchant.setVelocity(new Vector(0, 0, 0));
            }
        }, 20L, 20L);
    }

    // --- LOOT GENERATION ---

    public ItemStack getFishingLoot() {
        // Roll out of 10,000
        int roll = random.nextInt(10000);

        // 1. GEAR & ARMOR (Ultra Rare: 0.15%)
        if (roll < 15) {
            return getGearLoot();
        }

        // 2. SPECIAL ITEMS (Rare: 2.5%)
        if (roll < 265) {
            return getSpecialLoot();
        }

        // 3. FISH (Remaining 97.35%)
        return getFishLoot();
    }

    private ItemStack getGearLoot() {
        int roll = random.nextInt(100);
        // P4U3 Piece (Very Very Rare) - 10% of gear drops
        if (roll < 10) {
            return createArmor(Material.DIAMOND_HELMET, 4, 3, "&b&lGod Helmet");
        }
        // P3U3 Piece (Very Rare) - 40% of gear drops
        if (roll < 50) {
            return createArmor(Material.DIAMOND_CHESTPLATE, 3, 3, "&bProt 3 Chestplate");
        }
        // P2U3/P1U3 (Common Gear Drop) - 50% of gear drops
        return createArmor(Material.DIAMOND_LEGGINGS, 2, 3, "&bProt 2 Leggings");
    }

    private ItemStack getSpecialLoot() {
        int roll = random.nextInt(100);
        // StatTrak (5%)
        if (roll < 2) return plugin.getItemManager().getStatTrak();
        // Rename Token (10%)
        if (roll < 4) return plugin.getItemManager().getRenameToken();
        // Supply Signal (10%)
        if (roll < 6) return plugin.getItemManager().getSupplySignal();
        // Mystery Books (30%)
        if (roll < 40) return plugin.getItemManager().getMysteryBook("Legendary");
        if (roll < 50) return plugin.getItemManager().getMysteryBook("Rare");
        if (roll < 55) return plugin.getItemManager().getMysteryBook("Common");
        // Combat Webs (40%)
        if (roll < 80) return plugin.getItemManager().getRareCombatWeb(1);
        return plugin.getItemManager().getCombatWeb(1);
    }

    private ItemStack getFishLoot() {
        int roll = random.nextInt(100);

        // Golden Koi (1%)
        if (roll < 1) {
            return createFish(ChatColor.GOLD + "" + ChatColor.BOLD + "Golden Koi",
                    ThreadLocalRandom.current().nextDouble(460.0, 1091.0), 2);
        }

        // Diamond Perch (3%)
        if (roll < 4) {
            return createFish(ChatColor.AQUA + "" + ChatColor.BOLD + "Diamond Perch",
                    ThreadLocalRandom.current().nextDouble(85.0, 551.0), 1);
        }

        // Rare Fish (15%)
        if (roll < 19) {
            String[] names = {"&b&lBluefin Tuna", "&b&lSwordfish", "&b&lMegalodon Pup", "&b&lHammerhead Shark"};
            return createFish(ChatColor.translateAlternateColorCodes('&', names[random.nextInt(names.length)]),
                    ThreadLocalRandom.current().nextDouble(70.0, 191.0), 1);
        }

        // Uncommon Fish (30%)
        if (roll < 49) {
            String[] names = {"&aPufferfish", "&aSalmon", "&aClownfish", "&aMahi-Mahi"};
            return createFish(ChatColor.translateAlternateColorCodes('&', names[random.nextInt(names.length)]),
                    ThreadLocalRandom.current().nextDouble(35.0, 76.0), 0);
        }

        // Common Fish (Remaining)
        return createFish(ChatColor.GRAY + "Common Fish",
                ThreadLocalRandom.current().nextDouble(15.0, 31.0), 0);
    }

    // --- ITEM CREATION HELPERS ---

    private ItemStack createArmor(Material mat, int prot, int unb, String name) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.addEnchant(Enchantment.PROTECTION_ENVIRONMENTAL, prot, true);
        meta.addEnchant(Enchantment.DURABILITY, unb, true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createFish(String name, double value, int tier) {
        ItemStack item = new ItemStack(Material.RAW_FISH, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "A fresh catch from the sea");
        lore.add("");
        // Formatting to 2 decimals ensures prices like $15.42, preventing stacking
        lore.add(ChatColor.WHITE + "Value: " + ChatColor.GREEN + "$" + String.format("%.2f", value));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // --- SELLING ---

    public void sellFish(Player player) {
        double totalValue = 0;
        int fishSold = 0;
        ItemStack[] contents = player.getInventory().getContents();

        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType() != Material.RAW_FISH) continue;
            if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) continue;

            double price = getPriceFromLore(item);
            if (price > 0) {
                int amount = item.getAmount();
                totalValue += price * amount;
                fishSold += amount;
                player.getInventory().setItem(i, null);
            }
        }

        if (fishSold > 0) {
            plugin.getEconomyManager().deposit(player, totalValue);
            String formattedMoney = String.format("%,.2f", totalValue);
            player.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "Fish Merchant" + ChatColor.DARK_GRAY + " » " +
                    ChatColor.YELLOW + "Sold " + fishSold + " fish for " + ChatColor.GREEN + "$" + formattedMoney);
            player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1f);
        } else {
            player.sendMessage(ChatColor.RED + "You have no special fish to sell!");
        }
    }

    private double getPriceFromLore(ItemStack item) {
        List<String> lore = item.getItemMeta().getLore();
        if (lore == null) return 0;
        for (String line : lore) {
            String clean = ChatColor.stripColor(line);
            if (clean.startsWith("Value: $")) {
                try {
                    return Double.parseDouble(clean.substring("Value: $".length()));
                } catch (NumberFormatException ignored) {}
            }
        }
        return 0;
    }

    public Villager getMerchant() {
        return merchant;
    }
}
