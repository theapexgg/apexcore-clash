package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ClanUpgradeGUI {

    public static final class ClanUpgradeHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    private final ApexCore plugin;
    public static final String TITLE = ChatColor.DARK_GRAY + "Clan Upgrades";
    private final NumberFormat formatter = NumberFormat.getInstance(Locale.US);

    // Upgrade item slots
    private static final int SLOT_BARD_STR   = 20;
    private static final int SLOT_BARD_SPD   = 22;
    private static final int SLOT_BARD_JMP   = 24;
    private static final int SLOT_VAULT       = 31;

    // Status clay slots — directly below each upgrade item
    private static final int SLOT_STR_STATUS  = 29;
    private static final int SLOT_SPD_STATUS  = 31; // NOT used — vault lives here
    private static final int SLOT_JMP_STATUS  = 33;

    public ClanUpgradeGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, Clan clan) {
        ClanUpgradeHolder holder = new ClanUpgradeHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE);
        holder.setInventory(inv);

        // Background
        ItemStack grayGlass  = makeGlass((short) 7);
        ItemStack blackGlass = makeGlass((short) 15);
        for (int i = 0; i < 54; i++) inv.setItem(i, grayGlass);
        int[] borders = {0,1,2,3,4,5,6,7,8, 9,17, 18,26, 27,35, 36,44, 45,46,47,48,49,50,51,52,53};
        for (int s : borders) inv.setItem(s, blackGlass);

        double balance = plugin.getEconomy().getBalance(player);

        final int bardCap = ClanManager.BARD_UPGRADE_COSTS.length - 1;
        final int vaultCap = ClanManager.VAULT_UPGRADE_COSTS.length - 1;

        // ── BARD STRENGTH (slot 20, status at 29) ──────────────────────────
        int strLvl    = clan.getBardStrengthLevel();
        boolean strMax = strLvl >= bardCap;
        int strCost   = strMax ? 0 : ClanManager.BARD_UPGRADE_COSTS[strLvl + 1];
        double strDur  = (100 + (strLvl - 1) * 20.0) / 20.0;

        inv.setItem(20, buildUpgradeItem(
                Material.BLAZE_POWDER,
                "&c&lBARD STRENGTH",
                "Increases Strength II buff duration from Blaze Powder.",
                strLvl, bardCap, strMax, strCost, "&fDuration: &a" + strDur + "s"
        ));


        // ── BARD SPEED (slot 22, status at 31 row below = 31 conflicts — use 32) ──
        int spdLvl    = clan.getBardSpeedLevel();
        boolean spdMax = spdLvl >= bardCap;
        int spdCost   = spdMax ? 0 : ClanManager.BARD_UPGRADE_COSTS[spdLvl + 1];
        double spdDur  = (120 + (spdLvl - 1) * 60.0) / 20.0;

        inv.setItem(22, buildUpgradeItem(
                Material.SUGAR,
                "&b&lBARD SPEED",
                "Increases Speed III buff duration from Sugar.",
                spdLvl, bardCap, spdMax, spdCost, "&fDuration: &a" + spdDur + "s"
        ));
        // slot 31 is reserved for vault — put speed status at 30

        // ── BARD JUMP (slot 24, status at 33) ──────────────────────────────
        int jmpLvl    = clan.getBardJumpLevel();
        boolean jmpMax = jmpLvl >= bardCap;
        int jmpCost   = jmpMax ? 0 : ClanManager.BARD_UPGRADE_COSTS[jmpLvl + 1];
        double jmpDur  = (100 + (jmpLvl - 1) * 60.0) / 20.0;

        inv.setItem(24, buildUpgradeItem(
                Material.FEATHER,
                "&e&lBARD JUMP",
                "Increases Jump VII buff duration from Feather.",
                jmpLvl, bardCap, jmpMax, jmpCost, "&fDuration: &a" + jmpDur + "s"
        ));

        // ── VAULT UPGRADE (slot 31, status at 40) ──────────────────────────
        int vaultLvl     = clan.getVaultLevel();
        boolean vaultMax = vaultLvl >= vaultCap;
        int vaultCost    = vaultMax ? 0 : ClanManager.VAULT_UPGRADE_COSTS[vaultLvl + 1];
        int vaultSlots   = vaultLvl * 9;

        inv.setItem(30, buildUpgradeItem(
                Material.CHEST,
                "&6&lVAULT STORAGE",
                "Expands the virtual storage space for your clan vault.",
                vaultLvl, vaultCap, vaultMax, vaultCost,
                "&fSlots: &a" + vaultSlots,
                "&7Next: &a" + (vaultMax ? "MAX" : (vaultLvl + 1) * 9 + " slots")
        ));

        // ── MEMBER SLOT UPGRADE (slot 13) ──────────────────────────────────────
        int extraSlots = clan.getMaxMembers() - ClanManager.MAX_MEMBERS;
        boolean slotMax = extraSlots >= ClanManager.MAX_EXTRA_SLOTS;
        int slotCost = slotMax ? 0 : ClanManager.MEMBER_SLOT_UPGRADE_COSTS[extraSlots + 1];

        inv.setItem(32, buildUpgradeItem(
                Material.IRON_DOOR,
                "&a&lMEMBER SLOT +1",
                "Purchase an extra member slot for your clan.",
                extraSlots, ClanManager.MAX_EXTRA_SLOTS, slotMax, slotCost,
                "&fCurrent Max: &a" + clan.getMaxMembers(),
                "&7Cost deducted from clan bank."
        ));

        // ── NAMETAG COLOUR (slot 34) ──────────────────────────────────────────
        boolean hasNametagColor = clan.getNametagColorCode() != null;
        ItemStack nametagItem = new ItemStack(Material.INK_SACK, 1, (short) (hasNametagColor ? 10 : 8)); // lime or gray dye
        ItemMeta nametagMeta  = nametagItem.getItemMeta();
        nametagMeta.setDisplayName(color("&d&lNAMETAG COLOUR"));
        List<String> nametagLore = new ArrayList<>();
        nametagLore.add(color("&8Clan Upgrade"));
        nametagLore.add(color(""));
        nametagLore.add(color("&7Apply a custom colour to all member names"));
        nametagLore.add(color("&7in tab list and above-head display."));
        nametagLore.add(color(""));
        if (hasNametagColor) {
            nametagLore.add(color("&a✔ Unlocked — colour code: &r§" + clan.getNametagColorCode() + "§" + clan.getNametagColorCode() + "■ &a(your colour)"));
            nametagLore.add(color(""));
            nametagLore.add(color("&7Click to cycle through colour options."));
        } else {
            nametagLore.add(color("&f&lCOST"));
            nametagLore.add(color("&7 | Price: &a$5,000 &8(from clan bank)"));
            nametagLore.add(color(""));
            nametagLore.add(color("&eClick to unlock nametag colour!"));
        }
        nametagMeta.setLore(nametagLore);
        nametagItem.setItemMeta(nametagMeta);
        inv.setItem(34, nametagItem);

        player.openInventory(inv);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // BUILDERS
    // ─────────────────────────────────────────────────────────────────────────

    private ItemStack buildUpgradeItem(Material mat, String title, String desc,
                                       int level, int levelCap, boolean maxed, int cost,
                                       String... statLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(title));

        List<String> lore = new ArrayList<String>();
        lore.add(color("&8Clan Upgrade"));
        lore.add(color(""));
        lore.add(color("&7" + desc));
        lore.add(color(""));
        lore.add(color("&f&lCURRENT STATS"));
        lore.add(color("&7 | Level: &6" + level + "/" + levelCap));
        for (String stat : statLines) {
            lore.add(color("&7 | " + stat));
        }
        lore.add(color(""));

        if (maxed) {
            lore.add(color("&a&lMAX LEVEL REACHED"));
        } else {
            lore.add(color("&f&lUPGRADE COST"));
            lore.add(color("&7 | Price: &a$" + formatter.format(cost)));
            lore.add(color(""));
            lore.add(color("&eClick to purchase upgrade!"));
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack makeGlass(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }


    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
