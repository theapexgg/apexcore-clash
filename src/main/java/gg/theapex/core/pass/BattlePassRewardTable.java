package gg.theapex.core.pass;

import gg.theapex.core.ApexCore;
import gg.theapex.core.pets.PetType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds and validates battle pass payout commands (YAML + default tiers).
 */
public final class BattlePassRewardTable {

    private BattlePassRewardTable() {}

    public static List<String> freeCommands(int level) {
        int eco = 350 + level * 22;
        List<String> cmds = new ArrayList<>();
        if (level == 100) {
            cmds.add("eco give %player% 7000");
            cmds.add("crate key %player% event 1");
            cmds.add("crate key %player% spring 1");
            return cmds;
        }
        if (level % 10 == 0) {
            String key = milestoneKey(level);
            cmds.add("crate key %player% " + key + " 1");
            cmds.add("eco give %player% " + (1500 + level * 30));
            return cmds;
        }
        if (level % 5 == 0) {
            if ((level / 5) % 2 == 0) {
                cmds.add("giveitem exp_bottles_8 %player%");
            } else {
                cmds.add("giveitem combatweb %player%");
            }
            cmds.add("eco give %player% " + (700 + level * 18));
            return cmds;
        }
        cmds.add("eco give %player% " + eco);
        return cmds;
    }

    public static String freeName(int level) {
        if (level == 100) return "&6&lSeason Capstone";
        if (level % 10 == 0) return "&e&lTier " + level + " Milestone";
        if (level % 5 == 0) return ((level / 5) % 2 == 0) ? "&7&lXP Booster" : "&7&lCombat Utility Bundle";
        return "&7&lProgress Reward";
    }

    public static Material freeIcon(int level) {
        if (level == 100) return Material.EMERALD;
        if (level % 10 == 0) return Material.TRIPWIRE_HOOK;
        if (level % 5 == 0) return ((level / 5) % 2 == 0) ? Material.EXP_BOTTLE : Material.WEB;
        return Material.INK_SACK;
    }

    public static List<String> premiumCommands(int level) {
        int eco = 950 + level * 26;
        List<String> cmds = new ArrayList<>();
        if (level == 100) {
            cmds.add("crate key %player% apex 2");
            cmds.add("giveitem voucher_apex_monthly %player%");
            cmds.add("giveitem set_immortal_random %player%");
            cmds.add("eco give %player% 15000");
            cmds.add("mobcoins give %player% 250");
            return cmds;
        }
        if (level % 10 == 0) {
            switch (level) {
                case 10:
                    cmds.add("giveitem rename %player%");
                    cmds.add("giveitem stattrak %player%");
                    break;
                case 20:
                    cmds.add("crate key %player% spring 1");
                    cmds.add("crate key %player% event 1");
                    break;
                case 30:
                    cmds.add("giveitem set_blackbeard_random %player%");
                    break;
                case 40:
                    cmds.add("giveitem set_barbossa_random %player%");
                    break;
                case 50:
                    cmds.add("giveitem set_armando_random %player%");
                    cmds.add("giveitem vault_unlocker %player%");
                    break;
                case 60:
                    cmds.add("giveitem set_aether_random %player%");
                    break;
                case 70:
                    cmds.add("giveitem set_immortal_random %player%");
                    break;
                case 80:
                    cmds.add("giveitem set_davy_jones_random %player%");
                    break;
                case 90:
                    cmds.add("giveitem voucher_special_kit %player%");
                    cmds.add("giveitem voucher_apex_monthly %player%");
                    break;
                default:
                    break;
            }
            cmds.add("eco give %player% " + (2200 + level * 35));
            cmds.add("mobcoins give %player% " + (55 + level / 2));
            return cmds;
        }
        if (level % 5 == 0) {
            int slot = (level / 5 - 1) % 10;
            switch (slot) {
                case 0: cmds.add("giveitem rename %player%"); break;
                case 1: cmds.add("giveitem stattrak %player%"); break;
                case 2: cmds.add("giveitem pot_strength2_burst %player%"); break;
                case 3: cmds.add("giveitem pot_hyper %player%"); break;
                case 4: cmds.add("giveitem pot_strength3 %player%"); break;
                case 5: cmds.add("giveitem vault_unlocker %player%"); break;
                case 6: cmds.add("giveitem setbox_spring %player%"); break;
                case 7: cmds.add("giveitem setbox_easter %player%"); break;
                case 8: cmds.add("giveitem damagesword %player%"); break;
                default: cmds.add("giveitem p4u3_piece %player%"); break;
            }
            cmds.add("eco give %player% " + (1600 + level * 28));
            cmds.add("mobcoins give %player% " + (30 + level / 3));
            return cmds;
        }
        cmds.add("eco give %player% " + eco);
        cmds.add("mobcoins give %player% " + (14 + level / 6));
        return cmds;
    }

