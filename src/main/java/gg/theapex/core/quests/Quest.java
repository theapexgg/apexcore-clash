package gg.theapex.core.quests;

public class Quest {
    private final QuestType type;
    private final int requiredAmount;
    private int currentProgress;
    private final double rewardMoney;
    private boolean completed;

    public Quest(QuestType type, int requiredAmount, double rewardMoney) {
        this.type = type;
        this.requiredAmount = requiredAmount;
        this.rewardMoney = rewardMoney;
        this.currentProgress = 0;
        this.completed = false;
    }

    public void addProgress(int amount) {
        if (completed) return;
        this.currentProgress += amount;
        if (this.currentProgress >= requiredAmount) {
            this.currentProgress = requiredAmount;
            this.completed = true;
        }
    }

    public boolean isCompleted() { return completed; }
    public QuestType getType() { return type; }
    public int getRequiredAmount() { return requiredAmount; }
    public int getCurrentProgress() { return currentProgress; }
    public double getRewardMoney() { return rewardMoney; }
}
