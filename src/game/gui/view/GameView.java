package game.gui.view;

import game.engine.*;
import game.engine.monsters.Dasher;
import game.engine.monsters.MultiTasker;
import game.gui.controller.GameController;
import game.gui.controller.MatchRecord;
import game.gui.factory.*;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import game.progress.Tutorial;

import static game.engine.Game.Action.*;
import static game.gui.Settings.CURRENT;
import static game.gui.factory.Factory.*;

/** The board, two seat rails and a single modal layer share one resizable scene. */
public final class GameView {
    /** Window width from which the seat rails and their type grow. */
    private static final double WIDE = 1600;
    private final GameController controller;
    private final Game game;
    private final MatchRecord record;
    private final BorderPane table = new BorderPane();
    private final StackPane root = new StackPane(table);
    private final Label turn = label("", "heading");
    private final Label die = label("", "turn");
    private final Label prompt = wrapped("", "reason");
    private final Label card = wrapped("Cards resolve when you land on a gold tile.", "secondary");
    private final Button deck = button("", "small", this::cards);
    private final Label recent = wrapped("The race begins at cell 0.", "secondary");
    private final RaceBoard board;
    private final PortraitPanel first;
    private final PortraitPanel second;
    private final Button roll;
    private final Button power;
    private final Button move;
    private final Button brake;
    private final Button tactics = button("Cards  T", "small", this::tactics);
    private final Button history;
    private final Button pause;
    private final HBox actions = row(8);
    private final Button skip = button("Skip FX  F", "small", this::skip);
    private final Button legend = button("Legend  L", "small", this::legend);
    private final Label coachTitle = label("", "heading");
    private final Label coachText = wrapped("", "explanation");
    private final Label coachStep = label("", "turn");
    private final Label coachCount = label("", "secondary");
    private final Deque<Tutorial.Lesson> lessons = new ArrayDeque<>();
    private final Button nextTip = button("Next tip  N", "small", this::nextLesson);
    private HBox coach;
    private javafx.beans.binding.BooleanBinding tipsRoom, coachRoom;
    private int shownLessons;
    private final TurnPlayback playback;
    private final EnumSet<KeyCode> pressed = EnumSet.noneOf(KeyCode.class);
    private Game.Choice shownChoice;
    private Stage stage;
    private Node previousFocus;
    private StackPane dialog;

    public GameView(GameController controller, Game game, MatchRecord record) {
        this.controller = controller;
        this.game = game;
        this.record = record;
        if (game.getTurnNumber() > 1) recent.setText("Match in progress.");
        board = new RaceBoard(game, this::inspect);
        first = new PortraitPanel(controller.firstSeat(), game.getRules(), controller.seatName(controller.firstSeat()),
                () -> game.finishToll(controller.firstSeat()));
        second = new PortraitPanel(controller.secondSeat(), game.getRules(), controller.seatName(controller.secondSeat()),
                () -> game.finishToll(controller.secondSeat()));
        roll = button("", "primary", controller::handleRollDice);
        power = button("Power  P", "power", controller::handleUsePowerup);
        move = button("", "move", controller::handleMove);
        brake = button("", "brake", controller::handleBrake);
        history = button("History  H", "small", this::history);
        pause = button("Pause  Esc", "small", this::pause);
        skip.setDisable(true);
        skip.setAccessibleText("Skip animation, F");
        playback = new TurnPlayback(game, board, controller.firstSeat(), first, second, die, prompt, deck, root);
        if (controller.restored()) recent.setText("Match restored at turn " + game.getTurnNumber() + ". Every card, door and status is as you left it.");
        if (CURRENT.tips) {
            roll.setTooltip(hint("R · Roll the die and move. When frozen, skip the turn to thaw. On the finish without enough energy, recharge."));
            power.setTooltip(hint("P · Spend energy on your class power, once per turn, before rolling."));
            move.setTooltip(hint("M · Move the full distance to the cyan-outlined cell."));
            brake.setTooltip(hint("B · Stop one cell early on the gold-outlined cell."));
            tactics.setTooltip(hint("T · Strategy only: play your held card or trade it for energy before rolling."));
            history.setTooltip(hint("H · Every event of this match, newest at the bottom."));
            deck.setTooltip(hint("C · Every card in the deck and what it does."));
            legend.setTooltip(hint("L · What each tile colour and symbol means."));
        }
    }

