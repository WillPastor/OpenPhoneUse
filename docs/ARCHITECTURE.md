# OpenPhoneUse architecture

This note explains how a request becomes taps on the phone. Paths below are relative to
`app/src/main/java/com/phoneuse/`.

![Architecture](media/architecture.svg)

## In short

1. **Read the screen two ways.** Android's AccessibilityService gives the app every window as a tree, compressed into one numbered line per element, for example `[3] Button "Search" clickable (540,212)`. The same screen also goes as a screenshot in which every element you can act on is outlined and tagged with its number (Set-of-Mark), so the model sees layouts, icons, charts and games and still acts by number.
2. **Call tools.** The model streams back tool calls such as `tap`, `type_text`, `scroll`, `open_app` or `batch`. One `batch` can walk through several screens by naming each target by its visible label. Deep links and `open_app` skip menus.
3. **Check, then act.** Before every action the live screen is read again and the target is found there; if the screen moved, nothing is done and the new screen goes back to the model. Each tap or typed text carries the model's own risk label (none, money, security, delete, send, change) and effect, judged in the same tool call; no word list backs it up. A confirmation card appears when the [safety rules](#safety) say so, and only then does the accessibility service act.
4. **Start thinking early.** The model call starts as soon as the screen *looks* settled. If the screen then changes, the call is restarted with the new screen, so you get the speed without acting on an old screen.
5. **Keep a plan for long tasks.** With `update_plan` the agent writes its own checklist and marks steps as it goes. Its reasoning carries over between steps and old screens shrink to one-line digests, so a 50-step task keeps its goal in view.
6. **Research.** Questions use the provider's hosted web search (OpenAI or Claude). Tap the search summary under an answer to see the reported queries and any cited pages that aren't already listed on a results card. When a page has to be read or used, the agent opens it in Chrome on the phone and reads it like any other app.

The main model (GPT-6.3 Astra with fast mode by default) makes every decision. Repetitive work, such as scrolling a long list and collecting names and prices, can be handed to a lighter helper model through a `delegate` tool, and the helper goes through the same safety checks. The whole harness is written in Kotlin for this app; it does not use LangChain or another agent framework.

OpenAI, Grok and Gemini are called over HTTP; Claude uses Anthropic's Java SDK.

## One run, step by step