    public static String premiumName(int level) {
        if (level == 100) return "&6&lAPEX+ Grand Prize";
        if (level % 10 == 0) {
            switch (level) {
                case 10: return "&6&lPremium Utility Pack";
                case 20: return "&6&lPremium Key Bundle";
                case 30: return "&6&lBlackbeard Set Piece";
                case 40: return "&6&lBarbossa Set Piece";
                case 50: return "&6&lArmando Set Piece";
                case 60: return "&6&lAether Set Piece";
                case 70: return "&6&lImmortal Set Piece";
                case 80: return "&6&lDavy Jones Set Piece";
                case 90: return "&6&lSpecial Loadout Pack";
                default: return "&6&lPremium Milestone";
            }
        }
        if (level % 5 == 0) {
            switch ((level / 5 - 1) % 10) {
                case 0: return "&6&lRename Item Token";
                case 1: return "&6&lStatTrak Module";
                case 2: return "&6&lTitan Stimulant";
                case 3: return "&6&lAPEX Stim";
                case 4: return "&6&lRage Serum";
                case 5: return "&6&lPrivate Vault Unlocker";
                case 6: return "&6&lSpring Set Box";
                case 7: return "&6&lEaster Set Box";
                case 8: return "&6&lEnhanced PvP Sword (+5%)";
                default: return "&6&lP4U3 Random Piece";
            }
        }
        return "&6&lAPEX+ Boost";
    }

    public static Material premiumIcon(int level) {
        if (level == 100) return Material.NETHER_STAR;
        if (level % 10 == 0) {
            switch (level) {
                case 10: return Material.PAPER;
                case 20: return Material.TRIPWIRE_HOOK;
                case 30: return Material.DIAMOND_CHESTPLATE;
                case 40: return Material.DIAMOND_CHESTPLATE;
                case 50: return Material.DIAMOND_CHESTPLATE;
                case 60: return Material.DIAMOND_CHESTPLATE;
                case 70: return Material.DIAMOND_CHESTPLATE;
                case 80: return Material.DIAMOND_CHESTPLATE;
                case 90: return Material.PAPER;
                default: return Material.TRIPWIRE_HOOK;
            }
        }
        if (level % 5 == 0) {
            switch ((level / 5 - 1) % 10) {
                case 0: return Material.PAPER;
                case 1: return Material.NAME_TAG;
                case 2: return Material.POTION;
                case 3: return Material.POTION;
                case 4: return Material.POTION;
                case 5: return Material.PAPER;
                case 6: return Material.CHEST;
                case 7: return Material.CHEST;
                case 8: return Material.DIAMOND_SWORD;
                default: return Material.DIAMOND_CHESTPLATE;
            }
        }
        return Material.GOLD_INGOT;
    }

    private static String milestoneKey(int level) {
        switch (level) {
            case 10: case 30: return "vote";
            case 20: case 70: return "kill";
            case 40: case 80: return "event";
            case 50: case 90: return "spring";
            case 60: return "koth";
            default: return "vote";
        }
    }

