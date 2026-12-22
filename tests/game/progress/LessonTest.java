package game.progress;

import game.engine.Content;
import game.engine.Game;
import game.engine.Game.Action;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Plays every answer a learner can give in every scene. */
class LessonTest {
    /** One way through a scene: the learner's actions and the outcome. */
    record Line(List<Action> learner, Lesson.Run run, int commands) {}

    /** Replays a prefix of learner answers, then branches on every legal action until each line ends. */
    static List<Line> lines(Lesson lesson, int scene) throws Exception {
        List<Line> ends = new ArrayList<>();
        explore(lesson, scene, List.of(), ends);
        return ends;
    }

    private static void explore(Lesson lesson, int scene, List<Action> answers, List<Line> ends) throws Exception {
        Lesson.Run run = lesson.start(Content.load(), scene);
        Game game = run.game();
        int next = 0, commands = 0;
        checkText(run);
        while (run.feedback() == null) {
            assertNull(game.getWinner(), "a finished race always gets feedback");
            assertTrue(commands < 40, () -> lesson + " scene " + scene + " never ends after " + answers);
            boolean learner = game.getCurrent() == game.getPlayer();
            Action action;
            if (!learner) action = run.rivalAction();
            else if (next < answers.size()) action = answers.get(next++);
            else {
                for (Action option : Action.values()) {
                    if (!game.can(option)) continue;
                    var longer = new ArrayList<>(answers);
                    longer.add(option);
                    explore(lesson, scene, longer, ends);
                }
                return;
            }
            var actor = game.getCurrent();
            Game.Result result = game.submit(game.command(action));
            assertTrue(result.accepted());
            run.accept(action, actor, result.events());
            checkText(run);
            commands++;
        }
        ends.add(new Line(answers, run, commands));
    }

    private static void checkText(Lesson.Run run) {
        String[] rows = run.text().split("\n", -1);
        assertTrue(rows.length <= 2, run.text());
        for (String row : rows) assertTrue(!row.isBlank() && row.length() <= 60, () -> row.length() + ": " + row);
        assertFalse(run.text().contains("-"), run.text());
    }

    @TestFactory Stream<DynamicTest> everyAnswerOfEveryScene() {
        return Arrays.stream(Lesson.values()).flatMap(lesson -> IntStream.range(0, lesson.scenes()).mapToObj(scene ->
                DynamicTest.dynamicTest(lesson + " scene " + (scene + 1), () -> {
                    List<Line> lines = lines(lesson, scene);
                    assertTrue(lines.size() >= 2, "a real choice");
                    assertTrue(lines.stream().map(l -> l.run().text()).distinct().count() >= 2, "each answer is explained");
                    assertTrue(lines.stream().anyMatch(l -> l.run().feedback().good()), "it can be solved");
                    for (Line line : lines) assertTrue(line.commands() <= 26, () -> "too long: " + line.learner());
                })));
    }

