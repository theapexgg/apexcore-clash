package gg.theapex.core.sets;

import de.tr7zw.changeme.nbtapi.NBTItem;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public enum SetBonus {

    BLACKBEARD("Blackbeard's Set", 0.05, SetType.PVP_DAMAGE),
    BARBOSSA("Barbossa's Set", 0.10, SetType.PVP_DAMAGE_COINS),
    DAVY_JONES("Davy Jones's Set", 0.20, SetType.FISH_ECONOMY),
    ARMANDO("Armando's Set", 0.20, SetType.NETHERSTAR_ECONOMY),
    /** Full set: less damage taken (scales with level like other sets). */
    AETHER("Aether Set", 0.05, SetType.PVP_TAKEN_REDUCTION),
    OBLIVION("Oblivion Set", 0.10, SetType.PVP_TAKEN_REDUCTION),
    /** Same percent: less damage taken + more damage dealt (PvP only, see CombatEnchantListener). */
    IMMORTAL("Immortal Set", 0.07, SetType.PVP_TUNING_MIRROR);

    /** NBT key on set armor — must match {@link gg.theapex.core.managers.SetBonusManager#TAG_SET}. */
    public static final String NBT_TAG_SET = "apex_set";
    public static final String NBT_TAG_SET_LEVEL = "apex_set_lvl";

    private final String name;
    private final double multiplier;
    private final SetType type;

    SetBonus(String name, double multiplier, SetType type) {
        this.name = name;
        this.multiplier = multiplier;
        this.type = type;
    }

    public String getName() { return name;  }
    public double getMultiplier() { return multiplier; }
    public SetType getType() { return type; }
    public int getBasePercentPoints() { return (int) Math.round(multiplier * 100.0D); }

    /**
     * Detects which set bonus the player has active (if any).
     * Returns null if no full set is worn or pieces are mismatched.
     */
    public static SetBonus detectSet(Player p) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (armor == null || armor.length != 4) return null;

        String firstSet = null;
        for (ItemStack piece : armor) {
            // 1.8 Spigot protection: air slots can sometimes be null or Material.AIR
            if (piece == null || piece.getType() == Material.AIR || !piece.hasItemMeta() || !piece.getItemMeta().hasLore()) {
                return null;
            }

            String detected = extractSetFromLore(piece);
            if (detected == null) return null;

            if (firstSet == null) {
                firstSet = detected;
            } else if (!firstSet.equals(detected)) {
                // Mismatched pieces
                return null;
            }
        }

        return fromString(firstSet);
    }

    public static SetBonus detectSetFromSinglePiece(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return null;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(NBT_TAG_SET)) {
                SetBonus byNbt = fromString(nbt.getString(NBT_TAG_SET));
                if (byNbt != null) return byNbt;
            }
        } catch (Throwable ignored) { }

        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return null;
        String setName = extractSetFromLore(item);
        return setName != null ? fromString(setName) : null;
    }

    /**
     * Reads display set name from lore: {@code Part of the Blackbeard's Set Series}
     * (legacy {@code Part of: Name} still supported).
     */
    private static String extractSetFromLore(ItemStack item) {
        for (String line : item.getItemMeta().getLore()) {
            String stripped = ChatColor.stripColor(line).trim();
            if (stripped.contains("Part of the ") && stripped.endsWith(" Series")) {
                int start = stripped.indexOf("Part of the ") + "Part of the ".length();
                int end = stripped.indexOf(" Series", start);
                if (end > start) return stripped.substring(start, end).trim();
            }
            if (stripped.contains("Part of:")) {
                String[] parts = stripped.split("Part of:", 2);
                if (parts.length > 1) return parts[1].trim();
            }
        }
        return null;
    }

    private static SetBonus fromString(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String t = raw.trim();
        for (SetBonus set : values()) {
            if (set.name().equalsIgnoreCase(t) || set.getName().equalsIgnoreCase(t)) {
                return set;
            }
        }
        return null;
    }

    public enum SetType {
        PVP_DAMAGE,              // +5% PvP damage (Blackbeard)
        PVP_DAMAGE_COINS,        // +10% PvP damage + double coins on kill (Barbossa)
        FISH_ECONOMY,            // +20% fishing sell price (Davy Jones)
        NETHERSTAR_ECONOMY,      // +20% chance to double nether star drops (Armando)
        PVP_TAKEN_REDUCTION,     // % less incoming PvP damage (Aether / Oblivion)
        PVP_TUNING_MIRROR        // Immortal: same % DR on victim + same % damage boost on attacker
    }
}
