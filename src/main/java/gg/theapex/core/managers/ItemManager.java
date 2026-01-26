package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;

public class ItemManager implements Listener {

    private final ApexCore plugin;
    private final Set<UUID> renameSessions = new HashSet<>();

    public ItemManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    //                                ITEM BUILDERS
    // =========================================================================

    /**
     * Creates a valid, sellable player head.
     * Call this inside your PlayerDeathListener when a player dies.
     */
    public ItemStack createHead(String owner) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();

        meta.setOwner(owner);
        meta.setDisplayName(ChatColor.GOLD + owner + "'s Head");

        // Competitive Integrity: This specific lore line is required to sell the head.
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Value: " + ChatColor.GREEN + "$50");
        meta.setLore(lore);

        skull.setItemMeta(meta);
        return skull;
    }

    public ItemStack getClassUnlocker(String className) {
        String displayClass = className.substring(0, 1).toUpperCase() + className.substring(1).toLowerCase();

        ItemStack item = new ItemStack(Material.MAGMA_CREAM);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + displayClass + " Class Unlock");

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to permanently unlock");
        lore.add(ChatColor.GRAY + "access to the " + ChatColor.YELLOW + displayClass + ChatColor.GRAY + " class.");
        lore.add("");
        meta.setLore(lore);

        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getStatTrak() {
        ItemStack item = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "StatTrak™ Module");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Apply to a weapon to track kills.");
        lore.add(ChatColor.YELLOW + "Drag & Drop onto sword/axe/bow.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getRenameToken() {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "Rename Token");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to rename your held item.");
        lore.add(ChatColor.GRAY + "Supports color codes (&e, &a, etc).");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getSupplySignal() {
        ItemStack signal = new ItemStack(Material.REDSTONE_TORCH_ON);
        ItemMeta meta = signal.getItemMeta();
        meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "Supply Signal");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Place on the ground to call a Supply Drop!");
        lore.add(ChatColor.YELLOW + "Chest locked for YOU for 7s.");
        meta.setLore(lore);
        signal.setItemMeta(meta);
        return signal;
    }

    /**
     * Creates a redeemable Apex Pass item.
     * Right-click consumes and activates Apex Pass for the user (free track).
     * Store rank data in lore for retrieval - follows rank nametag pattern.
     */
    public ItemStack createApexPass() {
        ItemStack pass = new ItemStack(Material.BLAZE_ROD);  // Distinct from other items (not paper/book/net)
        ItemMeta meta = pass.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "APEX Battle Pass");

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------" );
        lore.add(ChatColor.GRAY + "Right-click to redeem");
        lore.add(ChatColor.YELLOW + "· " + ChatColor.BOLD + " APEX Battle Pass");  // Hidden ID line for handleApexPass() detection/retrieval
        meta.setLore(lore);

        pass.setItemMeta(meta);
        return pass;
    }


    public ItemStack getKothFlare() {
        ItemStack item = new ItemStack(Material.REDSTONE_TORCH_ON);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.DARK_RED + "" + ChatColor.BOLD + "KoTH Signal Flare");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Consumable Event Starter.");
        lore.add(ChatColor.RED + "Right-Click to force start a KoTH!");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createBankNote(int amount) {
        ItemStack note = new ItemStack(Material.PAPER);
        ItemMeta meta = note.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Bank Note ($" + amount + ")");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to cash in.");
        lore.add(ChatColor.YELLOW + "Redeems for $" + amount + " instantly.");
        meta.setLore(lore);
        note.setItemMeta(meta);
        return note;
    }

    public ItemStack createXPBottle(int xpAmount) {
        ItemStack bottle = new ItemStack(Material.EXP_BOTTLE);
        ItemMeta meta = bottle.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "XP Bottle (" + xpAmount + " XP)");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to convert to Experience.");
        lore.add(ChatColor.YELLOW + "Contains " + xpAmount + " Experience Levels.");
        lore.add("");
        lore.add(ChatColor.GRAY + "Crafted via /withdrawxp");
        meta.setLore(lore);
        bottle.setItemMeta(meta);
        return bottle;
    }

    public ItemStack getCombatWeb(int amount) {
        ItemStack item = new ItemStack(Material.WEB, amount);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.RED + "Combat Web");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Place anywhere to temporarily");
        lore.add(ChatColor.GRAY + "trap enemies.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getRareCombatWeb(int amount) {
        ItemStack item = new ItemStack(Material.WEB, amount);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lRare Combat Web"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Places a 3x3 web field");
        lore.add(ChatColor.GRAY + "(bottom layer only)");
        lore.add(ChatColor.RED + "Much rarer than regular webs!");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getMysteryBook(String tier) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        String color = "&f";
        if (tier.equalsIgnoreCase("Rare")) color = "&b";
        if (tier.equalsIgnoreCase("Legendary")) color = "&6";

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', color + "&l" + tier + " Enchantment Book"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-Click to reveal a random");
        lore.add(ChatColor.GRAY + tier + " tier enchantment.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createRankNametag(String rank) {
        ItemStack nametag = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = nametag.getItemMeta();

        // Pretty display name
        String displayName = getRankDisplayName(rank);
        meta.setDisplayName(displayName);

        List<String> lore = new ArrayList<>();
        // Parse key - must start with "Redeemable for "
        lore.add(ChatColor.GRAY + "Redeemable for " + ChatColor.BOLD + rank.toUpperCase() + ChatColor.GRAY + " Rank");
        lore.add(ChatColor.YELLOW + "Duration: " + ChatColor.WHITE + "30 Days"); // NEW
        lore.add("");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------------");
        lore.add(ChatColor.GRAY + "Right-click to activate!");

        meta.setLore(lore);
        nametag.setItemMeta(meta);
        return nametag;
    }


    private String getRankDisplayName(String rank) {
        String lower = rank.toLowerCase();
        switch (lower) {
            case "serpent": return ChatColor.GREEN + "" + ChatColor.BOLD + "SERPENT RANK (30d)";
            case "vanguard": return ChatColor.WHITE + "" + ChatColor.BOLD + "VANGUARD RANK (30d)";
            case "apex": return ChatColor.GOLD + "" + ChatColor.BOLD + "APEX RANK (30d)";
            default: return ChatColor.GOLD + "" + ChatColor.BOLD + rank.toUpperCase() + " RANK (30d)";
        }
    }

    // =========================================================================
    //                                LISTENERS
    // =========================================================================

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player p = e.getPlayer();
        ItemStack hand = p.getItemInHand();

        if (hand == null || hand.getType() == Material.AIR || !hand.hasItemMeta() || !hand.getItemMeta().hasDisplayName()) return;

        String name = ChatColor.stripColor(hand.getItemMeta().getDisplayName());

        // 1. XP Bottle
       // if (hand.getType() == Material.EXP_BOTTLE && name.startsWith("XP Bottle (")) {
        //    e.setCancelled(true);
       //     handleXPBottle(p, hand);
       //     return;
       // }

        // 8. Apex Pass
        if (hand.getType() == Material.BLAZE_ROD &&
                name.equals("APEX Battle Pass")) {
            e.setCancelled(true);
            handleApexPass(p, hand);
            return;
        }


        // 1. Rank Nametag (Updated logic)
        if (hand.getType() == Material.NAME_TAG && hand.getItemMeta().hasLore()) {
            List<String> lore = hand.getItemMeta().getLore();
            if (!lore.isEmpty()) {
                String line0 = ChatColor.stripColor(lore.get(0));
                if (line0.startsWith("Redeemable for ")) {
                    e.setCancelled(true);
                    // Parse "Redeemable for SERPENT Rank" -> "serpent"
                    String rankPart = line0.substring("Redeemable for ".length());
                    String rank = rankPart.split(" Rank")[0].trim().toLowerCase();
                    handleRankNametag(p, hand, rank);
                    return;
                }
            }
        }

        // 3. Bank Note
        if (hand.getType() == Material.PAPER && name.startsWith("Bank Note ($")) {
            e.setCancelled(true);
            handleBankNote(p, hand);
            return;
        }

        // 4. Rename Token
        if (hand.getType() == Material.PAPER && name.equals("Rename Token")) {
            e.setCancelled(true);
            startRenameSession(p);
            p.sendMessage(ChatColor.YELLOW + "Now switch to the item you want to rename and chat the name!");
            return;
        }

        // 5. KoTH Flare
