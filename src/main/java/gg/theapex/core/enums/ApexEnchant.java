package gg.theapex.core.enums;

import java.util.ArrayList;
import java.util.List;

public enum ApexEnchant {

    // ===================================
    // TIER 1: COMMON
    // ===================================
    POISON("Poison", "poison", 3, EnchantType.WEAPON, EnchantRarity.COMMON,
            "Has a chance to poison enemies on hit.", 80),
    CRIPPLE("Cripple", "cripple", 3, EnchantType.BOW, EnchantRarity.COMMON,
            "Has a chance to slow enemies hit by your arrows.", 70),
    AUTOSPEED("AutoSpeed", "autospeed", 2, EnchantType.BOOTS, EnchantRarity.COMMON,
            "Grants Speed while worn on boots.", 50),
    JUMPBOOST("JumpBoost", "jumpboost", 3, EnchantType.BOOTS, EnchantRarity.COMMON,
            "Grants Jump Boost while worn on boots.", 60),
    MULTI_CATCH("Multi-Catch", "multicatch", 3, EnchantType.FISHING_ROD, EnchantRarity.LEGENDARY,
            "Has a chance to catch extra fish.", 75),

    // ===================================
    // TIER 2: RARE
    // ===================================
    WITHER("Wither", "wither", 3, EnchantType.WEAPON, EnchantRarity.RARE,
            "Has a chance to wither enemies on hit.", 55),
    EXECUTE("Execute", "execute", 2, EnchantType.WEAPON, EnchantRarity.RARE,
            "Deals extra damage to enemies below 20% health.", 50),
    WEB("Web", "web", 3, EnchantType.BOW, EnchantRarity.RARE,
            "Has a chance to trap enemies in cobwebs on arrow hit.", 45),
    BLAZE("Blaze", "blaze", 1, EnchantType.ARMOR, EnchantRarity.RARE,
            "Grants Fire Resistance while equipped.", 60),
    REPULSE("Repulse", "repulse", 3, EnchantType.ARMOR, EnchantRarity.RARE,
            "Has a chance to knock back attackers when hit.", 40),
    LOOTER("Looter", "looter", 3, EnchantType.FISHING_ROD, EnchantRarity.RARE,
            "Improves your odds of fishing rare loot.", 50),

