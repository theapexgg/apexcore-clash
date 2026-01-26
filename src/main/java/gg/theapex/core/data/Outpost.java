package gg.theapex.core.data;

import org.bukkit.Location;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class Outpost {

    private final String id;
    private final String displayName;

    private String regionName;
    private Location centerEffectLocation;

    private UUID controllerClanId;
    private UUID cappingClanId;
    private int capTimer;
    private final int maxCapTime;





    public Outpost(String id, String displayName, int maxCapTime) {
        this.id = id;
        this.displayName = displayName;
        this.maxCapTime = maxCapTime;
        this.capTimer = 0;
        this.controllerClanId = null;
    }

    public void resetCap() {
        this.cappingClanId = null;
        this.capTimer = 0;
    }


    private final Set<UUID> activeCappers = new HashSet<>();  // Players actively capping
    private boolean isContested() { return !activeCappers.isEmpty(); }

    public void incrementCap() { this.capTimer++; }
    public void decrementCap() {
        if (this.capTimer > 0) this.capTimer--;
        if (this.capTimer == 0) this.cappingClanId = null;
    }
    public boolean isCaptured() { return this.capTimer >= this.maxCapTime; }
    public int getPercentage() { return (int) (((double) capTimer / maxCapTime) * 100); }

    // --- Getters / Setters ---
    public String getId() { return id; }
    public String getDisplayName() { return displayName; }

    public String getRegionName() { return regionName; }
    public void setRegionName(String regionName) { this.regionName = regionName; }

    public Location getCenterEffectLocation() { return centerEffectLocation; }
    public void setCenterEffectLocation(Location loc) { this.centerEffectLocation = loc; }

    public UUID getController() { return controllerClanId; }
    public void setController(UUID id) { this.controllerClanId = id; }

    public UUID getCapper() { return cappingClanId; }
    public void setCapper(UUID id) { this.cappingClanId = id; }

    public int getCapTimer() { return capTimer; }

    // ADDED THIS METHOD
    public void setCapTimer(int timer) { this.capTimer = timer; }

    public int getMaxCapTime() { return maxCapTime; }

    private boolean hidden = false;

    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }

}
