package gg.theapex.core.pets;

import org.bukkit.potion.PotionEffectType;

public enum PetType {

    LION("XyroVantix_911",            PotionEffectType.INCREASE_DAMAGE),
    RHINO("StickyRhino521",   PotionEffectType.ABSORPTION),
    CHEETAH("jaguarman351",   PotionEffectType.SPEED),
    CAGE("_Skoda_Octavia_",   null);

    private final String skullOwner;
    private final PotionEffectType effectType;

    PetType(String skullOwner, PotionEffectType effectType) {
        this.skullOwner = skullOwner;
        this.effectType = effectType;
    }

    public String getSkullOwner()          { return skullOwner; }
    public PotionEffectType getEffectType() { return effectType; }

    /** Max uses before the pet breaks. Level 1=25, 2=50, 3=75 */
    public int getMaxUses(int level) {
        return level * 25;
    }

    /** Cost to repair a broken pet back to full uses */
    public int getRepairCost(int level) {
        switch (level) {
            case 1:  return 2_400;
            case 2:  return 4_800;
            case 3:  return 7_200;
            default: return 2_400;
        }
    }

    public int getDurationSeconds(int level) {
        switch (this) {
            case LION:    return level == 1 ? 3  : (level == 2 ? 4  : 5);
            case RHINO:   return 30;
            case CHEETAH: return level == 1 ? 5  : (level == 2 ? 7  : 9);
            case CAGE:    return level == 1 ? 6  : (level == 2 ? 8  : 10);
            default:      return 5;
        }
    }

    public int getCageDurationTicks(int level) {
        switch (level) {
            case 1:  return 120;
            case 2:  return 160;
            case 3:  return 200;
            default: return 120;
        }
    }

    public int getCooldownSeconds(int level) {
        switch (this) {
            case LION:    return level == 1 ? 120 : (level == 2 ? 105 : 90);
            case RHINO:   return level == 1 ? 150 : (level == 2 ? 120 : 90);
            case CHEETAH: return level == 1 ? 120 : (level == 2 ? 105 : 90);
            case CAGE:    return level == 1 ? 120 : (level == 2 ? 105 : 90);
            default:      return 120;
        }
    }

    public int getAmplifier(int level) {
        switch (this) {
            case LION:    return 1;
            case RHINO:   return level < 3 ? 1 : 2;
            case CHEETAH: return 2;
            default:      return 0;
        }
    }

    public String getDisplayColor() {
        switch (this) {
            case LION:    return "&c";
            case RHINO:   return "&7";
            case CHEETAH: return "&e";
            case CAGE:    return "&f";
            default:      return "&f";
        }
    }

    public String getDescription(int level) {
        switch (this) {
            case LION:    return "&7Grants &cStrength II &7for &f" + getDurationSeconds(level) + "s";
            case RHINO:   return "&7Grants &6Absorption &7(" + (level == 1 ? "3" : level == 2 ? "4" : "5") + " golden hearts)";
            case CHEETAH: return "&7Grants &aSpeed III &7for &f" + getDurationSeconds(level) + "s";
            case CAGE:    return "&7Traps last-hit enemy in a &f5x5 cage &7within &f3 blocks";
            default:      return "";
        }
    }
}
