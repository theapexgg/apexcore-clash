package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.ChatTag;
import gg.theapex.core.data.PlayerData;
import net.milkbowl.vault.chat.Chat;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.io.File;
import java.util.*;

public class ChatTagManager {

    private final ApexCore plugin;

    // UUID -> active tag id
    private final Map<UUID, String> activeTags = new HashMap<>();

    // tagId (lowercase) -> tag data
    private final Map<String, ChatTag> availableTags = new LinkedHashMap<>();

    // Everyone has these by default
    private final List<String> defaultTags = Arrays.asList("default", "player");

    public ChatTagManager(ApexCore plugin) {
        this.plugin = plugin;
        loadTags();
    }

    public void loadTags() {
        // ✅ CHANGED: Load from tags.yml instead of config.yml
        File tagsFile = new File(plugin.getDataFolder(), "tags.yml");

        if (!tagsFile.exists()) {
            plugin.saveResource("tags.yml", false);
        }

        FileConfiguration config = YamlConfiguration.loadConfiguration(tagsFile);

        availableTags.clear();

        // Built-ins
        // Config tags from tags.yml
        ConfigurationSection sec = config.getConfigurationSection("chat-tags");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection tagSec = sec.getConfigurationSection(key);
                if (tagSec == null) continue;

                ChatTag tag = ChatTag.fromConfig(tagSec);
                if (tag == null) continue;

                availableTags.put(key.toLowerCase(), tag);
            }
        }

        plugin.getLogger().info("Loaded " + availableTags.size() + " chat tags from tags.yml");
    }

    public Collection<ChatTag> getAllTags() {
        return Collections.unmodifiableCollection(availableTags.values());
    }

    public ChatTag getTag(String id) {
        if (id == null) return null;
        return availableTags.get(id.toLowerCase());
    }

    public String getVaultPrefix(Player player) {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Vault")) return "";
        RegisteredServiceProvider<Chat> rsp = Bukkit.getServicesManager().getRegistration(Chat.class);
        if (rsp == null || rsp.getProvider() == null) return "";
        String prefix = rsp.getProvider().getPlayerPrefix(player);
        return prefix != null ? ChatColor.translateAlternateColorCodes('&', prefix) : "";
    }

    // ============================================================
    // OWNED / ACTIVE
    // ============================================================

    public List<String> getOwnedTags(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        List<String> owned = new ArrayList<>();

        // Add defaults
        for (String def : defaultTags) owned.add(def.toLowerCase());

        // Add saved
        if (data != null) {
            for (String t : data.getOwnedTags()) {
                if (t == null) continue;
                String id = t.toLowerCase();
                if (!owned.contains(id)) owned.add(id);
            }
        }
        return owned;
    }

    public void setActiveTag(Player player, String tagId) {
        if (tagId == null) return;
        tagId = tagId.toLowerCase();

        if (!availableTags.containsKey(tagId)) {
            player.sendMessage(ChatColor.RED + "Tag not found.");
            return;
        }
        if (!getOwnedTags(player).contains(tagId)) {
            player.sendMessage(ChatColor.RED + "You don't own this tag.");
            return;
        }

        activeTags.put(player.getUniqueId(), tagId);
        player.sendMessage(ChatColor.GREEN + "Active tag set to " + ChatColor.stripColor(getDisplayName(tagId)));
    }

    public String getActiveTagId(Player player) {
        return activeTags.getOrDefault(player.getUniqueId(), "default").toLowerCase();
    }

    public String getActiveTagDisplay(Player player) {
        String id = getActiveTagId(player);
        ChatTag tag = availableTags.get(id);
        if (tag == null) tag = availableTags.get("default");
        if (tag == null) return "";
        return ChatColor.translateAlternateColorCodes('&', tag.formattedTag);
    }

    private String getDisplayName(String tagId) {
        ChatTag tag = availableTags.get(tagId.toLowerCase());
        if (tag == null) return tagId;
        return ChatColor.translateAlternateColorCodes('&', tag.displayName);
    }

    // ============================================================
    // PURCHASE
    // ============================================================

    public boolean purchaseTag(Player player, String tagId) {
        if (tagId == null) return false;
        tagId = tagId.toLowerCase();

        ChatTag tag = availableTags.get(tagId);
        if (tag == null) {
            player.sendMessage(ChatColor.RED + "Tag not found.");
            return false;
        }

        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) {
            player.sendMessage(ChatColor.RED + "Data not loaded.");
            return false;
        }

        if (getOwnedTags(player).contains(tagId)) {
            player.sendMessage(ChatColor.RED + "You already own this tag!");
            return false;
        }

        double balance = plugin.getEconomyManager().getBalance(player);
        if (tag.costDollars > 0 && balance < tag.costDollars) {
            player.sendMessage(ChatColor.RED + "Need $" + tag.costDollars + " (you have $" + (int)balance + ")");
            return false;
        }

        if (!tag.free && tag.costDollars > 0) {
            plugin.getEconomyManager().withdraw(player, tag.costDollars);
            plugin.getLogger().info(player.getName() + " bought tag '" + tagId + "' for $" + tag.costDollars);
        }

        data.addOwnedTag(tagId);
        plugin.getPlayerDataManager().savePlayer(player.getUniqueId());

        setActiveTag(player, tagId);
        openTagsGUI(player, 1); // Refresh GUI (Page 1 or keep current if passed)
        player.sendMessage(ChatColor.GREEN + "Purchased " + ChatColor.stripColor(tag.displayName) + "!");
        return true;
    }

    // ============================================================
    // GUI WITH PAGINATION
    // ============================================================

    public void openTagsGUI(Player player) {
        openTagsGUI(player, 1);
    }

    public void openTagsGUI(Player player, int page) {
        List<String> owned = getOwnedTags(player);
        String activeId = getActiveTagId(player);

        List<String> allTagIds = new ArrayList<>(availableTags.keySet());

        // 45 tags per page (Rows 1-5), Row 6 is nav
        int pageSize = 45;
        int totalTags = allTagIds.size();
        int totalPages = (int) Math.ceil((double) totalTags / pageSize);

        // Clamp page
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        Inventory gui = Bukkit.createInventory(
                null, 54,
                ChatColor.translateAlternateColorCodes('&',
                        "&6&lCHAT TAGS &8(" + page + "/" + totalPages + ")")
        );

        int startIndex = (page - 1) * pageSize;
        int endIndex = Math.min(startIndex + pageSize, totalTags);

        // Fill Tags
        int slot = 0;
        for (int i = startIndex; i < endIndex; i++) {
            String id = allTagIds.get(i);
            ChatTag tag = availableTags.get(id);

            boolean isOwned = owned.contains(id);
            boolean isActive = id.equalsIgnoreCase(activeId);
            String status = isActive ? "&a&lACTIVE" : (isOwned ? "&e&lSELECT" : "&c&lLOCKED");

            gui.setItem(slot++, createTagItem(id, tag, status, isOwned, player));
        }

        // Navigation Items
        if (page > 1) {
            gui.setItem(45, createNavItem("&e« Previous Page", page - 1));
        }

        gui.setItem(49, createCloseItem());

        if (page < totalPages) {
            gui.setItem(53, createNavItem("&eNext Page »", page + 1));
        }

        player.openInventory(gui);
    }

    private ItemStack createNavItem(String name, int targetPage) {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        // Hide page number in lore for Listener to read
        meta.setLore(Collections.singletonList(ChatColor.BLACK + "Page " + targetPage));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createCloseItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.RED + "Close");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createTagItem(String id, ChatTag tag, String status, boolean owned, Player player) {
        ItemStack item = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', tag.displayName));

            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Status: " + ChatColor.translateAlternateColorCodes('&', status));

            if (!tag.description.isEmpty()) {
                lore.add(ChatColor.translateAlternateColorCodes('&', tag.description));
            }

            if (!owned) {
                double balance = plugin.getEconomyManager().getBalance(player);
                if (tag.costDollars > 0) {
                    String canAfford = (balance >= tag.costDollars) ? ChatColor.GREEN + "$" : ChatColor.RED + "$";
                    lore.add(canAfford + "" + tag.costDollars);
                } else {
                    lore.add(ChatColor.GREEN + "FREE");
                }
            }

            // IMPORTANT: Add ID back invisibly for the Listener to identify the tag
            lore.add(ChatColor.BLACK + "ID:" + id);

            if (owned) {
                meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }

            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
}