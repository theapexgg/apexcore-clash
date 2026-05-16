package gg.theapex.core.data;

import java.util.UUID;

public class InventoryBackup {

    private final String id;
    private final UUID owner;
    private final String ownerName;
    private final String inventoryData;
    private final String armorData;
    private final long timestamp;
    private final String deathReason;
    private final boolean itemsDropped;

    public InventoryBackup(String id, UUID owner, String ownerName, String inventoryData, String armorData, long timestamp, String deathReason, boolean itemsDropped) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.inventoryData = inventoryData;
        this.armorData = armorData;
        this.timestamp = timestamp;
        this.deathReason = deathReason;
        this.itemsDropped = itemsDropped;
    }

    public String getId() { return id; }
    public UUID getOwner() { return owner; }
    public String getOwnerName() { return ownerName; }
    public String getInventoryData() { return inventoryData; }
    public String getArmorData() { return armorData; }
    public long getTimestamp() { return timestamp; }
    public String getDeathReason() { return deathReason; }
    public boolean wereItemsDropped() { return itemsDropped; }
}