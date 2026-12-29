# FGA-EX vs Stock FGA — Feature Comparison

FGA-EX adds features on top of stock FGA without changing default behavior. The **EX Features** toggle (Settings → Battle, default **off**) is a clean wall between the two systems — when off, the app runs the exact same battle logic as stock FGA with no AI involvement.

## Battle behavior

| Behavior | Stock FGA | EX Features OFF | EX Features ON |
|---|:---:|:---:|:---:|
| Preset command string runs the turn | ✅ | ✅ | ❌ |
| AI planner runs the turn | ❌ | ❌ | ✅ |
| Face cards picked by priority/brave-chain logic | ✅ | ✅ | ❌ |
| Face cards picked by AI | ❌ | ❌ | ✅ |
| Skill cooldown tracking | ❌ | ❌ | ✅ |
| NP gauge reading per turn | ❌ | ❌ | ✅ |
| DPS NP Last reordering | ❌ | ✅ (own toggle) | ✅ |
| Chain priority overrides (BraveChainPriority, MightyChain, QuickFirst) | ❌ | ❌ | ✅ |
| Battle history collection | ❌ | ✅ | ✅ |

**EX Features OFF is identical to stock FGA** for all battle decisions. The card selection logic (`take(3)` / `drop(cardsBeforeNP)`) and the skill execution path (`autoSkill.execute`) are verbatim copies of upstream code. No AI code runs at all.

## Always-on additions (independent of the EX toggle)

These are standalone fixes and features that do not touch the battle/card hot path. They are always active regardless of the EX toggle.

| Feature | Stock FGA | FGA-EX | Notes |
|---|:---:|:---:|---|
| Quest/node confirmation dialog auto-accept | ❌ | ✅ | Clicks OK on popups that block certain quests |
| Blue apple auto-synthesis | ❌ | ✅ | Exchanges bronze medals for blue apples before refilling |
| Auto friend request | ❌ | ✅ | Sends a friend request to the support used after battle |
| Stop on bond level up | ❌ | ✅ | Ends the run when a servant reaches a new bond level |
| Start at wave / turn | ❌ | ✅ | Begin executing commands from a specific wave and turn |
| Config tags and filter | ❌ | ✅ | Tag battle configs and filter the launcher list |
| Stuck-screen watchdog | ❌ | ✅ | Detects and recovers from frozen states silently — no dialog |
| Silent auto-recovery | ❌ | ✅ | Logs and continues instead of blocking on any script error |
| Battle history recording | ❌ | ✅ | JSON turn log every run regardless of EX toggle; capped at 1000 entries |
| DPS NP Last | ❌ | ✅ | Own toggle in battle config; works with EX off or on |
| Support image download packs | ❌ | ✅ | Fetch servant/CE images from a manifest URL |
| Gist backup and restore | ❌ | ✅ | Back up all battle configs to a private GitHub Gist |
| NP level preference in support selection | ❌ | ✅ | Filter support by minimum NP level (UI only — detection not yet implemented) |
| Battle intro skip | ❌ | ✅ | Taps through the opening animation before wave 1 |
| MLB CE fallback | ❌ | ✅ | Falls back to non-MLB copy if no MLB copy is found |
| NP animation tap toggle | ❌ | ✅ | Taps during NP animation to speed up playback |
| Play-button position warning | ❌ | ✅ | Warns when the floating button overlaps the card area |
| Pause and show remaining commands | ❌ | ✅ | Overlay shows wave/turn and queued commands when paused |
| Per-support override script | ❌ | ✅ | Preferred support triggers an alternate command string; consumed per-run, never stale |
| Spam per-turn gate | ❌ | ✅ | Restrict skill/NP spam to specific turns within a wave (1–9 chip selector) |
| Support list load timeout | ❌ | ✅ | 60-second deadline prevents infinite hang on a stalled support list |
| Repeat button region fix | ❌ | ✅ | Widened search region covers shifted button after FGO NA 2025 UI update |
| Skill confirm dialog fix | ❌ | ✅ | No longer caches a missed detection — fixes Cancel-on-every-skill when Confirm Skill Use is on |
| Battle history auto-load | ❌ | ✅ | History screen populates on open; no manual refresh needed |
| Debug Capture Mode | ❌ | ✅ | Per-turn screenshot + JSON sidecar saved to `debug/` for coordinate calibration (default off) |
| Gift box item type filter | ❌ | ✅ | Choose which ember grades to collect (Gold XP / Silver XP / 5★ Gold XP); all on by default |
| Lottery long press spin | ❌ | ✅ | Hold the spin button instead of 20 taps — faster box clearing (default off, Android 8.0+) |
| Support selection confirm retry | ❌ | ✅ | Retries the support tap once if the screen doesn't navigate away (upstream #2165) |
| Spam double-cast prevention | ❌ | ✅ | Spam skips skills already used this turn by the AI planner |

## EX Features ON — full feature list

These features are only active when **EX Features** is enabled in Settings → Battle. An LLM API key is also required for AI features (Settings → AI / LLM). When enabled with no key configured, a one-shot toast warns that AI will not run.

| Feature | Notes |
|---|---|
| AI turn planner | LLM decides skills and NPs each turn; preset command string is ignored entirely |
| AI card picker | LLM chooses which face cards to tap (3 s per-turn budget); hidden in UI when EX off |
| Skill cooldown tracking | Tracks per-skill cooldowns across waves; filters available skills for AI prompts |
| NP gauge reading | Reads live NP % each turn; logs to logcat as `NP gauge: A=x%, B=x%, C=x%` for verification |
| Chain priority modes | BraveChainPriority, MightyChain (QAB), QuickFirst face card ordering; hidden in UI when EX off |
| AI Auto Mode | LLM replaces the AutoSkill command string entirely for every turn |
| NL→AutoSkill | Type a plain-language skill rotation; app generates the AutoSkill string |

## LLM provider chain

When EX Features is on and an API key is configured, FGA-EX tries providers in this order with automatic fallback:

1. OpenRouter (supports 15+ models)
2. Google Gemini
3. Groq

The total LLM budget per turn is **5 seconds** (3 s for card picking). If all providers fail within that budget, that turn runs skill-less. The preset command string is **never** consulted as a fallback when EX Features is on.

## NP gauge calibration

The NP gauge coordinates (`npGaugeRegionA/B/C` in `BattleScreenLocations.kt`) were measured from one specific device. With EX Features on, every turn logs:

```
NP gauge: A=75%, B=100%, C=null
```

Filter logcat by `NP gauge` to verify. Values should change turn-to-turn and climb as gauges charge. All-null every turn means the coordinates need adjustment for your device — share the logcat output and they can be corrected.

## Stock FGA features (all inherited)

Everything in stock FGA works identically in FGA-EX:

- Shizuku support
- BetterFGO support
- Auto Servant Level / Skill Level / Append Upgrade / Grail
- Auto CE bomb
- Support selection (image-based, all servers)
- Lottery / gift box / friend-point summon automation
- Raid farming
- Story skip
- Withdraw handling
- KR / JP / NA / TW server support with per-server assets
- Root screenshot support
- Fine-tune settings (similarity threshold, wait multiplier, etc.)
