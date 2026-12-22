# Doorway Derby documentation

## Start here

| Document | What it covers |
| --- | --- |
| [Project README](../README.md) | Overview, screenshots, rules, controls, commands, results, credits |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Packages, UML class diagram, game flow, one turn end to end, patterns |
| [AI.md](AI.md) | How Easy, Medium and Hard decide, fairness, results |
| [BALANCE.md](BALANCE.md) | Simulation method, root causes, rule changes, before-and-after results, targets met and missed |
| [DECISIONS.md](DECISIONS.md) | Engineering decisions, known limitations, future work |
| [release/README.md](release/README.md) | Requirements, build, test, run, native packages, platform coverage |

## Evidence by milestone

Each folder holds the README for one milestone, its raw data and the tools that produced it.

| Goal | Folder | Contents |
| --- | --- | --- |
| 01 Audit | [baseline](baseline/README.md) | Original game measured: 2,000 matches, reproduced defects, original screenshots |
| 02 Engine | [engine](engine/README.md) | Command boundary, events, isolation, replay, regression tests |
| 03 Balance | [balance](balance/README.md) | Simulator, root causes, Classic rules, 24 reproducible runs; later [Easy and Quick Match update](balance/easy-and-quick.md) |
| 04 Computer rival | [ai](ai/README.md) | Easy, Medium, Hard, fairness tests, head-to-heads, timing |
| 05 Art | [factory](factory/README.md) | Original art, prompts and provenance, components |
| 06 Board | [board](board/README.md) | Responsive board and screens, first visual pass |
| 07 Motion and sound | [motion](motion/README.md) | Turn playback, audio, music credits |
| 08 Modes | [modes](modes/README.md) | Strategy and Quick Match, mode comparison |
| 09 Teach, save, track | [progress](progress/README.md) | Lessons, saves, statistics, achievements, settings |
| 10 Quality | [quality](quality/README.md) | 448 tests, coverage gate, 46,080-match assessment, performance |
| 11 Playtest | [playtest](playtest/README.md) | Screen matrix, three refinement passes, complete matches, stress, leak fix |
| 12 Release | [release](release/README.md) | Wrapper, CI, packaging, gameplay GIF, final audit |

Desktop drivers in `docs/*/tools` were written for the revision of their milestone; later rule or UI changes can make an older driver stop compiling, which its README notes. The current ones are `docs/playtest/tools/PlaytestCheck.java`, `docs/quality/tools/PerfCheck.java` and `docs/release/tools/DemoCapture.java`.
