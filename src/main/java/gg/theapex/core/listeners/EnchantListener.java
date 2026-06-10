package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.managers.EnchantManager;
import gg.theapex.core.quests.QuestType;
import org.bukkit.Bukkit;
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
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class EnchantListener implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Long> enchanterClickCooldown = new ConcurrentHashMap<>();

    public EnchantListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // MYSTERY BOOK OPEN + ENCHANTMENT TABLE GUI
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_AIR) return;

        Player    p    = e.getPlayer();
        ItemStack hand = p.getItemInHand();

        // ── Mystery Book open ────────────────────────────────────────────────
        if (hand != null && hand.getType() == Material.BOOK
                && hand.hasItemMeta() && hand.getItemMeta().hasDisplayName()) {

            String name = ChatColor.stripColor(hand.getItemMeta().getDisplayName());
            if (name.contains("Enchantment Book") || name.contains("Mystery Book")) {
                e.setCancelled(true);

                int tier = 1;
                ChatColor tierColor = ChatColor.GREEN;
                String    tierName  = "Common";

                if (name.contains("Rare")) {
                    tier = 2; tierColor = ChatColor.YELLOW; tierName = "Rare";
                } else if (name.contains("Legendary")) {
                    tier = 3; tierColor = ChatColor.GOLD;   tierName = "Legendary";
                }

                // SECURITY: safe stack decrement — prevents 1.8 ghost-item desync
                if (hand.getAmount() > 1) {
                    hand.setAmount(hand.getAmount() - 1);
                } else {
                    p.setItemInHand(new ItemStack(Material.AIR));
                }

                ItemStack reward = plugin.getEnchantManager().getCustomBook(tier);
                if (reward != null) {
                    ItemMeta meta = reward.getItemMeta();
                    if (meta != null && meta.hasDisplayName()) {
                        meta.setDisplayName(tierColor + ChatColor.stripColor(meta.getDisplayName()));
                        reward.setItemMeta(meta);
                    }
                    if (p.getInventory().firstEmpty() != -1) {
                        p.getInventory().addItem(reward);
                    } else {
                        p.getWorld().dropItemNaturally(p.getLocation(), reward);
                    }
                }

                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
                p.sendMessage(ChatColor.GRAY + "You revealed a "
                        + tierColor + ChatColor.BOLD + tierName
                        + ChatColor.GRAY + " Enchantment Scroll!");

                // Force sync update to fix 1.8 hand desync on cancelled interact
                Bukkit.getScheduler().runTask(plugin, p::updateInventory);
                return;
            }
        }

        // ── Enchantment Table → open Enchanter GUI ───────────────────────────
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK
                && e.getClickedBlock() != null
                && e.getClickedBlock().getType() == Material.ENCHANTMENT_TABLE) {

            Location loc = e.getClickedBlock().getLocation();
            if (plugin.getEnchantManager().isTableLocation(loc)) {
                e.setCancelled(true);
                plugin.getEnchantManager().openEnchanterGUI(p);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ENCHANTER GUI CLICK
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler
    public void onGUIClick(InventoryClickEvent e) {
        if (e.getInventory() == null || e.getInventory().getTitle() == null) return;
        if (!e.getInventory().getTitle().equals(EnchantManager.TITLE_ENCHANTER)) return;

        e.setCancelled(true);
        if (e.getRawSlot() >= e.getInventory().getSize()) return; // bottom inv clicks

        Player p = (Player) e.getWhoClicked();
        long now = System.currentTimeMillis();
        long last = enchanterClickCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (now - last < 200L) return;
        enchanterClickCooldown.put(p.getUniqueId(), now);

        int slot = e.getSlot();
        if      (slot == 11) plugin.getEnchantManager().buyBookDirectly(p, 1, 1200);
        else if (slot == 13) plugin.getEnchantManager().buyBookDirectly(p, 2, 3500);
        else if (slot == 15) plugin.getEnchantManager().buyBookDirectly(p, 3, 10000);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // DRAG-DROP BOOK APPLY
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onApply(InventoryClickEvent e) {
        ItemStack book = e.getCursor();
        ItemStack gear = e.getCurrentItem();
        if (book == null || gear == null) return;
        if (book.getType() != Material.ENCHANTED_BOOK) return;
        if (!isValidGear(gear)) return;

        ItemMeta bookMeta = book.getItemMeta();
        if (bookMeta == null || !bookMeta.hasDisplayName() || !bookMeta.hasLore()) return;

        // SECURITY: Prevent anvil exploit — only accept books containing the secret lore line
        boolean isAuthentic = false;
        for (String line : bookMeta.getLore()) {
            if (ChatColor.stripColor(line).equals("Drag & Drop to Apply!")) {
                isAuthentic = true;
                break;
            }
        }
        if (!isAuthentic) return;

        // Resolve which ApexEnchant this book contains
        ApexEnchant foundEnchant = null;
        int         foundLevel   = 1;
        String raw = ChatColor.stripColor(bookMeta.getDisplayName()).trim();
        // AnvilListener titles end with " Book"; strip so level parses as "II" not "II Book"
        if (raw.endsWith(" Book")) {
            raw = raw.substring(0, raw.length() - 5).trim();
        }

        for (ApexEnchant ae : ApexEnchant.values()) {
            String check = ae.getDisplayName();
            if (raw.startsWith(check)) {
                foundEnchant = ae;
                foundLevel   = parseRoman(raw.substring(check.length()).trim());
                break;
            }
        }
        if (foundEnchant == null) return;

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        final ItemStack bookRefund = book.clone();

        // Validate the item type accepts this enchant
        if (!canApply(foundEnchant, gear.getType())) {
            denyApply(p, e, bookRefund);
            p.sendMessage(ChatColor.RED + foundEnchant.getDisplayName() + " cannot be applied to that item!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Check Poison <-> Wither mutual exclusion
        ApexEnchant conflict = getConflict(foundEnchant, gear);
        if (conflict != null) {
            denyApply(p, e, bookRefund);
            p.sendMessage(ChatColor.RED + foundEnchant.getDisplayName()
                    + " cannot be combined with " + conflict.getDisplayName() + " on the same item!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Check per-item enchant cap
        if (!checkCap(foundEnchant, gear)) {
            denyApply(p, e, bookRefund);
            p.sendMessage(ChatColor.RED + "This item has reached its enchantment limit!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Scan existing lore for this enchant
        ItemMeta gearMeta  = gear.getItemMeta();
        List<String> lore  = gearMeta.hasLore() ? new ArrayList<>(gearMeta.getLore()) : new ArrayList<>();
        int existingIndex  = -1;
        int existingLevel  = 0;
        String checkName   = foundEnchant.getDisplayName();

        for (int i = 0; i < lore.size(); i++) {
            String clean = ChatColor.stripColor(lore.get(i)).trim();
            if (clean.startsWith(checkName)) {
                existingIndex = i;
                existingLevel = parseRoman(clean.substring(checkName.length()).trim());
                break;
            }
        }

        // Same merge rules as AnvilListener: higher book replaces; equal level upgrades +1 (I+I=II).
        int applyLevel = foundLevel;
        if (existingIndex != -1) {
            if (foundLevel < existingLevel) {
                denyApply(p, e, bookRefund);
                p.sendMessage(ChatColor.RED + "Item already has "
                        + foundEnchant.getDisplayName() + " " + toRoman(existingLevel) + " or higher!");
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            if (foundLevel == existingLevel) {
                applyLevel = existingLevel + 1;
                if (applyLevel > foundEnchant.getMaxLevel()) {
                    denyApply(p, e, bookRefund);
                    p.sendMessage(ChatColor.RED + foundEnchant.getDisplayName()
                            + " is already max level (" + toRoman(existingLevel) + ")!");
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }
            }
        }

        String newLine = foundEnchant.getRarity().getColor()
                + foundEnchant.getDisplayName() + " " + toRoman(applyLevel);

        if (existingIndex != -1) {
            lore.set(existingIndex, newLine);
            p.sendMessage(ChatColor.GOLD + "Upgraded " + foundEnchant.getDisplayName()
                    + " " + toRoman(existingLevel) + " → " + toRoman(applyLevel));
        } else {
            lore.add(newLine);
            p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD
                    + "Applied " + foundEnchant.getDisplayName() + " " + toRoman(applyLevel));
        }

        gearMeta.setLore(lore);
        gear.setItemMeta(gearMeta);
        e.setCancelled(true);

        // FIX: safe cursor decrement (was wiping cursor to null which causes client desync on 1.8)
        if (book.getAmount() > 1) {
            book.setAmount(book.getAmount() - 1);
            e.setCursor(book);
        } else {
            e.setCursor(new ItemStack(Material.AIR));
        }

        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(p, QuestType.APPLY_ENCHANTS, 1);
        }

        p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1f);
        Bukkit.getScheduler().runTask(plugin, p::updateInventory);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private boolean canApply(ApexEnchant enchant, Material mat) {
        String t = mat.toString();
        switch (enchant.getType()) {
            case WEAPON:    return t.endsWith("SWORD") || t.endsWith("AXE");
            case ARMOR:     return t.endsWith("HELMET") || t.endsWith("CHESTPLATE")
                    || t.endsWith("LEGGINGS") || t.endsWith("BOOTS");
            case BOOTS:     return t.endsWith("BOOTS");
            case BOW:       return t.equals("BOW");
            case FISHING_ROD: return t.equals("FISHING_ROD");
            default:        return false;
        }
    }

    private boolean isValidGear(ItemStack item) {
        if (item == null) return false;
        String t = item.getType().toString();
        return t.endsWith("SWORD")  || t.endsWith("AXE")
                || t.endsWith("HELMET") || t.endsWith("CHESTPLATE")
                || t.endsWith("LEGGINGS") || t.endsWith("BOOTS")
                || t.equals("BOW")      || t.equals("FISHING_ROD");
    }

    /** Poison and Wither are mutually exclusive. */
    private ApexEnchant getConflict(ApexEnchant incoming, ItemStack gear) {
        if (!gear.hasItemMeta() || !gear.getItemMeta().hasLore()) return null;
        if (incoming == ApexEnchant.POISON) {
            for (String line : gear.getItemMeta().getLore()) {
                if (ChatColor.stripColor(line).trim().startsWith(ApexEnchant.WITHER.getDisplayName())) {
                    return ApexEnchant.WITHER;
                }
            }
        }
        if (incoming == ApexEnchant.WITHER) {
            for (String line : gear.getItemMeta().getLore()) {
                if (ChatColor.stripColor(line).trim().startsWith(ApexEnchant.POISON.getDisplayName())) {
                    return ApexEnchant.POISON;
                }
            }
        }
        return null;
    }

    /**
     * 1.8 drag-drop can consume the cursor book even when the click is cancelled — refund explicitly.
     * Delayed addItem is a fallback only when the book is missing from both cursor and inventory.
     */
    private void denyApply(Player p, InventoryClickEvent e, ItemStack bookRefund) {
        e.setCancelled(true);
        ItemStack refund = bookRefund.clone();
        e.setCursor(refund);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (hasSimilarBook(p.getItemOnCursor(), refund) || hasSimilarBookInInventory(p, refund)) {
                p.updateInventory();
                return;
            }
            HashMap<Integer, ItemStack> leftover = p.getInventory().addItem(refund.clone());
            for (ItemStack drop : leftover.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), drop);
            }
            p.updateInventory();
        });
    }

    private boolean hasSimilarBook(ItemStack stack, ItemStack refund) {
        return stack != null && stack.getType() == Material.ENCHANTED_BOOK && stack.isSimilar(refund);
    }

    private boolean hasSimilarBookInInventory(Player p, ItemStack refund) {
        for (ItemStack slot : p.getInventory().getContents()) {
            if (hasSimilarBook(slot, refund)) return true;
        }
        return false;
    }

    /** Max custom enchants per gear piece (must match {@link AnvilListener}). */
    private static final int MAX_CUSTOM_ENCHANTS = 5;

    private boolean checkCap(ApexEnchant incoming, ItemStack gear) {
        if (!gear.hasItemMeta() || !gear.getItemMeta().hasLore()) return true;
        int cap = MAX_CUSTOM_ENCHANTS;
        int count  = 0;
        String checkName = incoming.getDisplayName();

        for (String line : gear.getItemMeta().getLore()) {
            String clean = ChatColor.stripColor(line).trim();
            if (clean.isEmpty()) continue;
            for (ApexEnchant ae : ApexEnchant.values()) {
                if (clean.startsWith(ae.getDisplayName())) {
                    if (!ae.getDisplayName().equals(checkName)) count++;
                    break;
                }
            }
        }
        return count < cap;
    }

    private int parseRoman(String s) {
        if (s == null || s.trim().isEmpty()) return 1;
        s = s.trim().toUpperCase();
        if (s.equals("I"))   return 1;
        if (s.equals("II"))  return 2;
        if (s.equals("III")) return 3;
        if (s.equals("IV"))  return 4;
        if (s.equals("V"))   return 5;
        try { return Integer.parseInt(s); } catch (NumberFormatException ex) { return 1; }
    }

    private String toRoman(int n) {
        if (n == 1) return "I";
        if (n == 2) return "II";
        if (n == 3) return "III";
        return String.valueOf(n);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        enchanterClickCooldown.remove(e.getPlayer().getUniqueId());
    }
}
