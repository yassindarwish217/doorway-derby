# Architecture

Doorway Derby is one Maven module with five packages. The rule is simple: **only `game.gui` imports JavaFX**. The engine, the computer players, the simulator and the save system run without a window, which is what lets the same rules drive the desktop game, 46,080 simulated matches and more than 500 headless tests.

```mermaid
flowchart LR
    gui["game.gui<br/>JavaFX controller, views,<br/>art components, sound"] --> engine
    gui --> ai
    gui --> progress
    progress["game.progress<br/>saves, statistics,<br/>achievements, lessons"] --> engine
    ai["game.ai<br/>Easy, Medium, Hard"] --> engine
    sim["game.sim<br/>balance simulator, reports"] --> ai
    sim --> engine
    engine["game.engine<br/>rules, board, cells, cards,<br/>monsters, events, snapshots"] --> csv[("cells.csv<br/>cards.csv<br/>monsters.csv")]
```

| Package | Files | Responsibility |
| --- | ---: | --- |
| `game.engine` (+ `cards`, `cells`, `monsters`, `dataloader`, `exceptions`) | 36 | The only place rules live: legality, turn order, movement, tile effects, energy, cards, statuses, win check, events, snapshots. |
| `game.ai` | 8 | Three computer players behind one abstract class, plus deterministic budgets and cancellable decisions. |
| `game.sim` | 9 | Seeded headless experiments, matchup designs, event-ledger audit, JSON and Markdown reports, decision timing. |
| `game.progress` | 6 | Versioned, checksummed storage; saved matches; statistics and achievements; the six mini lessons. |
| `game.gui` (+ `controller`, `view`, `factory`, `sound`) | 23 | JavaFX screens and components, input, animation of engine events, computer threading, music and effects. |

## Class diagram

The diagram shows the classes a reader needs to follow a turn. Fields and methods are the important ones, not all of them.

```mermaid
classDiagram
    direction TB

    class Game {
        -Rules rules
        -MatchRandom dice
        -Board board
        -Player player
        -Player opponent
        -Player current
        -Choice pending
        +command(Action) Command
        +submit(Command) Result
        +can(Action) boolean
        +snapshot() Snapshot
        +planningCopy(long seed) Game
        +getWinner() Player
    }
    class Command {
        <<record>>
        Player actor
        int turn
        Action action
    }
    class Result {
        <<record>>
        Rejection rejection
        List~GameEvent~ events
        Card drawn
    }
    class GameEvent {
        <<record>>
        Kind kind
        String subject
        int before
        int after
    }
    class Rules {
        <<record>>
        int winningEnergy
        int powerupCost
        int finishRecharge
        +CLASSIC$ Rules
        +with(name, value) Rules
    }
    class Board {
        -BitSet activated
        -List~Card~ deck
        -MatchRandom random
        ~route(rules, actor, rival, distance)
        ~drawCard() Card
        +coordinate(index)$
    }
    class Effects {
        -Energy energy
        ~power(paid)
        ~roll(dice)
        ~advance(distance)
    }
    class Energy {
        ~reward()
        ~pay()
        ~lose()
        ~transfer()
        ~recharge()
    }
    class Player {
        -Monster monster
        -int position
        -int energy
    }
    class Monster {
        <<abstract>>
        String name
        Role role
        +type() MonsterClass
        +activate(Effects)*
    }
    class Cell
    class DoorCell
    class CardCell
    class MonsterCell
    class TransportCell {
        <<abstract>>
    }
    class ConveyorBelt
    class ContaminationSock
    class Card {
        <<abstract>>
        +performAction(Effects)*
    }
    class Content {
        <<record>>
        List~Cell~ cells
        +load()$ Content
    }

    Game *-- Board
    Game *-- "2" Player
    Game o-- Rules
    Game ..> Command
    Game ..> Result
    Result o-- GameEvent
    Game ..> Effects : creates per command
    Effects --> Energy
    Effects --> Board
    Player --> Monster
    Board o-- Cell
    Board o-- Card
    Content ..> Cell
    Content ..> Card
    Content ..> Monster
    Monster <|-- Dasher
    Monster <|-- Dynamo
    Monster <|-- MultiTasker
    Monster <|-- Schemer
    Cell <|-- DoorCell
    Cell <|-- CardCell
    Cell <|-- MonsterCell
    Cell <|-- TransportCell
    TransportCell <|-- ConveyorBelt
    TransportCell <|-- ContaminationSock
    Card <|-- SwapperCard
    Card <|-- ShieldCard
    Card <|-- EnergyStealCard
    Card <|-- StartOverCard
    Card <|-- ConfusionCard

    class ComputerPlayer {
        <<abstract>>
        -SplittableRandom stream
        -Budget budget
        +create(Difficulty, seed)$ ComputerPlayer
        +prepare(Game) Decision
    }
    class Decision {
        +decide() Action
        +cancel()
        +fallback(Game)$ Action
    }
    ComputerPlayer <|-- EasyPlayer
    ComputerPlayer <|-- MediumPlayer
    ComputerPlayer <|-- HardPlayer
    MediumPlayer --> Evaluation
    HardPlayer --> MediumPlayer : rollout policy
    ComputerPlayer ..> Decision
    Decision ..> Game : planning copy only

    class GameController {
        -Game game
        -ComputerPlayer computer
        -Decision thinking
        +handleRollDice()
        +handleMove()
    }
    class GameView
    class TurnPlayback
    class RaceBoard
    GameController --> Game
    GameController --> ComputerPlayer
    GameController *-- GameView
    GameView *-- RaceBoard
    GameView ..> TurnPlayback : animates Result events
    GameController ..> SavedMatch : autosave
    GameController ..> Profile : statistics

    class MatchRunner {
        +run(id, pair, design, setup, first, second) MatchRecord
    }
    class Strategy {
        <<interface>>
        +choose(Game) Action
    }
    MatchRunner --> Game
    MatchRunner --> Strategy
    Strategy ..> ComputerPlayer
```

