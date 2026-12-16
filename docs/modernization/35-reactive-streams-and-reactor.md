# 35. Reactive Streams, `Flow`, and Project Reactor

**Java 9** (`java.util.concurrent.Flow`, JEP 266) · **Project Reactor 3.9.0** (a library, not the
JDK) · stage 24 of [the release-ordered track](INDEX.md) · the `Flow` half compiles at
`--release 21` with no build change; the Reactor half needs two dependencies, and exercise 3 adds
them

Read [doc 06](06-virtual-threads.md) first, and finish its exercises 3 and 4: this doc rebuilds
`OrdersProcessingSystem` in a second model and compares the two. [Doc 15](15-completable-future.md)
is the other half of the background: a `Mono` is close to a `CompletableFuture`, and the parts
that differ are what this doc is about.

No safety net needed. Everything here is new code in a new package, `reactive`, and **you write
the tests too**. No skeleton or `@Disabled` test is provided. Each exercise says what the tests
must prove.

## Why this doc exists when the rest of the track points away from it

Doc 06's conclusion still holds: **virtual threads removed the main reason most services went
reactive**, which was to avoid parking a platform thread on every blocking call. For
request/response code, blocking on a virtual thread is the readable choice and the fast one.

Reactive programming is still worth knowing, for three reasons:

1. **You will read it.** Spring WebFlux codebases written from 2018 to 2023 aren't going away.
   You need to read a `Flux` chain, find where it blocks, and review a change to it.
2. **Streams of events are what it's actually for.** Kafka records, server-sent events,
   websockets, change feeds: data that keeps arriving, where operators over time (`buffer`,
   `window`, `sample`, `timeout`) and demand-based backpressure come built in.
3. **Its ideas are the same as doc 06's.** `request(n)` is backpressure as a protocol. In doc 06
   you built backpressure from a bounded queue and `put`. Seeing both answers is how you get to
   choose between them.

The target is **essentials, not fluency**: the contract, laziness, backpressure, the core
operators, schedulers, errors and testing. Hot publishers, `Sinks`, `Context` and operator fusion
are mentioned at the end and not taught.

## What you do in this doc

Read the **Theory** sections first. They change no code. Then do the **Practice** exercises, in
order. Each one ends with a **Done when** line.

