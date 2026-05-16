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
    public final boolean purchaseable;      // Can be bought in /tags GUI
    public final boolean voucherRequired;   // Requires voucher item to unlock
    public final String description;

    /**
     * Main Constructor - Updated with purchaseable & voucher flags
     */
    public ChatTag(String id, String displayName, String formattedTag, Material icon, 
                   int costDollars, boolean free, boolean purchaseable, boolean voucherRequired, String description) {
        this.id = id;
        // Ensure color translation happens here once
        this.displayName = ChatColor.translateAlternateColorCodes('&', displayName);
        this.formattedTag = ChatColor.translateAlternateColorCodes('&', formattedTag);
        this.icon = icon;
        this.costDollars = costDollars;
        this.free = free;
        this.purchaseable = purchaseable;
        this.voucherRequired = voucherRequired;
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
                true,  // Default tags are purchaseable
                false, // Don't require voucher
                "" // No description for defaults usually
        );
    }

    /**
     * APEX Tag System: Smart Config Loader with Voucher Support
     * 
     * Config Format:
     *   tag_id:
     *     display: '&6&lTAG'              # GUI display name
     *     tag: '&6&lTAG'                  # Chat prefix (optional, defaults to display)
     *     description: '&7Description'    # Lore text
     *     purchaseable: true/false        # Can buy in GUI (default: false)
     *     costDollars: 10000              # Price if purchaseable
     *     voucherRequired: true/false     # Requires voucher item (default: true)
     *     free: true/false                # Auto-granted (default: false)
     */
    public static ChatTag fromConfig(ConfigurationSection section) {
        String id = section.getName(); // The key IS the ID

        // Use "display" key for GUI Name, fallback to ID if missing
        String guiDisplay = section.getString("display", "&b&l" + id.toUpperCase());

        // Use "tag" key for Chat Prefix, fallback to GUI name
        String chatTag = section.getString("tag", guiDisplay);

        int costDollars = section.getInt("costDollars", 0);
        boolean purchaseable = section.getBoolean("purchaseable", false); // Default: NOT purchaseable
        boolean voucherRequired = section.getBoolean("voucherRequired", !purchaseable); // If not purchaseable, requires voucher
        boolean free = section.getBoolean("free", false); // Default: not free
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
                purchaseable,
                voucherRequired,
                description
        );
    }
}
