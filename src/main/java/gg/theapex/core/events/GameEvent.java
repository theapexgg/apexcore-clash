package gg.theapex.core.events;

public abstract class GameEvent {

    private final String name;
    protected boolean active = false;

    public GameEvent(String name) {
        this.name = name;
    }

    public abstract void start();
    public abstract void stop();
    public abstract void tick();

    public String getName() { return name; }
    public boolean isActive() { return active; }
}