    public void show(Stage stage) {
        this.stage = stage;
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox header = row(18, logo(144), label(game.getRules().title(), "detail"), gap, turn, legend, skip, fullscreen(stage), pause);
        header.getStyleClass().add("match-header");
        table.setTop(header);
        actions.getStyleClass().add("actions");
        deck.setGraphic(Symbol.CARD.draw(20));
        VBox controls = plate(Double.MAX_VALUE, die, actions, prompt);
        Node archive = game.getRules().holdsCards() ? row(8, tactics, history) : history;
        VBox log = plate(Double.MAX_VALUE, deck, card, archive, recent);
        controls.getStyleClass().add("console");
        log.getStyleClass().add("console");
        VBox left = rail(first, controls);
        VBox right = rail(second, log);
        HBox center = row(14, left, board, right);
        HBox.setHgrow(board, Priority.ALWAYS);
        center.setPadding(new Insets(8, 16, 12, 16));
        center.setMaxWidth(1840);
        table.setCenter(center);
        if (controller.tutorial() != null) {
            coach = coachStrip();
            table.setBottom(coach);
            teach(controller.tutorial().opening());
        } else if (CURRENT.tips && !CURRENT.firstMatchDone && !controller.restored()) {
            // Tips are optional: on short windows the board keeps the room and hints stay in the tooltips.
            HBox tips = tipStrip();
            tipsRoom = roomy();
            tipsRoom.addListener((obs, old, room) -> { if (tips.getUserData() == null) table.setBottom(room ? tips : null); });
            table.setUserData(tips);
        }
        table.heightProperty().addListener((obs, old, height) ->
                table.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("compact"), height.doubleValue() < 690));
        table.widthProperty().addListener((obs, old, width) ->
                table.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("wide"), width.doubleValue() >= WIDE));
        showTable();
        if (tipsRoom != null && tipsRoom.get()) table.setBottom((Node) table.getUserData());
    }

    private void showTable() {
        Factory.show(stage, root, true);
        pressed.clear();
        var world = stage.getScene().getRoot();
        world.addEventFilter(KeyEvent.KEY_PRESSED, this::shortcut);
        world.addEventFilter(KeyEvent.KEY_RELEASED, e -> pressed.remove(e.getCode()));
    }

    private VBox rail(PortraitPanel player, VBox console) {
        VBox rail = new VBox(14, player, console);
        rail.setAlignment(Pos.CENTER);
        // Wide windows give the rails more room and larger type instead of empty gutters.
        rail.prefWidthProperty().bind(Bindings.min(Bindings.when(root.widthProperty().greaterThanOrEqualTo(WIDE))
                .then(408).otherwise(338), root.widthProperty().multiply(.222)));
        player.prefHeightProperty().bind(Bindings.min(Bindings.when(root.heightProperty().greaterThanOrEqualTo(1000))
                .then(440).otherwise(380), root.heightProperty().multiply(.47)));
        console.prefHeightProperty().bind(Bindings.min(218, root.heightProperty().multiply(.28)));
        rail.setMinWidth(246);
        rail.setMaxWidth(Region.USE_PREF_SIZE);
        return rail;
    }

    public boolean isShowing() {
        return root.getScene() != null;
    }

    public boolean resolving() { return playback.busy(); }
    public void pauseEffects() { playback.pause(); }
    public void resumeEffects() { playback.resume(); }
    public void cancelEffects() { playback.cancel(); }
    private void skip() { if (dialog == null) playback.skip(); }

    public void play(Game.Result result, Runnable done) {
        if (shownChoice != null) {
            board.tile(shownChoice.moveDestination()).clearChoice();
            board.tile(shownChoice.brakeDestination()).clearChoice();
        }
        actions.setDisable(true);
        tactics.setDisable(true);
        skip.setDisable(CURRENT.reduced);
        playback.play(result, () -> {
            skip.setDisable(true);
            actions.setDisable(false);
            tactics.setDisable(false);
            present(result);
            done.run();
        });
    }

    private void present(Game.Result result) {
        if (result.drawn() != null) {
            var drawn = result.drawn();
            String source = result.events().stream().filter(e -> e.kind() == GameEvent.Kind.DRAW)
                    .findFirst().orElseThrow().subject();
            card.setText(source + " drew " + drawn.getName() + "\n" + game.getRules().description(drawn));
        }
        for (GameEvent event : result.events()) {
            if (event.kind() == GameEvent.Kind.TURN || event.kind() == GameEvent.Kind.CHOICE) continue;
            if (event.subject().equals(game.getPlayer().getName()) || event.subject().equals(game.getOpponent().getName()))
                recent.setText(MatchRecord.describe(event));
        }
    }

    public void refresh() {
        board.update(game);
        Player actor = game.getCurrent();
        first.update(actor == controller.firstSeat());
        second.update(actor == controller.secondSeat());
        turn.setText("Turn " + game.getTurnNumber() + "   ·   " + actor.getName());
        // One console serves both seats, so it always names who acts and whose roll is shown.
        String who = controller.seatName(actor);
        int last = game.getLastDiceRoll();
        boolean rolled = game.getChoice() != null && last > 0;
        die.setText(rolled ? who + " rolled " + last : who.equals("You") ? "Your turn" : who + "’s turn");
        die.setGraphic(rolled ? Symbol.die(last, 26) : null);
        die.setAccessibleText(die.getText());
        deck.setText("Cards  C   ·   " + game.getBoard().cardsRemaining() + " left");
        if (game.getRules().holdsCards()) {
            card.setText(slot(controller.firstSeat()) + "\n" + slot(controller.secondSeat()));
            boolean available = game.can(PLAY_CARD) && !controller.isComputerTurn();
            tactics.setText(available ? "Use card  T" : "Hand  T");
            tactics.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("playable"), available);
        }
        boolean cpu = controller.isComputerTurn();
        boolean focusAction = actions.getChildren().isEmpty() || actions.getChildren().stream().anyMatch(Node::isFocused);
        Game.Choice choice = game.getChoice();
        shownChoice = choice;
        if (choice == null) {
            roll.setText(actor.isFrozen() ? "Skip  R" : game.recharging(actor) ? "Charge  R" : "Roll  R");
            if (roll.getParent() == null) actions.getChildren().setAll(roll, power);
            roll.setDisable(cpu || !game.can(ROLL));
            power.setDisable(cpu || !game.can(POWER));
            prompt.setText(powerReason(actor));
        } else {
            move.setText("Move " + choice.moveDestination() + "  M");
            brake.setText("Brake " + choice.brakeDestination() + "  B");
            if (move.getParent() == null) actions.getChildren().setAll(move, brake);
            move.setDisable(cpu || !game.can(MOVE));
            brake.setDisable(cpu || !game.can(BRAKE));
            prompt.setText(choice.moveRoute().size() > 1 || choice.brakeRoute().size() > 1
                    ? "Move via " + route(choice.moveRoute()) + "   ·   Brake via " + route(choice.brakeRoute())
                    : "Move the full distance or brake one cell early.");
        }
        Tutorial guide = controller.tutorial();
        if (guide != null) {
            Game.Action wanted = guide.expected();
            roll.setDisable(cpu || wanted != ROLL);
            power.setDisable(cpu || wanted != POWER);
            move.setDisable(cpu || wanted != MOVE);
            brake.setDisable(cpu || wanted != BRAKE);
            coachStep.setText(guide.instruction());
            prompt.setText(cpu ? "The practice rival is moving." : guide.instruction());
            if (!cpu && focusAction) (wanted == POWER ? power : wanted == BRAKE ? brake : choice == null ? roll : move).requestFocus();
            else if (cpu && focusAction) pause.requestFocus();
            return;
        }
        if (cpu) {
            if (focusAction) pause.requestFocus();
            prompt.setText("Computer (" + controller.getDifficulty() + ") is thinking…");
        } else if (focusAction) {
            (choice == null ? roll : move).requestFocus();
        }
    }

    private HBox coachStrip() {
        var next = nextTip;
        next.setFocusTraversable(false);
        next.setDisable(true);
        var skipTutorial = button("Skip guided match", "small", controller::skipTutorial);
        skipTutorial.setFocusTraversable(false);
        skipTutorial.setMinWidth(Region.USE_PREF_SIZE);
        next.setMinWidth(Region.USE_PREF_SIZE);
        next.setMaxWidth(Double.MAX_VALUE);
        skipTutorial.setMaxWidth(Double.MAX_VALUE);
        VBox copy = new VBox(4, row(10, coachTitle, coachCount), coachText, coachStep);
        copy.setAlignment(Pos.CENTER_LEFT);
        ((HBox) copy.getChildren().get(0)).setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(copy, Priority.ALWAYS);
        copy.setMaxWidth(Double.MAX_VALUE);
        var stacked = new VBox(8, next, skipTutorial);
        var side = row(8);
        HBox strip = row(16, Symbol.FINISH.draw(34), copy, stacked);
        // Short windows keep the lesson title and the next step on one band; the full lesson stays in the tooltip.
        coachRoom = roomy();
        var roomy = coachRoom;
        roomy.addListener((obs, old, room) -> {
            var buttons = room ? stacked : side;
            buttons.getChildren().setAll(next, skipTutorial);
            strip.getChildren().set(2, buttons);
        });
        if (!roomy.get()) {
            side.getChildren().setAll(next, skipTutorial);
            strip.getChildren().set(2, side);
        }
        coachText.visibleProperty().bind(roomy);
        coachText.managedProperty().bind(roomy);
        strip.getChildren().get(0).visibleProperty().bind(roomy);
        strip.getChildren().get(0).managedProperty().bind(roomy);
        var lessonTip = new Tooltip();
        lessonTip.textProperty().bind(coachText.textProperty());
        lessonTip.setWrapText(true);
        lessonTip.setMaxWidth(420);
        Tooltip.install(copy, lessonTip);
        strip.getStyleClass().add("coach");
        strip.setId("coach");
        return strip;
    }

    /** True when the window is tall enough for guidance text; reads the window root so it is settled before layout. */
    private javafx.beans.binding.BooleanBinding roomy() {
        return Bindings.selectDouble(root.parentProperty(), "height").greaterThanOrEqualTo(700);
    }

    private HBox tipStrip() {
        var copy = wrapped("First match? L shows the board legend, C lists every card, H the history and Esc pauses with "
                + "How to play. Hover any button or cell for a hint. The guided match on How to play teaches each rule by doing.", "explanation");
        HBox.setHgrow(copy, Priority.ALWAYS);
        copy.setMaxWidth(Double.MAX_VALUE);
        HBox strip = row(16, Symbol.ENERGY.draw(28), copy);
        var close = button("Got it", "small", () -> {
            strip.setUserData("dismissed");
            table.setBottom(null);
        });
        close.setFocusTraversable(false);
        close.setMinWidth(Region.USE_PREF_SIZE);
        strip.getChildren().add(close);
        strip.getStyleClass().add("coach");
        strip.setId("tips");
        return strip;
    }

    /** Queues lessons from the guided match; the newest topic is shown first. */
    public void teach(List<Tutorial.Lesson> fresh) {
        if (fresh.isEmpty()) return;
        lessons.addAll(fresh);
        nextLesson();
    }

    private void nextLesson() {
        Tutorial.Lesson lesson = lessons.poll();
        if (lesson == null) return;
        coachTitle.setText(lesson.title());
        coachText.setText(lesson.text());
        int index = lesson.topic().ordinal() + 1;
        coachCount.setText("Lesson " + ++shownLessons + " of " + Tutorial.Topic.values().length
                + (lessons.isEmpty() ? "" : "  ·  " + lessons.size() + " more"));
        if (coach != null) coach.setAccessibleText(lesson.title() + ". " + lesson.text() + " Topic " + index);
        nextTip.setDisable(lessons.isEmpty());
    }

    /** The guided match asked for a different action: point at the instruction again. */
    public void nudge() {
        coachStep.setText("Not yet. " + controller.tutorial().instruction());
        if (!CURRENT.reduced) {
            var shake = new javafx.animation.TranslateTransition(javafx.util.Duration.millis(60), coachStep);
            shake.setByX(6);
            shake.setCycleCount(4);
            shake.setAutoReverse(true);
            shake.play();
        }
    }

    private String route(java.util.List<Integer> cells) {
        return cells.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(" → "));
    }

    private String powerReason(Player actor) {
        Rules rules = game.getRules();
        if (actor.isFrozen()) return "Frozen. Skip this turn to thaw.";
        String step = game.recharging(actor) ? "Charge +" + rules.finishRecharge() + " at the finish. " : "";
        if (game.can(PLAY_CARD)) return step + "T opens your card. "
                + (game.recharging(actor) ? "Charge" : "Roll") + " to keep it.";
        if (game.recharging(actor) && game.can(POWER) && (actor.getMonster() instanceof Dasher
                || actor.getMonster() instanceof MultiTasker))
            return step + "Speed powers cannot help here.";
        if (game.actionUsed()) return step + "Pre-roll action used.";
        Game.Rejection reason = game.rejection(game.command(POWER));
        if (reason == Game.Rejection.INSUFFICIENT_ENERGY)
            return step + "Need " + (rules.powerupCost() - actor.getEnergy()) + " more energy for your power.";
        return step + ClassGuide.of(actor.getMonster().type(), rules).power() + " costs " + rules.powerupCost() + " energy.";
    }

    private void shortcut(KeyEvent event) {
        if (event.isAltDown() || event.isMetaDown() || event.isControlDown()) return;
        if (switch (event.getCode()) {
            case R, M, B, P, F, T, ENTER, SPACE, ESCAPE -> !pressed.add(event.getCode());
            default -> false;
        }) {
            event.consume();
            return;
        }
        if (dialog != null) {
            if (event.getCode() == KeyCode.ESCAPE) {
                dismiss();
                event.consume();
            }
            return;
        }
        switch (event.getCode()) {
            case ESCAPE -> pause();
            case F -> skip();
            case H -> history();
            case C -> cards();
            case L -> legend();
            case N -> nextLesson();
            case T -> tactics();
            case R -> controller.handleRollDice();
            case P -> controller.handleUsePowerup();
            case M -> controller.handleMove();
            case B -> controller.handleBrake();
            default -> { return; }
        }
        event.consume();
    }

    private void pause() {
        var resume = button("Resume", "primary", this::dismiss);
        var restart = button("Restart match", "secondary-action", controller::restartGame);
        var setup = button("Change setup", "secondary-action", controller::changeSetup);
        var help = button("How to play", "secondary-action", () -> {
            StartView.instructions(stage, game.getRules(), () -> {
                showTable();
                resume.requestFocus();
            });
        });
        var settings = button("Settings", "secondary-action", () ->
                SettingsView.open(stage, () -> {
                    showTable();
                    resume.requestFocus();
                }));
        Label saved = wrapped(controller.canSave() ? "Saved automatically after every turn, and again when you leave."
                : "The guided match is not saved. Replay it from How to play.", "secondary");
        saved.setId("save-status");
        var save = button("Save match", "secondary-action", () -> saved.setText(controller.save()));
        save.setDisable(!controller.canSave());
        var home = button("Home", "secondary-action", () -> {
            if (controller.canSave()) controller.save();
            controller.returnToMenu();
        });
        if (controller.canSave()) home.setTooltip(hint("Saves first, so Continue on Home resumes this exact turn."));
        open(plate(482, label(controller.tutorial() != null ? "Guided match paused" : "Match paused", "hero"), turnCopy(),
                resume, row(10, save, settings), saved, row(10, restart, setup),
                row(10, help, home, button("Quit", "secondary-action", () -> {
                    if (controller.canSave()) controller.save();
                    stage.close();
                }))), resume);
    }

    private Label turnCopy() {
        return label(turn.getText(), "detail");
    }

    private String slot(Player player) {
        return player.getName() + " · " + (player.heldCard() == null ? "Empty" : player.heldCard().getName());
    }

    private void tactics() {
        if (!game.getRules().holdsCards() || resolving()) return;
        var actor = game.getCurrent();
        var other = actor == game.getPlayer() ? game.getOpponent() : game.getPlayer();
        var back = button("Back to match", "secondary-action", this::dismiss);
        var play = button("Play card", "primary", () -> {
            dismiss();
            controller.handlePlayCard();
        });
        var trade = button("Trade +" + game.getRules().cardTrade(), "move", () -> {
            dismiss();
            controller.handleTrade();
        });
        boolean available = !controller.isComputerTurn() && game.can(PLAY_CARD);
        play.setDisable(!available);
        trade.setDisable(!available);
        String hint = actor.heldCard() == null ? "Draw at a gold tile to fill this slot."
                : game.getRules().description(actor.heldCard());
        String reason = available ? "Play now or trade for energy. Roll to keep the card."
                : controller.isComputerTurn() ? "Computer turn. Both cards are public."
                : actor.isFrozen() ? "Frozen. Skip the turn to thaw."
                : game.getChoice() != null ? "Choose Move or Brake. Cards are used before rolling."
                : game.actionUsed() ? "You already used your pre-roll action." : "Your slot is empty.";
        open(plate(540, label("Strategy · Public cards", "hero"), turnCopy(),
                status(slot(actor), Symbol.CARD), wrapped(hint, "name"),
                row(12, play, trade), wrapped(reason, "turn"),
                wrapped("One power or card action before rolling. If your slot is full, a new draw takes effect immediately.", "secondary"),
                label(slot(other), "detail"), back), available ? play : back);
    }

    private void cards() {
        var back = button("Back to match", "primary", this::dismiss);
        VBox list = new VBox(12);
        game.getBoard().getCardDistribution().stream().distinct().forEach(definition -> {
            Label name = label(definition.getName(), "detail");
            name.setMinWidth(170);
            HBox line = row(12, name, wrapped(game.getRules().description(definition), "explanation"));
            line.setAlignment(Pos.CENTER_LEFT);
            list.getChildren().add(line);
        });
        open(plate(624, label(game.getRules().title() + " cards", "hero"),
                wrapped(game.getRules().holdsCards() ? "Hold one public card each. Extra draws resolve immediately." : "Land on a gold card to draw. The effect happens immediately.", "secondary"),
                list, back), back);
    }

    private void history() {
        TextArea body = new TextArea(record.history());
        body.setEditable(false);
        body.setWrapText(true);
        body.setPrefHeight(380);
        body.setAccessibleText("Match history");
        var back = button("Back to match", "primary", this::dismiss);
        open(plate(672, label("Match history", "hero"), turnCopy(), body, back), back);
        root.applyCss();
        root.layout();
        body.positionCaret(body.getLength());
        body.setScrollTop(Double.MAX_VALUE);
    }

    private void legend() {
        var back = button("Back to match", "primary", this::dismiss);
        open(plate(720, label("Board legend", "hero"), Legend.panel(game.getRules()), back), back);
    }

    private void inspect(String detail) {
        var back = button("Back to match", "primary", this::dismiss);
        open(plate(480, label("Cell details", "hero"), wrapped(detail, "inspection"), back), back);
    }

    private void open(VBox panel, Button focus) {
        if (dialog != null) return;
        previousFocus = root.getScene().getFocusOwner();
        controller.pause();
        table.setDisable(true);
        dialog = new StackPane(panel);
        dialog.getStyleClass().add("curtain");
        root.getChildren().add(dialog);
        Factory.grow(panel, stage);
        focus.requestFocus();
    }

    private void dismiss() {
        root.getChildren().remove(dialog);
        dialog = null;
        table.setDisable(false);
        controller.resume();
        if (previousFocus != null && !previousFocus.isDisabled()) previousFocus.requestFocus();
        else pause.requestFocus();
    }
}
