package gg.theapex.core.tournament;

import org.bukkit.entity.Player;
import java.util.HashMap;
import java.util.Map;

public class TournamentMatch {
    private final TournamentTeam teamA;
    private final TournamentTeam teamB;
    private final boolean isBO3;
    private final Map<TournamentTeam, Integer> wins = new HashMap<>();
    private long startTime;

    // Add to TournamentMatch.java
    private String arenaName;

    public TournamentMatch(TournamentTeam teamA, TournamentTeam teamB, boolean isBO3) {
        this.teamA = teamA;
        this.teamB = teamB;
        this.isBO3 = isBO3;
        this.wins.put(teamA, 0);
        this.wins.put(teamB, 0);
    }

    public void start() {
        this.startTime = System.currentTimeMillis();
        // Logic handled in Manager, this is just a timestamp marker
    }

    public boolean isBO3() { return isBO3; }
    public Map<TournamentTeam, Integer> getWins() { return wins; }

    public int addWin(TournamentTeam team) {
        int current = wins.getOrDefault(team, 0);
        wins.put(team, current + 1);
        return current + 1;
    }

    public String getArenaName() { return arenaName; }
    public void setArenaName(String arenaName) { this.arenaName = arenaName; }

    public TournamentTeam getTeamA() { return teamA; }
    public TournamentTeam getTeamB() { return teamB; }

    public boolean hasPlayer(Player p) {
        return teamA.contains(p) || teamB.contains(p);
    }

    public TournamentTeam getOpponent(Player p) {
        if (teamA.contains(p)) return teamB;
        if (teamB.contains(p)) return teamA;
        return null;
    }

    public TournamentTeam getTeam(Player p) {
        if (teamA.contains(p)) return teamA;
        if (teamB.contains(p)) return teamB;
        return null;
    }
}
