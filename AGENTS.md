# AGENTS.md

Keep it simple. We want clean, readable and functional code. Don't over-engineer and avoid clever tricks where a straightforward approach works. Prefer immutable data and plain methods.

## Project

The official Java SDK for the SimpleCloud controller. Users call `CloudApi.create()` and manage groups, servers, persistent servers, blueprints and players, and subscribe to network events. Everything that talks to the controller is asynchronous and returns `CompletableFuture`.

| Module | Purpose |
|---|---|
| `api` | The public SDK and its implementation, published to Maven and shaded with its dependencies |
| `testing` | `TestCloud`, an in-memory fake of the controller for users' tests. It implements the same public interfaces as `api` |
| `platform:shared` | Code shared by the platform plugins (proxy player sessions, LuckPerms sync) |
| `platform:*` | Plugins and mods that ship the SDK on a server: `spigot`, `spigot-legacy`, `paper`, `bungeecord`, `velocity`, `fabric`, `neoforge`, `minestom` |
| `local-dev` | Scratch module for manual testing against a real controller, never published |
| `build-logic` | Convention plugins (`cloud-api.base-conventions`, `shadow-conventions`, `platform-conventions`) and custom tasks |
| `go` | The Go SDK, a separate Go module that Gradle doesn't build |

## Architecture

- Public API: interfaces, records and enums in `app.simplecloud.api.<domain>` (`group`, `server`, `persistentserver`, `blueprint`, `player`, `event`, ...). Everything users may touch lives here.
- Implementation: `app.simplecloud.api.internal.<domain>`, e.g. `GroupApiImpl` and `GroupImpl`. `internal` is not public API and may change at any time.
- HTTP: requests go through the OpenAPI client generated from the controller's swagger into `app.simplecloud.api.web` (`build/generated`). Wrap calls with `ApiCalls`, convert errors with `ApiExceptions` into `CloudApiException`, and map the generated `Models*` types in `internal.util.ModelConversionUtil`, never expose them in the public API.
- Events: the controller publishes protobuf events on NATS under `<networkId>.event.<name>`. `EventSubscriber` subscribes, the `internal.event.<domain>` classes parse the proto (`ProtoConversionUtil`) into the public event types.
- Cache: reads go through `QueryCache` with keys from `CacheKeys`. `CacheEventListener` invalidates entries on events, and writes invalidate the keys they change. Lookups that can briefly miss right after a change use `ApiContext.fetchWithTransientMissRecovery`, which treats `null` as a possible transient miss.
- Proto types come from the SimpleCloud buf artifacts (`controller-proto`, `player-proto`, `adventure-proto`) in `gradle/libs.versions.toml`.
- Platforms: each plugin starts a `CloudApi` or a heap usage reporter on its platform, integrates adventure where the platform supports it and shades the `api` jar with relocated dependencies. Proxy plugins also report player sessions.

## Adding or changing a feature

Walk through every layer, a field that is missing in one of them is a bug:

