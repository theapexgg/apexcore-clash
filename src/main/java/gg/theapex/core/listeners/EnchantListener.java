package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class EnchantListener implements Listener {

    private final ApexCore plugin;

    public EnchantListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    // 1. INTERACT HANDLER (Tables & Mystery Books)
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_AIR) return;

        Player p = e.getPlayer();
        ItemStack hand = p.getItemInHand();

        // --- A. MYSTERY BOOK REVEAL ---
        if (hand != null && hand.getType() == Material.BOOK && hand.hasItemMeta() && hand.getItemMeta().hasDisplayName()) {
            String name = ChatColor.stripColor(hand.getItemMeta().getDisplayName());

            // Check for Mystery Books
            if (name.contains("Enchantment Book")) {
                e.setCancelled(true);

                // 1. Determine Tier & Color
                int tier = 1;
                ChatColor tierColor = ChatColor.GREEN;
                String tierName = "Common";

                if (name.contains("Rare")) {
                    tier = 2;
                    tierColor = ChatColor.YELLOW;
                    tierName = "Rare";
                } else if (name.contains("Legendary")) {
                    tier = 3;
                    tierColor = ChatColor.RED;
                    tierName = "Legendary";
                }

                // 2. Consume Item
                if (hand.getAmount() > 1) {
                    hand.setAmount(hand.getAmount() - 1);
                } else {
                    p.setItemInHand(new ItemStack(Material.AIR));
                }

                // 3. Generate Reward
                ItemStack rewardBook = plugin.getEnchantManager().getCustomBook(tier);

                // --- FIX STARTS HERE ---
                ItemMeta meta = rewardBook.getItemMeta();
                if (meta != null && meta.hasDisplayName()) {
                    String rawName = ChatColor.stripColor(meta.getDisplayName());
                    meta.setDisplayName(tierColor + rawName);
                    rewardBook.setItemMeta(meta);
                }
                // --- FIX ENDS HERE ---

                // 4. Give Reward
                if (p.getInventory().firstEmpty() != -1) {
                    p.getInventory().addItem(rewardBook);
                } else {
                    p.getWorld().dropItemNaturally(p.getLocation(), rewardBook);
                }

                // 5. FX
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
                p.sendMessage(ChatColor.GRAY + "You revealed a " + tierColor + ChatColor.BOLD + tierName + ChatColor.GRAY + " Enchantment Scroll!");
                return;
            }
        }

        // --- B. ENCHANTMENT TABLE INTERACTION ---
        if (e.getClickedBlock() != null && e.getClickedBlock().getType() == Material.ENCHANTMENT_TABLE) {
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
                Location loc = e.getClickedBlock().getLocation();

                // Logic for Tiered Tables
                if (plugin.getEnchantManager().isTableLocation(loc, "common")) {
                    e.setCancelled(true);
                    plugin.getEnchantManager().buyBookDirectly(p, 1, 15);
                } else if (plugin.getEnchantManager().isTableLocation(loc, "rare")) {
                    e.setCancelled(true);
                    plugin.getEnchantManager().buyBookDirectly(p, 2, 30);
                } else if (plugin.getEnchantManager().isTableLocation(loc, "legendary")) {
                    e.setCancelled(true);
                    plugin.getEnchantManager().buyBookDirectly(p, 3, 50);
                }
                // If not registered, let it pass (opens vanilla GUI)
            }
        }
    } // <--- Only one brace here now.

    // =========================================================================
    // 2. HELP GUI HANDLER
    // =========================================================================
    @EventHandler
    public void onHelpGuiClick(InventoryClickEvent e) {
        if (e.getView().getTitle().equals(ChatColor.DARK_GRAY + "Enchantment Guide")) {
            e.setCancelled(true);
            // Example: Back button logic
            if (e.getRawSlot() == 22) { // Adjust slot if needed based on your GUI layout
                Player p = (Player) e.getWhoClicked();
                p.closeInventory();
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
            }
        }
    }

    // =========================================================================
    // 3. APPLY BOOKS (Drag & Drop Logic)
    // =========================================================================
    @EventHandler
    public void onApply(InventoryClickEvent e) {
        if (e.getCursor() == null || e.getCurrentItem() == null) return;
        ItemStack book = e.getCursor();
        ItemStack gear = e.getCurrentItem();

        if (book.getType() != Material.ENCHANTED_BOOK) return;
        if (!isValidGear(gear)) return;

        ItemMeta bookMeta = book.getItemMeta();
        if (bookMeta == null || !bookMeta.hasDisplayName()) return;

        ApexEnchant foundEnchant = null;
        int foundLevel = 1;

        String displayName = ChatColor.stripColor(bookMeta.getDisplayName());
        if (displayName != null && displayName.endsWith(" Book")) { // Strict check to avoid renaming items acting as books
            String rawName = displayName.replace(" Book", "").trim(); // Remove suffix

            for (ApexEnchant ae : ApexEnchant.values()) {
                // We strip color to match raw strings
                String checkName = ChatColor.stripColor(ae.getDisplayName());

                // StartsWith allows "Speed II" to match "Speed"
                if (rawName.startsWith(checkName)) {
                    foundEnchant = ae;
                    String roman = rawName.substring(checkName.length()).trim();
                    foundLevel = parseRoman(roman);
                    break;
                }
            }
        }

        if (foundEnchant == null) return;

        Player p = (Player) e.getWhoClicked();

        if (!canApply(foundEnchant, gear.getType())) {
            p.sendMessage(ChatColor.RED + "The " + foundEnchant.getDisplayName() + " enchant cannot be applied to this item!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        ItemMeta gearMeta = gear.getItemMeta();
        List<String> lore = gearMeta.hasLore() ? gearMeta.getLore() : new ArrayList<>();

        int existingIndex = -1;
        int existingLevel = 0;

        String checkDisplayName = ChatColor.stripColor(foundEnchant.getDisplayName());

        for (int i = 0; i < lore.size(); i++) {
            String line = ChatColor.stripColor(lore.get(i)).trim();
            if (line.startsWith(checkDisplayName)) {
                existingIndex = i;
                String romanPart = line.substring(checkDisplayName.length()).trim();
                existingLevel = parseRoman(romanPart);
                break;
            }
        }

        String appliedLine = foundEnchant.getRarity().getColor() + foundEnchant.getDisplayName() + " " + toRoman(foundLevel);

        if (existingIndex != -1) {
            if (foundLevel <= existingLevel) {
                p.sendMessage(ChatColor.RED + "Item already has " + foundEnchant.getDisplayName() + " " + toRoman(existingLevel) + " or higher!");
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            lore.set(existingIndex, appliedLine);
            p.sendMessage(ChatColor.GOLD + "Upgraded " + foundEnchant.getDisplayName() + " " + toRoman(existingLevel) + " -> " + toRoman(foundLevel));
        } else {
            lore.add(appliedLine);
            p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "Applied " + foundEnchant.getDisplayName() + " " + toRoman(foundLevel));
        }

        gearMeta.setLore(lore);
        gear.setItemMeta(gearMeta);

        e.setCancelled(true);
        e.setCursor(new ItemStack(Material.AIR));
        p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1f);
    }

    // =========================================================================
    // 4. HELPERS
    // =========================================================================

    private boolean canApply(ApexEnchant enchant, Material itemType) {
        String name = enchant.getName().replace("_", "").replace("-", "").toLowerCase();
        String type = itemType.toString();

        if (name.equals("plasma") || name.equals("lifesteal") ||
                name.equals("guillotine") || name.equals("trapped") || name.equals("bleed")) {
            return type.endsWith("_SWORD") || type.endsWith("_AXE");
        }

        if (name.equals("insulation") || name.equals("armored") ||
                name.equals("reinforced") || name.equals("reflective") || name.equals("overload")) {
            return type.endsWith("_HELMET") || type.endsWith("_CHESTPLATE") ||
                    type.endsWith("_LEGGINGS") || type.endsWith("_BOOTS");
        }

        if (name.equals("flash") || name.equals("bunny")) {
            return type.endsWith("_BOOTS");
        }

        if (name.equals("wellfed")) {
            return type.endsWith("_HELMET");
        }

        return false;
    }

    private boolean isValidGear(ItemStack item) {
        if (item == null) return false;
        String type = item.getType().toString();
        return type.endsWith("_SWORD") || type.endsWith("_AXE") ||
                type.endsWith("_HELMET") || type.endsWith("_CHESTPLATE") ||
                type.endsWith("_LEGGINGS") || type.endsWith("_BOOTS") ||
                type.equals("BOW");
    }

    private int parseRoman(String roman) {
        if (roman == null) return 0;
        roman = roman.trim().toUpperCase();
        if (roman.isEmpty()) return 0;
        try {
            return Integer.parseInt(roman);
        } catch (NumberFormatException ignored) {}
        int total = 0;
        int prev = 0;
        for (int i = roman.length() - 1; i >= 0; i--) {
            int val = romanCharValue(roman.charAt(i));
            if (val == 0) return 0;
            if (val < prev) total -= val;
            else {
                total += val;
                prev = val;
            }
        }
        return total;
    }

    private int romanCharValue(char c) {
        switch (c) {
            case 'I': return 1;
            case 'V': return 5;
            case 'X': return 10;
            case 'L': return 50;
            case 'C': return 100;
            case 'D': return 500;
            case 'M': return 1000;
            default: return 0;
        }
    }

    private String toRoman(int num) {
        if (num <= 0) return "I";
        int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] numerals = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder sb = new StringBuilder();
        int n = num;
        for (int i = 0; i < values.length; i++) {
            while (n >= values[i]) {
                n -= values[i];
                sb.append(numerals[i]);
            }
        }
        return sb.toString();
    }
}
