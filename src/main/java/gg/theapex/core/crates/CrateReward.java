package gg.theapex.core.crates;

import org.bukkit.Material;
import java.util.List;

public class CrateReward {
    private final String name;
    private final Material displayMaterial;
    private final double chance;
    private final boolean broadcast;
    private final List<String> commands;
    private final List<String> items;
    private final int amount;  // ← NEW FIELD

    public CrateReward(String name, Material displayMaterial, double chance, boolean broadcast,
                       List<String> commands, List<String> items, int amount) {
        this.name = name;
        this.displayMaterial = displayMaterial;
        this.chance = chance;
        this.broadcast = broadcast;
        this.commands = commands;
        this.items = items;
        this.amount = Math.max(amount, 1);  // Minimum 1
    }

    // Existing getters...
    public String getName() { return name; }
    public Material getDisplayMaterial() { return displayMaterial; }
    public double getChance() { return chance; }
    public boolean isBroadcast() { return broadcast; }
    public List<String> getCommands() { return commands; }
    public List<String> getItems() { return items; }

    // NEW GETTER
    public int getAmount() { return amount; }
}
