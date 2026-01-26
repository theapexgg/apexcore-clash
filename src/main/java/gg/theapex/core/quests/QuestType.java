package gg.theapex.core.quests;

public enum QuestType {
    CATCH_FISH("Catch Fish", "Catch {amount} fish", "fish"),
    KILL_PLAYERS("Kill Players", "Get {amount} kills", "kills"),
    VOTE_SITE("Vote on Site", "Vote {amount}x", "votes"),
    OUTPOST_CAPTURE("Capture Outpost", "Capture {amount} outposts", "outposts"),
    CLAN_ASSASSINATION("Kill Enemy Clan", "Kill {amount} enemy clan members", "clan_kills"),
    CLAN_DOMINANCE("Hold Outpost", "Defend outposts {amount}min", "dominance"),
    HEAD_COLLECTION("Collect Heads", "Collect {amount} heads", "heads"),
    END_KILLSTREAK("End Killstreak", "End {amount} enemy streaks", "streak"); // ✅ ADDED

    private final String name;
    private final String description;
    private final String key;

    QuestType(String name, String description, String key) {
        this.name = name;
        this.description = description;
        this.key = key;
    }

    public String getName() { return name; }

    public String getDescription(int amount) {
        return description.replace("{amount}", String.valueOf(amount));
    }

    public String getKey() { return key; }
}
