package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.quests.QuestType;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.projectiles.ProjectileSource;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class KillListener implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Map<UUID, AssistRecord>> assistMap = new ConcurrentHashMap<>();

    public KillListener(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::cleanupAssistMap, 600L, 600L);
    }

    // ─────────────────────────────────────────────
    // DAMAGE TRACKING (for assists + fallback killer)
    // ─────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;

        assistMap.computeIfAbsent(victim.getUniqueId(), k -> new ConcurrentHashMap<>())
                .compute(attacker.getUniqueId(), (uuid, rec) -> {
                    if (rec == null) return new AssistRecord(event.getFinalDamage(), System.currentTimeMillis());
                    rec.totalDamage += event.getFinalDamage();
                    rec.lastHitAt = System.currentTimeMillis();
                    return rec;
                });
    }

    private Player resolveAttacker(Object damager) {
        if (damager instanceof Player) return (Player) damager;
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

    // ─────────────────────────────────────────────
    // DEATH HANDLER
    // ─────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        int victimStreakBeforeDeath = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getStreak(victim.getUniqueId())
                : 0;

        if (killer == null) killer = resolveKillerFromAssists(victim);

        event.setDeathMessage(null);
        event.setDroppedExp(0);

        // ── TARGET EVENT HOOK ────────────────────────────────
        // Must run before the event guard so handleTargetDeath clears currentTarget
        // before the victim respawns at spawn (which would otherwise trigger the
        // safezone-cancel branch and cause an immediate 10-second retry).
        if (plugin.getTargetEventManager() != null
                && plugin.getTargetEventManager().isActive()
                && plugin.getTargetEventManager().isTarget(victim)) {
            plugin.getTargetEventManager().handleTargetDeath(victim, killer);
        }
        // ─────────────────────────────────────────────────────

        // ── EVENT GUARD ──────────────────────────────────────
        // Mini-game deaths are fully sandboxed: no stats, no killstreak,
        // no lightning, no drops. Each event class handles its own logic.
        EventManager em = plugin.getEventManager();
        if (em != null && em.isPlayerInEvent(victim)) {
            event.getDrops().clear();
            event.setKeepLevel(true);
            assistMap.remove(victim.getUniqueId());
            return;
        }
        // ─────────────────────────────────────────────────────

        // Lightning effect at death location (visual only — no fire/damage)
        // Only runs for live KitPvP deaths, not mini-game deaths.
        if (victim.getWorld() != null) {
            victim.getWorld().strikeLightningEffect(victim.getLocation());
        }
        // ─────────────────────────────────────────────────────

        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(victim)) {
            // DuelManager handles duel-specific death flow (OWN_ITEMS looting, kit-duel no-drops).
            // Clearing drops here breaks OWN_ITEMS duel loot.
            return;
        }

        // Conquest death penalty
        KothManager km = plugin.getKothManager();
        if (km != null && km.getActiveKoth() instanceof KothEvent) {
            KothEvent kothEvent = (KothEvent) km.getActiveKoth();
            if (kothEvent.getType() == KothEvent.KothType.CONQUEST) {
                kothEvent.notifyConquestDeath(victim);
            }
        }

        handleExperienceLoss(victim, killer, event);
        handleVictim(victim);

        if (killer != null && !killer.equals(victim)) {
            // Always track kills, level XP, and battle pass XP regardless of farm checks.
            // isValidKillForRewards only gates economic rewards (coins, drops, keys) —
            // players from the same LAN or admins testing should still gain progression.
            handleKillerStats(killer);

            // Only award coins, drops, and crate keys for non-farmed kills.
            if (isValidKillForRewards(killer, victim)) {
                handleCustomDrops(killer, victim, event);
                double killerMoney = handleImmediateRewards(killer, victim);
                handleAssistPayout(killer, victim, killerMoney);
                int statTrakKills = handleStatTrakAndSetBonuses(killer, killerMoney);
                event.setDeathMessage(buildKillMessage(killer, victim, statTrakKills));
            } else {
                event.setDeathMessage(buildKillMessage(killer, victim, -1));
            }
        } else {
            event.setDeathMessage(ChatColor.GRAY + victim.getName() + " died.");
        }

        if (killer != null && !killer.equals(victim) && victimStreakBeforeDeath >= 5) {
            String streakFormatted = victimStreakBeforeDeath >= 1000
                    ? ChatColor.RED + "" + ChatColor.BOLD + victimStreakBeforeDeath
                    : ChatColor.YELLOW + "" + victimStreakBeforeDeath;
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&l» &f" + killer.getName() + " &7ended &f" + victim.getName()
                            + "&7's " + streakFormatted + ChatColor.GRAY + " killstreak."));
        }

        if (killer != null && !killer.equals(victim) && plugin.getCompetitiveQuestManager() != null) {
            if (victimStreakBeforeDeath >= 5) {
                plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.END_KILLSTREAK, 1);
            }
            tryClanAssassinationQuest(killer, victim);
        }

        assistMap.remove(victim.getUniqueId());
    }

    // ─────────────────────────────────────────────
    // FALLBACK KILLER RESOLUTION
    // ─────────────────────────────────────────────

    private Player resolveKillerFromAssists(Player victim) {
        Map<UUID, AssistRecord> attackers = assistMap.get(victim.getUniqueId());
        if (attackers == null || attackers.isEmpty()) return null;

        long now = System.currentTimeMillis();
        UUID bestId = null;
        long bestTime = 0;

        for (Map.Entry<UUID, AssistRecord> entry : attackers.entrySet()) {
            AssistRecord rec = entry.getValue();
            if ((now - rec.lastHitAt) < 15000 && rec.lastHitAt > bestTime) {
                // Only count if this attacker is still online
                Player candidate = Bukkit.getPlayer(entry.getKey());
                if (candidate != null && candidate.isOnline()) {
                    bestTime = rec.lastHitAt;
                    bestId = entry.getKey();
                }
            }
        }
        return bestId != null ? Bukkit.getPlayer(bestId) : null;
    }

    // ─────────────────────────────────────────────
    // EXPERIENCE THEFT LOGIC
    // ─────────────────────────────────────────────

    private void handleExperienceLoss(Player victim, Player killer, PlayerDeathEvent event) {
        event.setKeepLevel(false);
        event.setDroppedExp(0);
        event.setNewLevel(0);
        event.setNewExp(0);
        event.setNewTotalExp(0);

        int totalXp = getTotalExperience(victim);
        if (totalXp <= 0) return;

        boolean combatTagged = plugin.getCombatManager() != null
                && plugin.getCombatManager().isTagged(victim);
        int xpToTransfer = calculatePvPTheft(totalXp, combatTagged);

        if (combatTagged) {
            // Combat-tagged: victim loses all level XP; killer only receives capped theft
            if (killer != null && xpToTransfer > 0) {
                grantStolenXp(killer, victim, xpToTransfer);
            }
            return;
        }

        int remaining = Math.max(0, totalXp - xpToTransfer);
        if (remaining > 0) {
            int[] calc = calculateLevelAndProgress(remaining);
            event.setNewLevel(calc[0]);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (victim.isOnline()) setTotalExperience(victim, remaining);
            }, 5L);
        }

        if (killer != null && xpToTransfer > 0) {
            grantStolenXp(killer, victim, xpToTransfer);
        }
    }

    /** Steal a small % of victim level XP, capped so high-level victims cannot dump thousands per kill. */
    private int calculatePvPTheft(int victimTotalXp, boolean combatTagged) {
        if (victimTotalXp <= 0) return 0;

        double pctMin = plugin.getConfig().getDouble("progression-xp.pvp-theft-percent-min", 0.02);
        double pctMax = plugin.getConfig().getDouble("progression-xp.pvp-theft-percent-max", 0.04);
        double combatPct = plugin.getConfig().getDouble("progression-xp.pvp-theft-combat-tag-percent", 0.05);
        int cap = plugin.getConfig().getInt("progression-xp.pvp-theft-max-per-kill", 100);

        if (pctMin > pctMax) {
            double swap = pctMin;
            pctMin = pctMax;
            pctMax = swap;
        }
        pctMin = clamp(pctMin, 0.0, 1.0);
        pctMax = clamp(pctMax, 0.0, 1.0);
        combatPct = clamp(combatPct, 0.0, 1.0);
        cap = Math.max(0, cap);

        double pct;
        if (combatTagged) {
            pct = combatPct;
        } else if (pctMax <= pctMin) {
            pct = pctMin;
        } else {
            pct = ThreadLocalRandom.current().nextDouble(pctMin, pctMax);
        }
        int raw = (int) Math.round(victimTotalXp * pct);
        return cap > 0 ? Math.min(raw, cap) : raw;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private void grantStolenXp(Player killer, Player victim, int amount) {
        killer.giveExp(amount);
        killer.sendMessage(ChatColor.GREEN + "\u2756 You got " + amount + " XP from " + victim.getName());
    }

    // ── XP MATH (fixes 1.8 Spigot floating-point bug) ──

    private int getTotalExperience(Player player) {
        int exp = Math.round(getExpAtLevel(player.getLevel()) * player.getExp());
        int currentLevel = player.getLevel();
        while (currentLevel > 0) {
            currentLevel--;
            exp += getExpAtLevel(currentLevel);
        }
        return Math.max(0, exp);
    }

    private void setTotalExperience(Player player, int exp) {
        player.setExp(0);
        player.setLevel(0);
        player.setTotalExperience(0);
        int amount = exp;
        while (amount > 0) {
            int expToLevel = getExpAtLevel(player.getLevel());
            amount -= expToLevel;
            if (amount >= 0) {
                player.giveExp(expToLevel);
            } else {
                amount += expToLevel;
                player.giveExp(amount);
                amount = 0;
            }
        }
    }

    private int getExpAtLevel(int level) {
        if (level <= 15)  return (2 * level) + 7;
        if (level <= 30)  return (5 * level) - 38;
        return (9 * level) - 158;
    }

    private int[] calculateLevelAndProgress(int totalExp) {
        int level = 0;
        int exp = totalExp;
        while (exp >= getExpAtLevel(level)) {
            exp -= getExpAtLevel(level);
            level++;
        }
        return new int[]{level, exp};
    }

    // ─────────────────────────────────────────────
    // VICTIM HANDLING
    // ─────────────────────────────────────────────

    private void handleVictim(Player victim) {
        if (plugin.getPlayerDataManager() == null) return;
        plugin.getPlayerDataManager().addDeath(victim);
        plugin.getPlayerDataManager().setLastLocation(victim.getUniqueId(), victim.getLocation());
    }

    // ─────────────────────────────────────────────
    // KILLER STATS + BATTLE PASS
    // ─────────────────────────────────────────────

    private void handleKillerStats(Player killer) {
        if (plugin.getPlayerDataManager() == null) return;

        plugin.getPlayerDataManager().addKill(killer);

        int minXp = plugin.getConfig().getInt("progression-xp.kill-min", 8);
        int maxXp = plugin.getConfig().getInt("progression-xp.kill-max", 14);
        if (maxXp < minXp) {
            maxXp = minXp;
        }
        int passXp = ThreadLocalRandom.current().nextInt(minXp, maxXp + 1);

        PlayerData killerData = plugin.getPlayerDataManager().getData(killer);
        if (killerData != null) {
            int streak = killerData.getCurrentStreak();
            int streakEvery = Math.max(1, plugin.getConfig().getInt("progression-xp.streak-bonus-every", 5));
            int streakBonus = Math.max(0, plugin.getConfig().getInt("progression-xp.streak-bonus-amount", 30));
            if (streak > 0 && streak % streakEvery == 0 && streakBonus > 0) {
                passXp += streakBonus;
                killer.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&6&lSTREAK BONUS! &e+" + streakBonus + " Battle Pass XP"));
            }
            handleKillstreakMilestones(killer, streak);
            // Award profile XP (drives the chat [Level] display).
            // Previously this was never called — only apexXp (battle pass) was granted,
            // so players were permanently stuck at Level 1 in chat.
            killerData.addProfileXp(passXp);
            plugin.getPlayerDataManager().applyPrestigeAttributes(killer);
        }

        plugin.getPlayerDataManager().addApexXp(killer, passXp);
    }

    // ─────────────────────────────────────────────
    // REWARD VALIDITY CHECK
    // ─────────────────────────────────────────────

    private boolean isValidKillForRewards(Player killer, Player victim) {
        // No clan-vs-clan kills
        if (plugin.getClanManager() != null) {
            Clan kClan = plugin.getClanManager().getClanByPlayer(killer);
            Clan vClan = plugin.getClanManager().getClanByPlayer(victim);
            if (kClan != null && vClan != null && kClan.getId().equals(vClan.getId())) return false;
        }
        // No same-IP farming
        if (killer.getAddress() != null && victim.getAddress() != null &&
                killer.getAddress().getAddress().equals(victim.getAddress().getAddress())) return false;
        return true;
    }

    // ─────────────────────────────────────────────
    // CUSTOM DROPS (head + crate key)
    // ─────────────────────────────────────────────

    private void handleCustomDrops(Player killer, Player victim, PlayerDeathEvent event) {
        if (plugin.getBountyManager() != null && plugin.getBountyManager().getBounty(victim.getUniqueId()) > 0) {
            plugin.getBountyManager().claimBounty(killer, victim);
            event.getDrops().add(plugin.getItemManager().createHead(victim.getName()));
        } else if (ThreadLocalRandom.current().nextInt(100) < 7) {
            event.getDrops().add(plugin.getItemManager().createHead(victim.getName()));
        }

        if (plugin.getCrateManager() != null && ThreadLocalRandom.current().nextInt(100) < 6) {
            plugin.getCrateManager().giveKey(killer, "kill", 1);
        }
    }

    // ─────────────────────────────────────────────
    // IMMEDIATE REWARDS (coins + clan + quest)
    // ─────────────────────────────────────────────

    private double handleImmediateRewards(Player killer, Player victim) {
        double min = plugin.getConfig().getDouble("economy.min-reward", 20.0);
        double max = plugin.getConfig().getDouble("economy.max-reward", 20.0);
        double reward;
        if (max <= min) {
            reward = min;
        } else {
            // Java 8: bounded double via [0,1)
            reward = min + (max - min) * ThreadLocalRandom.current().nextDouble();
        }
        if (killer.hasPermission("apex.rank.apex")) reward *= 1.25;

        if (plugin.getOutpostManager() != null) {
            double coinBoost = plugin.getOutpostManager().getCoinBoost(killer);
            if (coinBoost > 0) reward *= (1.0 + coinBoost / 100.0);
        }

        if (plugin.getEconomyManager() != null) plugin.getEconomyManager().deposit(killer, reward);

        if (plugin.getClanManager() != null) {
            Clan kClan = plugin.getClanManager().getClanByPlayer(killer);
            if (kClan != null) {
                kClan.addKill();
                plugin.getClanManager().addCompetitivePoints(kClan, 4.0, true);
            }
        }

        applyCompetitiveQuestKillRewards(killer, victim);

        return reward;
    }

    private void applyCompetitiveQuestKillRewards(Player killer, Player victim) {
        if (plugin.getCompetitiveQuestManager() == null) return;
        plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.KILL_PLAYERS, 1);
        if (wasBowKill(victim, killer)) {
            plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.BOW_KILLS, 1);
        }
        if (plugin.getClanManager() != null) {
            Clan kClan = plugin.getClanManager().getClanByPlayer(killer);
            if (kClan != null) {
                plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.CLAN_KILLS, 1);
            }
        }
        if (plugin.getQuestManager() != null) {
            plugin.getQuestManager().addClanMissionKillProgress(killer);
        }
    }

    private boolean wasBowKill(Player victim, Player killer) {
        EntityDamageEvent d = victim.getLastDamageCause();
        if (!(d instanceof EntityDamageByEntityEvent)) return false;
        EntityDamageByEntityEvent ed = (EntityDamageByEntityEvent) d;
        if (!(ed.getDamager() instanceof Arrow)) return false;
        ProjectileSource s = ((Arrow) ed.getDamager()).getShooter();
        return s instanceof Player && killer.equals(s);
    }

    private boolean isFullDiamondArmor(Player p) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        for (ItemStack i : armor) {
            if (i == null || !i.getType().name().contains("DIAMOND_")) return false;
        }
        return true;
    }

    private void tryClanAssassinationQuest(Player killer, Player victim) {
        if (!isFullDiamondArmor(victim) || plugin.getClanManager() == null) return;
        Clan victimClan = plugin.getClanManager().getClanByPlayer(victim);
        if (victimClan == null) return;
        List<Clan> top = plugin.getClanManager().getTopClans();
        boolean top5 = false;
        for (int i = 0; i < Math.min(top.size(), 5); i++) {
            if (top.get(i).getId().equals(victimClan.getId())) {
                top5 = true;
                break;
            }
        }
        if (top5) {
            plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.CLAN_ASSASSINATION, 1);
        }
    }

    // ─────────────────────────────────────────────
    // ASSIST PAYOUT (33% of killer reward)
    // ─────────────────────────────────────────────

    private void handleAssistPayout(Player killer, Player victim, double killerMoney) {
        Map<UUID, AssistRecord> attackers = assistMap.get(victim.getUniqueId());
        if (attackers == null || plugin.getEconomyManager() == null) return;

        long now = System.currentTimeMillis();
        attackers.forEach((id, rec) -> {
            if (id.equals(killer.getUniqueId()) || (now - rec.lastHitAt) > 15000) return;
            Player assister = Bukkit.getPlayer(id);
            if (assister != null && assister.isOnline()) {
                double assistReward = killerMoney * 0.33;
                plugin.getEconomyManager().deposit(assister, assistReward);
                if (plugin.getPlayerDataManager() != null) {
                    plugin.getPlayerDataManager().addAssist(assister);
                }
                assister.sendMessage(ChatColor.GRAY + "You received " + ChatColor.GREEN + "$" +
                        String.format("%.2f", assistReward) + ChatColor.GRAY + " for assisting in a kill.");
            }
        });
    }

    // ─────────────────────────────────────────────
    // STATTRAK + SET BONUSES
    // ─────────────────────────────────────────────

    private int handleStatTrakAndSetBonuses(Player killer, double baseReward) {
        ItemStack weapon = killer.getItemInHand();
        int updatedStatTrakKills = -1;

        if (weapon != null && weapon.hasItemMeta() && weapon.getItemMeta().hasLore()) {
            // Increment StatTrak inside ItemManager (must call item.setItemMeta internally)
            plugin.getItemManager().incrementStatTrak(weapon);
            Bukkit.getScheduler().runTask(plugin, killer::updateInventory);

            // Read the UPDATED lore from the item (after incrementStatTrak wrote it back)
            ItemMeta updatedMeta = weapon.getItemMeta();
            List<String> updatedLore = updatedMeta != null ? updatedMeta.getLore() : null;

            if (updatedLore != null) {
                for (String line : updatedLore) {
                    String stripped = ChatColor.stripColor(line);
                    if (!stripped.startsWith("StatTrak™ Kills:")) continue;
                    try {
                        int kills = Integer.parseInt(stripped.split(":")[1].trim().replace(",", ""));
                        updatedStatTrakKills = kills;

                        // Milestone broadcast
                        if (kills == 10 || kills == 25 || kills == 50 || kills == 100 ||
                                kills == 250 || kills == 500 || kills == 1000) {

                            String weaponName = updatedMeta.hasDisplayName()
                                    ? ChatColor.stripColor(updatedMeta.getDisplayName())
                                    : weapon.getType().name().replace("_", " ").toLowerCase();

                            Bukkit.broadcastMessage(ChatColor.GOLD + "" + ChatColor.BOLD +
                                    ChatColor.YELLOW + killer.getName() +
                                    ChatColor.GRAY + " reached " + ChatColor.GOLD + kills + " kills " +
                                    ChatColor.GRAY + "with their " + ChatColor.WHITE + weaponName + ChatColor.GRAY + "!");
                            killer.playSound(killer.getLocation(), org.bukkit.Sound.LEVEL_UP, 1f, 2f);
                        }
                    } catch (Exception ignored) {}
                    break;
                }
            }
        }

        // BARBOSSA set bonus: double coin reward
        if (plugin.getSetBonusManager() != null && plugin.getEconomyManager() != null) {
            SetBonus set = plugin.getSetBonusManager().getActiveSet(killer);
            if (set == SetBonus.BARBOSSA) {
                plugin.getEconomyManager().deposit(killer, baseReward);
                double effectivePercent = plugin.getSetBonusManager().getEffectivePercentBonus(killer);
                double extraUpgradePercent = Math.max(0.0D, effectivePercent - set.getBasePercentPoints());
                if (extraUpgradePercent > 0.0D) {
                    plugin.getEconomyManager().deposit(killer, baseReward * (extraUpgradePercent / 100.0D));
                }
                killer.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "[BARBOSSA] " +
                        ChatColor.YELLOW + "Doubled coin reward!");
            }
        }
        return updatedStatTrakKills;
    }

    private String buildKillMessage(Player killer, Player victim, int statTrakKills) {
        ItemStack weapon = killer.getItemInHand();
        String weaponName = "weapon";
        if (weapon != null && weapon.getType() != null) {
            if (weapon.hasItemMeta() && weapon.getItemMeta().hasDisplayName()) {
                weaponName = ChatColor.stripColor(weapon.getItemMeta().getDisplayName());
            } else {
                weaponName = weapon.getType().name().toLowerCase().replace('_', ' ');
            }
        }

        StringBuilder msg = new StringBuilder()
                .append(ChatColor.RED).append(victim.getName())
                .append(ChatColor.GRAY).append(" was killed by ")
                .append(ChatColor.GOLD).append(killer.getName())
                .append(ChatColor.GRAY).append(" with ").append(ChatColor.WHITE).append(weaponName);

        if (statTrakKills > 0) {
            msg.append(ChatColor.DARK_GRAY).append(" [")
                    .append(ChatColor.GOLD).append("ST ").append(statTrakKills)
                    .append(ChatColor.DARK_GRAY).append("]");
        }
        return msg.toString();
    }

    // ─────────────────────────────────────────────────────────────
    // KILLSTREAK MILESTONE TABLE  (Season 2)
    // ─────────────────────────────────────────────────────────────
    // Milestone set used for exact matches; post-1000 every 100 handled below.
    private static final java.util.Set<Integer> STREAK_MILESTONES = new java.util.LinkedHashSet<>(
            java.util.Arrays.asList(5, 10, 25, 50, 75, 100, 150, 200, 300, 500, 750, 1000));

    private void handleKillstreakMilestones(Player killer, int streak) {
        if (streak <= 0) return;

        boolean isMilestone = STREAK_MILESTONES.contains(streak)
                || (streak > 1000 && streak % 100 == 0);
        if (!isMilestone) return;

        double cash = 0;
        int killKeys = 0;
        String[] tagIds = null;
        boolean autoBounty = false;

        switch (streak) {
            case 5:    cash = 200;   killKeys = 0; break;
            case 10:   cash = 500;   killKeys = 1; break;
            case 25:   cash = 1_500; killKeys = 1; break;
            case 50:   cash = 3_000; killKeys = 2; autoBounty = true; break;
            case 75:   cash = 5_000; killKeys = 2; break;
            case 100:  cash = 5_000; killKeys = 3; tagIds = new String[]{"sugar"}; break;
            case 150:  cash = 5_000; killKeys = 3; break;
            case 200:  cash = 5_000; killKeys = 4; break;
            case 300:  cash = 5_000; killKeys = 5; break;
            case 500:  cash = 5_000; killKeys = 6; tagIds = new String[]{"ez"}; break;
            case 750:  cash = 5_000; killKeys = 7; break;
            case 1000: cash = 5_000; killKeys = 8; tagIds = new String[]{"67", "hof2"}; break;
            default:
                if (streak > 1000 && streak % 100 == 0) { cash = 5_000; killKeys = 2; }
                break;
        }

        // Award cash
        if (cash > 0 && plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().deposit(killer, cash);
        }

        // Award kill keys
        if (killKeys > 0 && plugin.getCrateManager() != null) {
            plugin.getCrateManager().giveKey(killer, "kill", killKeys);
        }

        // Auto-bounty at 50 ($500 server-funded, no tax)
        if (autoBounty && plugin.getBountyManager() != null) {
            plugin.getBountyManager().addServerBounty(killer, 500.0, false);
        }

        // Tag grants
        if (tagIds != null && plugin.getChatTagManager() != null) {
            for (String tagId : tagIds) {
                plugin.getChatTagManager().unlockTagViaVoucher(killer, tagId);
            }
        }

        // Broadcast
        broadcastStreak(killer, streak);

        // Personal reward notification
        StringBuilder rewardLine = new StringBuilder();
        rewardLine.append(ChatColor.translateAlternateColorCodes('&', "&6&l» &7Streak reward: "));
        if (cash > 0) rewardLine.append(ChatColor.GREEN).append("$").append(String.format("%.0f", cash));
        if (killKeys > 0) rewardLine.append(ChatColor.GRAY).append(" + ")
                .append(ChatColor.YELLOW).append(killKeys).append("x Kill Key").append(killKeys > 1 ? "s" : "");
        if (autoBounty) rewardLine.append(ChatColor.GRAY).append(" + ").append(ChatColor.RED).append("$500 Bounty placed on you!");
        if (tagIds != null) rewardLine.append(ChatColor.GRAY).append(" + ").append(ChatColor.AQUA).append("Tag(s) unlocked!");
        killer.sendMessage(rewardLine.toString());
        killer.playSound(killer.getLocation(), org.bukkit.Sound.LEVEL_UP, 0.9f, 1.65f);

        // Competitive quest progress on any milestone
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.WIN_KILLSTREAKS, 1);
        }
    }

    private void broadcastStreak(Player killer, int streak) {
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&6&l» &f" + killer.getName() + " &7is on a &6" + streak + " &7killstreak!"));
    }

    // ─────────────────────────────────────────────
    // ASSIST MAP CLEANUP (runs async every 30s)
    // ─────────────────────────────────────────────

    private void cleanupAssistMap() {
        long now = System.currentTimeMillis();
        assistMap.entrySet().removeIf(entry -> {
            entry.getValue().values().removeIf(r -> (now - r.lastHitAt) > 15000);
            return entry.getValue().isEmpty();
        });
    }

    private static class AssistRecord {
        double totalDamage;
        long lastHitAt;
        AssistRecord(double dmg, long time) { this.totalDamage = dmg; this.lastHitAt = time; }
    }
}
