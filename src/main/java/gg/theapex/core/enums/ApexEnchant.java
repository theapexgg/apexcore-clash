package gg.theapex.core.enums;

public enum ApexEnchant {

    // ===================================
    // TIER 1: COMMON (15 Levels)
    // ===================================

    BLEED("Bleed", "bleed", 3, EnchantType.WEAPON, EnchantRarity.COMMON,
            "Inflicts damage over time", 75),

    BUNNY("Bunny", "bunny", 2, EnchantType.ARMOR, EnchantRarity.COMMON,
            "Grants jump boost", 55),

    WELL_FED("Well-Fed", "well_fed", 1, EnchantType.ARMOR, EnchantRarity.COMMON,
            "Permanent saturation", 65),

    // ===================================
    // TIER 2: RARE (25 Levels)
    // ===================================

    GUILLOTINE("Guillotine", "guillotine", 3, EnchantType.WEAPON, EnchantRarity.RARE,
            "Extra chance for critical hits on enemies with low HP", 55),

    ARMORED("Armored", "armored", 3, EnchantType.ARMOR, EnchantRarity.RARE,
            "Reduces melee damage", 60),

    REINFORCED("Reinforced", "reinforced", 3, EnchantType.ARMOR, EnchantRarity.RARE,
            "Reduces critical damage", 40),

    FLASH("Flash", "flash", 2, EnchantType.ARMOR, EnchantRarity.RARE,
            "Grants speed boost", 50),

    // ===================================
    // TIER 3: LEGENDARY (35 Levels)
    // ===================================

    PLASMA("Plasma", "plasma", 3, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Deals additional true damage", 15),

    LIFESTEAL("Lifesteal", "lifesteal", 3, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Heals on hit", 20),

    TRAPPED("Trapped", "trapped", 3, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Chance to encase enemy in obsidian", 35),

    REFLECTIVE("Reflective", "reflective", 2, EnchantType.ARMOR, EnchantRarity.LEGENDARY,
            "Reflects damage", 40),

    INSULATION("Insulation", "insulation", 3, EnchantType.ARMOR, EnchantRarity.LEGENDARY,
            "Reduces all damage", 30),

    OVERLOAD("Overload", "overload", 3, EnchantType.ARMOR, EnchantRarity.LEGENDARY,
            "Increases max health", 15);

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
        this.name = name;
        this.maxLevel = maxLevel;
        this.type = type;
        this.rarity = rarity;
        this.description = description;
        this.weight = weight;
    }

    // ===== GETTERS =====

    public String getDisplayName() { return displayName; }
    public String getName() { return name; }
    public int getMaxLevel() { return maxLevel; }
    public EnchantType getType() { return type; }
    public EnchantRarity getRarity() { return rarity; }
    public String getDescription() { return description; }
    public int getWeight() { return weight; }

    /**
     * Returns the numeric tier of the enchant.
     * 1 = Common, 2 = Rare, 3 = Legendary
     */
    public int getTier() {
        return rarity.ordinal() + 1;
    }

    // Kept for compatibility if listener calls this
    public int getRarityTier() {
        return getTier();
    }

    public String getDisplayName(int level) {
        return displayName + " " + getRomanNumeral(level);
    }

    public String[] getDescriptionLines() {
        return new String[]{description};
    }

    // ===== COMPETITIVELY BALANCED VALUES (1.8 Pot PvP / Gap PvP) =====

    public int getValue(int level) {
        switch (this) {
            case PLASMA: return level; // 1/2 HP true damage per level
            case LIFESTEAL: return 8 + (level * 2); // 10%/12%/14%
            case GUILLOTINE: return 6 + (level * 2); // Threshold: 8HP/10HP/12HP
            case BLEED: return level; // 1s/2s/3s duration of Wither II
            case TRAPPED: return level; // 1%/1.5%/2% (Logic in Manager)
            case INSULATION: return 2 + level; // temp
            case ARMORED: return 3 + (level * 2); // 5%/7%/9% per piece
            case REINFORCED: return 4 + (level * 3); // 7%/10%/13% per piece
            case REFLECTIVE: return level == 1 ? 5 : 10; // 5%/10% Chance
            case OVERLOAD: return (int) (level * 1.5); // +1.5/+3/+4.5 HP (full set)
            case FLASH: return level; // Speed level
            case BUNNY: return level; // Jump level
            case WELL_FED: return 1;
            default: return 0;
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
        WEAPON, ARMOR, TOOL
    }

    public enum EnchantRarity {
        COMMON("§a", "Common"),
        RARE("§e", "Rare"),
        LEGENDARY("§6", "Legendary");

        private final String color;
        private final String displayName;

        EnchantRarity(String color, String displayName) {
            this.color = color;
            this.displayName = displayName;
        }

        public String getColor() { return color; }
        public String getDisplayName() { return displayName; }
    }
}
