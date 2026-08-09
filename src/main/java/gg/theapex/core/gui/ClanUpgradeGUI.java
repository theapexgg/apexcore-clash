package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.utils.GuiTitles;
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
    public static final String TITLE = GuiTitles.action("TEAM UPGRADES");
    private final NumberFormat formatter = NumberFormat.getInstance(Locale.US);

    public ClanUpgradeGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, Clan clan) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        ItemStack grayGlass  = makeGlass((short) 7);
        ItemStack blackGlass = makeGlass((short) 15);
        for (int i = 0; i < 54; i++) inv.setItem(i, grayGlass);
        int[] borders = {0,1,2,3,4,5,6,7,8, 9,17, 18,26, 27,35, 36,44, 45,46,47,48,49,50,51,52,53};
        for (int s : borders) inv.setItem(s, blackGlass);

        final int vaultCap = ClanManager.VAULT_UPGRADE_COSTS.length - 1;

        // ── VAULT UPGRADE ─────────────────────────────────────────────────
        int vaultLvl     = clan.getVaultLevel();
        boolean vaultMax = vaultLvl >= vaultCap;
        int vaultCost    = vaultMax ? 0 : ClanManager.VAULT_UPGRADE_COSTS[vaultLvl + 1];
        int vaultSlots   = vaultLvl * 9;

        inv.setItem(20, buildUpgradeItem(
                Material.CHEST,
                "&6&lVAULT STORAGE",
                "Expands the virtual storage space for your team vault.",
                vaultLvl, vaultCap, vaultMax, vaultCost,
                "&fSlots: &a" + vaultSlots,
                "&7Next: &a" + (vaultMax ? "MAX" : (vaultLvl + 1) * 9 + " slots")
        ));

        // ── MEMBER SLOT UPGRADE ───────────────────────────────────────────
        int extraSlots = clan.getMaxMembers() - ClanManager.MAX_MEMBERS;
        boolean slotMax = extraSlots >= ClanManager.MAX_EXTRA_SLOTS;
        int slotCost = slotMax ? 0 : ClanManager.MEMBER_SLOT_UPGRADE_COSTS[extraSlots + 1];

        inv.setItem(22, buildUpgradeItem(
                Material.IRON_DOOR,
                "&a&lMEMBER SLOT +1",
                "Purchase an extra member slot for your team.",
                extraSlots, ClanManager.MAX_EXTRA_SLOTS, slotMax, slotCost,
                "&fCurrent Max: &a" + clan.getMaxMembers(),
                "&7Cost deducted from team bank."
        ));

        // ── NAMETAG COLOUR ────────────────────────────────────────────────
        boolean hasNametagColor = clan.getNametagColorCode() != null;
        ItemStack nametagItem = new ItemStack(Material.INK_SACK, 1, (short) (hasNametagColor ? 10 : 8));
        ItemMeta nametagMeta  = nametagItem.getItemMeta();
        nametagMeta.setDisplayName(color("&d&lNAMETAG COLOUR"));
        List<String> nametagLore = new ArrayList<>();
        nametagLore.add(color("&8Team Upgrade"));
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
            nametagLore.add(color("&7 | Price: &a$5,000 &8(from team bank)"));
            nametagLore.add(color(""));
            nametagLore.add(color("&eClick to unlock nametag colour!"));
        }
        nametagMeta.setLore(nametagLore);
        nametagItem.setItemMeta(nametagMeta);
        inv.setItem(24, nametagItem);

        player.openInventory(inv);
    }

    private ItemStack buildUpgradeItem(Material mat, String title, String desc,
                                       int level, int levelCap, boolean maxed, int cost,
                                       String... statLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(title));

        List<String> lore = new ArrayList<String>();
        lore.add(color("&8Team Upgrade"));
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
