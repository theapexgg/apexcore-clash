package gg.theapex.core.events;

import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;

/**
 * Shared kit applied to FFA and TDM mini-game participants.
 */
public final class EventKits {

    private EventKits() {}

    /** Full diamond PvP kit: sword, bow, rod, food, speed II potion, arrows; includes XP bottles (TDM). */
    public static void applyStandardPvpKit(Player p) {
        applyStandardPvpKit(p, true);
    }

    /** TDM kit: standard PvP loadout with gapples instead of XP bottles. */
    public static void applyTdmKit(Player p, int gappleCount) {
        applyStandardPvpKit(p, false);
        if (gappleCount > 0) {
            StackableItemUtil.giveItem(p, new ItemStack(Material.GOLDEN_APPLE, gappleCount, (short) 0));
        }
        p.updateInventory();
    }

    /** Full diamond PvP kit; FFA omits XP bottles. */
    public static void applyStandardPvpKit(Player p, boolean includeXpBottles) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[]{
                new ItemStack(Material.DIAMOND_BOOTS),
                new ItemStack(Material.DIAMOND_LEGGINGS),
                new ItemStack(Material.DIAMOND_CHESTPLATE),
                new ItemStack(Material.DIAMOND_HELMET)
        });
        Potion speed = new Potion(PotionType.SPEED, 2);
        speed.setSplash(false);
        if (includeXpBottles) {
            p.getInventory().addItem(
                    new ItemStack(Material.DIAMOND_SWORD),
                    new ItemStack(Material.BOW),
                    new ItemStack(Material.FISHING_ROD),
                    new ItemStack(Material.EXP_BOTTLE, 8),
                    new ItemStack(Material.COOKED_BEEF, 64),
                    new ItemStack(Material.ARROW, 32)
            );
        } else {
            p.getInventory().addItem(
                    new ItemStack(Material.DIAMOND_SWORD),
                    new ItemStack(Material.BOW),
                    new ItemStack(Material.FISHING_ROD),
                    new ItemStack(Material.COOKED_BEEF, 64),
                    new ItemStack(Material.ARROW, 32)
            );
        }
        ItemStack speedPot = speed.toItemStack(1);
        speedPot.setAmount(2);
        StackableItemUtil.giveItem(p, speedPot);
        p.updateInventory();
    }
}