| Exercise | What you do | Theory it uses | Tests |
| --- | --- | --- | --- |
| [1. A `Flow.Subscriber` by hand](#exercise-1-a-flowsubscriber-by-hand) | `reactive/BatchingSubscriber`, JDK only. | T1–T3 | You write them, test-first. |
| [2. Backpressure, three ways](#exercise-2-backpressure-three-ways) | Measure `submit` and `offer`, and map them to doc 06's `put`, `offer` and `add`. | T3 | One you write that pins the drop count. |
| [3. `OrdersProcessingSystem` as a `Flux`](#exercise-3-ordersprocessingsystem-as-a-flux) | Add Reactor, rebuild the orders pipeline, test it with `StepVerifier`. | T4–T8 | You write them with `StepVerifier`. |
| [4. Same system, two models](#exercise-4-same-system-two-models) | Fill in a comparison table against your doc 06 version. | all, plus doc 06 | None. |
| [5. What got worse](#exercise-5-fill-in-what-got-worse) | Write down what the reactive model costs. | all | None. |
| [6. Review questions](#exercise-6-review-questions) | Answer without looking, then check against the theory. | all | None. |

## Theory

Read the eight sections in order: each one builds on the one before. Here is the whole story in
one paragraph, so you know where it's going.

> A `Stream` pulls values when you ask for them. A reactive publisher pushes them, but only as
> many as the subscriber has asked for (T1). That arrangement is a four-interface contract with a
> fixed order of signals, built into the JDK as `Flow` (T2). Demand is backpressure: a publisher
> that's ahead must block, buffer or drop, and the JDK's `SubmissionPublisher` shows all three
> (T3). Reactor builds a library on the same contract. Its first rule is that a pipeline is a
> recipe, and nothing runs until someone subscribes (T4). Its operators look like stream
> operators, except that `flatMap` runs things at the same time and gives up order (T5). Which
> thread runs your code is decided by two operators with confusingly similar names, and blocking
> on the wrong thread fails loudly (T6). An error ends a stream for good, so recovery is an
> operator too (T7). And time-based code is tested in virtual time, so a test of an hour-long
> delay takes milliseconds (T8).

Every code sample below is a complete program. The `Flow` ones (T1–T3) need only the JDK: save as
the class name plus `.java` and run `java Name.java`. The Reactor ones (T4–T8) need the four jars
listed in [exercise 3](#exercise-3-ordersprocessingsystem-as-a-flux) on the classpath:
`java -cp "<jars>" Name.java`. Outputs marked *verified* were run on JDK 26 with
`reactor-core` 3.9.0.

### T1. Pull versus push, and who's in charge

A `Stream` or an `Iterator` is **pull**: the consumer calls `next()`, and the source produces one
value because it was asked. The consumer sets the pace, and a slow consumer slows the source
down for free.

A callback, a listener or an event bus is **push**: the source calls you whenever it has
something. The source sets the pace. If it produces faster than you consume, the difference piles
up somewhere: in an unbounded queue, in memory, until it fails.

Reactive Streams is **push with a pull-shaped brake**. The source pushes, but only after the
consumer has said how many it can take: "send me 3". The source may send up to 3, then must wait
until it's asked again. That one number, the **demand**, is the whole idea. Everything else in
this doc is a consequence of it.

| | Who calls whom | Who sets the pace |
| --- | --- | --- |
| `Iterator`, `Stream` | consumer calls `next()` | consumer |
| listener, callback | source calls `onEvent` | source |
| Reactive Streams | source calls `onNext`, but only up to what the consumer `request`ed | consumer, by demand |

### T2. The contract: four interfaces, one order of signals

The Reactive Streams specification (2015) is four interfaces and a set of rules. Java 9 copied the
interfaces into the JDK, nested inside `java.util.concurrent.Flow`:

| Interface | One line |
| --- | --- |
| `Flow.Publisher<T>` | has one method, `subscribe(Subscriber)` |
| `Flow.Subscriber<T>` | receives `onSubscribe`, then `onNext` zero or more times, then `onError` **or** `onComplete`, at most once |
| `Flow.Subscription` | the link between the two: `request(n)` and `cancel()` |
| `Flow.Processor<T,R>` | both a subscriber and a publisher: a stage in the middle |

The order of signals is fixed:

```text
onSubscribe  (onNext)*  ( onError | onComplete )?
```

and two rules carry most of the weight. The publisher may never send more `onNext` calls than the
total requested. And after `onError` or `onComplete`, nothing: a terminated stream stays
terminated.

The JDK ships the interfaces and one publisher, `SubmissionPublisher`. Here is a subscriber that
asks for one item at a time:

```java
import java.util.concurrent.Flow;
import java.util.concurrent.SubmissionPublisher;
import java.util.concurrent.CountDownLatch;

public class OneAtATime {
    public static void main(String[] args) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);

        Flow.Subscriber<String> subscriber = new Flow.Subscriber<>() {
            private Flow.Subscription subscription;

            @Override public void onSubscribe(Flow.Subscription s) {
                System.out.println("onSubscribe");
                this.subscription = s;
                s.request(1);                       // demand: one item, no more
            }
            @Override public void onNext(String item) {
                System.out.println("onNext     " + item);
                subscription.request(1);            // done with it: ask for the next
            }
            @Override public void onError(Throwable t) {
                System.out.println("onError    " + t);
                done.countDown();
            }
            @Override public void onComplete() {
                System.out.println("onComplete");
                done.countDown();
            }
        };

        try (SubmissionPublisher<String> publisher = new SubmissionPublisher<>()) {
            publisher.subscribe(subscriber);
            for (String s : new String[] {"apple", "pear", "fig"}) {
                publisher.submit(s);
            }
        }                                            // close() sends onComplete
        done.await();
    }
}
```

```text
onSubscribe                                              (verified 2026-12-16)
onNext     apple
onNext     pear
onNext     fig
onComplete
```

The `CountDownLatch` is there because the subscriber runs on another thread, the publisher's
executor, which is `ForkJoinPool.commonPool()` by default
([doc 15, T3](15-completable-future.md#t3-which-thread-runs-your-function)). Without it, `main`
can exit before `fig` arrives.

Now delete the `request` calls. A subscriber that asks for nothing gets nothing, **not even
`onComplete`**:

```java
import java.util.concurrent.Flow;
import java.util.concurrent.SubmissionPublisher;
import java.util.concurrent.TimeUnit;

public class NoDemand {
    public static void main(String[] args) throws InterruptedException {
        try (SubmissionPublisher<Integer> publisher = new SubmissionPublisher<>()) {
            publisher.subscribe(new Flow.Subscriber<>() {
                public void onSubscribe(Flow.Subscription s) { System.out.println("subscribed, requested nothing"); }
                public void onNext(Integer i) { System.out.println("onNext " + i); }
                public void onError(Throwable t) { }
                public void onComplete() { System.out.println("onComplete"); }
            });
            for (int i = 0; i < 3; i++) publisher.submit(i);
            TimeUnit.MILLISECONDS.sleep(300);
            System.out.println("estimated lag: " + publisher.estimateMaximumLag());
        }
        TimeUnit.MILLISECONDS.sleep(300);
    }
}
```

```text
subscribed, requested nothing                            (verified 2026-12-16)
estimated lag: 3
```

Three items are sitting in the subscriber's buffer, waiting for demand that never comes, and the
completion signal is queued behind them. **The first bug everyone writes against this API is
forgetting `request`.** Its symptom is silence: no error, no output, no end.

**You will almost never implement these interfaces in real code.** The spec's rules are
famously hard to follow by hand (thread safety, reentrancy, never exceeding demand), which is why
libraries exist. You implement one *once*, in exercise 1, to see what the libraries hide.

### T3. Backpressure: block, buffer or drop

Demand is the subscriber's half. The other half is what a publisher does when it's ahead of
demand. There are only three answers, and you already know them from doc 06's `BlockingQueue`:

| When the consumer is behind | `BlockingQueue` (doc 06) | `SubmissionPublisher` | Reactor |
| --- | --- | --- | --- |
| **wait** for room | `put` | `submit` | (the default: don't produce until asked) |
| **buffer** more | an unbounded queue | a bigger `maxBufferCapacity` | `onBackpressureBuffer(n)` |
| **drop** the item | `offer` returns `false` | `offer(item, onDrop)` returns negative | `onBackpressureDrop()`, `onBackpressureLatest()` |
| **fail** | `add` throws | (an `onDrop` handler can do it) | `onBackpressureError()` |

`SubmissionPublisher` gives each subscriber a buffer of limited size. `submit` blocks the caller
when that buffer is full. `offer` doesn't block: it calls your handler and, if the handler returns
`false`, drops the item. Same slow subscriber (100 ms per item), buffer of 2, ten items, both ways:

```java
import java.util.concurrent.Executors;
import java.util.concurrent.Flow;
import java.util.concurrent.SubmissionPublisher;

public class SlowSubscriber {
    static Flow.Subscriber<Integer> slow() {
        return new Flow.Subscriber<>() {
            Flow.Subscription s;
            public void onSubscribe(Flow.Subscription s) { this.s = s; s.request(1); }
            public void onNext(Integer i) {
                try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                s.request(1);
            }
            public void onError(Throwable t) { }
            public void onComplete() { }
        };
    }

    public static void main(String[] args) throws InterruptedException {
        // buffer of 2 per subscriber (rounded up to a power of two)
        try (var pool = Executors.newVirtualThreadPerTaskExecutor();
             var publisher = new SubmissionPublisher<Integer>(pool, 2)) {
            publisher.subscribe(slow());
            long start = System.nanoTime();
            for (int i = 0; i < 10; i++) publisher.submit(i);
            System.out.println("submit x10 took " + (System.nanoTime() - start) / 1_000_000 + " ms");
        }

        try (var pool = Executors.newVirtualThreadPerTaskExecutor();
             var publisher = new SubmissionPublisher<Integer>(pool, 2)) {
            publisher.subscribe(slow());
            int dropped = 0;
            long start = System.nanoTime();
            for (int i = 0; i < 10; i++) {
                int lag = publisher.offer(i, (sub, item) -> false);   // false: don't retry, drop it
                if (lag < 0) dropped++;
            }
            System.out.println("offer  x10 took " + (System.nanoTime() - start) / 1_000_000 + " ms, dropped " + dropped);
        }
    }
}
```

```text
submit x10 took 705 ms                                   (verified 2026-12-16, 3 runs: 704–705 ms)
offer  x10 took 0 ms, dropped 8
```

`submit` made the producer wait about seven items' worth of the consumer's time: the producer
slowed down to the consumer's pace. That's backpressure. `offer` never waited, and eight of ten
items were lost. Neither is wrong. Which one is right depends on whether a lost item is a lost
order or a stale price tick, and **that decision is yours, not the library's**. Doc 06 exercise 4
asked the same question about `put`, `offer` and `add`.

Note the executor: the subscriber runs on a virtual thread, and nothing in the protocol cares.
Reactive and virtual threads aren't enemies. They answer different questions.

### T4. Reactor: `Mono`, `Flux`, and nothing happens until you subscribe

Project Reactor implements the same four interfaces, but from the original
`org.reactivestreams` package rather than the JDK's `Flow` (more below). It gives you two
publisher types and several hundred operators:

| Type | Emits | Closest JDK idea |
| --- | --- | --- |
| `Mono<T>` | 0 or 1 item, then completes or fails | `CompletableFuture<T>` / `Optional<T>`, but lazy |
| `Flux<T>` | 0 to N items, then completes or fails, or never ends | a `Stream<T>` that arrives over time |

Its first rule is the one that surprises people coming from `CompletableFuture`. A
`CompletableFuture` starts running when you create it ([doc 15, T1](15-completable-future.md)). A
`Flux` **is a recipe**: building one runs nothing. Running happens per subscription:

```java
import reactor.core.publisher.Flux;

public class Lazy {
    public static void main(String[] args) {
        Flux<Integer> pipeline = Flux.range(1, 3)
                .doOnNext(i -> System.out.println("  emitting " + i))
                .map(i -> i * 10);
        System.out.println("pipeline built, nothing ran");

        pipeline.subscribe(v -> System.out.println("first subscriber got " + v));
        pipeline.subscribe(v -> System.out.println("second subscriber got " + v));
    }
}
```

```text
pipeline built, nothing ran                              (verified 2026-12-16)
  emitting 1
first subscriber got 10
  emitting 2
first subscriber got 20
  emitting 3
first subscriber got 30
  emitting 1
second subscriber got 10
  emitting 2
second subscriber got 20
  emitting 3
second subscriber got 30
```

Two things to take from it:

- **No subscribe, no work.** A method that builds a `Mono` for "save this order" and returns it
  without anyone subscribing saves nothing. It's the most common Reactor bug in code review, and
  it fails silently, like `NoDemand` above.
- **Each subscriber gets its own run.** The source emitted `1, 2, 3` twice. If the source is an
  HTTP call, two subscribers make two calls. This is a **cold** publisher, and it's the default.
  A **hot** publisher, one that broadcasts a single live run to whoever is listening, is
  something you build on purpose (`share()`, `publish()`, `Sinks`). That's beyond the essentials.

`subscribe(...)` with a lambda requests **unbounded** demand (`Long.MAX_VALUE`). Backpressure
still happens between operators, where Reactor requests in batches. You can see the batches:

```java
import reactor.core.publisher.Flux;

public class LimitRate {
    public static void main(String[] args) {
        Flux.range(1, 10)
            .doOnRequest(n -> System.out.println("upstream asked for " + n))
            .limitRate(4)
            .blockLast();
    }
}
```

```text
upstream asked for 4                                     (verified 2026-12-16)
upstream asked for 3
upstream asked for 3
upstream asked for 3
```

`limitRate(4)` turns one unbounded request into batches: 4 up front, then refills when 75% of
the batch is used. That's T1's demand, happening without you writing a `Subscriber`.

`block()` and `blockLast()` subscribe and **wait** for the result on the calling thread. They're
how a `main` method or a test gets out of reactive code. Inside a reactive pipeline they're a bug
(T6).

### T5. Operators: the stream ones, and the one that isn't

Most operators read like [doc 09](09-streams-and-optional.md)'s stream operators, and do what
those do: `map`, `filter`, `take`, `skip`, `distinct`, `reduce`, `collectList`. The ones that
don't exist on streams are about **time** and **combining**:

| Operator | What it does |
| --- | --- |
| `zip(a, b)` | pairs items from two sources: first with first, second with second |
| `merge(a, b)` | interleaves two sources in arrival order |
| `concat(a, b)` | all of `a`, then all of `b` |
| `buffer(n)` / `buffer(Duration)` | groups items into lists, by count or by time window |
| `delayElements`, `timeout`, `sample` | time, as a first-class input |

And one operator whose name lies to you if you learned it on streams. On a `Stream`, `flatMap`
is sequential: each inner stream is fully consumed before the next one. On a `Flux`, `flatMap`
**subscribes to the inner publishers concurrently, and emits their items in whatever order they
arrive**. Here, lookups that take longer for earlier ids:

```java
import java.time.Duration;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public class FlatVsConcat {
    // a lookup that takes longer for earlier ids: 200, 100, 0 ms
    static Mono<String> lookup(int id) {
        return Mono.just("order-" + id).delayElement(Duration.ofMillis(300 - id * 100L));
    }

    public static void main(String[] args) {
        Flux.just(1, 2, 3).flatMap(FlatVsConcat::lookup).blockLast();   // warm-up
        long t0 = System.nanoTime();
        System.out.println("flatMap:   " + Flux.just(1, 2, 3).flatMap(FlatVsConcat::lookup).collectList().block()
                + " in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        t0 = System.nanoTime();
        System.out.println("concatMap: " + Flux.just(1, 2, 3).concatMap(FlatVsConcat::lookup).collectList().block()
                + " in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        t0 = System.nanoTime();
        System.out.println("flatMapSequential: " + Flux.just(1, 2, 3).flatMapSequential(FlatVsConcat::lookup).collectList().block()
                + " in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
    }
}
```

```text
flatMap:   [order-3, order-2, order-1] in 201 ms         (verified 2026-12-16)
concatMap: [order-1, order-2, order-3] in 303 ms
flatMapSequential: [order-1, order-2, order-3] in 202 ms
```

| Operator | Inner publishers run | Output order | Time here |
| --- | --- | --- | --- |
| `flatMap` | concurrently (up to 256 by default) | arrival order | the slowest one |
| `concatMap` | one at a time | input order | the sum |
| `flatMapSequential` | concurrently | input order, held back until ready | the slowest one |

This is where concurrency lives in Reactor. **`flatMap` is the reactive fan-out**: the same job
as doc 15's `allOf` and doc 06's executor, with one difference that matters for exercise 3. Its
second argument, `flatMap(fn, concurrency)`, caps how many run at once, which makes it
backpressure as well as fan-out. (Doc 15's `all()` had to preserve input order by hand. Here it's
a choice of operator.)

And `flatMap` is also the `thenCompose` of Reactor: a function that returns a `Mono` goes in
`flatMap`, not `map`. The types tell you, exactly as in
[doc 15, T5](15-completable-future.md#t5-a-function-that-returns-a-future-thenapply-versus-thencompose).

### T6. Schedulers: which thread runs your code, and the one rule

Reactor doesn't start threads on its own. With no instruction, everything runs on **the thread
that subscribed**. Two operators change that, and their names are easy to mix up:

- **`subscribeOn(s)`** moves the **subscription**, so the source and everything up to the next
  `publishOn` runs on `s`. **Where you put it in the chain doesn't matter.**
- **`publishOn(s)`** moves **everything downstream of it** onto `s`. **Where you put it is the
  whole point.**

```java
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

public class WhichThreadReactor {
    static String who() {
        String n = Thread.currentThread().getName();
        return n.replaceAll("-\\d+$", "");          // drop the worker number
    }

    public static void main(String[] args) {
        System.out.println("no scheduler:");
        Flux.just("a").map(s -> { System.out.println("  map on " + who()); return s; }).blockLast();

        System.out.println("subscribeOn(boundedElastic):");
        Flux.just("a")
            .map(s -> { System.out.println("  map 1 on " + who()); return s; })
            .subscribeOn(Schedulers.boundedElastic())
            .map(s -> { System.out.println("  map 2 on " + who()); return s; })
            .blockLast();

        System.out.println("publishOn(parallel):");
        Flux.just("a")
            .map(s -> { System.out.println("  map 1 on " + who()); return s; })
            .publishOn(Schedulers.parallel())
            .map(s -> { System.out.println("  map 2 on " + who()); return s; })
            .blockLast();
    }
}
```

```text
no scheduler:                                            (verified 2026-12-16)
  map on main
subscribeOn(boundedElastic):
  map 1 on boundedElastic
  map 2 on boundedElastic
publishOn(parallel):
  map 1 on main
  map 2 on parallel
```

`subscribeOn` sits between the two `map`s and moves **both**. `publishOn` in the same place
moves only the second.

The two schedulers you'll meet are:

| Scheduler | Threads | For |
| --- | --- | --- |
| `Schedulers.parallel()` | one per core | CPU work. **Never block here.** |
| `Schedulers.boundedElastic()` | grows to 10 × cores, then queues | wrapping blocking calls you can't avoid (a JDBC driver, a legacy client) |

**The one rule: never block on a `parallel()` thread.** A web server built on Reactor (WebFlux on
Netty) serves every request from a handful of event-loop threads. One blocking call stalls every
request sharing that thread. That's [doc 15, T3](15-completable-future.md#t3-which-thread-runs-your-function)'s
starved common pool, made worse by design. Reactor marks these threads as non-blocking and
`block()` refuses to run on them:

```java
import java.time.Duration;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

public class BlockingInside {
    public static void main(String[] args) {
        try {
            Mono.just(1)
                .publishOn(Schedulers.parallel())
                .map(i -> Mono.delay(Duration.ofMillis(10)).block())   // block() on a parallel thread
                .block();
        } catch (IllegalStateException e) {
            System.out.println(e.getMessage());
        }
        // the same call off a non-blocking thread is allowed:
        System.out.println("from main: " + Mono.delay(Duration.ofMillis(10)).block());
    }
}
```

```text
block()/blockFirst()/blockLast() are blocking, which is not supported in thread parallel-1
from main: 0                                             (verified 2026-12-16)
```

**Don't trust that check to find your bugs.** It catches only Reactor's own `block()`.
`Thread.sleep`, a JDBC call or a blocking `HttpClient.send` on the same thread runs without a
word. And `block()` on a source that's already synchronous skips the check: the first version of
this sample used `Mono.just(i + 1).block()` and `Mono.fromSupplier(...).block()`, and both ran
on `parallel-1` without throwing (verified). The tool that finds the rest is BlockHound, a Java
agent from the Reactor team. It isn't covered here.

This is the cost doc 06 was about. On a virtual thread, blocking is fine. On a reactive event
loop, blocking is the outage.

### T7. Errors end the stream

From T2's contract: `onError` is terminal. A `Flux` that fails at item 2 doesn't skip item 2 and
carry on. It's over, and item 3 never arrives:

```java
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public class Errors {
    public static void main(String[] args) {
        Flux.just("1", "two", "3")
            .map(Integer::parseInt)
            .subscribe(i -> System.out.println("got " + i),
                       e -> System.out.println("error, stream over: " + e.getClass().getSimpleName()),
                       () -> System.out.println("complete"));

        System.out.println(Flux.just("1", "two", "3")
            .map(Integer::parseInt)
            .onErrorResume(e -> Flux.just(-1))
            .collectList().block());

        System.out.println(Flux.just("1", "two", "3")
            .map(Integer::parseInt)
            .onErrorContinue((e, v) -> System.out.println("skipped " + v))
            .collectList().block());

        AtomicInteger attempts = new AtomicInteger();
        String r = Mono.fromCallable(() -> {
                if (attempts.incrementAndGet() < 3) throw new IllegalStateException("flaky");
                return "ok on attempt " + attempts.get();
            })
            .retry(5)
            .block();
        System.out.println(r);

        try {
            Mono.delay(Duration.ofSeconds(2)).timeout(Duration.ofMillis(100)).block();
        } catch (RuntimeException e) {
            System.out.println("timeout: " + e.getCause().getClass().getName());
        }
    }
}
```

```text
got 1                                                    (verified 2026-12-16)
error, stream over: NumberFormatException
[1, -1]
skipped two
[1, 3]
ok on attempt 3
timeout: java.util.concurrent.TimeoutException
```

Line by line:

- **No `complete`, no `3`.** The error ended the stream.
- **`onErrorResume`** swaps the rest of the stream for a fallback. It doesn't resume the
  original: `3` is still gone. Its name misleads more people than any other operator's.
- **`onErrorContinue`** does skip the bad item and keep going, which looks like what you wanted.
  The Reactor reference guide warns against it: it works only with operators that support it,
  and it changes the behaviour of operators *upstream* of it. The supported way to skip a bad
  item is to handle the error **inside** a `flatMap`, per item. Exercise 3 asks you to do that.
- **`retry(n)`** resubscribes, and because the source is cold (T4), that means **runs it
  again**. That's what makes retry possible, and why retrying a non-idempotent call (a payment) is
  dangerous.
- **`timeout`** is an operator, like doc 15's `orTimeout`, and the exception arrives wrapped the
  same way when you `block()`. Unlike `orTimeout`, it **cancels** the upstream subscription. What
  "cancel" means to the work already started depends on the source.

### T8. Testing: `StepVerifier` and virtual time

Testing a stream by calling `collectList().block()` works for small, finite, fast sources. It
doesn't work for "emits every 10 minutes", "times out after 30 s", or "never completes". The
`reactor-test` module's `StepVerifier` scripts the expected signals in order, and in **virtual
time** it fast-forwards a clock that the scheduler uses instead of the real one:

```java
import java.time.Duration;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

public class VirtualTime {
    public static void main(String[] args) {
        long t0 = System.nanoTime();
        Duration took = StepVerifier
            .withVirtualTime(() -> Mono.delay(Duration.ofHours(1)).map(x -> "an hour later"))
            .expectSubscription()
            .expectNoEvent(Duration.ofMinutes(59))
            .thenAwait(Duration.ofMinutes(1))
            .expectNext("an hour later")
            .verifyComplete();
        System.out.println("verified a 1-hour delay in " + (System.nanoTime() - t0) / 1_000_000 + " ms of real time");
    }
}
```

```text
verified a 1-hour delay in 75 ms of real time            (verified 2026-12-16)
```

Three things make it work, and getting any of them wrong gives a test that hangs or passes for
the wrong reason:

- **The publisher is built inside the `Supplier`**, so it's created after the virtual clock is
  installed. Build the `Mono` outside and pass it in, and it uses the real clock: the test waits
  an hour.
- **`expectNoEvent` counts `onSubscribe` as an event.** That's why `expectSubscription()` comes
  first.
- **`verify...()` is what runs it.** Like T4's pipelines, a `StepVerifier` that's built but never
  verified checks nothing and passes.

The same tool handles the failure paths: `expectError(TimeoutException.class)`,
`expectNextCount(n)`, `thenCancel()`. Doc 15's `CountDownLatch` tests forced an order of events.
`StepVerifier` gives you that for every signal in the contract.

### What's out of scope, and the bridge to the JDK

Not taught here, and where to look when you need them, all in the Reactor reference guide:
**hot publishers and `Sinks`**, **`Context`** (Reactor's replacement for `ThreadLocal`, which
doesn't survive thread hops: compare [doc 26](26-scoped-values-and-structured-concurrency.md)'s
`ScopedValue`), **operator fusion**, **BlockHound**, and **Spring WebFlux** itself.

The two contracts are the same four interfaces in two packages. A `Flux` is an
`org.reactivestreams.Publisher`, **not** a `java.util.concurrent.Flow.Publisher` (verified:
`instanceof` gives `true` and `false`). `reactor.adapter.JdkFlowAdapter`, in `reactor-core`,
converts in both directions. That's how a `Flux` reaches the JDK's own `Flow` users, such as
`HttpClient`'s `BodyPublisher` ([doc 10](10-sequenced-collections-and-httpclient.md)).

## Practice

### Exercise 1: a `Flow.Subscriber` by hand

`reactive/BatchingSubscriber.java`, JDK only, test-first. A `Flow.Subscriber<T>` that:

- requests `batchSize` items in `onSubscribe`;
- collects them, and when it has a full batch, passes the `List<T>` to a `Consumer<List<T>>`
  it was given, then requests the next `batchSize`;
- on `onComplete`, passes on a final partial batch if there is one;
- on `onError`, passes on nothing more and records the error.

Your tests, against a `SubmissionPublisher`, must prove at least this:

1. Seven items with a batch size of 3 arrive as `[[a,b,c],[d,e,f],[g]]`.
2. **It never has more than `batchSize` items outstanding.** This is the test that's easy to get
   wrong. A subscriber that requests `Long.MAX_VALUE` passes test 1, so test 1 can't prove
   test 2. Count the demand, not the output. Hint: wrap the `Subscription` passed to
   `onSubscribe`.
3. An error after five items with a batch size of 3 delivers exactly one batch, and records the
   error.

No `Thread.sleep` in the tests. The subscriber runs on another thread (T2), so wait on something
that tells you it's finished: a latch counted down in `onComplete`/`onError`, or
`SubmissionPublisher.consume(...)`'s `CompletableFuture` if you want a second way to check.

**Done when:** three tests are green, test 2 fails if you change the subscriber to request
`Long.MAX_VALUE` (try it, then revert), and the commit message says what that experiment showed.

### Exercise 2: backpressure, three ways

Run `SlowSubscriber` (T3) yourself. Then change one thing at a time and record what happens:

1. Raise the buffer from 2 to 16. What happens to the `submit` time and the `offer` drop count?
2. Make the `offer` handler return `true` (retry once) instead of `false`.
3. Replace the virtual-thread executor with `Executors.newFixedThreadPool(1)` and add a second
   slow subscriber. What changes, and why?

Then write one test that pins the drop count for a configuration you choose. It must be
deterministic: no timing, no sleeps in the test thread. (A subscriber that requests nothing,
from T2, is one way to make "the consumer is behind" exact.)

Then the written part. Doc 06's `OrdersProcessingSystem` uses `put` with a bounded
`LinkedBlockingQueue`. Write down which column of T3's table that is, which column you'd want for
orders and which for stock-price ticks, and why.

**Done when:** the three results are written down, the drop-count test is green and repeatable
(run it ten times), and the orders-versus-ticks answer is in the commit message.

### Exercise 3: `OrdersProcessingSystem` as a `Flux`

First, the build change. Add to `pom.xml`:

```xml
<dependency>
    <groupId>io.projectreactor</groupId>
    <artifactId>reactor-core</artifactId>
    <version>3.9.0</version>
</dependency>
<dependency>
    <groupId>io.projectreactor</groupId>
    <artifactId>reactor-test</artifactId>
    <version>3.9.0</version>
    <scope>test</scope>
</dependency>
```

`reactor-core` brings `org.reactivestreams:reactive-streams:1.0.4` and
`org.jspecify:jspecify:1.0.1` with it. Those four jars are the classpath for the T4–T8 samples.
Commit the dependency change on its own, with `mvn verify` green, before any code.

Then `reactive/ReactiveOrders.java`. Same job as doc 06's version: N orders from a generator, K
consumers, a bounded capacity. Different shape:

- the generator is a `Flux<Order>` (`Flux.generate` or `Flux.range(...).map(...)`; read both and
  pick one);
- the K consumers are `flatMap(order -> process(order), K)`, where `process` returns a `Mono`
  (T5);
- the capacity is a backpressure operator from T3's table, and you choose which;
- no poison pill. Explain in a comment why the reactive version doesn't need one. (T2's signal
  order is the answer.)

Your tests, with `StepVerifier` (T8), must prove:

1. All N orders are processed, each exactly once.
2. **No more than K are in flight at once.** Count with an `AtomicInteger` incremented and
   decremented around `process`, and record the maximum. This is doc 06 exercise 3's property,
   proved again in the new model.
3. One order whose processing fails doesn't stop the others. Do it with error handling **inside**
   the `flatMap`, not with `onErrorContinue` (T7). Your test shows which order failed and that
   N − 1 succeeded.
4. A per-order `timeout` works, tested in virtual time: an order that takes an hour fails at its
   timeout, and the test takes milliseconds.

**Done when:** the dependency commit is in on its own, then one commit per test going green, four
in all; no test uses `Thread.sleep`; and the comment about the poison pill is written.

### Exercise 4: same system, two models

You now have `OrdersProcessingSystem` (doc 06) and `ReactiveOrders` (this doc) doing the same job.
Fill this in, in this file, from your own two implementations, not from T1–T8:

| | Virtual threads + `BlockingQueue` | Reactor |
| --- | --- | --- |
| Lines of code (main, not tests) | | |
| Where backpressure lives | | |
| How shutdown is signalled | | |
| What one failed order does | | |
| Stack trace of a failure: how many of your frames? | | |
| How the "at most K" test is written | | |
| Which one you'd hand to a new teammate | | |

Then answer in two or three sentences: **for orders arriving from a Kafka topic, continuously,
which would you pick, and does the answer change if they arrive as HTTP requests?** That's the
question from the start of this doc, answered from your own code.

**Done when:** every cell is filled from code you wrote, and the two-part answer is written.

### Exercise 5: fill in "What got worse"

- _(fill this in)_
- _(fill this in)_
- _(fill this in)_

Prompts: throw inside a `flatMap` three operators deep and read the stack trace. How many of the
frames are yours? (Reactor's `checkpoint()` and `Hooks.onOperatorDebug()` exist because of this.
Try one, and write down what it costs.) What happens to a `ThreadLocal` across a `publishOn`?
What does a debugger's step-over do in a lambda inside `flatMap`? What happens to the work
already running when `timeout` cancels it? And `Mono<Void>` that nobody subscribes to: how
would you find one in code review?

### Exercise 6: review questions

Answer each one in a line or two, without looking. Then check against the section in brackets.
Any you got wrong, reread that section.

1. Pull, push, and Reactive Streams: who sets the pace in each? (T1)
2. Write the order of signals a `Subscriber` can receive. What can follow `onComplete`? (T2)
3. A subscriber never calls `request`. What does it receive? (T2)
4. `SubmissionPublisher.submit` and `offer`: which blocks, and what does the other do instead?
   Which `BlockingQueue` methods do they match? (T3)
5. You build a `Mono` for "save this order" and return it. Nobody subscribes. What was saved?
   (T4)
6. Two subscribers to the same cold `Flux` backed by an HTTP call: how many calls? (T4)
7. `flatMap`, `concatMap`, `flatMapSequential`: which run concurrently, and which keep order?
   (T5)
8. Where in a chain does `subscribeOn` take effect, and where does `publishOn`? (T6)
9. Why is blocking on `Schedulers.parallel()` worse than blocking on a virtual thread? And which
   blocking calls does Reactor's own check not catch? (T6)
10. Item 2 of 3 fails. What does `onErrorResume` give you, and what's the supported way to skip
    just item 2? (T7)
11. Why must the publisher be built inside `withVirtualTime`'s supplier? (T8)
12. Is a `Flux` a `java.util.concurrent.Flow.Publisher`? (Out of scope section)

**Done when:** you can answer all twelve without looking.
