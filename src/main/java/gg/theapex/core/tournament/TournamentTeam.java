package gg.theapex.core.tournament;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class TournamentTeam {
    private final UUID leader;
    private final List<UUID> members;
    private boolean alive = true;

    public TournamentTeam(UUID leader) {
        this.leader = leader;
        this.members = new ArrayList<>();
        this.members.add(leader);
    }

    public UUID getLeader() { return leader; }
    public List<UUID> getMembers() { return members; }

    public void addMember(UUID uuid) {
        if (!members.contains(uuid)) members.add(uuid);
    }

    public boolean isFull(int teamSize) { return members.size() >= teamSize; }

    public boolean contains(Player p) {
        return members.contains(p.getUniqueId());
    }

    public boolean contains(UUID uuid) {
        return members.contains(uuid);
    }

    public boolean isAlive() { return alive; }
    public void setAlive(boolean alive) { this.alive = alive; }

    public String getName() {
        Player p = Bukkit.getPlayer(leader);
        String leaderName = (p != null) ? p.getName() : Bukkit.getOfflinePlayer(leader).getName();
        return leaderName + (members.size() > 1 ? "'s Team" : "");
    }

    public void sendMessage(String msg) {
        for (UUID uuid : members) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.sendMessage(msg);
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        TournamentTeam other = (TournamentTeam) obj;
        return leader.equals(other.leader);
    }

    @Override
    public int hashCode() {
        return leader.hashCode();
    }
}