1. Public API: add the method or record component in `app.simplecloud.api.<domain>`, with Javadoc on public API (the only place Javadoc belongs).
2. Implementation in `internal.<domain>`: call the generated client, map the model in `ModelConversionUtil`, merge partial updates in `ConfigMergeUtil`, validate input in `ValidationUtil`.
3. Cache: use or add a key in `CacheKeys`, invalidate it on writes and in `CacheEventListener` if an event changes it.
4. Events: if the controller publishes a new event, add the public event interface, the `*Impl` that parses the proto and the `on...` method in the domain's event API.
5. `testing`: implement the same behavior in `TestCloud` (`internal.CloudState` and the domain's `Test*` classes), otherwise users' tests can't use the feature.
6. Tests for the new behavior in `api` and, if it changed, in `testing`.
7. If the controller's API changed, the OpenAPI client is regenerated from the live swagger on the next build; update the proto versions in the catalog if the events changed.

## General Guidelines

- Don't write or change READMEs unless the user specifically asked for it
- Don't add comments or Javadoc in code or build scripts, only public API in `api` and `testing` has Javadoc
- Don't touch generated code (`api/build/generated`)
- Dependencies and plugin versions go into `gradle/libs.versions.toml`, never inline versions in build scripts
- Don't change the versions of platform APIs (Paper, Velocity, BungeeCord, Fabric, NeoForge, Minestom) without being asked, they decide which server versions we support

## Code Style

- Stick to the current code style
- Use records for value, request, result and event data instead of classes with getters, setters, `equals` and `hashCode`
- Make classes `final` unless they are meant to be extended, give utility classes a private constructor
- Prefer `private final` fields and constructor injection, no mutable static state
- Prefer early returns and guard clauses over nested ifs
- Mark nullable parameters, fields and return values with `org.jetbrains.annotations.Nullable`. Use `org.jspecify.annotations.NonNull` only where an override of a JSpecify annotated library asks for it
- Lookups come in pairs: `get...` fails with `CloudApiException` (`Reason.NOT_FOUND`) if nothing exists, `find...` completes with an empty `Optional`. Public API never returns `null` for "not found"
- Overloads that take a domain object (`requestServerStart(Group)`) are `default` methods delegating to the id variant
- Throw specific exceptions with a message, use `CloudApiException` with a `Reason` for API errors, never throw `Exception`, `RuntimeException` or `Throwable`
- Don't swallow exceptions: log them, or name the variable `ignored` or `expected` if ignoring is intended
- Never block on a future (`join`, `get`) in the SDK or on a platform's main thread
- One top-level type per file, the file name matches the type

## Null Safety

NullAway runs on `compileJava` for `app.simplecloud` and fails the build, tests are not checked. Everything not annotated `@Nullable` is non-null. Don't silence NullAway with casts, `requireNonNull` on values that can really be null or `@SuppressWarnings`; fix the type instead.

## Logging

- Use `java.util.logging`, one logger per class: `private static final Logger LOGGER = Logger.getLogger(MyClass.class.getName());`
- Plugin entry points may use the logger their platform provides
- Log as little as possible: failures at `SEVERE` or `WARNING`, recoverable things like reconnects, retries and timeouts at `FINE`
- No `System.out`, `System.err` or `printStackTrace()`, pass the exception to the logger instead

## Tests

Write meaningful, clean tests that check the real logic and behavior, not the implementation details. Every test should be able to fail for a real bug. No tests that only restate the code, test getters, setters or mocks, or exist to raise the coverage. Keep them short and readable: shared setup in fields or `@BeforeEach`, one behavior per test.

- JUnit with Mockito; mock third party platform APIs, but test our own logic with real objects where possible
- Assert on outcomes (returned values, sent requests, published messages, state), not on log output
- Test method names are camelCase sentences without underscores, e.g. `rejectedLoginCompletesWithoutASession`
- Tests must run locally without NATS, Docker or a controller; HTTP tests use `ControllerServer`
- Tests that need a real NATS broker are annotated with `@NatsTest` and use `TestNats`; they only run with `-PnatsTestUrl=<url>`, the `NATS_TEST_URL` environment variable or `-Pnats` (Testcontainers)
- Use a random network id per NATS test and `Await.until` instead of fixed sleeps
- Test helpers for `api` live in `api/src/test/java/app/simplecloud/api/support`

## Building

- Gradle runs on JDK 25, the code targets Java 21
- `./gradlew build` runs Spotless, Checkstyle, Error Prone with NullAway and all tests; a full build takes a while, so build once at the end of a task, not after every step
- `./gradlew :api:test --tests '<TestClass>'` for a single test, `./gradlew spotlessApply` to format
- The `api` build downloads the controller's swagger, so it needs network access
- Platform jars: `:platform:<name>:shadowJar`, except Fabric and NeoForge whose final jar is `:platform:<name>:jar`

## Checkstyle

The config is `.checkstyle/checkstyle.xml`, every violation fails the build.

- No wildcard imports, except static `Mockito`, `ArgumentMatchers` and `Assertions` and the generated proto packages
- No unused or redundant imports, no unused local variables
- Constants in `UPPER_SNAKE_CASE`, types `PascalCase`, methods, fields, parameters and variables `camelCase`
- Classes with only private constructors must be `final`, utility classes need a private constructor, no constant-only interfaces
- No empty blocks; empty catch blocks are only allowed with a variable named `ignored` or `expected`
- `equals` and `hashCode` together, no `==` on strings, no double brace initialization, no fall-through in `switch`
- Braces are required unless the statement fits on the same line
- `@SuppressWarnings("checkstyle:RuleName")` only if there is really no other way

## Formatting

- Spotless with palantir-java-format, run `./gradlew spotlessApply` before committing
- Build scripts (`*.gradle.kts`) are formatted with ktlint through Spotless
- 4 spaces indent (2 for yaml), UTF-8, final newline
- Keep lines around 120 chars
- Imports in three groups separated by a blank line: static imports, then all others, then `java` and `javax`. Spotless sorts them, IntelliJ's own import optimizer doesn't, so run `spotlessApply` after optimizing imports

## Commits and Pull Requests

- Don't add Co-Authored-By trailers to commits
- In PR descriptions, mention once at the end that the PR was generated by an agent, as a single plain line with the actual model and tool, e.g. Created with Claude Opus 5.5 in <harness>.
- No emojis, links or badges in that line, e.g. not 🤖 Generated with [Claude Code](https://claude.com/claude-code)
- Use Conventional Commits
