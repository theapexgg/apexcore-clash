package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.enums.ApexEnchant.EnchantType;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class AnvilListener implements Listener {

    private final ApexCore plugin;

    public AnvilListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvilInteract(InventoryClickEvent e) {
        if (e.getInventory() == null || e.getInventory().getType() != InventoryType.ANVIL) return;

        // Clicking result slot (Taking item)
        if (e.getRawSlot() == 2) {
            handleResultClick(e);
            return;
        }

        // Run calculation 1 tick later when items change to ensure input slots update
        new BukkitRunnable() {
            @Override
            public void run() {
                updateAnvilResult(e.getInventory());
            }
        }.runTaskLater(plugin, 1L);
    }

    private void updateAnvilResult(Inventory inv) {
        ItemStack first = inv.getItem(0);
        ItemStack second = inv.getItem(1);

        if (first == null || second == null || first.getType() == Material.AIR || second.getType() == Material.AIR) {
            return;
        }

        // --- VALIDITY CHECKS ---
        boolean isBookMerge = second.getType() == Material.ENCHANTED_BOOK;
        boolean isSameItem = first.getType() == second.getType();

        // Must be Same Item OR Book Merge to proceed
        if (!isSameItem && !isBookMerge) {
            return;
        }

        // Create Result
        ItemStack result = createMergedItem(first, second);

        if (result != null) {
            // Apply cost to lore for visibility (Visual Only)
            int cost = calculateRepairCost(first, second);
            ItemMeta meta = result.getItemMeta();
            List<String> lore = meta.hasLore() ? meta.getLore() : new ArrayList<>();
            meta.setLore(lore);
            result.setItemMeta(meta);

            inv.setItem(2, result);

            // Sync inventory to client to prevent ghost items
            if (!inv.getViewers().isEmpty()) {
                plugin.getServer().getScheduler().runTask(plugin, () ->
                        ((Player) inv.getViewers().get(0)).updateInventory());
            }
        }
    }

    private void handleResultClick(InventoryClickEvent e) {
        ItemStack result = e.getCurrentItem();
        if (result == null || result.getType() == Material.AIR) return;
        if (!(e.getWhoClicked() instanceof Player)) return;

        Player p = (Player) e.getWhoClicked();

        // Prevent placing items into result slot (exploit prevention)
        if (e.getCursor() != null && e.getCursor().getType() != Material.AIR) {
            e.setCancelled(true);
            return;
        }

        Inventory inv = e.getInventory();
        ItemStack left = inv.getItem(0);
        ItemStack right = inv.getItem(1);

        if (left != null && right != null) {
            e.setCancelled(true);

            // --- XP COST CHECK ---
            int cost = calculateRepairCost(left, right);

            if (p.getLevel() < cost && p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                p.sendMessage(ChatColor.RED + "You need " + cost + " XP levels to repair this!");
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }

            // --- GIVE ITEM LOGIC (Fixes "Eating" Bug) ---

            // Remove the temporary XP lore we added in updateAnvilResult
            ItemStack finalResult = result.clone();
            ItemMeta meta = finalResult.getItemMeta();
            List<String> lore = meta.getLore();

            if (lore != null && !lore.isEmpty()) {
                // Remove last 2 lines (Spacer + Cost) safely
                // Iterate backwards or check specifically for your cost format
                for (int i = 0; i < 2; i++) {
                    if (!lore.isEmpty()) {
                        String lastLine = lore.get(lore.size() - 1);
                        if (lastLine.contains("XP Cost") || lastLine.isEmpty()) {
                            lore.remove(lore.size() - 1);
                        }
                    }
                }
                meta.setLore(lore);
                finalResult.setItemMeta(meta);
            }

            boolean success = false;

            if (e.isShiftClick()) {
                // Try to add to inventory directly
                HashMap<Integer, ItemStack> leftover = p.getInventory().addItem(finalResult);
                if (leftover.isEmpty()) {
                    success = true;
                } else {
                    p.sendMessage(ChatColor.RED + "Inventory full!");
                }
            } else {
                // Cursor click
                p.setItemOnCursor(finalResult);
                success = true;
            }

            if (success) {
                // Deduct XP
                if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                    p.setLevel(p.getLevel() - cost);
                    p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1f);
                }

                // --- SMART CONSUMPTION LOGIC ---
                // Check if this was a material repair (e.g. Diamond Sword + Diamond)
                // Logic: Right item is NOT a book/tool, Left IS a tool, and we repaired durability.
                boolean isMaterialRepair = right.getType() != Material.ENCHANTED_BOOK
                        && !isRepairable(right.getType()) // Ensure right input isn't a weapon/armor
                        && left.getType().getMaxDurability() > 0;

                if (isMaterialRepair) {
                    // Calculate how many materials were used
                    // Vanilla 1.8: 1 Material = 25% of Max Durability
                    int damageRepaired = left.getDurability() - result.getDurability();
                    // If damageRepaired is positive, we used materials
                    if (damageRepaired > 0) {
                        int maxDurability = left.getType().getMaxDurability();
                        double durabilityPerMaterial = maxDurability * 0.25;

                        // Ceil ensures we take 1 item for 1-25%, 2 for 26-50%, etc.
                        int materialsNeeded = (int) Math.ceil(damageRepaired / durabilityPerMaterial);

                        // Clamp to stack size (shouldn't happen in valid vanilla logic but safe to do)
                        materialsNeeded = Math.min(materialsNeeded, right.getAmount());

                        if (right.getAmount() > materialsNeeded) {
                            right.setAmount(right.getAmount() - materialsNeeded);
                            inv.setItem(1, right); // Update slot with remaining items
                        } else {
                            inv.setItem(1, null); // Consumed all
                        }
                    } else {
                        // If no durability changed (e.g. just renaming with material present?), clear it to be safe or keep it?
                        // Vanilla usually doesn't allow material presence without repair.
                        // We will consume 1 if uncertain to prevent infinite renaming exploits with 1 diamond.
                        inv.setItem(1, null);
                    }
                } else {
                    // Standard Merge (Sword + Sword) or Book (Sword + Book) -> Consume both fully
                    inv.setItem(1, null);
                }

                inv.setItem(0, null); // Input item always consumed
                inv.setItem(2, null); // Result taken

                // Final sync for 1.8 clients
                p.updateInventory();
            }
        }
    }


    private int calculateRepairCost(ItemStack target, ItemStack sacrifice) {
        int cost = 0;
        // Base cost for using anvil
        cost += 1;

        // Cost for repair amount
        if (isRepairable(target.getType()) && target.getDurability() > 0) {
            cost += 2;
        }

        // Cost for enchants
        Map<Object, Integer> sacrificeEnchants = new HashMap<>();
        loadEnchants(sacrifice, sacrificeEnchants);

        for (Map.Entry<Object, Integer> entry : sacrificeEnchants.entrySet()) {
            int level = entry.getValue();
            Object enchant = entry.getKey();

            // Higher cost for higher tier enchants
            if (enchant instanceof ApexEnchant) {
                ApexEnchant ae = (ApexEnchant) enchant;
                cost += (level * ae.getTier());
            } else {
                cost += level;
            }
        }

        return Math.min(cost, 40); // Vanilla cap is 40
    }

    /**
     * CORE LOGIC: Repairs durability AND merges enchants
     */
    private ItemStack createMergedItem(ItemStack target, ItemStack sacrifice) {
        ItemStack result = target.clone();

        // --- 1. REPAIR DURABILITY ---
        if (target.getType() == sacrifice.getType() && isRepairable(target.getType())) {
            short maxDurability = target.getType().getMaxDurability();
            int damageTarget = target.getDurability();
            int damageSacrifice = sacrifice.getDurability();

            int sacrificeRemaining = maxDurability - damageSacrifice;
            int bonus = (int) (maxDurability * 0.12); // 12% repair bonus (Vanilla behavior)

            int newDamage = damageTarget - (sacrificeRemaining + bonus);
            if (newDamage < 0) newDamage = 0;

            result.setDurability((short) newDamage);
        }

        // --- 2. MERGE ENCHANTS ---
        // Using Object key to handle both Enchantment (Vanilla) and ApexEnchant (Custom)
        Map<Object, Integer> targetEnchants = new HashMap<>();
        Map<Object, Integer> sacrificeEnchants = new HashMap<>();

        loadEnchants(target, targetEnchants);
        loadEnchants(sacrifice, sacrificeEnchants);

        // Merge Sacrifice -> Target (Logic: I + I = II)
        for (Map.Entry<Object, Integer> entry : sacrificeEnchants.entrySet()) {
            Object enchant = entry.getKey();
            int level = entry.getValue();

            // Check Compatibility
            if (!canApply(enchant, result.getType())) continue;

            mergeIntoMap(targetEnchants, enchant, level);
        }

        // --- 3. APPLY TO RESULT ---
        ItemMeta meta = result.getItemMeta();

        // Clear old NBT enchants to prevent duplicates
        for (Enchantment e : meta.getEnchants().keySet()) {
            meta.removeEnchant(e);
        }

        if (meta instanceof EnchantmentStorageMeta) {
            for (Enchantment e : ((EnchantmentStorageMeta) meta).getStoredEnchants().keySet()) {
                ((EnchantmentStorageMeta) meta).removeStoredEnchant(e);
            }
        }

        // Clear old Lore (rebuild from map)
        meta.setLore(new ArrayList<>());
        List<String> newLore = new ArrayList<>();

        // A. Apply Vanilla Enchants to NBT
        for (Map.Entry<Object, Integer> entry : targetEnchants.entrySet()) {
            if (entry.getKey() instanceof Enchantment) {
                Enchantment ench = (Enchantment) entry.getKey();
                int level = entry.getValue();

                if (result.getType() == Material.ENCHANTED_BOOK) {
                    ((EnchantmentStorageMeta) meta).addStoredEnchant(ench, level, true);
                } else {
                    meta.addEnchant(ench, level, true);
                }
            }
        }

        // B. Rebuild Lore (Custom Enchants + Formatting)
        List<ApexEnchant> sortedCustoms = new ArrayList<>();
        for (Object key : targetEnchants.keySet()) {
            if (key instanceof ApexEnchant) sortedCustoms.add((ApexEnchant) key);
        }

        // Sort Tier 3 -> Tier 1 (Legendary enchants at top)
        sortedCustoms.sort((a, b) -> Integer.compare(b.getTier(), a.getTier()));

        // --- SPECIAL HANDLING FOR BOOKS ---
        if (result.getType() == Material.ENCHANTED_BOOK && !sortedCustoms.isEmpty()) {
            // Rebuild "Official Book" Format
            ApexEnchant primary = sortedCustoms.get(0);
            int lvl = targetEnchants.get(primary);

            // 1. Set Title with Color!
            // Format: "§aFlash I Book"
            String rarityColor = getRarityColor(primary);
            meta.setDisplayName(rarityColor + primary.getDisplayName(lvl) + " Book");

            // 2. Add Description (Simulate EnchantManager format)
            newLore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");
            for (String line : primary.getDescriptionLines()) {
                newLore.add(ChatColor.GOLD + line);
            }
            newLore.add("");
            newLore.add(ChatColor.YELLOW + "Drag 'n Drop to Apply!");
            newLore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");

        } else {
            // --- STANDARD ITEM FORMAT ---
            for (ApexEnchant ae : sortedCustoms) {
                int level = targetEnchants.get(ae);
                String color = getRarityColor(ae);
                newLore.add(color + ae.getDisplayName(level));
            }
            // Preserve extra lore (Soulbound, Stats, Kill counters, etc.)
            List<String> originalExtras = extractExtraLore(target);
            newLore.addAll(originalExtras);
        }

        // Reset Repair Cost to keep anvil usage cheap (Competitive standard)
        if (meta instanceof Repairable) {
            ((Repairable) meta).setRepairCost(0);
        }

        meta.setLore(newLore);
        result.setItemMeta(meta);

        return result;
    }

    /**
     * ✅ ROBUST UPGRADE LOGIC
     * I + I = II
     * I + II = II
     * II + I = II
     */
    /**
     * ✅ ROBUST UPGRADE LOGIC (PREMIUM FIX)
     * Respects existing "God" levels (P5, U5) while maintaining vanilla limits for new creations.
     */
    private void mergeIntoMap(Map<Object, Integer> map, Object key, int incomingLevel) {
        int vanillaMax = getMaxLevel(key); // e.g., 4 for Protection
        int current = map.getOrDefault(key, 0);

        // KEY FIX: If the item already has P5, or we are merging P5, the limit becomes 5.
        // This prevents the "Clamp Down" that was ruining your boots.
        int effectiveLimit = Math.max(vanillaMax, Math.max(current, incomingLevel));

        int newLevel = current;

        // 1. Upgrade if incoming is higher
        if (incomingLevel > current) {
            newLevel = incomingLevel;
        }
        // 2. Upgrade if equal (Combine)
        else if (incomingLevel == current) {
            newLevel = current + 1;
        }

        // 3. Cap at Effective Limit
        // If we have P5 (current) + Air, limit is 5. P5 remains P5.
        // If we have P4 (current) + P4 (incoming), limit is 4 (vanilla). P5 is blocked (unless you want P5 craftable).
        if (newLevel > effectiveLimit) {
            newLevel = effectiveLimit;
        }

        // 4. Update Map
        if (newLevel > 0) {
            map.put(key, newLevel);
        }
    }


    private boolean canApply(Object enchant, Material mat) {
        if (mat == Material.ENCHANTED_BOOK) return true; // Books hold everything

        if (enchant instanceof ApexEnchant) {
            ApexEnchant ae = (ApexEnchant) enchant;
            String type = mat.toString();

            if (ae.getType() == EnchantType.ARMOR) {
                return type.endsWith("_HELMET") || type.endsWith("_CHESTPLATE") ||
                        type.endsWith("_LEGGINGS") || type.endsWith("_BOOTS");
            }

            if (ae.getType() == EnchantType.WEAPON) {
                return type.endsWith("_SWORD") || type.endsWith("_AXE") || type.equals("BOW");
            }

            if (ae.getType() == EnchantType.TOOL) {
                return type.endsWith("_PICKAXE") || type.endsWith("_SPADE") ||
                        type.endsWith("_AXE") || type.endsWith("_HOE");
            }
        }
        return true;
    }

    private boolean isRepairable(Material type) {
        short max = type.getMaxDurability();
        return max > 0 && type != Material.ENCHANTED_BOOK;
    }

    // --- UTILS ---

    private int getMaxLevel(Object key) {
        if (key instanceof ApexEnchant) return ((ApexEnchant) key).getMaxLevel();
        if (key instanceof Enchantment) return ((Enchantment) key).getMaxLevel();
        return 5;
    }

    private void loadEnchants(ItemStack item, Map<Object, Integer> map) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();

        // 1. Vanilla Enchants (Item NBT)
        if (meta.hasEnchants()) {
            for (Map.Entry<Enchantment, Integer> entry : meta.getEnchants().entrySet()) {
                mergeIntoMap(map, entry.getKey(), entry.getValue());
            }
        }

        // 2. Stored Enchants (Book NBT)
        if (meta instanceof EnchantmentStorageMeta) {
            for (Map.Entry<Enchantment, Integer> entry : ((EnchantmentStorageMeta) meta).getStoredEnchants().entrySet()) {
                mergeIntoMap(map, entry.getKey(), entry.getValue());
            }
        }

        // 3. Custom Enchants (Lore)
        if (meta.hasLore()) {
            for (String line : meta.getLore()) {
                ApexEnchant ae = parseEnchantFromLore(line);
                if (ae != null) {
                    int level = parseLevelFromLore(line, ae);
                    if (!map.containsKey(ae)) {
                        // Trust the item's lore level. If it says "Overdrive X" and max is V, keep X.
                        map.put(ae, level);
                    } else {
                        mergeIntoMap(map, ae, level);
                    }
                }
            }
        }

        // 4. Custom Enchants (Display Name - SPECIAL CASE FOR BOOKS)
        if (item.getType() == Material.ENCHANTED_BOOK && meta.hasDisplayName()) {
            String dn = meta.getDisplayName();
            // Clean suffix " Book" if present
            if (dn.endsWith(" Book")) {
                dn = dn.substring(0, dn.length() - 5);
            }

            ApexEnchant ae = parseEnchantFromLore(dn);
            if (ae != null) {
                int level = parseLevelFromLore(dn, ae);
                if (!map.containsKey(ae)) {
                    // Trust the item's lore level. If it says "Overdrive X" and max is V, keep X.
                    map.put(ae, level);
                } else {
                    mergeIntoMap(map, ae, level);
                }
            }
        }
    }

    private ApexEnchant parseEnchantFromLore(String line) {
        String stripped = ChatColor.stripColor(line).trim();
        if (stripped.isEmpty()) return null;

        String lowerStripped = stripped.toLowerCase();

        for (ApexEnchant ae : ApexEnchant.values()) {
            String display = ChatColor.stripColor(ae.getDisplayName()).trim();
            if (lowerStripped.startsWith(display.toLowerCase())) return ae;

            String name = ae.getName().trim();
            if (lowerStripped.startsWith(name.toLowerCase())) return ae;
        }
        return null;
    }

    private int parseLevelFromLore(String line, ApexEnchant ae) {
        String stripped = ChatColor.stripColor(line).trim();
        String lowerStripped = stripped.toLowerCase();

        String display = ChatColor.stripColor(ae.getDisplayName()).trim();
        String name = ae.getName().trim();

        String suffix = "";

        if (lowerStripped.startsWith(display.toLowerCase())) {
            if (stripped.length() > display.length()) {
                suffix = stripped.substring(display.length()).trim();
            }
        } else if (lowerStripped.startsWith(name.toLowerCase())) {
            if (stripped.length() > name.length()) {
                suffix = stripped.substring(name.length()).trim();
            }
        }

        if (suffix.isEmpty()) return 1;
        return parseRoman(suffix);
    }

    private List<String> extractExtraLore(ItemStack item) {
        List<String> extra = new ArrayList<>();
        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return extra;

        for (String line : item.getItemMeta().getLore()) {
            if (parseEnchantFromLore(line) == null) {
                // If it is NOT a custom enchant, we check if it is part of the "Book Format"
                // If it IS book format (drag 'n drop text), we skip it so we don't duplicate it
                if (item.getType() == Material.ENCHANTED_BOOK) {
                    String s = ChatColor.stripColor(line).trim();
                    if (s.contains("Drag 'n Drop") || s.contains("-----") || s.isEmpty()) continue;
                }
                extra.add(line);
            }
        }
        return extra;
    }

    private String getRarityColor(ApexEnchant ae) {
        if (ae.getTier() == 1) return "§a";
        if (ae.getTier() == 2) return "§e";
        return "§6";
    }

    private int parseRoman(String roman) {
        roman = roman.trim();
        if (roman.equalsIgnoreCase("I")) return 1;
        if (roman.equalsIgnoreCase("II")) return 2;
        if (roman.equalsIgnoreCase("III")) return 3;
        if (roman.equalsIgnoreCase("IV")) return 4;
        if (roman.equalsIgnoreCase("V")) return 5;
        try { return Integer.parseInt(roman); } catch (NumberFormatException e) { return 1; }
    }
}
