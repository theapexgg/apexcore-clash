package gg.theapex.core.data;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

public class ChatTag {

    public final String id;
    public final String displayName;
    public final String formattedTag;
    public final Material icon;
    public final int costDollars;
    public final boolean free;
    public final String description;

    /**
     * Main Constructor
     */
    public ChatTag(String id, String displayName, String formattedTag, Material icon, int costDollars, boolean free, String description) {
        this.id = id;
        // Ensure color translation happens here once
        this.displayName = ChatColor.translateAlternateColorCodes('&', displayName);
        this.formattedTag = ChatColor.translateAlternateColorCodes('&', formattedTag);
        this.icon = icon;
        this.costDollars = costDollars;
        this.free = free;
        this.description = description != null ? ChatColor.translateAlternateColorCodes('&', description) : "";
    }

    /**
     * Fallback / Default Constructor (For built-in default tags)
     */
    public ChatTag(String id, String colorCode, String formattedTag, Material icon, int costDollars, boolean free) {
        this(
                id,
                colorCode + "&l" + id.toUpperCase(), // e.g. "&7&lDEFAULT"
                formattedTag,
                icon,
                costDollars,
                free,
                "" // No description for defaults usually
        );
    }

    // PREMIUM ARCHON-STYLE: Smart Config Loader
    public static ChatTag fromConfig(ConfigurationSection section) {
        String id = section.getName(); // The key IS the ID

        // Use "display" key for GUI Name, fallback to ID if missing
        String guiDisplay = section.getString("display", "&b&l" + id.toUpperCase());

        // Use "tag" key for Chat Prefix, fallback to GUI name
        String chatTag = section.getString("tag", guiDisplay);

        int costDollars = section.getInt("costDollars", 0);
        boolean free = section.getBoolean("free", costDollars <= 0); // Auto-free if cost is 0
        String description = section.getString("description", "");

        // Always use NAME_TAG for consistency in GUI logic
        Material mat = Material.NAME_TAG;

        return new ChatTag(
                id,
                guiDisplay,
                chatTag,
                mat,
                costDollars,
                free,
                description
        );
    }
}