Where object-oriented techniques do real work:

- **Inheritance and polymorphism.** Each `Monster` subclass implements its power (`activate`) and names its class; each `Card` subclass implements its effect (`performAction`). Both receive an `Effects` object, so they can only change the match through the ledger. Cells are immutable tile data: `Effects` resolves a landing with pattern matching, because a landing touches both racers, the board and the stations at once. Movement tables and bonuses are numbers in `Rules`, not code, so modes can retune a class without a new subclass. `ComputerPlayer` is a template: `prepare` takes the planning copy and the stream once, and each subclass implements only the choice.
- **Composition.** `Game` owns its `Board`, both `Player`s and its random streams, so two matches can never share state (the original game shared a static deck and roster; see [baseline](baseline/README.md)). `Effects` is created for each accepted command with the actor, the rival, the event list and an `Energy` ledger, then discarded.
- **Encapsulation.** `Player` state is read-only outside the engine. Energy changes only through `Energy`, which separates rewards (class bonuses apply), payments (exact), losses (shields apply), transfers, recharges and trades, and records each one as an event. `Game.submit` is the only mutating entry point.
- **Immutable values.** `Rules`, `Moves`, `Command`, `Result`, `GameEvent`, `Content`, `MatchOptions`, `SavedMatch` and `MatchSummary` are records.

## Game flow

```mermaid
stateDiagram-v2
    [*] --> Home
    Home --> Setup: Play
    Home --> Lessons: Learn to Play
    Home --> Match: Continue (restore checked)
    Home --> Help: How to play
    Home --> Stats: Statistics / Achievements
    Home --> Settings
    Setup --> Match: Start (mode, monsters, opponent, first seat)
    Lessons --> Lessons: play, try again, next, skip
    Lessons --> Match: practice against Easy

    state Match {
        [*] --> BeforeRoll
        BeforeRoll --> BeforeRoll: P power / T card (one action)
        BeforeRoll --> Rolled: R roll
        BeforeRoll --> TurnOver: R while frozen (thaw) or on 99 short of energy (recharge)
        Rolled --> Choice: two different stops
        Rolled --> Landed: one legal stop
        Choice --> Landed: M move / B brake
        Landed --> TurnOver: tile, card and status effects
        TurnOver --> BeforeRoll: rival's turn
        TurnOver --> [*]: on 99 with the target energy
    }

    Match --> Paused: Esc
    Paused --> Match: Resume
    Paused --> Setup: Change setup
    Paused --> Home: Home (match saved)
    Match --> Results: winner
    Results --> Match: Play again (fresh seed, same setup)
    Results --> Setup
    Results --> Home
```

