package gg.theapex.core.utils;

import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pika/Snapcraft-style competitive death lines for StatTrak weapon kills.
 */
public final class StatTrakKillMessages {

    private static final String WEAPON_TOKEN = "%weapon%";
    private static final String PREFIX = "&6&l» ";

    private static final List<String> TEMPLATES = Arrays.asList(
            "&e%victim% &7was turned into statistic &b#%kills% &7by &6%killer%&7's &6%weapon%",
            "&e%victim% &7was completely outclassed by &6%killer%&7's &6%weapon% ",
            "&e%victim% &7was added to the collection of &6%killer%&7's &6%weapon% ",
            "&e%victim% &7met their end at &6%killer%&7's &6%weapon% ",
            "&e%victim% &7couldn't keep up with &6%killer%&7's &6%weapon% ",
            "&e%victim% &7was deleted by &6%killer%&7's &6%weapon% ",
            "&e%victim% &7just became kill &b#%kills% &7on &6%killer%&7's &6%weapon%",
            "&e%victim% &7was sent back to spawn by &6%killer%&7's &6%weapon% ",
            "&e%victim% &7got clipped by &6%killer%&7's &6%weapon% ",
            "&e%victim% &7was no match for &6%killer%&7's &6%weapon% ",
            "&e%victim% &7fed &6%killer%&7's &6%weapon% ",
            "&e%victim% &7was shut down by &6%killer%&7's &6%weapon% ",
            "&e%victim% &7was vaporized by &6%killer%&7's &6%weapon% ",
            "&e%victim% &7was outplayed by &6%killer%&7's &6%weapon% ",
            "&e%victim% &7was folded by &6%killer%&7's &6%weapon% ",
            "&e%victim% &7was erased by &6%killer%&7's &6%weapon% "
    );

    private StatTrakKillMessages() {}

    public static TextComponent build(Player victim, Player killer, ItemStack weapon, int kills) {
        String template = TEMPLATES.get(ThreadLocalRandom.current().nextInt(TEMPLATES.size()));
        String filled = template
                .replace("%victim%", victim.getName())
                .replace("%killer%", killer.getName())
                .replace("%kills%", String.valueOf(kills));

        String[] parts = filled.split(WEAPON_TOKEN, -1);
        String weaponName = ItemHoverChatUtil.getDisplayName(weapon);

        TextComponent root = new TextComponent("");
        ItemHoverChatUtil.appendLegacy(root, PREFIX);
        ItemHoverChatUtil.appendLegacy(root, parts[0]);
        root.addExtra(ItemHoverChatUtil.hoverableWeaponName(weapon, weaponName));
        if (parts.length > 1) {
            ItemHoverChatUtil.appendLegacy(root, parts[1]);
        }
        return root;
    }

    public static void broadcast(Player victim, Player killer, ItemStack weapon, int kills) {
        ItemHoverChatUtil.broadcast(build(victim, killer, weapon, kills));
    }
}
