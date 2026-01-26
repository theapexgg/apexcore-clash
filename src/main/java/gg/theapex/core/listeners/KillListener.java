package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.QuestManager;
import gg.theapex.core.quests.QuestType;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.projectiles.ProjectileSource;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public class KillListener implements Listener {

    private final ApexCore plugin;
    private static final ThreadLocal<DecimalFormat> MONEY_FORMAT =
            ThreadLocal.withInitial(() -> new DecimalFormat("0.00"));

    private static final double POINTS_PER_DEATH = 0.0;
    private static final double BASE_POINTS = 4.0;

    // --- REWARD CONFIGURATION ---
    private static final double MIN_REWARD = 5.45;
    private static final double MAX_REWARD = 15.05;

    // Assist config (launch-safe defaults)
    private static final long ASSIST_WINDOW_MS = TimeUnit.SECONDS.toMillis(15);
    private static final double ASSIST_PAYOUT_MULTIPLIER = 0.33; // ~33% of killer's reward

    /**
     * Victim -> (Attacker -> AssistRecord)
     * Tracks last 15s damage so assists feel fair, and doesn't require anti-farm.
     */
    private final Map<UUID, Map<UUID, AssistRecord>> assistMap = new ConcurrentHashMap<>();

    private static final class AssistRecord {
        double totalDamage;
        long lastHitAt;

        AssistRecord(double dmg, long at) {
            this.totalDamage = dmg;
            this.lastHitAt = at;
        }

        void add(double dmg, long at) {
            this.totalDamage += dmg;
            this.lastHitAt = at;
        }
    }

    private final QuestManager questManager;

    public KillListener(ApexCore plugin) {
        this.plugin = plugin;
        this.questManager = plugin.getQuestManager();
        // Lightweight cleanup (async) to prevent assistMap growth over time
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::cleanupAssistMap, 20L * 30, 20L * 30);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;

        Player victim = (Player) event.getEntity();
        Player attacker = resolveAttacker(event.getDamager());

        if (attacker == null) return;
        if (attacker.equals(victim)) return;

        long now = System.currentTimeMillis();
        double dmg = event.getFinalDamage();

        assistMap
                .computeIfAbsent(victim.getUniqueId(), k -> new ConcurrentHashMap<>())
                .compute(attacker.getUniqueId(), (uuid, rec) -> {
                    if (rec == null) return new AssistRecord(dmg, now);
                    rec.add(dmg, now);
                    return rec;
                });
    }

    private Player resolveAttacker(Object damager) {
        if (damager instanceof Player) {
            return (Player) damager;
        }
        if (damager instanceof Projectile) {
            ProjectileSource src = ((Projectile) damager).getShooter();
            if (src instanceof Player) return (Player) src;
        }
        return null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        assistMap.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        event.setDeathMessage(null);

        // 1. ISOLATION CHECKS
        // If in a duel or tournament, handle cleanup and RETURN immediately.
        // This stops stats, streaks, rewards, and quests from counting.
        boolean inDuel = plugin.getDuelManager().isInDuel(victim) || (killer != null && plugin.getDuelManager().isInDuel(killer));
        boolean inTourney = plugin.getTournamentManager().isFighting(victim) || (killer != null && plugin.getTournamentManager().isFighting(killer));

        if (inDuel || inTourney) {
            event.setDroppedExp(0);
            event.setKeepLevel(true);
            event.getDrops().clear();
            assistMap.remove(victim.getUniqueId());
            return;
        }

        // 2. XP Logic (Fixed for consistency & exploit prevention)
        handleExperienceLoss(victim, killer, event);

        // 3. Drops management
        event.setKeepInventory(false);
        event.getDrops().clear();
        populateDrops(victim, event.getDrops());

        // 4. Victim processing (sync)
        handleVictim(victim, killer);

        // 5. Killer processing
        if (killer != null && !killer.equals(victim)) {
            if (!isValidKill(killer, victim)) {
                assistMap.remove(victim.getUniqueId());
                return;
            }

            boolean victimWasFullDiamond = isFullDiamond(victim);

            // Custom drops (bounty/head/key)
            handleCustomDrops(killer, victim, event);

            // Immediate rewards (money, effects, clan points, stattrak) - returns money for assist calc
            double killerMoneyReward = handleImmediateRewards(killer, victim);

            // Assist payout (sync, uses recorded damage window)
            handleAssistPayout(killer, victim, killerMoneyReward);

            // Heavy-ish stats work async, but anything that touches Bukkit API is re-scheduled sync inside it
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () ->
                    handleKillerStats(killer, victim, victimWasFullDiamond)
            );
        }

        // Always clear victim assist state after processing
        assistMap.remove(victim.getUniqueId());
    }

    /**
     * Handles XP loss (4-8%), prevents ground drops, and transfers lost XP to killer.
     */
    void handleExperienceLoss(Player victim, Player killer, PlayerDeathEvent event) {
        // [FIX] Disable native keepLevel. It causes the logout-dupe race condition.
        // We will manually calculate and set the XP they respawn with.
        event.setKeepLevel(false);

        int totalXp = victim.getTotalExperience();

        // 1. COMBAT LOG / TAGGED CHECK
        // If they are tagged, punish them: Drop EVERYTHING, Keep NOTHING.
        if (plugin.getCombatManager().isTagged(victim)) {
            event.setDroppedExp(0); // [FIX] Never drop orbs on ground
            event.setNewTotalExp(0);
            event.setNewLevel(0);
            event.setNewExp(0);
            return;
        }

        // 2. REGULAR DEATH LOGIC
        // Lose 4-8% of XP
        double lossPercentage = ThreadLocalRandom.current().nextDouble(0.04, 0.08);
        int xpToLose = (int) (totalXp * lossPercentage);

        // Safety cap
        if (xpToLose > totalXp) xpToLose = totalXp;
        if (xpToLose < 0) xpToLose = 0;

        int xpToKeep = totalXp - xpToLose;

        // 3. Prevent Ground Drops
        event.setDroppedExp(0);

        // 4. Manually force the "Kept" amount for the next respawn/login
        event.setNewTotalExp(xpToKeep);
        event.setNewLevel(0); // Visual level resets (recalculated from TotalExp on spawn)
        event.setNewExp(0);

        // 5. Give "Lost" XP to Killer (Direct Deposit)
        // If it's a suicide or environment death (killer is null), the XP is voided.
        if (killer != null && !killer.equals(victim)) {
            killer.giveExp(xpToLose);
            // Optional: Feedback sound
            killer.playSound(killer.getLocation(), org.bukkit.Sound.ORB_PICKUP, 0.5f, 1.5f);
        }
    }

    private void populateDrops(Player victim, List<ItemStack> drops) {
        for (ItemStack item : victim.getInventory().getContents()) {
            if (item != null && item.getType() != Material.AIR) drops.add(item);
        }
        for (ItemStack item : victim.getInventory().getArmorContents()) {
            if (item != null && item.getType() != Material.AIR) drops.add(item);
        }
    }

    private void handleVictim(Player victim, Player killer) {
        plugin.cacheLastLoc(victim.getUniqueId(), victim.getLocation());

        PlayerData vData = plugin.getPlayerDataManager().getData(victim);
        if (vData != null) {
            synchronized (vData) {
                int lostStreak = vData.getCurrentStreak();
                if (lostStreak >= 20) {
                    String kName = (killer != null) ? killer.getName() : "Environment";
                    Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                            "&4&lSHUTDOWN! &c" + victim.getName() + " &7lost their streak of &4" + lostStreak + " &7to &c" + kName));
                }

                vData.addDeath();
                vData.setCurrentStreak(0);
            }
        }

        if (killer != null) {
            victim.sendMessage(ChatColor.RED + "You were killed by " + ChatColor.YELLOW + killer.getName() + ChatColor.RED + ".");
        } else {
            victim.sendMessage(ChatColor.RED + "You died.");
        }

        Clan victimClan = plugin.getClanManager().getClanByPlayer(victim);
        if (victimClan != null) {
            plugin.getClanManager().addCompetitivePoints(victimClan, -POINTS_PER_DEATH, true);
        }
    }

    private boolean isValidKill(Player killer, Player victim) {
        // Simple anti-abuse: Same IP check
        if (killer.getAddress().getAddress().equals(victim.getAddress().getAddress())) return false;

        Clan kClan = plugin.getClanManager().getClanByPlayer(killer);
        Clan vClan = plugin.getClanManager().getClanByPlayer(victim);
        // Valid if one has no clan OR clans are different
        return kClan == null || vClan == null || !kClan.getId().equals(vClan.getId());
    }

    private void handleCustomDrops(Player killer, Player victim, PlayerDeathEvent event) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double bounty = plugin.getBountyManager().getBounty(victim.getUniqueId());

        if (bounty > 0) {
            plugin.getBountyManager().claimBounty(killer, victim);
            event.getDrops().add(createHead(victim.getName()));
        } else if (random.nextInt(100) < 7) {
            event.getDrops().add(createHead(victim.getName()));
        }

        if (random.nextInt(100) < 6) {
            plugin.getCrateManager().giveKey(killer, "kill", 1);
            killer.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&a&lLUCKY DROP! &7You found a &aKill Key&7."));
        }
    }


    /**
     * Updated Reward Logic with Rank Multipliers
     */
    private double handleImmediateRewards(Player killer, Player victim) {
        DecimalFormat df = MONEY_FORMAT.get();

        // 1. Base Random Reward
        double baseReward = ThreadLocalRandom.current().nextDouble(MIN_REWARD, MAX_REWARD);

        // 2. Rank Multipliers
        double multiplier = 1.0;
        if (killer.hasPermission("apex.rank.apex")) multiplier = 1.25;
        else if (killer.hasPermission("apex.rank.serpent")) multiplier = 1.1875;
        else if (killer.hasPermission("apex.rank.vanguard")) multiplier = 1.125;
        else if (killer.hasPermission("apex.rank.warrior")) multiplier = 1.0625;

        double finalReward = baseReward * multiplier;

        // 3. Deposit Money (XP handled in handleExperienceLoss)
        plugin.getEconomyManager().deposit(killer, finalReward);

        // 4. Clan Points
        String cpMsg = "";
        Clan killerClan = plugin.getClanManager().getClanByPlayer(killer);
        if (killerClan != null) {
            killerClan.addKill();
            double pts = getPointsPerKill(killer);
            double earned = plugin.getClanManager().addCompetitivePoints(killerClan, pts, true);
            cpMsg = " &7(&e+" + df.format(earned) + " Clan Pts&7)";
        }

        // 5. CLAN_ASSASSINATION QUEST
        Clan victimClan = plugin.getClanManager().getClanByPlayer(victim);
        if (killerClan != null && victimClan != null && !killerClan.getId().equals(victimClan.getId())) {
            questManager.addProgress(killer, QuestType.CLAN_ASSASSINATION, 1);
        }

        // 6. KILL_PLAYERS QUEST
        questManager.addProgress(killer, QuestType.KILL_PLAYERS, 1);

        // 7. Victory Message
        killer.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&a$" + df.format(finalReward) + " &7for killing &c" + victim.getName() + cpMsg));

        // 8. StatTrak
        ItemStack hand = killer.getItemInHand();
        if (hand != null && hand.hasItemMeta()) {
            plugin.getItemManager().incrementStatTrak(hand);
        }

        return finalReward;
    }

    private void handleAssistPayout(Player killer, Player victim, double killerMoneyReward) {
        Map<UUID, AssistRecord> attackers = assistMap.get(victim.getUniqueId());
        if (attackers == null || attackers.isEmpty()) return;

        long now = System.currentTimeMillis();
        UUID best = null;
        double bestDamage = 0.0;
        long bestLastHit = 0L;

        for (Map.Entry<UUID, AssistRecord> entry : attackers.entrySet()) {
            UUID attackerId = entry.getKey();
            AssistRecord rec = entry.getValue();

            if (attackerId.equals(killer.getUniqueId())) continue;
            if (now - rec.lastHitAt > ASSIST_WINDOW_MS) continue;

            // Prefer higher damage; tie-breaker: more recent hit
            if (rec.totalDamage > bestDamage || (rec.totalDamage == bestDamage && rec.lastHitAt > bestLastHit)) {
                best = attackerId;
                bestDamage = rec.totalDamage;
                bestLastHit = rec.lastHitAt;
            }
        }

        if (best == null) return;

        Player assister = Bukkit.getPlayer(best);
        if (assister == null || !assister.isOnline()) return;

        double assistMoney = Math.max(0.01, killerMoneyReward * ASSIST_PAYOUT_MULTIPLIER);
        plugin.getEconomyManager().deposit(assister, assistMoney);
        assister.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&e&lASSIST &8» &a$" + MONEY_FORMAT.get().format(assistMoney) + " &7for assisting on &c" + victim.getName()));
    }

    private double getPointsPerKill(Player killer) {
        if (killer.hasPermission("apex.rank.apex")) return 8.0;
        if (killer.hasPermission("apex.rank.serpent")) return 7.0;
        if (killer.hasPermission("apex.rank.vanguard")) return 6.0;
        if (killer.hasPermission("apex.rank.warrior")) return 5.0;
        return BASE_POINTS;
    }

    /**
     * Runs async; any Bukkit API calls must be scheduled sync.
     */
    private void handleKillerStats(Player killer, Player victim, boolean victimWasFullDiamond) {
        PlayerData kData = plugin.getPlayerDataManager().getData(killer);
        if (kData == null) return;

        int streakAfter;
        synchronized (kData) {
            kData.addKill(); // Adds kill AND increments streak internally
            streakAfter = kData.getCurrentStreak();
        }

        if (streakAfter > 5000) return;

        // Base XP added to global stats (separate from the physical XP orbs)
        int baseXp = ThreadLocalRandom.current().nextInt(105, 405);
        plugin.getPlayerDataManager().addApexXp(killer, baseXp);

        Bukkit.getScheduler().runTask(plugin, () -> {
            handleStreakBroadcast(killer, streakAfter);
            handleQuests(killer, victim, streakAfter, victimWasFullDiamond);

            // Random bounty injection at higher streaks (sync)
            if (streakAfter > 15 && ThreadLocalRandom.current().nextInt(100) < 20) {
                double addedBounty = 5.0 + ThreadLocalRandom.current().nextDouble(10.0);
                plugin.getBountyManager().addServerBounty(killer, addedBounty, true);
            }
        });
    }

    private void handleQuests(Player killer, Player victim, int streak, boolean isFullDiamond) {
        // Streak Quest (10+ kills)
        if (streak >= 10) {
            questManager.addProgress(killer, QuestType.END_KILLSTREAK, 1);
        }

        // Top 5 Diamond Assassination
        Clan victimClan = plugin.getClanManager().getClanByPlayer(victim);
        if (isFullDiamond && victimClan != null) {
            List<Clan> topClans = plugin.getClanManager().getTopClans();
            boolean isTop5 = topClans.stream().limit(5).anyMatch(c -> c.getId().equals(victimClan.getId()));
            if (isTop5) {
                questManager.addProgress(killer, QuestType.CLAN_ASSASSINATION, 2); // Bonus for top5 diamond
            }
        }
    }

    private ItemStack createHead(String owner) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(owner);
        meta.setDisplayName(ChatColor.GOLD + owner + "'s Head");

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Value: " + ChatColor.GREEN + "$50");
        meta.setLore(lore);

        skull.setItemMeta(meta);
        return skull;
    }

    private boolean isFullDiamond(Player p) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        for (ItemStack item : armor) {
            if (item == null || !item.getType().name().contains("DIAMOND_")) return false;
        }
        return true;
    }

    private void cleanupAssistMap() {
        long now = System.currentTimeMillis();
        for (Map<UUID, AssistRecord> attackers : assistMap.values()) {
            attackers.entrySet().removeIf(e -> (now - e.getValue().lastHitAt) > ASSIST_WINDOW_MS);
        }
        assistMap.entrySet().removeIf(e -> e.getValue().isEmpty());
    }

    private void handleStreakBroadcast(Player p, int streak) {
        String prefix = ChatColor.translateAlternateColorCodes('&', "&6&lKILLSTREAKS &8» ");

        if (streak == 5) {
            p.sendMessage(prefix + ChatColor.RED + "" + ChatColor.BOLD + "BLOODTHIRSTY! " +
                    ChatColor.GRAY + "5 Killstreak active.");
        } else {
            KillstreakTier tier = KillstreakTier.getTier(streak);
            if (tier != null) {
                Bukkit.broadcastMessage(prefix + tier.getBroadcastMessage(ChatColor.GOLD + p.getName(), streak));
            }
        }

        giveStreakReward(p, streak);
    }

    private void giveStreakReward(Player p, int streak) {
        double reward = 0;
        switch (streak) {
            case 10: reward = 25.0; break;
            case 25: reward = 50.0; break;
            case 50: reward = 100.0; break;
            case 100: reward = 150.0; break;
            case 200: reward = 250.0; break;
            case 500: reward = 500.0; break;
            default: break;
        }

        if (reward > 0) {
            plugin.getEconomyManager().deposit(p, reward);
            p.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "STREAK BONUS: " +
                    ChatColor.GREEN + "$" + MONEY_FORMAT.get().format(reward) +
                    ChatColor.GRAY + " (" + streak + " kills)");
        }
    }

    enum KillstreakTier {
        BRUTAL(10, "&c%s &7has a killstreak of &c10"),
        SAVAGE(25, "&c%s &7has a killstreak of &c25"),
        DOMINANT(50, "&c%s &7has a killstreak of &c50"),
        UNSTOPPABLE(75, "&c%s &7has a killstreak of &c75"),
        ELITE(100, "&c%s &7has reached &c100 &7kills"),
        SUPREMACY(150, "&c%s &7has reached &c150 &7kills"),
        INVINCIBLE(200, "&c%s &7has reached &c200 &7kills"),
        CARNAGE(300, "&c%s &7has reached &c300 &7kills"),
        APOCALYPSE(400, "&c%s &7has reached &c400 &7kills"),
        NIGHTMARE(500, "&4&l%s &7has reached &4500 &7kills"),
        DEMON(750, "&4&l%s &7has reached &4750 &7kills"),
        APEX(1000, "&4&l%s &7has reached &41000 &7kills"),
        LEGENDARY(-1, "&4&l%s &7has a killstreak of &4%d");

        private final int streak;
        private final String format;

        KillstreakTier(int streak, String format) {
            this.streak = streak;
            this.format = format;
        }

        public static KillstreakTier getTier(int currentStreak) {
            for (KillstreakTier tier : values()) {
                if (tier.streak == currentStreak) return tier;
                if (tier.streak == -1 && currentStreak >= 1000 && currentStreak % 100 == 0) return tier;
            }
            return null;
        }

        public String getBroadcastMessage(String playerName, int streak) {
            return String.format(ChatColor.translateAlternateColorCodes('&', format), playerName, streak);
        }
    }
}
