package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * AFK Pool Manager
 * Players accumulate time passively while standing in a configured WorldGuard
 * region. After 60 minutes (configurable) they are auto-rewarded. A player can
 * claim at most 2 rewards per calendar day to prevent farming.
 */
public class AFKPoolManager implements Listener {

    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final ApexCore plugin;

    /** Accumulated ms per player since they entered the region this session. */
    private final Map<UUID, Long> accumulatedMs = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> afkXpHoursAwarded = new ConcurrentHashMap<>();
    private BukkitTask tickTask;

    public AFKPoolManager(ApexCore plugin) {
        this.plugin = plugin;
        startTicker();
    }

    // ── Public API ──────────────────────────────────────────────────────────

    public void shutdown() {
        if (tickTask != null) tickTask.cancel();
        accumulatedMs.clear();
    }

    // ── Region check ────────────────────────────────────────────────────────

    private boolean isInAFKPool(Player player) {
        List<String> regions = plugin.getConfig().getStringList("afk-pool.regions");
        if (regions.isEmpty()) return false;
        try {
            RegionManager rm = WGBukkit.getRegionManager(player.getWorld());
            if (rm == null) return false;
            ApplicableRegionSet set = rm.getApplicableRegions(player.getLocation());
            for (ProtectedRegion region : set) {
                if (regions.contains(region.getId().toLowerCase())) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    // ── Tick task ───────────────────────────────────────────────────────────

    private void startTicker() {
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long threshold = plugin.getConfig().getLong("afk-pool.reward-minutes", 150) * 60_000L;

            for (Player p : Bukkit.getOnlinePlayers()) {
                UUID uuid = p.getUniqueId();

                if (!isInAFKPool(p)) {
                    if (accumulatedMs.containsKey(uuid)) {
                        accumulatedMs.remove(uuid);
                    }
                    afkXpHoursAwarded.remove(uuid);
                    continue;
                }

                long newTotal = accumulatedMs.merge(uuid, 1000L, Long::sum);
                int hoursInside = (int) (newTotal / 3_600_000L);
                int alreadyAwarded = afkXpHoursAwarded.getOrDefault(uuid, 0);
                if (hoursInside > alreadyAwarded) {
                    int hourlyXp = plugin.getConfig().getInt("afk-pool.hourly-progression-xp", 12);
                    plugin.getPlayerDataManager().addPassiveProgressionXp(p, hourlyXp);
                    int vanillaHourly = plugin.getConfig().getInt("vanilla-xp.afk-pool-hour", 5);
                    VanillaXpUtil.awardFlat(plugin, p, vanillaHourly);
                    afkXpHoursAwarded.put(uuid, hoursInside);
                    p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                            "&6&lAFK POOL &8» &7Hourly AFK XP: &a+" + hourlyXp));
                }

                // Progress notifications at 30m and 15m remaining
                long remaining = threshold - newTotal;
                if (remaining == 30 * 60_000L || remaining == 15 * 60_000L) {
                    p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                            "&6&lAFK POOL &8» &7" + (remaining / 60_000L) + " minutes until your reward!"));
                }

                if (newTotal >= threshold) {
                    accumulatedMs.remove(uuid);
                    afkXpHoursAwarded.remove(uuid);
                    tryGiveReward(p);
                }
            }
        }, 20L, 20L); // every second
    }

    // ── Reward logic ────────────────────────────────────────────────────────

    private void tryGiveReward(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        if (data == null) return;

        String today = LocalDate.now().format(DAY_FMT);
        if (!today.equals(data.getAfkPoolRewardDay())) {
            data.setAfkPoolRewardDay(today);
            data.setAfkPoolRewardsToday(0);
        }

        int maxDaily = plugin.getConfig().getInt("afk-pool.max-daily-claims", 2);
        if (data.getAfkPoolRewardsToday() >= maxDaily) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lAFK POOL &8» &cYou have already claimed your " + maxDaily + " rewards for today. Come back tomorrow!"));
            return;
        }

        data.setAfkPoolRewardsToday(data.getAfkPoolRewardsToday() + 1);
        plugin.getPlayerDataManager().saveData(p.getUniqueId());

        giveReward(p);
    }

    private void giveReward(Player p) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        double moneyMin = plugin.getConfig().getDouble("afk-pool.rewards.money-min", 750);
        double moneyMax = plugin.getConfig().getDouble("afk-pool.rewards.money-max", 1500);
        double money    = moneyMin + rng.nextDouble() * (moneyMax - moneyMin);

        p.sendMessage("");
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6&lAFK POOL REWARD"));
        p.sendMessage("");

        plugin.getEconomyManager().deposit(p, money);
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "  &7▪ &a$" + String.format("%,.0f", money)));

        // Weighted optional rewards from config
        List<Map<?, ?>> extras = plugin.getConfig().getMapList("afk-pool.rewards.extras");
        for (Map<?, ?> entry : extras) {
            double chance = entry.get("chance") instanceof Number ? ((Number) entry.get("chance")).doubleValue() : 0;
            if (rng.nextDouble() > chance) continue;

            String type = entry.get("type") instanceof String ? (String) entry.get("type") : "";
            if (type.equalsIgnoreCase("crate-key")) {
                String crate = entry.get("crate") instanceof String ? (String) entry.get("crate") : "vote";
                int amount   = entry.get("amount") instanceof Number ? ((Number) entry.get("amount")).intValue() : 1;
                plugin.getCrateManager().giveKey(p, crate, amount);
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', "  &7▪ &b" + amount + "x " + capitalize(crate) + " Key"));
            } else if (type.equalsIgnoreCase("item")) {
                String matName = entry.get("material") instanceof String ? (String) entry.get("material") : "";
                int    amount  = entry.get("amount") instanceof Number ? ((Number) entry.get("amount")).intValue() : 1;
                try {
                    org.bukkit.Material mat = org.bukkit.Material.valueOf(matName.toUpperCase());
                    p.getInventory().addItem(new org.bukkit.inventory.ItemStack(mat, amount));
                    p.sendMessage(ChatColor.translateAlternateColorCodes('&', "  &7▪ &e" + amount + "x " + capitalize(matName)));
                } catch (IllegalArgumentException ignored) {}
            }
        }

        p.sendMessage("");
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8You can earn up to &6" +
                plugin.getConfig().getInt("afk-pool.max-daily-claims", 2) + " rewards &8per day."));
        p.sendMessage("");
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);

        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&6&lAFK POOL &8» &e" + p.getName() + " &7collected an AFK reward!"));
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        accumulatedMs.remove(e.getPlayer().getUniqueId());
        afkXpHoursAwarded.remove(e.getPlayer().getUniqueId());
    }
}