// 5. KoTH Flare - SECURE CHECK
        if (hand.getType() == Material.REDSTONE_TORCH_ON) {
            if (hand.hasItemMeta() && hand.getItemMeta().hasLore()) {

                List<String> lore = hand.getItemMeta().getLore();
                // We check for a specific, unchangeable line in the lore.
                // Players CANNOT add lore via Anvils, so this is safe.
                if (lore.contains(ChatColor.GRAY + "Consumable Event Starter.")) {

                    e.setCancelled(true); // Prevent placing the torch block

                    if (plugin.getKothManager().isRunning()) {
                        p.sendMessage(ChatColor.RED + "A KoTH is already running!");
                        return;
                    }

                    // Remove 1 item safely
                    if (hand.getAmount() > 1) {
                        hand.setAmount(hand.getAmount() - 1);
                    } else {
                        p.setItemInHand(null);
                    }

                    plugin.getKothManager().startKoth();

                    Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                            "&6&lKing of The Hill &8» &e" + p.getName() + " &7used a &6KoTH Flare &7to force start KoTH!"));

                    p.playSound(p.getLocation(), Sound.FIREWORK_LAUNCH, 1f, 1f);
                    return;
                }
            }
        }


        // 6. Mystery Books
        if (hand.getType() == Material.BOOK && name.contains("Enchantment Book")) {
            e.setCancelled(true);
            int tierInt = 1;
            if (name.contains("Rare")) tierInt = 2;
            if (name.contains("Legendary")) tierInt = 3;

            consumeItem(p, hand);
            ItemStack book = plugin.getEnchantManager().getCustomBook(tierInt);
            if (p.getInventory().firstEmpty() != -1) {
                p.getInventory().addItem(book);
            } else {
                p.getWorld().dropItemNaturally(p.getLocation(), book);
                p.sendMessage(ChatColor.RED + "Inventory full! Book dropped.");
            }
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            p.sendMessage(ChatColor.GREEN + "You revealed a Tier " + tierInt + " Custom Book!");
            return;
        }

        // 7. Class Unlocker (Generic)
        if (hand.getType() == Material.MAGMA_CREAM && name.endsWith("Class Unlock")) {
            e.setCancelled(true);
            String className = name.split(" ")[0]; // "Bard Class Unlock" -> "Bard"
            handleClassUnlock(p, hand, className);
            return;
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        ItemStack module = e.getCursor();
        ItemStack weapon = e.getCurrentItem();

        if (module != null && module.getType() == Material.NAME_TAG && module.hasItemMeta() &&
                ChatColor.stripColor(module.getItemMeta().getDisplayName()).equals("StatTrak™ Module")) {

            if (weapon != null && isValidWeapon(weapon.getType())) {
                e.setCancelled(true);

                ItemMeta meta = weapon.getItemMeta();
                List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();

                for (String line : lore) {
                    if (ChatColor.stripColor(line).startsWith("StatTrak™")) {
                        Player p = (Player) e.getWhoClicked();
                        p.sendMessage(ChatColor.RED + "Weapon already has StatTrak™!");
                        return;
                    }
                }

                lore.add(ChatColor.GOLD + "StatTrak™ Kills: " + ChatColor.WHITE + "0");
                meta.setLore(lore);
                weapon.setItemMeta(meta);
                e.setCursor(new ItemStack(Material.AIR));

                Player p = (Player) e.getWhoClicked();
                p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 2f);
                p.sendMessage(ChatColor.GOLD + "✓ StatTrak™ Module applied!");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        if (renameSessions.contains(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
            // Run sync to safely modify inventory
            Bukkit.getScheduler().runTask(plugin, () -> handleRename(e.getPlayer(), e.getMessage()));
        }
    }

    // =========================================================================
    //                                LOGIC
    // =========================================================================

    private void handleRankNametag(Player p, ItemStack hand, String rank) {
        if (rank.isEmpty()) {
            p.sendMessage(ChatColor.RED + "§cInvalid rank item!");
            return;
        }

        // FIXED: 30-Day Temp Rank
        String command = "lp user " + p.getName() + " parent addtemp " + rank + " 30d replace";
        // "replace" ensures it doesn't stack indefinitely if re-redeemed (optional, safe for 1.8 LP)
        // If "replace" errors on your LP version, remove it: "... 30d" works fine.

        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);

        consumeItem(p, hand);
        p.sendMessage(ChatColor.GREEN + "§a✦ Redeemed §6" + rank.toUpperCase() + " §aRank for 30 Days!");
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
        Bukkit.broadcastMessage(ChatColor.GRAY + "§7" + p.getName() + " §6redeemed §l" + rank.toUpperCase() + "§6 (30d)!");
    }


    private void handleApexPass(Player p, ItemStack hand) {
        UUID uuid = p.getUniqueId();
        if (plugin.getPlayerDataManager().hasApexPlus(uuid)) {
            p.sendMessage(ChatColor.RED + "You already own APEX Pass!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        consumeItem(p, hand);

        // Activate Apex Pass
        plugin.getPlayerDataManager().setApexPlus(uuid, true);

        // Premium unlock announcement (consistent with other systems)
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------"));
        p.sendMessage(ChatColor.GOLD + ChatColor.BOLD.toString() + "  CONGRATULATIONS!");
        p.sendMessage(ChatColor.YELLOW + "  You have unlocked " + ChatColor.BOLD + "APEX+ PASS");
        p.sendMessage(ChatColor.GRAY + "  Type " + ChatColor.YELLOW + "/pass" + ChatColor.GRAY + " to claim rewards!");
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------"));

        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
    }




    private void handleClassUnlock(Player p, ItemStack hand, String className) {
        String permissionNode = "apex.class." + className.toLowerCase();

        if (p.hasPermission(permissionNode)) {
            p.sendMessage(ChatColor.RED + "You already have the " + className + " class unlocked!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        consumeItem(p, hand);
        // Execute Console Command for LuckPerms (Persists perm)
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                "lp user " + p.getName() + " permission set " + permissionNode + " true");

        p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&6&lUNLOCKED! &eYou now have access to the &6" + className + " &eclass."));
        p.playSound(p.getLocation(), Sound.WITHER_SHOOT, 0.5f, 1.5f);
    }

    public boolean isRenameSession(Player p) {
        return renameSessions.contains(p.getUniqueId());
    }

    public void startRenameSession(Player p) {
        if (renameSessions.contains(p.getUniqueId())) {
            p.sendMessage(ChatColor.RED + "Already renaming!");
            return;
        }
        renameSessions.add(p.getUniqueId());
        p.sendMessage(ChatColor.GREEN + "✓ Hold your target item and type its new name in chat!");
        p.sendMessage(ChatColor.GRAY + "(& codes work) Type 'cancel' to abort.");
    }

    public void handleRename(Player p, String msg) {
        UUID uuid = p.getUniqueId();
        if (!renameSessions.contains(uuid)) return;

        renameSessions.remove(uuid);

        if (msg.trim().equalsIgnoreCase("cancel")) {
            p.sendMessage(ChatColor.RED + "Rename cancelled.");
            return;
        }

        ItemStack hand = p.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            p.sendMessage(ChatColor.RED + "Hold the item to rename!");
            return;
        }

        if (!takeRenameToken(p)) {
            p.sendMessage(ChatColor.RED + "No Rename Token found!");
            return;
        }

        ItemMeta meta = hand.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', msg));
        hand.setItemMeta(meta);

        p.sendMessage(ChatColor.GREEN + "✓ Item renamed!");
        p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1.2f);
    }

    private boolean takeRenameToken(Player p) {
        for (ItemStack item : p.getInventory().getContents()) {
            if (item != null && item.getType() == Material.PAPER && item.hasItemMeta() &&
                    ChatColor.stripColor(item.getItemMeta().getDisplayName()).equals("Rename Token")) {
                if (item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                } else {
                    p.getInventory().remove(item);
                }
                return true;
            }
        }
        return false;
    }

    private void handleXPBottle(Player p, ItemStack hand) {
        String name = ChatColor.stripColor(hand.getItemMeta().getDisplayName());

        try {
            int start = name.indexOf("(") + 1;
            int end = name.indexOf(" XP)");
            if (start < 1 || end < 0 || end <= start) {
                p.sendMessage(ChatColor.RED + "Invalid XP Bottle!");
                return;
            }

            String xpStr = name.substring(start, end).trim();
            int xpAmount = Integer.parseInt(xpStr);

            p.giveExp(xpAmount);
            consumeItem(p, hand);
            p.sendMessage(ChatColor.GREEN + "✦ +" + xpAmount + " XP!");
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);

        } catch (Exception ex) {
            p.sendMessage(ChatColor.RED + "Invalid XP Bottle format.");
        }
    }

    private void handleBankNote(Player p, ItemStack hand) {
        String name = ChatColor.stripColor(hand.getItemMeta().getDisplayName());
        try {
            String amountStr = name.split("\\$")[1].replace(")", "").trim();
            int amount = Integer.parseInt(amountStr.split(" ")[0]);

            plugin.getEconomyManager().deposit(p, amount);
            consumeItem(p, hand);
            p.sendMessage(ChatColor.GREEN + "✓ Cashed $" + amount + " Bank Note!");
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        } catch (Exception ex) {
            p.sendMessage(ChatColor.RED + "Invalid Bank Note.");
        }
    }

    private boolean isValidWeapon(Material type) {
        String name = type.name();
        return name.endsWith("_SWORD") || name.endsWith("_AXE") || type == Material.BOW;
    }

    private void consumeItem(Player p, ItemStack item) {
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            p.setItemInHand(new ItemStack(Material.AIR));
        }
    }

    public void incrementStatTrak(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return;

        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>(meta.getLore());
        boolean updated = false;

        for (int i = 0; i < lore.size(); i++) {
            String line = ChatColor.stripColor(lore.get(i));
            if (line.startsWith("StatTrak™ Kills:")) {
                try {
                    String numStr = line.split(":")[1].trim();
                    int kills = Integer.parseInt(numStr);
                    lore.set(i, ChatColor.GOLD + "StatTrak™ Kills: " + ChatColor.WHITE + (kills + 1));
                    updated = true;
                    break;
                } catch (Exception ignored) {}
            }
        }

        if (updated) {
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
    }
}