    // ===================================
    // TIER 3: LEGENDARY
    // ===================================
    LIFE_LEECH("Life Leech", "life_leech", 2, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Steals health from enemies you hit.", 20),
    PLASMA("Plasma", "plasma", 2, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Deals bonus damage that ignores armor.", 15),
    THUNDERSTRIKE("Thunderstrike", "thunderstrike", 3, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Has a chance to strike lightning and blind foes.", 25),
    EXPLOSIVE("Explosive", "explosive", 3, EnchantType.BOW, EnchantRarity.LEGENDARY,
            "Has a chance to explode when your arrow lands.", 30),
    BERSERKER("Berserker", "berserker", 3, EnchantType.ARMOR, EnchantRarity.LEGENDARY,
            "Full armor set: consecutive hits on the same victim may grant Strength II. Their hits back do not break your streak.", 15),
    INSULATION("Insulation", "insulation", 3, EnchantType.ARMOR, EnchantRarity.LEGENDARY,
            "Reduces PvP damage taken. Wearing all 4 pieces adds a bonus.", 18),
    QUICK_BITE("QuickBite", "quickbite", 3, EnchantType.FISHING_ROD, EnchantRarity.LEGENDARY,
            "Shortens how long you wait for a bite.", 40),
    COMBO("Combo", "combo", 2, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Bonus damage when you land 3 or more hits in a row.", 25);

    // ===================================
    // FIELDS
    // ===================================
    private final String displayName;
    private final String name;
    private final int maxLevel;
    private final EnchantType type;
    private final EnchantRarity rarity;
    private final String description;
    private final int weight;

    ApexEnchant(String displayName, String name, int maxLevel, EnchantType type,
                EnchantRarity rarity, String description, int weight) {
        this.displayName = displayName;
        this.name        = name;
        this.maxLevel    = maxLevel;
        this.type        = type;
        this.rarity      = rarity;
        this.description = description;
        this.weight      = weight;
    }

    public String getDisplayName()          { return displayName; }
    public String getName()                 { return name; }
    public int    getMaxLevel()             { return maxLevel; }
    public EnchantType getType()            { return type; }
    public EnchantRarity getRarity()        { return rarity; }
    public String getDescription()          { return description; }
    public int    getWeight()               { return weight; }

    /** Player-facing gear slot (books, help GUIs); not the enum constant name. */
    public String getTypeDisplayName() {
        return getEnchantTypeDisplayName(type);
    }

    /** Same labels as {@link #getTypeDisplayName()} for grouping in GUIs. */
    public static String getEnchantTypeDisplayName(EnchantType t) {
        if (t == null) return "Gear";
        switch (t) {
            case WEAPON:      return "Sword / Axe";
            case ARMOR:       return "All Armor";
            case BOOTS:       return "Boots";
            case BOW:         return "Bow";
            case FISHING_ROD: return "Fishing Rod";
            case TOOL:        return "Tool";
            default:          return "Gear";
        }
    }

    /** 1 = Common, 2 = Rare, 3 = Legendary */
    public int getTier()        { return rarity.ordinal() + 1; }
    public int getRarityTier()  { return getTier(); }

    public String getDisplayName(int level) {
        return displayName + " " + getRomanNumeral(level);
    }

    public String[] getDescriptionLines() {
        return wrapLore(description, 34);
    }

    /** Word-wrap for item lore (client line length). */
    private static String[] wrapLore(String text, int maxLen) {
        text = text.trim();
        if (text.isEmpty()) return new String[]{""};
        if (text.length() <= maxLen) return new String[]{text};
        List<String> lines = new ArrayList<>();
        String rest = text;
        while (!rest.isEmpty()) {
            if (rest.length() <= maxLen) {
                lines.add(rest);
                break;
            }
            int cut = maxLen;
            int space = rest.lastIndexOf(' ', maxLen);
            if (space > maxLen / 3) cut = space;
            lines.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        return lines.toArray(new String[lines.size()]);
    }

    /**
     * Canonical values used by BOTH the listener and documentation.
     * All values synced to match CombatEnchantListener exactly.
     */
    public double getValue(int level) {
        if (level <= 0) return 0;
        int safeLevel = Math.min(level, maxLevel);
        switch (this) {
            // WEAPON
            case LIFE_LEECH:    return safeLevel == 1 ? 0.5 : 1.0; // half-hearts leeched
            case PLASMA:        return safeLevel == 1 ? 1.0 : 1.5; // true dmg half-hearts
            case THUNDERSTRIKE: return safeLevel * 20;   // blind ticks (1s/2s/3s)
            case EXECUTE:       return 1.5 * safeLevel;  // flat bonus half-hearts (+1.5/3.0)
            case POISON:        return safeLevel * 20;   // ticks: 20/40/60 (= 1s/2s/3s of Poison II)
            case WITHER:        return safeLevel * 15;   // ticks: 15/30/45
            case COMBO:         return safeLevel * 1.5;  // max bonus half-hearts per chain (+0.75/1.5)
            // BOW
            case CRIPPLE:       return safeLevel * 20;   // slow ticks: 20/40/60
            case WEB:           return 3 + safeLevel;    // seconds: 4/5/6
            case EXPLOSIVE:     return 0.6 + safeLevel * 0.1; // Y launch velocity
            // ARMOR

            case REPULSE:       return 1.2 + safeLevel * 0.3; // knockback: 1.5/1.8/2.1
            // % PvP damage reduction per armor piece (see CombatEnchantListener)
            case INSULATION:    return safeLevel == 1 ? 1.25 : safeLevel == 2 ? 1.75 : 2.5;

            case BERSERKER:     return safeLevel == 1 ? 20 : safeLevel == 2 ? 50 : 100; // str II ticks
            // BOOTS
            case AUTOSPEED:     return (safeLevel >= 2) ? 1 : 0; // speed amp: 0/1
            case JUMPBOOST:     return safeLevel - 1;    // jump amp: 0/1/2
            // FISHING
            case MULTI_CATCH:   return safeLevel == 1 ? 1 : safeLevel == 2 ? 2 : 3; // bonus fish when proc succeeds
            case LOOTER:        return 0.5 + safeLevel * 0.25;
            case QUICK_BITE:    return safeLevel * 0.10;
            default:            return 0;
        }
    }

    /** Proc chance (0–1) for fishing enchants that use a roll before applying {@link #getValue(int)}. */
    public double getProcChance(int level) {
        if (level <= 0) return 0;
        switch (this) {
            case MULTI_CATCH:
                // T1 17%, T2 22%, T3 27% — bonus fish, not every catch
                return 0.12 + level * 0.05;
            default:
                return 0;
        }
    }

    private String getRomanNumeral(int level) {
        switch (level) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            default: return String.valueOf(level);
        }
    }

    public enum EnchantType {
        WEAPON, ARMOR, BOOTS, BOW, FISHING_ROD, TOOL
    }

    public enum EnchantRarity {
        COMMON(org.bukkit.ChatColor.GREEN + "",    "Common"),
        RARE(org.bukkit.ChatColor.YELLOW + "",     "Rare"),
        LEGENDARY(org.bukkit.ChatColor.GOLD + "",  "Legendary");

        private final String color;
        private final String displayName;

        EnchantRarity(String color, String displayName) {
            this.color       = color;
            this.displayName = displayName;
        }

        public String getColor()       { return color; }
        public String getDisplayName() { return displayName; }
    }
}
