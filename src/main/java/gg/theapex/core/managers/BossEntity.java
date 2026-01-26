package gg.theapex.core.managers;

import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class BossEntity {
    private final LivingEntity boss;
    private final String clanName;
    private final Map<UUID, Double> damageMap = new HashMap<UUID, Double>();

    public BossEntity(LivingEntity boss, String clanName) {
        this.boss = boss;
        this.clanName = clanName;
    }

    public void addDamage(UUID playerUUID, double damage) {
        if (damageMap.containsKey(playerUUID)) {
            double current = damageMap.get(playerUUID);
            damageMap.put(playerUUID, current + damage);
        } else {
            damageMap.put(playerUUID, damage);
        }
    }

    public String getTopDamager() {
        UUID topUUID = null;
        double topDamage = 0.0;

        for (Map.Entry<UUID, Double> entry : damageMap.entrySet()) {
            if (entry.getValue() > topDamage) {
                topDamage = entry.getValue();
                topUUID = entry.getKey();
            }
        }

        if (topUUID != null) {
            return Bukkit.getOfflinePlayer(topUUID).getName();
        }
        return "Nobody";
    }

    // Getters
    public LivingEntity getBoss() {
        return boss;
    }

    public String getClanName() {
        return clanName;
    }

    public Map<UUID, Double> getDamageMap() {
        return Collections.unmodifiableMap(damageMap);
    }
}
