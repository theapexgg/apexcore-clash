package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.PlayerData;
import net.md_5.bungee.api.chat.*;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

public class ChatListener implements Listener {

    private final ApexCore plugin;
    // Cache the friendly names to avoid rebuilding map every chat event
    private final Map<String, String> enchantNames = new HashMap<>();

    public ChatListener(ApexCore plugin) {
        this.plugin = plugin;
        initEnchantNames();
    }

    // --- CUSTOM LEVEL COLORS ---
    private String getLevelColor(int level) {
        if (level >= 100) return "§c";      // Blood Red (God tier)
        if (level >= 75)  return "§d";      // Magenta (Legend)
        if (level >= 50)  return "§b";      // Aqua (Elite)
        if (level >= 30)  return "&a";      // Gold (Veteran)
        if (level >= 10)  return "§6";      // Yellow (Pro)
        return "§7";                        // Gray (Newbie)
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();

        // 1. RENAME SESSION CHECK
        if (plugin.getItemManager().isRenameSession(p)) {
            e.setCancelled(true);
            plugin.getItemManager().handleRename(p, e.getMessage());
            return;
        }

        // =========================================================================
        // ✅ STEP 0: CHAT FILTER CHECK (INTEGRATED)
        // =========================================================================
        gg.theapex.core.managers.ChatFilterManager.FilterResult filterResult =
                plugin.getChatFilterManager().process(p, e.getMessage());

        if (filterResult.isBlocked()) {
            e.setCancelled(true);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', filterResult.getReason()));
            return;
        }

        String rawMessage = filterResult.getFilteredMessage();

        // =========================================================================
        // STEP 1: GENERATE THE PREFIX STRING
        // =========================================================================

        StringBuilder prefixFn = new StringBuilder();

        // A. Active Tag
        String activeId = plugin.getChatTagManager().getActiveTagId(p);
        if (activeId != null && !activeId.equalsIgnoreCase("default")) {
            String display = plugin.getChatTagManager().getActiveTagDisplay(p);
            if (display != null && !display.isEmpty()) {
                prefixFn.append(display.trim()).append(" ");
            }
        }

        // B. Level
        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        if (data != null) {
            int lvl = data.getLevel();
            String c = getLevelColor(lvl);
            prefixFn.append("&8[").append(c).append(lvl).append("&8] ");
        }

        // C. Clan
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan != null) {
            prefixFn.append("&8[&6").append(clan.getName()).append("&8]");
        }

        // D. Rank Prefix
        String rankPart = plugin.getChatTagManager().getVaultPrefix(p);
        if (rankPart != null && !rankPart.isEmpty()) {
            if (clan != null) {
                prefixFn.append(" ").append(rankPart.trim());
            } else {
                prefixFn.append(rankPart.trim());
            }
        }

        // E. Name Color
        String nameColor = "&7";
        if (rankPart != null && !rankPart.isEmpty()) {
            String lastColors = ChatColor.getLastColors(rankPart);
            if (lastColors != null && !lastColors.isEmpty()) {
                nameColor = lastColors;
            }
        }

        String namePart = nameColor + p.getName() + " ";
        String fullPrefix = ChatColor.translateAlternateColorCodes('&',
                prefixFn.toString() + namePart + "&8» &f");

        if (p.hasPermission("apex.chat.color")) {
            rawMessage = ChatColor.translateAlternateColorCodes('&', rawMessage);
        }

        // =========================================================================
        // STEP 2: JSON OR STANDARD?
        // =========================================================================

        boolean isJsonMsg = rawMessage.toLowerCase().contains("[inv]") ||
                rawMessage.toLowerCase().contains("[inventory]") ||
                rawMessage.toLowerCase().contains("[item]");