1. **Entry.** `app/AgentRunner` starts a run for a chat message, the overlay, the side-button assistant, or a
   routine.
   - It resolves the model provider (`resolveBackend`) into a `ModelBackend` (`app/ModelBackend`); see
     [Model providers](#model-providers).
   - It picks the model options: model, fast tier, and reasoning effort (always medium; not a setting).
   - It builds the prompt (`agent/AgentPrompt`).
2. **Loop.** `agent/AgentLoop` repeats the following until `finish`, a verified plan result, a text-only answer, or the step limit:
   - Stream a model turn.
   - Run its tool calls.
   - Append the results.

   Only the newest screen tree and the newest screenshot stay in full. Older trees are cut to a single line and
   older screenshots to a short placeholder, which keeps the input small and the prompt cache warm.
3. **Tools.** Each family of tools is a `ToolModule` (`agent/ToolModule`) that declares its specs and runs its
   calls. `agent/ToolRegistry` lists them in tool-list order, and `agent/ToolExecutor` offers their specs and
   routes each call:
   - the screen tools (tap, scroll, batch, ...), which live in `ToolExecutor` because they share its screen state;
   - `FileModule`: files;
   - `UserModule`: ask_user, hand_to_user;
   - `MemoryModule`: memory and conversations;
   - `PhoneModule`: location, directions, reminders, calendar, contacts, alarms, photos;
   - `RoutineModule`: make_routine;
   - `ReplyModule`: show_card, finish;
   - `MessagingModule`: notifications, and SMS in a build that declares the SMS permissions (the release does not;
     see `phone.Declared`);
   - `PlanModule`: update_plan, the agent's own checklist for long tasks;
   - `ConnectorModule`: the connector and MCP tools.

   A new module is one file plus one line in `ToolRegistry`; see `DeviceInfoModule` and
   [CONTRIBUTING.md](../CONTRIBUTING.md#add-a-tool-module-in-5-steps).
4. **Device.** `service/AccessibilityDeviceController` does the work on the phone:
   - It carries out gestures with `dispatchGesture`. Pinch, rotation and two-finger swipe use two simultaneous
     strokes. `service/EdgeGuard` keeps their starting points out of the system gesture strips. Rotation
     accepts optional finger spacing and reports the fitted pivot and both starting positions.
   - It runs global actions, text entry and scrolling.
   - It reads the screen through `service/AccessibilityTreeReader`.

## Screen representation

Every screen read goes to the model in two forms: a screenshot, which it acts on, and a text list that backs it up.
Intermediate screens verified inside a plan stay on the device. They still require a capture check.

`screen/TreeCompressor` keeps visible elements that have text or can be acted on. Children's text is folded into
their actionable parent. Each element becomes one line, for example:

```
app: com.coupang.mobile | screen 576x1280 px (x 0-575, y 0-1279) | list continues below (more-below): scroll to see the rest
[1] EditText "검색어를 입력하세요" clickable editable (288,96)
[2] RecyclerView "" scrollable more-below (288,693)
[3] View "무선 이어폰 ... 29,900원" clickable (288,341)
```

- `more-above` and `more-below` come from the scroll actions the node offers. They tell the model that the list
  has content it has not seen.
- `screen/ScreenBusy` detects loading indicators, so the agent does not act on a half-drawn screen.

**Acting on the picture.** `ToolExecutor` attaches a plain screenshot to every screen it returns, and `AgentLoop` adds
it to the input (`addImage`). The model taps the point it sees. Element numbers are the fallback: text fields, text-only
mode, or a target that is hard to hit by eye. The screenshot carries no numbered tags. They covered the small text and
icons the model has to read and steered it back to numbers; the list gives each element's centre in the same
coordinates, which links the two.

**Coordinates.** Each model names points its own way, so `model/VisionProfile` holds one row per model family, matched on
the model id:

| Family | Format | Screenshot size | Source |
|---|---|---|---|
| Claude 4.7 and later (not Haiku) | pixels of the image sent | up to 4,784 tokens of 28 px | Anthropic docs |
| Other Claude models | pixels of the image sent | up to 1,568 tokens of 28 px | Anthropic docs |
| GPT-5.4 and later | pixels of the image sent, `detail: original` | up to 2,500 patches of 32 px | OpenAI docs |
| GPT-5.2 and 5.3 | pixels of the image sent | up to 2,500 patches of 32 px | OpenAI docs |
| Older GPT and o-series | pixels of the image sent | short side up to 768 px | OpenAI docs |
| Gemini | 0 to 1000 on each axis | default | Google docs |
| Grok, Qwen, anything else | 0 to 1000 on each axis | default | **not confirmed** |

The long side is at most 1,280 px in every row. An image is sized so the provider does not scale it again, which would
shift every coordinate.

- `screen/CoordinateSpace` ties a format to the exact image sent and the display it shows. The screen header, the list's
  centres, the tool arguments and the results are all in that space.
- `ToolExecutor.toDisplay` is the only place a model's coordinates become display pixels. Everything behind it, including
  batches and gestures, works in display pixels. A value out of range is refused with the valid range.

**Accessibility checks a point, it does not choose it.** Before a touch the live screen is read again
(`ToolExecutor.checkPoint`). The same app, and the same control or the same empty spot, must still be there; otherwise
nothing is touched and the new screen goes back. A point on the very edge of a control is pulled inside that control.
Where the list has nothing, such as a game or a map, the picture decides and the touch goes ahead.

The capture check uses Android's result for the whole display. Text-only mode checks capture before
sending the element list. A failed check in a previously visible app withholds its contents and asks the model
to call `get_screen`. The protection notice appears after a failed retry on the same app, 400 ms after the first
attempt. `screenshot` remains a tool for a fresh look.

## Speed

- **Model-generated plans (`agent/ModelPlans`).** For user-initiated app runs with OpenAI fast mode,
  the first decision always comes from the selected model. A plan is a single tool call. Its arguments
  carry the steps and the evidence needed to finish. No command parser reads the user's message to
  choose the work. Existing risk and authorization checks remain in the executor.
  - `agent/LookupPlanner` offers a small navigation schema and a handoff to the full assistant.
    Eligible requests are short first messages in fast mode without attachments, selected memory
    notes, tainted history or external connector tools. High reasoning effort skips this path.
    The same selected GPT uses low reasoning effort on these turns. A handoff costs a model turn.
    The full agent keeps its medium effort and tools. A draft answer alone cannot finish a task.
  - The compact planner proposes exact button titles and optional equivalent numeric captions.
    Later menus supply untrusted button titles. Once bound, the answer template is fixed. The
    executor checks package, session, visibility, uniqueness and risk again on the live target.
    Eligible menu buttons use accessibility clicks, with a touch only if the click was unavailable.
    A successful click in a plan is never repeated as a coordinate tap. An unexpected field on
    a stable page can be checked by GPT with the caption alone. Returning its value requires
    the exact caption, a new capture check and an identical live screen.
  - A completed lookup plan can prepare one empty WebSocket for up to 30 seconds. It carries
    no response ID or chat input. The next request must match the endpoint and all auth headers.
    The timing log marks this connection as `ws-ready`. Used sockets close at the end of each run.
    See the [original-build comparison](../bench/reports/2026-12-17-compact.md).
  - `ui_plan` can open an app or link, or resume on an observed screen. It follows up to eight taps
    in one app. Each tap needs an unambiguous visible target. For navigation the model may give
    three alternative exact titles. The entire set must resolve to one live target. Alternatives
    cannot operate checkable controls or specify an effect or risk. An optional guard must be in
    the same window. The executor checks the live target again after any confirmation. A navigation
    step must reveal the next button or its guard. A label already on the old screen cannot prove
    that the app moved, even if other parts of the screen changed.
  - A switch needs an explicit desired state. Tapping a radio option implies selection. A control
    already in the requested state is left alone. Completion requires a checked state or a new visible
    label and a stable, capture-permitted observation. Opening alone and partial paths return a
    screen to the model for the next decision. A match on the event-driven path must survive
    two identical complete tree reads with no intervening revision. The first read is immediate.
    The second follows a 64 ms quiet interval for taps or 96 ms for launches. Other final
    observations require a second protected read. A resume needs a previously observed app and
    a fresh checked read. It does not wait through another launch.
  - On an eligible first turn, `model/StreamedLaunch` reads a complete leading `launch` field in
    the model's streamed tool arguments. A unique installed app may open without clearing its
    state while GPT finishes generating the plan. A token binds this to a single call and session.
    If streaming breaks, the app can remain open. Taps, links and writes wait for full validation.
    The launch overlap in the timing log is inside model time.
  - With app tips enabled, `agent/NavigationTrail` records same-app menu changes when the tapped
    title becomes the new heading. A successful task may save the ordered titles and an optional
    numeric caption in app tips. Up to six recent paths go to GPT as untrusted observations.
    Only GPT selects steps. The executor resolves each target on the current screen. Clearing
    app tips removes these paths. A `read_number` binding requires one new, stable, capture-allowed
    static field matching the model's caption. The navigation record never stores its value.
  - `device_plan` renders measured scalar fields from `device_status`. It can also request absolute
    stream levels. Each write must reach the requested hardware step, and the final measurements
    must agree. A missing binding prevents the writes.
  - Invalid plans cannot dispatch taps or writes. A stale screen, ambiguous control or failed readback stops
    the remaining steps. The model receives the observation and progress so it can replan. A refusal
    stops the UI plan. Other tasks retain the ordinary tool loop.
  - [Benchmarks and limits](../bench/reports/2026-12-17-plans.md) include the Android device checks
    and a separate test app with generated labels. The [navigation benchmark](../bench/reports/2026-12-17-navigation.md)
    separates first use from repeat visits.
- **Settling (`service/IdleWaiter`).** After an action, a wait ends at the first of these:
  - no UI event within 600 ms (the action had no visible effect);
  - 150 ms of quiet;
  - two identical samples taken 120 ms apart;
  - a 1.5 s cap.
- **Batches.** `batch` runs several steps in one model call.
  - A step can name its element by `index`, which refers to the screen the model saw.
  - A step can instead name it by `target`. A screen change wakes the agent early. Otherwise it waits up to
    150 ms between tree reads, for up to 3 s of waiting,
    and checks capture when the label appears. Tree reads and the final capture add to the elapsed time.
  - A step can give a point `x`, `y` on the screen the model saw. It stops when what was there has changed.
  - Rotation and two-finger swipe use coordinates from the initial screen and can only run as the first step.
  - Either way, one model call can go through several screens.
- **Live re-check.** Before every act, the live screen is read again and the target element is found there.
  - An identical, complete tree in the same voice session can reuse its last successful capture check before the action,
    except for the batch step right after a two-finger gesture.
    Returning a screen to the model or resuming after confirmation requires a fresh capture check.
  - If the element is gone, the executor returns `STOPPED` with the fresh screen.
  - An element that moved is tapped where it is now. A point is never moved to another control.
- **Speculation (`agent/ScreenWatch`, `AgentLoop`).** The next model call starts as soon as the screen looks
  settled, before the full settle window has passed. While the model thinks, the loop checks the live screen
  on change events or after 120 ms. If it differs from the screen sent to the model within the remaining window, the
  call is cancelled and sent again with the new screen (at most twice per step, after which the step waits as
  before). The model never acts on a screen older than a full settle would have given it. The benchmark runner's
  `--spec off` switches this off for comparison.

## Model providers

`app/ModelProviders` holds what each provider brings (key name, chosen model, defaults, model list) and
`app/ModelBackend` builds the `ModelClient` for a run. All of them stream through the same `ModelClient` interface.

| Provider | Sign-in | Client | Default model | Helper model |
|---|---|---|---|---|
| ChatGPT plan | `auth/PlanAuth`: OpenAI's "Sign in with ChatGPT" plan usage on `api.openai.com`. | `OpenAiResponsesClient` | Auto, fast mode on | `gpt-6-luna` |
| OpenAI API key | `auth/ApiKeyAuth` | `OpenAiResponsesClient` | same | same |
| Claude | API key | `model/ClaudeClient`, on Anthropic's Java SDK | `claude-opus-5-5` | `claude-haiku-5-5` |
| Grok, Gemini | API key | `model/ChatCompletionsClient` (their Chat Completions endpoints) | `grok-4`, `gemini-flash-latest` until you pick one | none |

- Fast mode is OpenAI's priority tier (`service_tier`), so only the two OpenAI modes use it. The plan route can refuse it (`subscription_sharing_unsupported_capability` naming the field); the client then retries without it and does not send it to that model again this session.
- Hosted web search is offered for OpenAI and Claude, not for Grok or Gemini.
- Keys are stored in `SecretBox`. Manual choices persist per sign-in mode and per compatible server URL. Existing shared OpenAI choices apply until each mode gets its own selection.
- Auto ranks versioned GPT, Astra, Sol and Terra IDs numerically, preferring Astra at equal versions. It excludes previews, dated snapshots and specialist variants. It uses the last compatible catalog choice or `gpt-6.3-astra` before discovery. Other providers keep their family-specific defaults. The app refreshes on launch, account changes, manual refresh and resume in a new six-hour window.

## Main model and helper

`agent/Helper` runs the `delegate` tool. It works like this:

- The main model gives a concrete task, for example "scroll the results to the end and collect name and price".
- A lighter model (the provider's helper model, low effort: GPT-6 Luna or Claude Haiku) does the task on its own
  small loop. A provider without a light model (Grok, Gemini) has no helper.
- The helper may use only in-app screen tools: no `open_app`, no data tools, no `finish`.
- Its calls go through the same `ToolExecutor`, so every risk check, confirmation and taint rule still applies.
- It cannot flip a switch. The executor refuses its touches on switches in any app, and on every option and checkbox in
  the phone's Settings app, where they apply at once. The main model can still change them when the task calls for it.
  Sliders are not covered, nor are plain buttons that change something: there only the helper's prompt holds it back.
- It stops in any of these cases:
  - it calls `report`;
  - three steps in a row fail;
  - the user cancels a confirmation;
  - it reaches its step limit;
  - its model call fails, in which case `delegate` is no longer offered for the rest of the run.

The main model gets the report and the final screen, and makes every decision itself.

## Context across steps

OpenAI requests are not stored on the server (`store: false`). Each model call is therefore stateless unless the app sends the context back itself. The app sends back three things:

- **Reasoning.** The OpenAI client asks for `reasoning.encrypted_content` and keeps each turn's reasoning items without their ids. `AgentLoop` puts them back in the input before that turn's calls, so the next step continues the model's own plan. `ClaudeClient` does the same with the signed thinking blocks of a turn, sent back unchanged. The Chat Completions clients (Grok, Gemini) have no reasoning to carry.
  - A backend that rejects this is remembered, and the session runs without it.
- **Journal.** `agent/ScreenJournal` keeps older screens as one-line digests, for example `[earlier screen: <app> · label | label …]`, instead of dropping them.
- **Revisits.** A screen that matches an earlier one is marked `Seen before: … after step 2 (탭: 자산) (3 visits)`. Screens are compared with digits ignored, so live prices do not count as a change.

These are facts, not rules. The model decides when it is going in circles and changes approach or finishes. The only fixed stop is the run's step limit. The helper gets the same reasoning and journal and judges its own progress.

## Depth per request

There are no keyword rules for how much work a request gets. The prompt asks the model to decide first what result
the request wants and how deep that needs, and gives it examples:

- a simple lookup (weather): one check, a short answer, no app opened;
- a simple action (Wi-Fi off): only that action, then confirm the result;
- a request that involves choosing (add to cart, recommend, book): compare several candidates, using the helper for
  long lists;
- an exhaustive request (cheapest, all): look to the end of the list.

The harness supplies facts the model can judge from: `more-below` on lists, the screen journal, and the helper's
report. Scenario tests in `AgentLoopTest` cover two cases:

- a weather question never touches the phone;
- a Coupang cart task compares through the helper and adds to the cart without a pay confirmation, while "바로구매"
  is still confirmed.

Words on a page never raise a card by themselves: opening the order history, a post office page or a product card that
says how many people bought it is `risk: none`. The button that places the order is `money`.

## Answers

- The reply is Markdown. `ui/chat/Markdown` renders a small subset: headings, lists, pipe tables, code, rules,
  `>` key lines (shown as a highlighted box), bold, italic and code spans.
- The prompt asks for the result first with key values in bold, tables for comparisons of three or more items, and
  no filler: no process narration, no generic advice, no repeated caveats.
- `model/WebSearch.stripMarks` removes the hosted search's inline citation marks from the streamed text and the
  final reply. The OpenAI client reads the cited pages from a message's annotations and, for an answer passed to
  `finish`, from the stream's annotation events. The saved reply's search summary counts each cited address once.
  Searches with the same ordered list of queries share a heading. Pages listed in a results card's footer
  stay on the card. The sheet lists each remaining citation once under each heading whose searches found it.
  When the cards cover every citation, the sheet shows just the queries. The search count includes repeated calls.
  The queries and citations are stored with the reply's extras.

## Notifications

`notify/Notifier` posts every notification: one set of channels (results, needs your OK, running task, routines,
reminders), the app's mark as the status-bar icon and its accent colour. Each one
opens a place (`Taps` in `notify/NotifyRoutes`), through a signed intent (`LaunchToken`):

- A result opens its conversation at the start of the answer. It shows the conversation's title and the answer
  without Markdown marks (`notify/NotifyText`), and offers Open, Follow up (an inline reply sent to the same
  conversation) and Copy.
- A card waiting in the chat while the app is not in front becomes a "needs your OK" notification. Approve and
  Deny answer it through the chat card's own path. Money, security and delete cards get "Review" instead of Approve,
  which opens the card in the app (`NeedsOk` in `notify/NotifyRoutes`).
- A run shows an ongoing notification with its latest progress line and Stop, throttled by `UpdateThrottle` in `notify/NotifyRoutes`.
- Inside the quiet hours, notifications that would make a sound go to a silent channel (`QuietChannel`).

## Safety

- **The acting model judges, not a word list.** `tap`, `long_press`, `type_text`, `swipe`, `rotate`, `two_finger_swipe`
  and every MCP tool take `risk`: none, money, security, delete, send or change (`agent/RiskDeclaration`). The model
  fills it in the same call, from the screenshot and the task, with `effect` (what the card shows), `user_authorized`
  (did the user's own message ask for exactly this) and `delete_scope` (one, bulk, permanent). No extra request is made.
- **No declaration means `none`.** An invalid one goes back to the model and nothing is touched. In a batch one bad step
  stops the whole batch before it starts.
- **What asks.**
  - Money, security, and permanent or bulk deletion always ask.
  - Deleting one item that can be undone, and changing a setting, ask unless the user's message asked for it.
  - Sending asks unless the user named the recipient and the content. `agent/ConfirmPolicyGate` holds the settings for
    send and change.
  - `none` never asks.
- **After a card** the screen is read again. The approved control must still be there.
- **Text is not permission.** `user_authorized` does not count in a run that read text from outside the user, in a run
  the user did not start, or from the helper. For calls and texts the app also checks that the user's own message names
  the recipient. Nothing read from a screen, a page or a tool can lower a risk.
- **Routes** keep the risk each step declared, so a replay passes the same gate. Runs with a risky step are not saved.
- **MCP.** The declaration arguments are added to each server's tool and removed before the call. A server's
  `destructiveHint` can raise the risk; its other hints change nothing.
- **Passwords and codes** are handed to the user (`hand_to_user`), also when a PIN would be typed by tapping the keyboard.
- **The limit of this design:** a model that declares `none` on a payment gets no card. A word list does not back it up.

- **Taint.** A run becomes *tainted* once it has seen text from outside the user (web, notifications, other
  apps, attachments). In a tainted run:
  - sends are always confirmed;
  - saves to calendars and albums go through card buttons;
  - new memories are stored only as guesses.
- **Secrets.** `security/SecretBox` encrypts tokens with an Android Keystore key.

## Compared with other ways to automate Android

There are several ways to automate an Android phone. They make different trade-offs; this table is about approaches, not specific projects, and "varies" means it depends on the tool.

| | OpenPhoneUse | PC/ADB-driven agents | Shizuku or root automation | Tasker-style macros | Vendor assistants |
|---|---|---|---|---|---|
| Runs on the phone alone | Yes | No, a PC drives the phone | Yes, after setup | Yes | Yes |
| Needs a PC, ADB or root | No | PC and ADB | Shizuku (started via ADB or root) or root | No for most actions | No |
| Understands any app's screen | Yes, accessibility tree plus screenshot; refuses apps that block screen capture | Yes, via screenshots or UI dumps | Varies, often scripted | No, follows recorded rules | Only supported apps and actions |
| Asks before risky actions | Yes, for every step recognised as money or security; deletes unless you asked for that one recoverable item; sends unless you named the recipient and text | Varies | Varies | You decide when writing the macro | Yes, for its own actions |
| Choice of model | ChatGPT plan, OpenAI API, Claude, Grok, Gemini, any OpenAI-compatible API | Varies | Varies | None | The vendor's own |
| Open source | Yes (MIT) | Often | Varies | Mostly no | No |

PC-driven agents are great for research and for running many devices; macros are great for fixed, repeatable jobs. OpenPhoneUse aims at the case in between: a single phone, almost any app, a request in plain words, and no extra hardware.

## Skydive

`skydive/` is a second way to drive the phone, beside the agent loop. The screen goes to OpenAI Skydive as video over
WebRTC, with the microphone while the user talks, and commands come back over the same connection. It shares the
accessibility service and the conversation store, has its own ChatGPT sign-in, and never runs at the same time as an
agent run. Skydive sends bare coordinates and cannot declare a risk, so it is the only place that still checks words on
the screen (`skydive/SkydiveKeywords`, `skydive/PointRisk`). It uses an endpoint OpenAI has not published. See
[SKYDIVE.md](SKYDIVE.md).

## What the app can reach

- **Built-in tools:** calendar, alarms, timers, reminders, notifications, photos, files, location and routes, plus memory and routines.
- **Through other apps on screen:** calls, texts and contacts. The APK asks for no SMS, call or contacts permissions.
- **Connectors:** Gmail and Google Drive search (with a Google client ID you create yourself), Notion, and any remote MCP server. Calendar events come from the phone's own calendar.
- **Gestures:** in apps that support two fingers, pinch to zoom, rotate small objects with adjustable finger spacing, and swipe side by side to pan a canvas or tilt a 3D map.
- **No hidden screen:** without shell privileges (ADB or root) Android gives an app no hidden second screen, so the agent operates the screen in front of the user. Split-screen leaves the other half free.
- **Steps you can check:** in a live or saved chat, open the list of steps and tap an action to see what happened. If the app could not confirm the outcome, the detail says so.
- **Layouts:** on wide (unfolded) screens the chat is centred with the tab bar; in split screen a small window shows the run's progress. Development and testing used a Samsung Galaxy Z Fold and the Android emulator (API 36).

## Tests

`app/src/test` holds more than 1,300 JVM unit tests. They use the following fakes:

- `FakeDeviceController`, a scripted list of screens;
- `FakeUserGate`;
- a scripted model client;
- `InMemoryChatRepository` and `InMemoryMemoryStore`.

With these, the agent loop, executor, risk gates, routines and parsers run without a device.
