package gg.theapex.core.crates;

import org.bukkit.inventory.ItemStack;
import java.util.List;

public class Crate {
    private final String id;
    private final String displayName;
    private final ItemStack keyItem; // The physical key
    private final int glassColor;
    private final List<CrateReward> rewards;

    public Crate(String id, String displayName, ItemStack keyItem, int glassColor, List<CrateReward> rewards) {
        this.id = id;
        this.displayName = displayName;
        this.keyItem = keyItem;
        this.glassColor = glassColor;
        this.rewards = rewards;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public ItemStack getKeyItem() { return keyItem; }
    public int getGlassColor() { return glassColor; }
    public List<CrateReward> getRewards() { return rewards; }

    // Helper to calculate total weight for RNG later
    public double getTotalChance() {
        return rewards.stream().mapToDouble(CrateReward::getChance).sum();
    }
}
