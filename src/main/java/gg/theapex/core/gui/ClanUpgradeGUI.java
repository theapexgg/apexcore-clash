package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.managers.ClanManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ClanUpgradeGUI {

    private final ApexCore plugin;
    public static final String TITLE = ChatColor.DARK_GRAY + "Clan Upgrades";
    private final NumberFormat formatter = NumberFormat.getInstance(Locale.US);

    public ClanUpgradeGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, Clan clan) {
        Inventory inv = Bukkit.createInventory(null, 45, TITLE);

        // --- BORDERS & FILLER ---
        ItemStack grayGlass = createItem(Material.STAINED_GLASS_PANE, 7, " ");
        ItemStack blackGlass = createItem(Material.STAINED_GLASS_PANE, 15, " ");

        // Fill background
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, grayGlass);
        }

        // Add borders
        int[] borderSlots = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 17, 18, 26, 27, 35, 36, 37, 38, 39, 40, 41, 42, 43, 44};
        for (int slot : borderSlots) {
            inv.setItem(slot, blackGlass);
        }

        // --- BARD UPGRADE ---
        int bardLvl = clan.getBardLevel();
        // FIX: Check against array length to prevent OOB
        boolean bardMaxed = bardLvl >= ClanManager.BARD_UPGRADE_COSTS.length;
        int bardNextCost = (!bardMaxed) ? ClanManager.BARD_UPGRADE_COSTS[bardLvl] : 0;

        ItemStack bardItem = new ItemStack(Material.JUKEBOX);
        ItemMeta bardMeta = bardItem.getItemMeta();
        bardMeta.setDisplayName(ChatColor.GOLD + "§lBARD MASTERY");
        List<String> bardLore = new ArrayList<>();
        bardLore.add(ChatColor.DARK_GRAY + "Clan Upgrade");
        bardLore.add("");
        bardLore.add(ChatColor.GRAY + "Increases the duration of all");
        bardLore.add(ChatColor.GRAY + "Bard buffs for clan members.");
        bardLore.add("");
        bardLore.add(ChatColor.WHITE + "§lCURRENT STATS");
        bardLore.add(ChatColor.GRAY + " ▪ Level: " + ChatColor.GOLD + bardLvl + "/" + ClanManager.BARD_UPGRADE_COSTS.length);
        bardLore.add(ChatColor.GRAY + " ▪ Duration: " + ChatColor.GREEN + (bardLvl * 2 + 4) + "s");
        bardLore.add("");

        if (bardMaxed) {
            bardLore.add(ChatColor.GREEN + "§lMAX LEVEL REACHED");
        } else {
            bardLore.add(ChatColor.WHITE + "§lUPGRADE COST");
            bardLore.add(ChatColor.GRAY + " ▪ Price: " + ChatColor.GREEN + "$" + formatter.format(bardNextCost));
            bardLore.add("");
            bardLore.add(ChatColor.YELLOW + "Click to purchase upgrade!");
        }
        bardMeta.setLore(bardLore);
        bardItem.setItemMeta(bardMeta);
        inv.setItem(20, bardItem);

        // --- VAULT UPGRADE ---
        int vaultLvl = clan.getVaultLevel();
        // FIX: Check against array length (Prevents index 5 out of bounds)
        boolean vaultMaxed = vaultLvl >= ClanManager.VAULT_UPGRADE_COSTS.length;
        int vaultNextCost = (!vaultMaxed) ? ClanManager.VAULT_UPGRADE_COSTS[vaultLvl] : 0;

        ItemStack vaultItem = new ItemStack(Material.CHEST);
        ItemMeta vaultMeta = vaultItem.getItemMeta();
        vaultMeta.setDisplayName(ChatColor.GOLD + "§lVAULT STORAGE");
        List<String> vaultLore = new ArrayList<>();
        vaultLore.add(ChatColor.DARK_GRAY + "Clan Upgrade");
        vaultLore.add("");
        vaultLore.add(ChatColor.GRAY + "Expands the virtual storage");
        vaultLore.add(ChatColor.GRAY + "space for your clan vault.");
        vaultLore.add("");
        vaultLore.add(ChatColor.WHITE + "§lCURRENT STATS");
        vaultLore.add(ChatColor.GRAY + " ▪ Level: " + ChatColor.GOLD + vaultLvl + "/" + ClanManager.VAULT_UPGRADE_COSTS.length);
        vaultLore.add(ChatColor.GRAY + " ▪ Slots: " + ChatColor.GREEN + (vaultLvl * 9));
        vaultLore.add("");

        if (vaultMaxed) {
            vaultLore.add(ChatColor.GREEN + "§lMAX LEVEL REACHED");
        } else {
            vaultLore.add(ChatColor.WHITE + "§lUPGRADE COST");
            vaultLore.add(ChatColor.GRAY + " ▪ Price: " + ChatColor.GREEN + "$" + formatter.format(vaultNextCost));
            vaultLore.add("");
            vaultLore.add(ChatColor.YELLOW + "Click to purchase upgrade!");
        }
        vaultMeta.setLore(vaultLore);
        vaultItem.setItemMeta(vaultMeta);
        inv.setItem(24, vaultItem);

        // --- STATUS INDICATORS ---
        inv.setItem(29, getStatusClay(bardMaxed, plugin.getEconomy().getBalance(player) >= bardNextCost));
        inv.setItem(33, getStatusClay(vaultMaxed, plugin.getEconomy().getBalance(player) >= vaultNextCost));

        player.openInventory(inv);
    }

    private ItemStack createItem(Material mat, int data, String name) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack getStatusClay(boolean maxed, boolean canAfford) {
        if (maxed) {
            return createItem(Material.STAINED_CLAY, 5, ChatColor.GREEN + "§LMAX UPGRADE REACHED"); // Lime
        } else if (canAfford) {
            return createItem(Material.STAINED_CLAY, 4, ChatColor.YELLOW + "§lAVAILABLE"); // Yellow
        } else {
            return createItem(Material.STAINED_CLAY, 14, ChatColor.RED + "§lNOT AFFORDABLE"); // Red
        }
    }
}
