package game.gui.controller;

import game.engine.GameEvent;
import game.engine.Player;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Match-local record. The UI never infers a draw, power or door activation from a position. */
public final class MatchRecord {
    private final List<GameEvent> events = new ArrayList<>();
    private long runningSince = System.nanoTime();
    private long elapsed;
    private boolean running = true;

    /** A record continuing a restored match: its replayed events and the play time already spent. */
    public static MatchRecord restored(List<GameEvent> events, long playedMillis) {
        MatchRecord record = new MatchRecord();
        record.events.addAll(events);
        record.elapsed = playedMillis * 1_000_000L;
        return record;
    }

    public List<GameEvent> events() { return java.util.Collections.unmodifiableList(events); }

    /** Play time so far, including the running stretch, excluding pauses. */
    public long playedMillis() {
        return (elapsed + (running ? System.nanoTime() - runningSince : 0)) / 1_000_000L;
    }

    public void record(List<GameEvent> batch) {
        events.addAll(batch);
    }

    public void stopClock() {
        if (!running) return;
        running = false;
        elapsed += System.nanoTime() - runningSince;
    }

    public void resumeClock() {
        if (running) return;
        running = true;
        runningSince = System.nanoTime();
    }

    public Duration played() {
        return Duration.ofNanos(elapsed);
    }

    public long count(Player player, GameEvent.Kind kind) {
        return events.stream().filter(e -> e.kind() == kind && e.subject().equals(player.getName())).count();
    }

    public String history() {
        StringBuilder lines = new StringBuilder("Turn 1").append(events.isEmpty() ? "" : "   ·   " + events.get(0).subject()).append('\n');
        for (GameEvent event : events) {
            if (event.kind() == GameEvent.Kind.TURN) lines.append('\n');
            lines.append(describe(event)).append('\n');
        }
        return lines.toString();
    }

    public static String describe(GameEvent e) {
        String name = e.subject();
        return switch (e.kind()) {
            case TURN -> "Turn " + e.after() + "   ·   " + name;
            case ROLL -> name + " rolled " + e.after();
            case CHOICE -> "Move to " + e.before() + " or brake at " + e.after();
            case REWARD, RECHARGE, PAYMENT, LOSS, TRANSFER ->
                    name + " energy " + e.before() + " → " + e.after() + " (" + e.detail() + ")";
            case MOVE, SWAP, RESET, TRANSPORT ->
                    name + " moved " + e.before() + " → " + e.after() + " (" + e.detail() + ")";
            case CONFUSION -> name + " · confusion turns left " + e.after();
            case SPEED -> name + " · boosted moves left " + e.after();
            case PLAY -> name + " played " + e.detail();
            case TRADE -> name + " traded " + e.detail();
            case HOLD -> name + " kept " + e.detail();
            case DRAW -> name + " drew " + e.detail();
            case DOOR -> name + " opened " + e.detail();
            case POWER -> name + " used a power (" + e.detail() + ")";
            case BLOCKED -> name + " could not move (" + e.detail() + ")";
            case ENCOUNTER -> name + " met " + e.detail();
            case RESHUFFLE -> "The card deck was refilled";
            case SHIELD -> name + (e.after() == 0 ? " lost their shield" : " raised a shield");
            case BLOCK -> name + "’s shield blocked a loss (" + e.detail() + ")";
            case FREEZE -> name + " is frozen and skips the next turn";
            case SKIP -> name + " thawed and skipped this turn";
            case WIN -> name + " wins the race";
        };
    }
}
