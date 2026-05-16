package gg.theapex.core.crates;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;

public class CrateReward {
    private final String name;
    private final Material displayMaterial;
    private final double chance;
    private final boolean broadcast;
    private final List<String> commands;
    private final List<String> items;
    private final int amount;

    /** Optional rich-item preview (overrides displayMaterial in the GUI when set). */
    private ItemStack previewItem;

    public CrateReward(String name, Material displayMaterial, double chance, boolean broadcast,
                       List<String> commands, List<String> items, int amount) {
        this.name = name;
        this.displayMaterial = displayMaterial;
        this.chance = chance;
        this.broadcast = broadcast;
        this.commands = commands;
        this.items = items;
        this.amount = Math.max(amount, 1);
    }

    public String getName() { return name; }
    public Material getDisplayMaterial() { return displayMaterial; }
    public double getChance() { return chance; }
    public boolean isBroadcast() { return broadcast; }
    public List<String> getCommands() { return commands; }
    public List<String> getItems() { return items; }
    public int getAmount() { return amount; }

    public ItemStack getPreviewItem() { return previewItem; }
    public void setPreviewItem(ItemStack previewItem) { this.previewItem = previewItem; }
}
