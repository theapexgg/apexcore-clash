package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.ChatFilterManager;
import net.md_5.bungee.api.chat.*;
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
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class ChatListener implements Listener {

    private final ApexCore plugin;

    // Enchant name map — written once at startup, read-only after that.
    // Plain HashMap is safe for concurrent reads when never mutated post-init.
    private final Map<String, String> enchantNames = new HashMap<>();

    // Inventory showcase cooldown — atomic CAS to fix check-then-act race
    private final ConcurrentHashMap<UUID, AtomicLong> lastInvShowcase = new ConcurrentHashMap<>();

    // Roman numeral map — immutable post-init, safe for async reads
    private final TreeMap<Integer, String> romanMap = new TreeMap<>();

    public ChatListener(ApexCore plugin) {
        this.plugin = plugin;
        initEnchantNames();
        initRomanMap();
    }

    // -------------------------------------------------------------------------
    // STAFF CHAT — LOWEST priority, runs async, only touches StaffChatManager
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onStaffChatCheck(final AsyncPlayerChatEvent e) {
        if (plugin.getStaffChatManager() == null) return;
        if (!plugin.getStaffChatManager().isToggled(e.getPlayer())) return;

        e.setCancelled(true);
        final Player p = e.getPlayer();
        final String msg = e.getMessage();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                plugin.getStaffChatManager().sendStaffMessage(p, msg);
            }
        });
    }

    // -------------------------------------------------------------------------
    // MAIN CHAT — HIGHEST priority
    // Strategy: cancel immediately, reschedule everything to main thread.
    // process() touches Bukkit API (dispatch, permissions, online players) —
    // it MUST run on the main thread.
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(final AsyncPlayerChatEvent e) {
        final Player sender = e.getPlayer();
        if (sender == null) return;

        // Custom chat pipeline replaces vanilla broadcast — enforce mutes here too
        if (plugin.getPunishmentManager() != null && plugin.getPunishmentManager().isMuted(sender)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (sender.isOnline()) plugin.getPunishmentManager().tryBlockMutedChat(sender);
            });
            return;
        }

        // Snapshot message and recipients while still on the async event thread.
        // Recipients snapshot is safe here — we copy before cancelling.
        final String originalMsg = e.getMessage() == null ? "" : e.getMessage();
        final Set<Player> recipients = new HashSet<>(e.getRecipients());

        // Cancel the original async broadcast — we own all delivery from here.
        e.setCancelled(true);

        // Reschedule ALL logic to the main thread.
        // This is the correct pattern for 1.8 CarbonSpigot:
        // - ChatFilterManager.process() dispatches commands and reads permissions
        // - Permission checks via Vault/LuckPerms are not async-safe
        // - Clan/PlayerData lookups are main-thread-only
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!sender.isOnline()) return;

            // --- Rename session intercept ---
            if (plugin.getItemManager() != null && plugin.getItemManager().isRenameSession(sender)) {
                plugin.getItemManager().handleRename(sender, originalMsg);
                return;
            }

            // --- Length guard (also in FilterManager, but cheap early-exit here) ---
            if (originalMsg.length() > 256 || originalMsg.isEmpty()) {
                sender.sendMessage(ChatColor.RED + "Message too long.");
                return;
            }

            // --- ChatFilter (runs sync, correct) ---
            ChatFilterManager.FilterResult result = null;
            if (plugin.getChatFilterManager() != null) {
                result = plugin.getChatFilterManager().process(sender, originalMsg);
            }

            if (result != null && result.isBlocked()) {
                String reason = result.getReason();
                if (reason != null && !reason.isEmpty()) {
                    sender.sendMessage(ChatColor.translateAlternateColorCodes('&', reason));
                }
                return;
            }

            final String filteredMsg = (result != null && result.getFilteredMessage() != null)
                    ? result.getFilteredMessage()
                    : originalMsg;

            // --- Color permission ---
            String finalMsg = filteredMsg;
            if (sender.hasPermission("apex.chat.color")) {
                finalMsg = ChatColor.translateAlternateColorCodes('&', finalMsg);
            }

            // --- JSON token detection ---
            final boolean wantsJson = containsToken(finalMsg, "[inv]")
                    || containsToken(finalMsg, "[inventory]")
                    || containsToken(finalMsg, "[item]");

            if (wantsJson) {
                sendJsonChat(sender, recipients, finalMsg);
            } else {
                sendNormalChat(sender, recipients, finalMsg);
            }
        });
    }

    // -------------------------------------------------------------------------
    // PLAYER QUIT — clean up filter state immediately
    // -------------------------------------------------------------------------

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        if (plugin.getChatFilterManager() != null) {
            plugin.getChatFilterManager().handleQuit(uuid);
        }
        lastInvShowcase.remove(uuid);
    }

    // -------------------------------------------------------------------------
    // CHAT DELIVERY
    // -------------------------------------------------------------------------

    private void sendNormalChat(Player sender, Set<Player> recipients, String message) {
        TextComponent root = buildChatPrefixComponent(sender);
        String body = ChatColor.DARK_GRAY + " \u00BB "
                + ChatColor.translateAlternateColorCodes('&', resolveMessageColorLegacy(sender))
                + message;
        for (BaseComponent b : TextComponent.fromLegacyText(body)) {
            root.addExtra(b);
        }

        for (Player r : recipients) {
            if (r != null && r.isOnline()) r.spigot().sendMessage(root);
        }
        Bukkit.getConsoleSender().sendMessage(root.toLegacyText());
    }

    private void sendJsonChat(Player sender, Set<Player> recipients, String message) {
        final String prefix = ChatColor.DARK_GRAY + " \u00BB "
                + ChatColor.translateAlternateColorCodes('&', resolveMessageColorLegacy(sender));

        // Inventory snapshot with atomic CAS cooldown — no check-then-act race
        String snapshotId = null;
        final boolean needsInv = containsToken(message, "[inv]") || containsToken(message, "[inventory]");

        if (needsInv && plugin.getShowcaseManager() != null) {
            long now = System.currentTimeMillis();
            AtomicLong stamp = lastInvShowcase.computeIfAbsent(
                    sender.getUniqueId(), k -> new AtomicLong(0L));

            long prev = stamp.get();
            // CAS: only create snapshot if cooldown has elapsed and we win the race
            if (now - prev >= 7000L && stamp.compareAndSet(prev, now)) {
                snapshotId = plugin.getShowcaseManager().createSnapshot(sender);
            }
        }

        TextComponent root = buildChatPrefixComponent(sender);
        for (BaseComponent b : TextComponent.fromLegacyText(prefix)) {
            root.addExtra(b);
        }

        String[] parts = message.split(" ");
        for (int i = 0; i < parts.length; i++) {
            String word = parts[i];

            if (word.equalsIgnoreCase("[inv]") || word.equalsIgnoreCase("[inventory]")) {
                root.addExtra(buildInventoryComponent(sender, snapshotId));
            } else if (word.equalsIgnoreCase("[item]")) {
                root.addExtra(buildItemComponent(sender));
            } else {
                root.addExtra(new TextComponent(word));
            }

            if (i < parts.length - 1) {
                root.addExtra(new TextComponent(" "));
            }
        }

        for (Player r : recipients) {
            if (r != null && r.isOnline()) {
                r.spigot().sendMessage(root);
            }
        }
        Bukkit.getConsoleSender().sendMessage(root.toLegacyText());
    }

    // -------------------------------------------------------------------------
    // JSON COMPONENTS
    // -------------------------------------------------------------------------

    private BaseComponent buildInventoryComponent(Player sender, String snapshotId) {
        TextComponent btn = new TextComponent("[Inventory]");

        if (snapshotId != null && !snapshotId.isEmpty()) {
            btn.setColor(net.md_5.bungee.api.ChatColor.GOLD);
            btn.setBold(true);
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ChatColor.YELLOW + "Click to view "
                            + sender.getName() + "'s inventory").create()));
            btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/#showcase " + snapshotId));
        } else {
            btn.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);
            btn.setBold(false);
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ChatColor.RED + "Inventory preview is on cooldown.").create()));
        }

        return btn;
    }

    private BaseComponent buildItemComponent(Player sender) {
        ItemStack hand = sender.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            TextComponent none = new TextComponent("[No Item]");
            none.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);
            return none;
        }

        String iName = getItemName(hand);

        TextComponent open  = new TextComponent("[");
        TextComponent item  = new TextComponent(iName);
        TextComponent close = new TextComponent("]");
        open.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);
        item.setColor(net.md_5.bungee.api.ChatColor.AQUA);
        close.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);

        StringBuilder hov = new StringBuilder();
        hov.append(ChatColor.AQUA).append(iName).append("\n");

        Map<Enchantment, Integer> enchants = hand.getEnchantments();
        if (enchants != null && !enchants.isEmpty()) {
            for (Map.Entry<Enchantment, Integer> entry : enchants.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) continue;
                hov.append(ChatColor.GRAY)
                        .append(getCleanEnchantName(entry.getKey()))
                        .append(" ")
                        .append(toRoman(entry.getValue()))
                        .append("\n");
            }
        }

        if (hand.hasItemMeta() && hand.getItemMeta().hasLore()) {
            for (String line : hand.getItemMeta().getLore()) {
                hov.append(ChatColor.translateAlternateColorCodes('&', line)).append("\n");
            }
        }

        HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(hov.toString()).create());
        open.setHoverEvent(hover);
        item.setHoverEvent(hover);
        close.setHoverEvent(hover);

        TextComponent combined = new TextComponent("");
        combined.addExtra(open);
        combined.addExtra(item);
        combined.addExtra(close);
        return combined;
    }

    // -------------------------------------------------------------------------
    // SHADOW COMMAND (showcase viewer)
    // -------------------------------------------------------------------------

    @EventHandler
    public void onShadowCommand(PlayerCommandPreprocessEvent e) {
        if (e.getMessage() == null || !e.getMessage().startsWith("/#showcase ")) return;

        e.setCancelled(true);
        String id = e.getMessage().substring("/#showcase ".length()).trim();
        Player p = e.getPlayer();

        if (id.isEmpty()) {
            p.sendMessage(ChatColor.RED + "Invalid showcase ID.");
            return;
        }

        Inventory snap = plugin.getShowcaseManager() != null
                ? plugin.getShowcaseManager().getSnapshot(id)
                : null;

        if (snap != null) {
            p.openInventory(snap);
        } else {
            p.sendMessage(ChatColor.RED + "This inventory preview has expired.");
        }
    }

    // -------------------------------------------------------------------------
    // PREFIX BUILDER
    // -------------------------------------------------------------------------

    /** [0] = translated legacy prefix before the name, [1] = translated colored display name. */
    private String[] buildPrefixParts(Player p) {
        StringBuilder sb = new StringBuilder();

        if (plugin.getChatTagManager() != null) {
            String activeId = plugin.getChatTagManager().getActiveTagId(p);
            if (activeId != null && !activeId.equalsIgnoreCase("default")) {
                String display = plugin.getChatTagManager().getActiveTagDisplay(p);
                if (display != null && !display.trim().isEmpty()) {
                    sb.append(display.trim()).append(" ");
                }
            }
        }

        PlayerData data = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getData(p.getUniqueId()) : null;
        if (data != null) {
            int lvl = data.getProfileLevel();
            sb.append("&8[").append(getLevelColor(lvl)).append(lvl).append("&8] ");
        }

        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(p) : null;
        if (clan != null) {
            String clanColor = clan.getNametagColorCode() != null ? "&" + clan.getNametagColorCode() : "&7";
            sb.append("&8[").append(clanColor).append(clan.getName()).append("&8] ");
        }

        String rankPart = plugin.getChatTagManager() != null
                ? plugin.getChatTagManager().getVaultPrefix(p) : null;
        String nameColor = "&7";

        if (rankPart != null && !rankPart.trim().isEmpty()) {
            String trimmed = rankPart.trim();
            sb.append(trimmed);
            if (!trimmed.endsWith(" ")) sb.append(" ");

            String translatedRank = ChatColor.translateAlternateColorCodes('&', rankPart);
            String lastColors = ChatColor.getLastColors(translatedRank);
            if (lastColors != null && !lastColors.isEmpty()) {
                nameColor = lastColors.replace(ChatColor.COLOR_CHAR, '&');
            }
        }

        String displayName = plugin.getNicknameManager() != null
                ? plugin.getNicknameManager().getDisplayName(p)
                : p.getName();
        return new String[] {
                ChatColor.translateAlternateColorCodes('&', sb.toString()),
                ChatColor.translateAlternateColorCodes('&', nameColor + displayName)
        };
    }

    /**
     * Chat prefix as a component — the sender's name shows a Player Info hover
     * and click suggests {@code /msg <name> }.
     */
    private TextComponent buildChatPrefixComponent(Player p) {
        String[] parts = buildPrefixParts(p);
        TextComponent root = new TextComponent("");
        for (BaseComponent b : TextComponent.fromLegacyText(parts[0])) {
            root.addExtra(b);
        }

        HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(buildPlayerInfoHover(p)).create());
        ClickEvent click = new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/msg " + p.getName() + " ");
        for (BaseComponent b : TextComponent.fromLegacyText(parts[1])) {
            b.setHoverEvent(hover);
            b.setClickEvent(click);
            root.addExtra(b);
        }
        return root;
    }

    private String buildPlayerInfoHover(Player p) {
        StringBuilder sb = new StringBuilder();
        sb.append(ChatColor.WHITE).append(p.getName()).append("\n");

        PlayerData data = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getData(p.getUniqueId()) : null;
        if (data != null) {
            sb.append(ChatColor.GRAY).append("Level: ")
                    .append(ChatColor.GOLD).append(data.getProfileLevel()).append("\n");
            sb.append(ChatColor.GRAY).append("Kills: ")
                    .append(ChatColor.GREEN).append(data.getKills())
                    .append(ChatColor.GRAY).append("  Deaths: ")
                    .append(ChatColor.RED).append(data.getDeaths()).append("\n");
            sb.append(ChatColor.GRAY).append("Streak: ")
                    .append(ChatColor.YELLOW).append(data.getCurrentStreak()).append("\n");
        }

        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(p) : null;
        if (clan != null) {
            sb.append(ChatColor.GRAY).append("Team: ")
                    .append(ChatColor.YELLOW).append(clan.getName()).append("\n");
        }

        sb.append("\n").append(ChatColor.DARK_GRAY).append("Click to message");
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // UTILS
    // -------------------------------------------------------------------------

    private boolean containsToken(String msg, String token) {
        if (msg == null || token == null) return false;
        return msg.toLowerCase(Locale.ROOT).contains(token.toLowerCase(Locale.ROOT));
    }

    private String getLevelColor(int level) {
        if (level >= 100) return "&c";
        if (level >= 75)  return "&d";
        if (level >= 50)  return "&b";
        if (level >= 30)  return "&a";
        if (level >= 10)  return "&6";
        return "&7";
    }

    private String resolveMessageColorLegacy(Player player) {
        String configured = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getChatColor(player.getUniqueId())
                : "&f";
        if (!hasPremiumChatColorAccess(player)) return "&f";
        return configured == null || configured.isEmpty() ? "&f" : configured;
    }

    private boolean hasPremiumChatColorAccess(Player player) {
        return player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.chatcolor");
    }

    private String getItemName(ItemStack item) {
        if (item != null && item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return ChatColor.translateAlternateColorCodes('&', item.getItemMeta().getDisplayName());
        }
        String type = (item == null ? "AIR" : item.getType().name())
                .replace("_", " ").toLowerCase(Locale.ROOT);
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

    private String getCleanEnchantName(Enchantment ench) {
        if (ench == null) return "Unknown";
        String mapped = enchantNames.get(ench.getName());
        return mapped != null ? mapped : capitalizeFully(ench.getName());
    }

    private String capitalizeFully(String name) {
        if (name == null || name.isEmpty()) return "";
        String[] parts = name.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" ");
        }
        return sb.toString().trim();
    }

    private String toRoman(int number) {
        if (number <= 0) return "0";
        if (number > 10) return String.valueOf(number);
        Integer l = romanMap.floorKey(number);
        if (l == null) return String.valueOf(number);
        if (number == l) return romanMap.get(number);
        return romanMap.get(l) + toRoman(number - l);
    }

    private void initEnchantNames() {
        enchantNames.put("DAMAGE_ALL",               "Sharpness");
        enchantNames.put("DAMAGE_ARTHROPODS",         "Bane of Arthropods");
        enchantNames.put("DAMAGE_UNDEAD",             "Smite");
        enchantNames.put("DIG_SPEED",                 "Efficiency");
        enchantNames.put("DURABILITY",                "Unbreaking");
        enchantNames.put("THORNS",                    "Thorns");
        enchantNames.put("FIRE_ASPECT",               "Fire Aspect");
        enchantNames.put("KNOCKBACK",                 "Knockback");
        enchantNames.put("LOOT_BONUS_BLOCKS",         "Fortune");
        enchantNames.put("LOOT_BONUS_MOBS",           "Looting");
        enchantNames.put("OXYGEN",                    "Respiration");
        enchantNames.put("PROTECTION_ENVIRONMENTAL",  "Protection");
        enchantNames.put("PROTECTION_EXPLOSIONS",     "Blast Protection");
        enchantNames.put("PROTECTION_FALL",           "Feather Falling");
        enchantNames.put("PROTECTION_FIRE",           "Fire Protection");
        enchantNames.put("PROTECTION_PROJECTILE",     "Projectile Protection");
        enchantNames.put("SILK_TOUCH",                "Silk Touch");
        enchantNames.put("WATER_WORKER",              "Aqua Affinity");
        enchantNames.put("ARROW_FIRE",                "Flame");
        enchantNames.put("ARROW_DAMAGE",              "Power");
        enchantNames.put("ARROW_KNOCKBACK",           "Punch");
        enchantNames.put("ARROW_INFINITE",            "Infinity");
        enchantNames.put("LUCK",                      "Luck of the Sea");
        enchantNames.put("LURE",                      "Lure");
        enchantNames.put("DEPTH_STRIDER",             "Depth Strider");
    }

    private void initRomanMap() {
        romanMap.put(10, "X");
        romanMap.put(9,  "IX");
        romanMap.put(5,  "V");
        romanMap.put(4,  "IV");
        romanMap.put(1,  "I");
    }
}
