package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class EnchantAdminCommand implements CommandExecutor {
    private final ApexCore plugin;

    public EnchantAdminCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        // 1. HELP GUI (Public)
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            plugin.getEnchantManager().openHelpGUI(p);
            return true;
        }

        // --- ADMIN CHECKS ---
        if (!p.hasPermission("apex.admin")) {
            p.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }


        // --- 2. SET TABLE ---
        if (args[0].equalsIgnoreCase("settable")) {
            if (args.length < 2) {
                p.sendMessage(ChatColor.RED + "Usage: /ce settable <tier>");
                return true;
            }

            String tier = args[1].toLowerCase();
            // Validate tier
            if (!tier.equals("common") && !tier.equals("rare") && !tier.equals("legendary")) {
                p.sendMessage(ChatColor.RED + "Invalid tier. Use common, rare, or legendary.");
                return true;
            }

            Block target = p.getTargetBlock((Set<Material>) null, 5);
            if (target == null || target.getType() != Material.ENCHANTMENT_TABLE) {
                p.sendMessage(ChatColor.RED + "Look at an Enchantment Table.");
                return true;
            }

            plugin.getEnchantManager().setTableLocation(target.getLocation(), tier);
            p.sendMessage(ChatColor.GREEN + "Set " + tier + " table!");
            return true;
        }

        // 3. GIVE COMMAND (Admin)
        // Usage: /ce give <player> <enchant> <level>
        if (args[0].equalsIgnoreCase("give")) {
            if (args.length < 4) {
                p.sendMessage(ChatColor.RED + "Usage: /ce give <player> <enchant> <level>");
                return true;
            }

            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                p.sendMessage(ChatColor.RED + "Player not found.");
                return true;
            }

            String enchantName = args[2];
            int level;

            try {
                level = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                p.sendMessage(ChatColor.RED + "Level must be a number.");
                return true;
            }

            // Find Enchant
            ApexEnchant selected = null;
            for (ApexEnchant ae : ApexEnchant.values()) {
                // Check against Enum Name (SPEED_BOOST) or Display Name (Speed)
                if (ae.name().equalsIgnoreCase(enchantName) ||
                        ae.getName().replace(" ", "").equalsIgnoreCase(enchantName)) {
                    selected = ae;
                    break;
                }
            }

            if (selected == null) {
                p.sendMessage(ChatColor.RED + "Invalid enchant name.");
                return true;
            }

            if (level > selected.getMaxLevel()) level = selected.getMaxLevel();

            // Generate Book
            ItemStack book = createAdminBook(selected, level);
            target.getInventory().addItem(book);

            p.sendMessage(ChatColor.GREEN + "Gave " + selected.getDisplayName(level) + " Book to " + target.getName());
            return true;
        }

        return true;
    }

    // CORRECT VERSION:
    private ItemStack createAdminBook(ApexEnchant enchant, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();

        int rarityTier = enchant.getRarityTier();
        String color = (rarityTier == 1 ? "&a" : (rarityTier == 2 ? "&e" : "&6"));

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                color + enchant.getDisplayName(level) + " Book"));

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");

        for (String line : enchant.getDescriptionLines()) {
            lore.add(ChatColor.GOLD + line);
        }

        lore.add("");
        lore.add(ChatColor.YELLOW + "Drag 'n Drop to Apply!");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");

        meta.setLore(lore);
        book.setItemMeta(meta);
        return book;
    }

}