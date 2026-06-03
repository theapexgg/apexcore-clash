package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

public class ApexPassManager {

    private final ApexCore plugin;
    private final Map<Integer, PassLevel> passLevels = new HashMap<>();
    private File customConfigFile;
    private FileConfiguration customConfig;

    public ApexPassManager(ApexCore plugin) {
        this.plugin = plugin;
        loadRewardsConfig();
    }

    public void loadRewardsConfig() {
        passLevels.clear();
        File battlepass = new File(plugin.getDataFolder(), "battlepass_rewards.yml");
        File legacy = new File(plugin.getDataFolder(), "season1_rewards.yml");

        if (!battlepass.exists()) {
            if (legacy.exists()) {
                try {
                    Files.copy(legacy.toPath(), battlepass.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    plugin.getLogger().info("[ApexPass] Migrated season1_rewards.yml -> battlepass_rewards.yml");
                } catch (IOException ex) {
                    plugin.getLogger().log(Level.WARNING, "[ApexPass] Could not migrate to battlepass_rewards.yml: " + ex.getMessage(), ex);
                }
            }
            if (!battlepass.exists()) {
                plugin.saveResource("battlepass_rewards.yml", false);
            }
        }
        customConfigFile = battlepass;
        customConfig = YamlConfiguration.loadConfiguration(customConfigFile);

        if (customConfig.contains("levels")) {
            for (String key : customConfig.getConfigurationSection("levels").getKeys(false)) {
                int level = Integer.parseInt(key);

                PassReward free = parseReward("levels." + level + ".free");
                PassReward premium = parseReward("levels." + level + ".premium");
                sanitizeRewardEconomy(level, false, free);
                sanitizeRewardEconomy(level, true, premium);

                passLevels.put(level, new PassLevel(free, premium));
            }
        }
        ensureDefaultTiers();
        plugin.getLogger().info("Loaded " + passLevels.size() + " Battle Pass Tiers.");
    }

    private void ensureDefaultTiers() {
        for (int level = 1; level <= 100; level++) {
            PassLevel existing = passLevels.get(level);
            PassReward free = existing != null ? existing.free : null;
            PassReward premium = existing != null ? existing.premium : null;

            if (free == null) {
                free = createDefaultReward(level, false);
            }
            if (premium == null) {
                premium = createDefaultReward(level, true);
            }
            passLevels.put(level, new PassLevel(free, premium));
        }
    }

    private PassReward createDefaultReward(int level, boolean premium) {
        if (premium) {
            List<String> commands = new ArrayList<>();
            if (level % 10 == 0) {
                commands.add("crate key %player% legendary 1");
                commands.add("eco give %player% " + (2200 + (level * 18)));
                return new PassReward(color("&6&lLegendary Tier Cache"), Material.NETHER_STAR, commands);
            }
            if (level % 5 == 0) {
                commands.add("crate key %player% rare 2");
                commands.add("eco give %player% " + (1200 + (level * 12)));
                return new PassReward(color("&6&lPremium Key Bundle"), Material.TRIPWIRE_HOOK, commands);
            }
            commands.add("eco give %player% " + (320 + (level * 6)));
            commands.add("mobcoins add %player% 20");
            return new PassReward(color("&6&lAPEX+ Boost Pack"), Material.GOLD_INGOT, commands);
        }

        List<String> commands = new ArrayList<>();
        if (level % 10 == 0) {
            commands.add("crate key %player% rare 1");
            commands.add("eco give %player% " + (1400 + (level * 10)));
            return new PassReward(color("&eMilestone Reward"), Material.EMERALD, commands);
        }
        if (level % 5 == 0) {
            commands.add("giveitem exp_bottles_8 %player%");
            commands.add("eco give %player% " + (700 + (level * 8)));
            return new PassReward(color("&7Tier Booster Pack"), Material.EXP_BOTTLE, commands);
        }
        commands.add("eco give %player% " + (220 + (level * 4)));
        return new PassReward(color("&7Progress Reward"), Material.INK_SACK, commands);
    }

    private PassReward parseReward(String path) {
        if (!customConfig.contains(path)) return null;
        String name = color(customConfig.getString(path + ".name", "&7Mystery Reward"));
        Material icon = Material.matchMaterial(customConfig.getString(path + ".icon", "CHEST"));
        List<String> commands = customConfig.getStringList(path + ".commands");
        return new PassReward(name, icon, commands);
    }

    /**
     * Economy safety rail: prevent accidental pass files from dumping huge cash.
     * This clamps only "eco give %player% <amount>" commands.
     */
    private void sanitizeRewardEconomy(int level, boolean premium, PassReward reward) {
        if (reward == null || reward.commands == null || reward.commands.isEmpty()) return;
        int cap = maxEcoPerTier(level, premium);
        for (int i = 0; i < reward.commands.size(); i++) {
            String raw = reward.commands.get(i);
            if (raw == null) continue;
            String[] parts = raw.trim().split("\\s+");
            if (parts.length < 4) continue;
            if (!parts[0].equalsIgnoreCase("eco") || !parts[1].equalsIgnoreCase("give")) continue;
            if (!parts[2].equalsIgnoreCase("%player%")) continue;
            try {
                int amount = Integer.parseInt(parts[3]);
                int clamped = Math.max(0, Math.min(amount, cap));
                if (clamped != amount) {
                    parts[3] = String.valueOf(clamped);
                    reward.commands.set(i, String.join(" ", parts));
                    plugin.getLogger().warning("[ApexPass] Clamped eco reward at level " + level
                            + (premium ? " premium" : " free") + " from $" + amount + " to $" + clamped);
                }
            } catch (NumberFormatException ignored) {
                // leave non-standard economy command untouched
            }
        }
    }

    private int maxEcoPerTier(int level, boolean premium) {
        if (premium) {
            if (level % 10 == 0) return 4200;
            if (level % 5 == 0) return 2600;
            return 1400;
        }
        if (level % 10 == 0) return 2600;
        if (level % 5 == 0) return 1700;
        return 800;
    }

    public Material getRewardIcon(int level, boolean isPremium) {
        PassLevel pl = passLevels.get(level);
        if (pl == null) return isPremium ? Material.GOLD_INGOT : Material.EXP_BOTTLE;
        PassReward reward = isPremium ? pl.premium : pl.free;
        return (reward != null && reward.icon != null) ? reward.icon : Material.CHEST;
    }

    public String getRewardName(int level, boolean isPremium) {
        PassLevel pl = passLevels.get(level);
        if (pl == null) return isPremium ? "&6Premium Loot" : "&7Basic Loot";
        PassReward reward = isPremium ? pl.premium : pl.free;
        return (reward != null) ? reward.name : "&7Hidden Loot";
    }

    public void claimSingleReward(Player p, int level, boolean isPremium) {
        PassLevel pl = passLevels.get(level);
        if (pl == null) return;

        PassReward reward = isPremium ? pl.premium : pl.free;
        if (reward == null || reward.commands == null) return;
        if (isPremium && !plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId())) return;

        if (isPremium) {
            if (plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), level)) return;
        } else {
            if (plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), level)) return;
        }

        // Execute commands first; persist claim only after the loop (no thrown errors).
        // Note: dispatchCommand often returns false even when a plugin handled the command — do not treat false as failure.
        for (String cmd : reward.commands) {
            if (cmd == null || cmd.trim().isEmpty()) continue;
            String formattedCmd = cmd.replace("%player%", p.getName()).trim();
            try {
                boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formattedCmd);
                if (!ok) {
                    plugin.getLogger().info("[ApexPass] dispatch returned false (level " + level
                            + (isPremium ? " premium" : " free") + "): " + formattedCmd);
                }
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE, "[ApexPass] Command threw (level " + level
                        + (isPremium ? " premium" : " free") + "): " + formattedCmd, t);
                p.sendMessage(color("&c&lAPEX Pass &8» &7Reward payout failed for level &e" + level
                        + "&7. Check console."));
                return;
            }
        }

        if (isPremium) {
            plugin.getPlayerDataManager().setPremiumRewardClaimed(p.getUniqueId(), level);
        } else {
            plugin.getPlayerDataManager().setPassRewardClaimed(p.getUniqueId(), level);
        }

        p.sendMessage(color("&6&lAPEX Pass &8&l» &7Claimed &f" + reward.name + " &7from level &e" + level));
        p.playSound(p.getLocation(), (level % 10 == 0) ? Sound.LEVEL_UP : Sound.ORB_PICKUP, 1f, 1.5f);
    }

    public void tryClaimReward(Player p) {
        int currentLevel = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        boolean hasPlus = plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId());
        int count = 0;

        for (int i = 1; i <= currentLevel; i++) {
            if (passLevels.containsKey(i)) {
                if (!plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), i)) {
                    claimSingleReward(p, i, false);
                    count++;
                }
                if (hasPlus && !plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), i)) {
                    claimSingleReward(p, i, true);
                    count++;
                }
            }
        }

        if (count == 0) p.sendMessage(ChatColor.RED + "No new rewards to claim!");
        else p.sendMessage(color("&aClaimed &e" + count + " &arewards!"));
    }

    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static class PassLevel {
        PassReward free, premium;
        public PassLevel(PassReward free, PassReward premium) { this.free = free; this.premium = premium; }
    }

    private static class PassReward {
        String name;
        Material icon;
        List<String> commands;
        public PassReward(String name, Material icon, List<String> commands) {
            this.name = name; this.icon = icon; this.commands = commands;
        }
    }
}