## One turn, end to end

```mermaid
sequenceDiagram
    actor Person
    participant View as GameView
    participant Ctl as GameController
    participant Game
    participant CPU as ComputerPlayer
    participant Play as TurnPlayback
    participant Disk as SavedMatch / Storage

    Person->>View: R (or Roll button)
    View->>Ctl: handleRollDice()
    Ctl->>Game: submit(command(ROLL))
    Game-->>Ctl: Result(events: ROLL, CHOICE)
    Ctl->>Play: animate events (input locked)
    Person->>View: B
    Ctl->>Game: submit(command(BRAKE))
    Game-->>Ctl: Result(events: MOVE, DOOR, ENERGY, TURN)
    Ctl->>Play: animate, then refresh panels from engine state
    Ctl-)Disk: autosave (background, coalesced to the latest snapshot)
    Note over Ctl,CPU: rival is the computer
    Ctl-)CPU: prepare(game) on a daemon thread (planning copy)
    CPU--)Ctl: Decision.decide() → Action
    Ctl->>Ctl: discard if the match was restarted, paused or left
    Ctl->>Game: submit(command(action))
```

Three rules keep this safe:

1. **Commands bind actor and turn.** A key pressed twice, a click during an animation or a stale computer answer is rejected by the engine with a reason, and the rejection changes nothing.
2. **The view never computes rules.** It reads the engine state after every accepted command. Animation is a presentation of events that already happened, so skip, reduced motion and normal play end in the same state ([motion](motion/README.md) verified this command by command).
3. **Background work cannot touch an abandoned match.** Computer decisions are cancellable and checked against the live match before they are applied. Autosave keeps only the newest snapshot, which fixed a real leak in Goal 11 ([playtest](playtest/README.md)).

## Persistence

`Storage` writes versioned key-value files with a checksum, through a temporary file and an atomic move, keeping one backup. Damaged files and files from a newer version are moved aside, never deleted. A saved match stores the setup, seed and accepted commands plus a full engine snapshot; restore replays the commands and refuses the save unless the replayed state equals the snapshot exactly (positions, energy, statuses, held cards, deck order and discards, doors, stations and both random streams). Finished saves are retired so a counted match cannot be continued. Details: [progress](progress/README.md).

## Configuration and assets

- **Rules** are code-level data (`Rules` records), validated on construction and pinned by `RulesValidationTest`. The simulator can override any rule from the command line (`--set name=value`, `--sweep`).
- **Content** comes from three CSV files at the repository root. They are packaged as classpath resources; a CSV in the working directory overrides the packaged copy, which is how the content can be modded. `DataLoader` rejects wrong column counts, unknown types and bad numbers with the file and line.
- **Art** is three PNGs and one stylesheet in `assets/factory`, loaded once through `Factory`. All component styling is in `factory.css`; there are no inline `setStyle` calls.
- **Audio** is synthesized at startup by `Score` and mixed by one `Sound` player; if no audio line is available the game plays silently and says why.

## Patterns used, and where

| Pattern | Where | Problem it solves |
| --- | --- | --- |
| Command | `Game.Command`, `Game.submit` | One validated entry point for people, computers, replays and saves. |
| Event log | `GameEvent` lists in `Result` | The UI animates, the simulator audits and the history panel prints the same facts. |
| Memento | `Game.Snapshot`, `planningCopy` | Exact restore for saves and tests; hidden-information-safe copies for the computer. |
| Strategy | `ComputerPlayer` subclasses, `sim.Strategy` | Swap opponents and simulation policies without touching the engine. |
| Template method | `ComputerPlayer.prepare` | Fairness (copy, stream, budget) is enforced once for every level. |
| Factory | `ComputerPlayer.create`, `Content.load`, `Factory` components | One place to build players, content and styled controls. |

Things deliberately not used: no dependency-injection framework, no event bus, no MVC framework, no logging library. The project is small enough that constructor arguments and plain method calls are easier to read and explain.
