package gg.theapex.core.util;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ItemManager;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Rare bonus drops on KoTH / minigame wins (P5U5 pieces and seasonal special-set pieces).
 */
public final class EventBonusLoot {

    private static final String[] SEASONAL_SETS = {"Spring", "Easter"};

    private EventBonusLoot() {}

    public static void rollKothWinBonus(ApexCore plugin, Player player) {
        roll(plugin, player, "events.bonus-loot.koth", true);
    }

    public static void rollMinigameWinBonus(ApexCore plugin, Player player) {
        roll(plugin, player, "events.bonus-loot.minigame", false);
    }

    private static void roll(ApexCore plugin, Player player, String configPath, boolean kothContext) {
        if (player == null || !player.isOnline() || plugin.getItemManager() == null) return;

        ItemManager items = plugin.getItemManager();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        double p5Chance = plugin.getConfig().getDouble(configPath + ".p5u5-piece-chance-percent", 3.0);
        double setChance = plugin.getConfig().getDouble(configPath + ".special-set-piece-chance-percent", 2.0);

        if (rng.nextDouble(100.0) < p5Chance) {
            ItemStack piece = items.createRandomP5U5Piece();
            giveOrDrop(player, piece);
            notify(player, piece, kothContext, false);
        }

        if (rng.nextDouble(100.0) < setChance) {
            String setName = SEASONAL_SETS[rng.nextInt(SEASONAL_SETS.length)];
            ItemStack piece = items.createRandomSeasonalSetPiece(setName);
            giveOrDrop(player, piece);
            notify(player, piece, kothContext, true);
        }
    }

    private static void giveOrDrop(Player player, ItemStack item) {
        if (item == null) return;
        if (player.getInventory().firstEmpty() != -1) {
            player.getInventory().addItem(item);
        } else {
            player.getWorld().dropItemNaturally(player.getLocation(), item);
        }
    }

    private static void notify(Player player, ItemStack item, boolean kothContext, boolean seasonalSet) {
        String label = itemLabel(item);
        String eventLabel = kothContext ? "KoTH" : "Event";
        player.sendMessage(ChatUtil.color("&6&lAPEX &8» &aBonus reward: &f" + label));
        player.playSound(player.getLocation(), org.bukkit.Sound.LEVEL_UP, 0.8f, 1.8f);

        String broadcastBody = "&f" + player.getName() + " &7won a "
                + (seasonalSet ? "&6special set &7piece" : "&bP5U5 &7piece")
                + " &7from &e" + eventLabel + "&7: &f" + label;
        ApexTheme.broadcast(broadcastBody);
    }

    private static String itemLabel(ItemStack item) {
        if (item == null) return "item";
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return ChatColor.stripColor(item.getItemMeta().getDisplayName());
        }
        return item.getType().name().toLowerCase().replace('_', ' ');
    }
}