    /** Returns null when valid, otherwise a player-safe error reason. */
    public static String validateCommand(ApexCore plugin, String rawCmd) {
        if (rawCmd == null || rawCmd.trim().isEmpty()) return null;
        String[] parts = rawCmd.trim().split("\\s+");
        if (parts.length == 0) return null;

        if (parts[0].equalsIgnoreCase("crate") && parts.length >= 3 && parts[1].equalsIgnoreCase("key")) {
            if (parts.length < 5) return "Invalid crate key command.";
            String crateId = parts[3].toLowerCase(Locale.ROOT);
            if (plugin.getCrateManager().getCrate(crateId) == null) {
                return "Unknown crate type: " + crateId;
            }
            return null;
        }

        if (parts[0].equalsIgnoreCase("pet") && parts.length >= 2 && parts[1].equalsIgnoreCase("give")) {
            if (parts.length < 5) return "Invalid pet give command.";
            try {
                PetType.valueOf(parts[3].toUpperCase(Locale.ROOT));
                int lvl = Integer.parseInt(parts[4]);
                if (lvl < 1 || lvl > 3) return "Invalid pet level.";
            } catch (Exception ex) {
                return "Invalid pet type or level.";
            }
            return null;
        }

        if (parts[0].equalsIgnoreCase("mobcoins") && parts.length >= 2
                && (parts[1].equalsIgnoreCase("give") || parts[1].equalsIgnoreCase("add"))) {
            if (parts.length < 4) return "Invalid mobcoins command.";
            try {
                int amount = Integer.parseInt(parts[3]);
                if (amount <= 0) return "Invalid mobcoin amount.";
            } catch (NumberFormatException ex) {
                return "Invalid mobcoin amount.";
            }
            return null;
        }

        return null;
    }

    public static boolean executeCommand(ApexCore plugin, Player player, String rawCmd) {
        String cmd = rawCmd.replace("%player%", player.getName()).trim();
        String[] parts = cmd.split("\\s+");
        if (parts.length == 0) return true;

        if (parts[0].equalsIgnoreCase("mobcoins") && parts.length >= 4
                && (parts[1].equalsIgnoreCase("give") || parts[1].equalsIgnoreCase("add"))) {
            Player target = Bukkit.getPlayerExact(parts[2]);
            if (target == null || !target.isOnline()) return false;
            int amount = Integer.parseInt(parts[3]);
            plugin.getPlayerDataManager().addMobCoins(target.getUniqueId(), amount);
            target.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                    "&6&lAPEX &8» &7You received &6" + amount + " &eMobCoins&7!"));
            return true;
        }

        if (parts[0].equalsIgnoreCase("crate") && parts.length >= 5 && parts[1].equalsIgnoreCase("key")) {
            Player target = Bukkit.getPlayerExact(parts[2]);
            if (target == null || !target.isOnline()) return false;
            String crateId = parts[3].toLowerCase(Locale.ROOT);
            int amount = Integer.parseInt(parts[4]);
            if (plugin.getCrateManager().getCrate(crateId) == null) return false;
            plugin.getCrateManager().giveKey(target, crateId, amount);
            return true;
        }

        if (parts[0].equalsIgnoreCase("pet") && parts.length >= 5 && parts[1].equalsIgnoreCase("give")) {
            Player target = Bukkit.getPlayerExact(parts[2]);
            if (target == null || !target.isOnline()) return false;
            PetType type = PetType.valueOf(parts[3].toUpperCase(Locale.ROOT));
            int level = Integer.parseInt(parts[4]);
            ItemStack pet = plugin.getPetManager().createPetItem(type, level);
            target.getInventory().addItem(pet);
            target.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                    "&6&lPET &8» &aYou received a &lLvl " + level + " " + type.name() + " Pet&a!"));
            return true;
        }

        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }
}