        if (isJsonMsg) {
            e.setCancelled(true);
            sendJsonChat(p, fullPrefix, rawMessage);
        } else {
            String safePrefix = fullPrefix.replace("%", "%%");
            e.setFormat(safePrefix + "%2$s");
            e.setMessage(rawMessage);
        }
    }

    // =========================================================================
    // HELPER: SEND JSON CHAT
    // =========================================================================
    private void sendJsonChat(Player p, String prefix, String message) {
        String snapshotId = "";
        if (message.toLowerCase().contains("[inv]") || message.toLowerCase().contains("[inventory]")) {
            snapshotId = plugin.getShowcaseManager().createSnapshot(p);
        }

        TextComponent finalComponent = new TextComponent("");

        // Prefix
        for (BaseComponent b : TextComponent.fromLegacyText(prefix)) {
            finalComponent.addExtra(b);
        }

        String[] parts = message.split(" ");

        for (int i = 0; i < parts.length; i++) {
            String word = parts[i];

            // --- 1. INVENTORY ---
            if (word.equalsIgnoreCase("[inv]") || word.equalsIgnoreCase("[inventory]")) {
                TextComponent invBtn = new TextComponent("[Inventory]");
                invBtn.setColor(net.md_5.bungee.api.ChatColor.GOLD);
                invBtn.setBold(true);
                invBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        new ComponentBuilder("§eClick to view " + p.getName() + "'s inventory").create()));
                invBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/#showcase " + snapshotId));
                finalComponent.addExtra(invBtn);
            }
            // --- 2. ITEM (With Clean Enchants/Lore Hover) ---
            else if (word.equalsIgnoreCase("[item]")) {
                ItemStack hand = p.getItemInHand();
                if (hand != null && hand.getType() != Material.AIR) {
                    String iName = getItemName(hand);

                    TextComponent bracketOpen = new TextComponent("[");
                    bracketOpen.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);

                    TextComponent itemText = new TextComponent(iName);
                    // Preserve existing colors if custom name, otherwise Aqua
                    if (!iName.startsWith("§")) {
                        itemText.setColor(net.md_5.bungee.api.ChatColor.AQUA);
                    } else {
                            // If it has colors (e.g. God Sword), we have to parse it legacy style or it breaks
                            // For simplicity in JSON builder, we just strip or accept it.
                            // To keep it safe:
                        itemText = new TextComponent(iName);
                    }

                    TextComponent bracketClose = new TextComponent("]");
                    bracketClose.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);

                    // BUILD HOVER TEXT (Name + Enchants + Lore)
                    StringBuilder hoverBuilder = new StringBuilder();
                    hoverBuilder.append(ChatColor.AQUA).append(iName).append("\n");

                    // Add Enchants (CLEAN FORMAT)
                    Map<Enchantment, Integer> enchants = hand.getEnchantments();
                    if (!enchants.isEmpty()) {
                        for (Map.Entry<Enchantment, Integer> entry : enchants.entrySet()) {
                            String niceName = getCleanEnchantName(entry.getKey());
                            String level = toRoman(entry.getValue());
                            hoverBuilder.append(ChatColor.GRAY).append(niceName).append(" ").append(level).append("\n");
                        }
                    }

                    // Add Lore
                    if (hand.hasItemMeta() && hand.getItemMeta().hasLore()) {
                        for (String line : hand.getItemMeta().getLore()) {
                            hoverBuilder.append(line).append("\n");
                        }
                    }

                    HoverEvent hoverEvent = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            new ComponentBuilder(hoverBuilder.toString()).create());

                    bracketOpen.setHoverEvent(hoverEvent);
                    itemText.setHoverEvent(hoverEvent);
                    bracketClose.setHoverEvent(hoverEvent);

                    finalComponent.addExtra(bracketOpen);
                    finalComponent.addExtra(itemText);
                    finalComponent.addExtra(bracketClose);

                } else {
                    finalComponent.addExtra(new TextComponent(word));
                }
            }
            else {
                finalComponent.addExtra(new TextComponent(word));
            }

            if (i < parts.length - 1) {
                finalComponent.addExtra(" ");
            }
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            online.spigot().sendMessage(finalComponent);
        }
        Bukkit.getConsoleSender().sendMessage(finalComponent.toLegacyText());
    }

    @EventHandler
    public void onShadowCommand(PlayerCommandPreprocessEvent e) {
        if (e.getMessage().startsWith("/#showcase ")) {
            e.setCancelled(true);
            String id = e.getMessage().replace("/#showcase ", "");
            Player p = e.getPlayer();
            Inventory snap = plugin.getShowcaseManager().getSnapshot(id);
            if (snap != null) {
                p.openInventory(snap);
            } else {
                p.sendMessage(ChatColor.RED + "This inventory preview has expired.");
            }
        }
    }

    private String getItemName(ItemStack item) {
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return item.getItemMeta().getDisplayName();
        }
        String type = item.getType().name().replace("_", " ").toLowerCase();
        char[] chars = type.toCharArray();
        boolean found = false;
        for (int i = 0; i < chars.length; i++) {
            if (!found && Character.isLetter(chars[i])) {
                chars[i] = Character.toUpperCase(chars[i]);
                found = true;
            } else if (Character.isWhitespace(chars[i])) {
                found = false;
            }
        }
        return String.valueOf(chars);
    }

    // ==========================================
    // ENCHANTMENT FORMATTING (CLEAN & PREMIUM)
    // ==========================================

    private String getCleanEnchantName(Enchantment ench) {
        return enchantNames.getOrDefault(ench.getName(), capitalizeFully(ench.getName()));
    }

    private void initEnchantNames() {
        enchantNames.put("DAMAGE_ALL", "Sharpness");
        enchantNames.put("DAMAGE_ARTHROPODS", "Bane of Arthropods");
        enchantNames.put("DAMAGE_UNDEAD", "Smite");
        enchantNames.put("DIG_SPEED", "Efficiency");
        enchantNames.put("DURABILITY", "Unbreaking");
        enchantNames.put("THORNS", "Thorns");
        enchantNames.put("FIRE_ASPECT", "Fire Aspect");
        enchantNames.put("KNOCKBACK", "Knockback");
        enchantNames.put("LOOT_BONUS_BLOCKS", "Fortune");
        enchantNames.put("LOOT_BONUS_MOBS", "Looting");
        enchantNames.put("OXYGEN", "Respiration");
        enchantNames.put("PROTECTION_ENVIRONMENTAL", "Protection");
        enchantNames.put("PROTECTION_EXPLOSIONS", "Blast Protection");
        enchantNames.put("PROTECTION_FALL", "Feather Falling");
        enchantNames.put("PROTECTION_FIRE", "Fire Protection");
        enchantNames.put("PROTECTION_PROJECTILE", "Projectile Protection");
        enchantNames.put("SILK_TOUCH", "Silk Touch");
        enchantNames.put("WATER_WORKER", "Aqua Affinity");
        enchantNames.put("ARROW_FIRE", "Flame");
        enchantNames.put("ARROW_DAMAGE", "Power");
        enchantNames.put("ARROW_KNOCKBACK", "Punch");
        enchantNames.put("ARROW_INFINITE", "Infinity");
        enchantNames.put("LUCK", "Luck of the Sea");
        enchantNames.put("LURE", "Lure");
        enchantNames.put("DEPTH_STRIDER", "Depth Strider");
    }

    private String capitalizeFully(String name) {
        String[] parts = name.toLowerCase().split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" ");
        }
        return sb.toString().trim();
    }

    private final TreeMap<Integer, String> map = new TreeMap<>();
    {
        map.put(10, "X"); map.put(9, "IX"); map.put(5, "V"); map.put(4, "IV"); map.put(1, "I");
    }

    private String toRoman(int number) {
        if (number == 0) return "0";
        if (number > 10) return String.valueOf(number); // Fallback for crazy levels
        int l = map.floorKey(number);
        if (number == l) return map.get(number);
        return map.get(l) + toRoman(number - l);
    }
}
