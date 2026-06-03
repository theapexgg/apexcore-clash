package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ItemFilterUtil;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads filter.yml — categories and presets for the Smart KitPvP Item Filter GUI.
 */
public class FilterCatalog {

    public static final class Category {
        private final String id;
        private final String display;
        private final Material icon;
        private final List<String> items;

        Category(String id, String display, Material icon, List<String> items) {
            this.id = id;
            this.display = display;
            this.icon = icon;
            this.items = Collections.unmodifiableList(items);
        }

        public String getId() { return id; }
        public String getDisplay() { return display; }
        public Material getIcon() { return icon; }
        public List<String> getItems() { return items; }
    }

    public static final class Preset {
        private final String id;
        private final String name;
        private final String description;
        private final List<String> items;
        private final boolean clear;

        Preset(String id, String name, String description, List<String> items, boolean clear) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.items = items == null ? Collections.emptyList() : Collections.unmodifiableList(items);
            this.clear = clear;
        }

        public String getId() { return id; }
        public String getName() { return name; }
        public String getDescription() { return description; }
        public List<String> getItems() { return items; }
        public boolean isClear() { return clear; }
    }

    private final List<String> categoryOrder = new ArrayList<>();
    private final Map<String, Category> categories = new LinkedHashMap<>();
    private final List<Preset> presets = new ArrayList<>();

    public void load(ApexCore plugin) {
        categoryOrder.clear();
        categories.clear();
        presets.clear();

        File file = new File(plugin.getDataFolder(), "filter.yml");
        if (!file.exists()) {
            plugin.saveResource("filter.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection catSection = yaml.getConfigurationSection("categories");
        if (catSection != null) {
            for (String id : catSection.getKeys(false)) {
                ConfigurationSection sec = catSection.getConfigurationSection(id);
                if (sec == null) continue;

                String display = sec.getString("display", id);
                String iconName = sec.getString("icon", "CHEST");
                Material icon = Material.matchMaterial(iconName);
                if (icon == null) icon = Material.CHEST;

                List<String> items = new ArrayList<>();
                for (String raw : sec.getStringList("items")) {
                    String key = ItemFilterUtil.normalizeKey(raw);
                    if (key != null) items.add(key);
                }

                categoryOrder.add(id);
                categories.put(id, new Category(id, display, icon, items));
            }
        }

        ConfigurationSection presetSection = yaml.getConfigurationSection("presets");
        if (presetSection != null) {
            for (String id : presetSection.getKeys(false)) {
                ConfigurationSection sec = presetSection.getConfigurationSection(id);
                if (sec == null) continue;

                boolean clear = sec.getBoolean("clear", false);
                List<String> items = new ArrayList<>();
                if (!clear) {
                    for (String raw : sec.getStringList("items")) {
                        String key = ItemFilterUtil.normalizeKey(raw);
                        if (key != null) items.add(key);
                    }
                }

                presets.add(new Preset(
                        id,
                        sec.getString("name", id),
                        sec.getString("description", ""),
                        items,
                        clear
                ));
            }
        }
    }

    public List<String> getCategoryOrder() {
        return Collections.unmodifiableList(categoryOrder);
    }

    public Category getCategory(String id) {
        return categories.get(id);
    }

    public List<Preset> getPresets() {
        return Collections.unmodifiableList(presets);
    }

    /** Find which category a filter key belongs to (for /itemfilter list grouping). */
    public String categoryForKey(String key) {
        for (String catId : categoryOrder) {
            Category cat = categories.get(catId);
            if (cat != null && cat.getItems().contains(key)) return catId;
        }
        return "other";
    }
}
