# Essentials path

Both tracks were written to be thorough, and they go deep: edge cases, JIT internals, measurement
labs, preview features, multi-commit repairs of 2014 code. This file is the triage over them, written
on 2026-12-19: **what to do now** to read, write and review modern Java day to day, and **what to
park** until a real need sends you back to it.

The pattern holds across almost every document:

- **Essential:** the theory sections, the purpose-built TODO files with their tests, and the review
  questions.
- **Parked:** the "fix the 2014 class over several commits" exercises, measurement labs, preview
  features, deep JVM detail, and most "What got worse" prompts beyond one or two bullets.

Parked is not deleted. Every parked item stays in its document and can be picked up later; the
[dependencies section](#parked-items-that-later-work-needs) lists the few that something else
builds on.

Effort for the essential part: **S** about an hour, **M** about half a day, **L** more than a day.

---

## 1. Finish doc 06 (S, about 1–1.5 h)

Doc 35 is blocked on exercises 3 **and** 4, so this one cannot be skipped.

| Do now | Park |
| --- | --- |
| Open thread #1: in the stop-pill `catch` of `OrdersProcessingSystem.start_with_executor()`, restore the flag and rethrow. Two lines; it also closes #2 (no `break`). Lesson: never swallow `InterruptedException`. | The deterministic test for #1 (interrupt while blocked on the pill `put`) and the `throw` inside `finally` masking a producer failure |
| Exercise 4: turn the notes into at least two "What got worse" bullets. Prompts 1, 2 and 3a are already answered; 3c needs one line on how you would find out. | Exercise 4 prompt 3b (`ThreadLocal` with a million threads): doc 26 answers it |
| Exercise 5: review questions 1–11. Answer Q3–Q4 from T3, no experiment. | Threads #3 (no-op `else`), #4 (`queueCapacity` not `final`), #5 (commented `println`s) and the test nits |
| | Exercise 1's optional failing-task test; the predict-the-timings runs |

## 2. Docs 01–05: "What got worse" checklists (S each)

Clear only the items that teach a decision, then write the bullets.

| Doc | Do now | Park |
| --- | --- | --- |
| 01 records | B2 (validation lives in the compact constructor), B4 (does an `Address` value type fix the swap?), C1–C3 (cost of changing a record later, value vs identity, `Set<Order>`), JavaBeans `getName()` and JPA `@Entity` | `RecordLimitsTest:73-74` false-positive NPE (doc 16 revisits `Basket`), builder line counts, the 2014 diff |
| 02 sealed | Prompts 2 and 3, `case null, default` wording, enum vs sealed | Prompt 1 (packages and modules), the `Cancelled`/`Ok` leftovers |
| 03 patterns | New component vs new variant, `when` guards hiding a decision, decide on the `OrderTest` note | The "1 or 2 levels" placement |
| 04 switch | `opposite1996()`: `default` vs exhaustive switch when a fifth value appears | Fall-through example, `formatted()`/`git blame`/`yield` style notes |
| 05 var | Interface→class static type with `var`, make the rule and the collections preference consistent | Finding a hard-to-read `var` in the old commits |

## 3. Modernization track, in order

The order keeps concurrency together but puts lambdas and streams before `CompletableFuture`,
because doc 15 leans on doc 12 and on doc 09 T7, and doc 35 leans on doc 15.

| # | Doc | Effort | Do now | Park |
| --- | --- | --- | --- | --- |
| 1 | [08 memory model](modernization/08-memory-model.md) | M | T1–T6, Ex 2 (`MyDeadlock` + `ThreadMXBean` test), Ex 5 | Ex 1 `BadThreads`, Ex 3 `Safelock`, Ex 4 |
| 2 | [07 classic concurrency](modernization/07-classic-concurrency.md) | M | T1–T5, one "What got worse" bullet, Q1–8 | T6 fork/join (skim), Ex 1 `guardedLock`, Ex 2 `ForkBlur` tests, Q9 |
| 3 | [11 JVM diagnostics](modernization/11-jvm-diagnostics.md) | M | T1–T6, Ex 1 (workload), Ex 2 Q1–Q5, review Q1–4, 6, 9–10 | Review Q5, 7, 8 |
| 4 | [12 lambdas](modernization/12-lambdas-and-method-references.md) | M | T1–T6, Ex 1 (`FindDups` + one `Runnable`), Ex 2–5, Q | Characterization tests for the other untested files |
| 5 | [09 streams and Optional](modernization/09-streams-and-optional.md) | M | T1–T6, T7 `flatMap`, Ex 1 `FindDups`, Ex 4 `OptionalInt`, Q | `mapMulti`, Ex 2 `RandomFileLines`, Ex 3 `FairWorkLoad`, Ex 5, Ex 6 |
| 6 | [15 CompletableFuture](modernization/15-completable-future.md) | M | T1–T7, Ex 1 (read), Ex 2 `Fanout`, Ex 3 (pick a fan-out), Q | Ex 4, T3 thread-count measurements |
| 7 | [26 scoped values](modernization/26-scoped-values-and-structured-concurrency.md) | S–M | T1–T5 (T5 skim, preview), Ex 1 `TenantContext`, Q1–7, 9 | T6–T7, Ex 2 (preview experiments) |
| 8 | [35 reactive](modernization/35-reactive-streams-and-reactor.md) | M–L | T1–T8, Ex 2 written answer, **Ex 3** `Flux` rebuild, **Ex 4** comparison, Q1–10 | Ex 1 hand-written `Subscriber`, Ex 2 runs, Ex 5, Q11–12 |
| 9 | [14 map and collectors](modernization/14-map-defaults-and-collectors.md) | S–M | T1–T6, Ex 1 `WordTally`, Q | Ex 2 `FindDups` counts, Ex 3 |
| 10 | [16 collection factories](modernization/16-collection-factories.md) | S | T1–T6, Ex 1 `Immutable`, Q | `ViewBasket` comparison, Ex 2 `ArgsRandom`, Ex 3 100 Doors |
| 11 | [17 stream additions](modernization/17-stream-and-optional-additions.md) | S | T1–T4, T6, TODOs 1–5, Q (skip Q3, Q10) | `teeing` (TODO 6; its test stays red), Ex 4 `getLoop` |
| 12 | [13 java.time](modernization/13-java-time.md) | S–M | T1–T6, TODOs 1–4, Q | `SimpleThreads` seam commits, `SimpleDateFormat` race, Ex 4 `ForkBlur` |
| 13 | [10 sequenced + HttpClient](modernization/10-sequenced-collections-and-httpclient.md) | S–M | T1–T6, `LocalHttp` TODOs 1–2 + non-200 test, Q (skip Q10–11) | `CircularList`, `MyArrayList`, modules and GC paper exercises |
| 14 | [18 files and charsets](modernization/18-files-strings-and-charsets.md) | M | T1–T6, Ex 1 `TextFiles`, `RandomFileLines` commits 1–3 | Commit 4 |
| 15 | [21 unnamed patterns](modernization/21-unnamed-and-primitive-patterns.md) | S | T1–T3, Ex 1 | T4–T7 (primitive patterns are preview), Ex 2 `javap` |
| 16 | [22 gatherers](modernization/22-stream-gatherers.md) | M | T1, T2, T4, T5, Ex 1, Ex 2 step 1, Ex 3 `mapConcurrent` | T3, Ex 2 steps 2–3 |
| 17 | [19 randomness](modernization/19-randomness-and-numerics.md) | S | T3–T5, Ex 1 `Rolls` | Ex 2, Ex 3 |
| 18 | [20 free diagnostics](modernization/20-free-diagnostics.md) | S | T1, T2, T5, Ex 1–2 `NullPaths` | T3, T4, T6, T7 |
| 19 | [25 tooling](modernization/25-tooling.md) | S | T1–T4, skim T6, Ex 1–2 | `jwebserver`, `@snippet`, Ex 4 |
| 20 | [30 upgrade hazards](modernization/30-upgrade-hazards.md) | S–M | T1–T7, Ex 1 `jdeprscan`, Ex 2 `jdeps`, answers Q1, Q3, Q5. **The most practical doc for a 7/8 → 26 move.** | Ex 3 |
| 21 | [34 measuring](modernization/34-measuring-it-properly.md) | S | T1–T6, T8, Ex 1, answer Q5 | T7, JMH setup, `TallyBenchmark` |
| 22 | [28 flexible constructors](modernization/28-flexible-constructor-bodies.md) | S | T1–T3, Ex 1–2, Q1–6 | T4–T5, Ex 3 |
| 23 | [27 module imports](modernization/27-module-imports-and-compact-sources.md) | S | T1–T4, Ex 1, Q1–6 | T6, `Hello.java` launcher experiments |

**Read only, then park:**
[23 FFM](modernization/23-foreign-function-and-memory.md) (T1, T6),
[24 Class-File API](modernization/24-class-file-api.md) (T1–T3),
[31 runtime defaults](modernization/31-runtime-defaults.md) (T1–T2),
[32 crypto](modernization/32-crypto.md) (T6, the known-answer testing lesson),
[33 preview shelf](modernization/33-preview-shelf.md) (T1–T2).

**Park entirely:** [29 HTTP/3](modernization/29-http3-and-the-httpclient.md).

In every doc, the "What got worse" exercise is one or two bullets at most, and the review questions
are kept unless listed under Park.

## 4. DSA track

Separate from the modernization order; interleave as you like.

| Stage | Do now | Park |
| --- | --- | --- |
| [02 contract matrix](dsa/02-contract-matrix.md) | All of it | Commit 1 (catching `Exception` fails a test) |
| [03 equals and hashCode](dsa/03-equals-and-hashcode.md) | Part one, mutable-key example, TODO 2 vs `AsRecord` | Part two (`KeysRace`, JEP 180, `ComparableColliding`), hash flooding |
| [04 ordering contracts](dsa/04-ordering-contracts.md) | TODOs 1, 2, 4, the SumSearch exercise | TODO 3 (TimSort boundary) |
| [05 binary search](dsa/05-binary-search.md) | Part one, the sweep test (commit it red) | The `BinarySearch.java` fix, `lowerBound` by invariant, commit 3 |
| [07 accidental quadratics](dsa/07-accidental-quadratics.md) | The four-shape catalogue, TODOs 1–3 | TODO 4 `productsExceptSelf`, step 4 |
| [09 integer overflow](dsa/09-integer-overflow.md) | The three questions, TODOs 1–3, fail or widen | `DuplicateNumber` analysis, TODO 4, commit 3 |
| [10 JDK assemblies](dsa/10-jdk-assemblies.md) | All four TODOs (LRU, `EnumMap`, `floorEntry`, `Stack` → `ArrayDeque`) | Enum `HashMap` order trivia, top-k example |

**Read only:** [01](dsa/01-which-collection.md) (the decision table, Q3, Q5),
[06](dsa/06-answer-space-search.md) (bisect only a monotonic predicate),
[08](dsa/08-recursion-depth.md) (never recurse to the input size; TODO 1 if time allows),
[11](dsa/11-reachability.md) (BFS with a queue and a seen set),
[12](dsa/12-not-teaching.md) (the table).

## Parked items that later work needs

Only relevant if you pick the later item up:

- [Doc 29](modernization/29-http3-and-the-httpclient.md) needs `LocalHttp` TODO 3, which needs doc 15 Ex 3.
- [Doc 27](modernization/27-module-imports-and-compact-sources.md) asks for doc 10 Ex 4 (modules paper) first.
- Doc 19 Ex 2 needs doc 09 Ex 2 commit 1; doc 19 Ex 3 builds on doc 07 Ex 1.
- Doc 31 reuses doc 11's `MakeImage`/`BlurLoop`, and doc 11 needs `ForkBlur`'s algorithm unchanged.
