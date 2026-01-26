package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class GuideCommand implements CommandExecutor, Listener {

    private final ApexCore plugin;
    private final String GUI_TITLE = ChatColor.DARK_GRAY + "The Apex Wiki";

    public GuideCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        openGuideMenu((Player) sender);
        return true;
    }

    // --- LISTENER (Prevents Stealing) ---
    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!e.getView().getTitle().equals(GUI_TITLE)) return;
        e.setCancelled(true); // Block all interaction

        if (e.getCurrentItem() != null && e.getCurrentItem().getType() != Material.AIR) {
            Player p = (Player) e.getWhoClicked();
            // Optional: Add click sounds
            p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1f);
        }
    }

    private void openGuideMenu(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, GUI_TITLE);

        // 1. Background & Frame (Premium Look)
        fillBackground(inv);

        // --- ROW 2: ECONOMY (Slots 11, 13, 15) ---

        // 1. MAKING MONEY
        inv.setItem(11, createItem(Material.GOLD_INGOT, "&6&lMAKING MONEY", true,
                "&7Cash fuels your domination.",
                "",
                "&6&lINCOME SOURCES:",
                "&8» &ePvP Kills: &7Kill players for loot & gold.",
                "&8» &eFishing: &7Sell rare fish to the Merchant.",
                "&8» &eBounties: &7Hunt wanted players.",
                "&8» &eEvents: &7Win KoTH & Targets, and Control Outposts.",
                "",
                "&7Use cash for &fGear&7, &fUtilities&7, and &fClan Upgrades&7."
        ));

        // 2. THE MARKET (Shop/AH)
        inv.setItem(13, createItem(Material.EMERALD, "&a&lTHE MARKET", true,
                "&7Upgrade your arsenal.",
                "",
                "&a&lSERVER SHOP:",
                "&8» &f/shop &7- Purchase blocks, pots & gear.",
                "",
                "&6&lAUCTION HOUSE:",
                "&8» &f/ah &7- Player driven economy.",
                "&8» &f/ah sell <price> &7- Sell your rare items."
        ));

        // 3. THE FISHERMAN
        inv.setItem(15, createItem(Material.FISHING_ROD, "&b&lTHE FISHERMAN", true,
                "&7Loot from the depths.",
                "",
                "&b&lHOW TO FISH:",
                "&7Fish in the &3Warzone Lake &7for loot.",
                "&7Sell your catch to the Merchant at Spawn.",
                "",
                "&d&lRARE CATCHES:",
                "&8» &eCrate Keys &7(Vote/Kill/Legendary)",
                "&8» &fEnchanting Books &7(Sharpness/Protection)",
                "&8» &bDiamond Gear &7(Damaged)",
                "&8» &6Rare Fish &7(High Value)"
        ));

        // --- ROW 3: CLANS & PVP (Slots 29, 30, 31, 32, 33) ---

        // 1. CLANS
        inv.setItem(29, createItem(Material.BANNER, 1, "&e&lCLANS & TEAMS", true, // Orange Banner
                "&7Team up. Dominate. Win.",
                "",
                "&e&lCOMMANDS:",
                "&8» &f/clan create &7- Start a Team",
                "&8» &f/clan vault &7- Access Shared Storage",
                "&8» &f/clan top &7- View Season Rankings",
                "",
                "&6&lSEASON REWARDS:",
                "&7Top 3 Clans secure &6&nPayPal/Buycraft&7 rewards."
        ));

        // 2. BOUNTIES & HEADS
        inv.setItem(30, createItem(Material.SKULL_ITEM, 3, "&c&lHEAD HUNTING", true,
                "&7Trophies of war.",
                "",
                "&c&lPLAYER HEADS:",
                "&7Enemies have a chance to drop their",
                "&eHead &7upon death in PvP.",
                "",
                "&a&lHEAD MERCHANT:",
                "&7Sell heads at Spawn for instant cash.",
                "&7Higher Rank Victims = &a$$$ More Money"
        ));

        // 3. OUTPOSTS (Centerpiece)
        inv.setItem(31, createItem(Material.BEACON, "&3&lTHE OUTPOSTS", true,
                "&7Capture points for Global Buffs.",
                "",
                "&3&lHOW TO CAPTURE:",
                "&7Stand on the capture plate in the Warzone.",
                "&7Control the point to unlock Clan Perks.",
                "",
                "&6&lACTIVE OUTPOSTS:",
                "&aThe Mint: &7+Money Rewards",
                "&bThe Forge: &7+Random Keys",
                "&eThe Shrine: &7+25% Clan Points",
                "&cThe Arsenal: &7Restocks Clan Vault w/ Loot"
        ));

        // 4. KOTH
        inv.setItem(32, createItem(Material.GOLD_SWORD, "&e&lK.O.T.H EVENT", true,
                "&7King of the Hill",
                "",
                "&e&lSCHEDULE:",
                "&7Runs every &f4 Hours&7 daily.",
                "",
                "&6&lREWARDS:",
                "&7$500 Cash, &eKoTH Keys&7, and Clan Points."
        ));

        // 5. BOUNTIES
        inv.setItem(33, createItem(Material.PAPER, "&c&lBOUNTY SYSTEM", true,
                "&7Put a price on their head.",
                "",
                "&c&lCOMMANDS:",
                "&8» &f/bounty <player> <amount>",
                "&8» &f/bounties &7- View Active Hits",
                "",
                "&7Kill a player with a bounty to claim",
                "&7the cash reward immediately."
        ));


        // --- ROW 4: EXTRAS (Slots 48, 50) ---

        // 1. GAMBLING
        inv.setItem(48, createItem(Material.DOUBLE_PLANT, "&5&lCASINO", true,
                "&7High Stakes Wagers.",
                "",
                "&5&lGAMES:",
                "&8» &d/cf <amount>  <heads|tails> &7- Coinflip (50/50)",
                "&8» &d/rps <amount> &7- Rock Paper Scissors",
                "&8» &d/jackpot &7- Server Lottery"
        ));

        // 2. CRATES
        inv.setItem(50, createItem(Material.TRIPWIRE_HOOK, "&6&lCRATES", true,
                "&7Open Keys for Premium Loot.",
                "",
                "&6&lKEYS:",
                "&7Keys can be found via &bFishing",
                "&7or won in &cEvents & Outposts&7.",
                "",
                "&eUse /warp crates to open them."
        ));

        // --- FOOTER (Slot 49) ---
        inv.setItem(49, createItem(Material.BOOK, "&6&lLINKS & SUPPORT", true,
                "&7Our staff is always happy to help.",
                "",
                "&9&lDISCORD:",
                "&fdiscord.gg/theapex",
                "",
                "&6&lSTORE:",
                "&fstore.theapex.gg"
        ));

        p.openInventory(inv);
    }

    private void fillBackground(Inventory inv) {
        ItemStack gray = createGlass(7); // Gray Stained Glass
        ItemStack black = createGlass(15); // Black Stained Glass

        // Fill all with Gray
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, gray);
        }

        // Create "TheArchon" Border Style (Top/Bottom Black, Sides Black)
        int[] blackSlots = {
                0, 1, 2, 3, 4, 5, 6, 7, 8, // Top Row
                45, 46, 47, 48, 50, 51, 52, 53, // Bottom Row (Excluding 49)
                9, 18, 27, 36, // Left Column
                17, 26, 35, 44 // Right Column
        };

        for (int slot : blackSlots) {
            inv.setItem(slot, black);
        }
    }

    private ItemStack createGlass(int durability) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) durability);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, String name, boolean glow, String... lore) {
        return createItem(mat, 0, name, glow, lore);
    }

    private ItemStack createItem(Material mat, int data, String name, boolean glow, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

        if (lore != null) {
            List<String> finalLore = new ArrayList<>();
            for (String line : lore) {
                finalLore.add(ChatColor.translateAlternateColorCodes('&', line));
            }
            meta.setLore(finalLore);
        }

        if (glow) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }

        item.setItemMeta(meta);
        return item;
    }
}