    /** The claims the texts make about what happened, checked against the engine. */
    @Test void theExplanationsAreTrue() throws Exception {
        assertEquals(62, after(Lesson.MOVING, 0, Action.ROLL, Action.MOVE).getPosition());
        assertEquals(51, after(Lesson.MOVING, 0, Action.ROLL, Action.BRAKE).getPosition());
        var sign = after(Lesson.MOVING, 1, Action.ROLL, Action.MOVE);
        assertEquals(30, sign.getPosition());
        assertEquals(200, sign.getEnergy());
        assertEquals(450, after(Lesson.DOORS, 0, Action.ROLL, Action.MOVE).getEnergy());
        assertEquals(210, after(Lesson.DOORS, 1, Action.ROLL, Action.MOVE).getEnergy());
        assertEquals(300, after(Lesson.DOORS, 1, Action.ROLL, Action.BRAKE).getEnergy());
        assertTrue(play(Lesson.SPECIAL_CELLS, 0, Action.ROLL, Action.MOVE).game().getOpponent().isFrozen());
        assertTrue(after(Lesson.SPECIAL_CELLS, 0, Action.ROLL, Action.BRAKE).getEnergy() > 300);
        var robbed = play(Lesson.SPECIAL_CELLS, 1, Action.ROLL, Action.MOVE);
        assertTrue(robbed.game().getPlayer().getEnergy() <= 100);
        var swapped = play(Lesson.CARDS, 0, Action.ROLL, Action.MOVE);
        assertEquals(95, swapped.game().getPlayer().getPosition());
        assertEquals(86, swapped.game().getOpponent().getPosition());
        assertTrue(after(Lesson.CARDS, 0, Action.ROLL, Action.BRAKE).getEnergy() > 300);
        assertTrue(after(Lesson.CARDS, 1, Action.ROLL, Action.MOVE).getEnergy() > 300, "confused: the Laugher door pays");
        var shield = after(Lesson.CARDS, 2, Action.ROLL, Action.MOVE);
        assertFalse(shield.isShielded());
        assertEquals(300, shield.getEnergy());
        assertTrue(after(Lesson.CARDS, 2, Action.ROLL, Action.BRAKE).isShielded());
        for (Action stop : List.of(Action.MOVE, Action.BRAKE)) {
            assertTrue(play(Lesson.POWERS, 0, Action.POWER, Action.ROLL, stop).feedback().good());
            var lost = play(Lesson.POWERS, 0, Action.ROLL, stop);
            assertFalse(lost.feedback().good());
            assertSame(lost.game().getOpponent(), lost.game().getWinner());
        }
        assertTrue(play(Lesson.POWERS, 1, Action.ROLL).feedback().good());
        assertFalse(play(Lesson.POWERS, 1, Action.POWER, Action.ROLL).feedback().good());
        assertTrue(play(Lesson.WINNING, 0, Action.ROLL, Action.MOVE, Action.ROLL).feedback().good());
        assertFalse(play(Lesson.WINNING, 1, Action.POWER).feedback().good());
        assertFalse(play(Lesson.WINNING, 0, Action.ROLL, Action.BRAKE).feedback().good());
    }

    @Test void theFastestFinishIsTheOneTheLastLessonNames() throws Exception {
        var turns = new TreeMap<Long, Integer>();
        for (Line line : lines(Lesson.WINNING, 1))
            if (line.run().feedback().good())
                turns.merge(line.learner().stream().filter(a -> a == Action.ROLL).count(), 1, Integer::sum);
        assertEquals(Lesson.FASTEST, turns.firstKey().intValue());
        assertTrue(turns.size() > 1, "the choices matter: " + turns);
    }

    @Test void lessonsRunInOrderAndOneTryNeverTouchesTheNext() throws Exception {
        assertEquals(6, Lesson.values().length);
        assertEquals(Lesson.DOORS, Lesson.MOVING.next());
        assertNull(Lesson.WINNING.next());
        String fresh = Lesson.CARDS.start(Content.load(), 0).game().state().toString();
        play(Lesson.CARDS, 0, Action.ROLL, Action.MOVE);
        assertEquals(fresh, Lesson.CARDS.start(Content.load(), 0).game().state().toString(), "try again starts the same scene");
        for (Lesson lesson : Lesson.values()) {
            assertFalse(lesson.title().isBlank());
            assertTrue(lesson.summary().length() <= 40);
        }
    }

    private static game.engine.Player after(Lesson lesson, int scene, Action... answers) throws Exception {
        return play(lesson, scene, answers).game().getPlayer();
    }

    private static Lesson.Run play(Lesson lesson, int scene, Action... answers) throws Exception {
        return lines(lesson, scene).stream().filter(l -> l.learner().equals(List.of(answers))).findFirst()
                .orElseThrow(() -> new AssertionError("no such line " + Arrays.toString(answers))).run();
    }
}
