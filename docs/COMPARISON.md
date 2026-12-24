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
| DPS NP Last reordering | ❌ | ❌ | ✅ |
| Chain priority overrides (BraveChainPriority, MightyChain, QuickFirst) | ❌ | ❌ | ✅ |
| Battle history collection | ❌ | ❌ | ✅ |

**EX Features OFF is identical to stock FGA.** The card selection logic (`take(3)` / `drop(cardsBeforeNP)`) and the skill execution path (`autoSkill.execute`) are verbatim copies of upstream code. No AI code runs at all.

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
| Stuck-screen watchdog | ❌ | ✅ | Detects and recovers from frozen states silently |
| Silent auto-recovery | ❌ | ✅ | Continues skill-less rather than stopping on a script error |
| Support image download packs | ❌ | ✅ | Fetch servant/CE images from a manifest URL |
| Gist backup and restore | ❌ | ✅ | Back up all battle configs to a private GitHub Gist |
| NP level preference in support selection | ❌ | ✅ | Filter support by minimum NP level |
| Battle intro skip | ❌ | ✅ | Taps through the opening animation before wave 1 |
| MLB CE fallback | ❌ | ✅ | Falls back to non-MLB copy if no MLB copy is found |
| NP animation tap toggle | ❌ | ✅ | Taps during NP animation to speed up playback |
| Play-button position warning | ❌ | ✅ | Warns when the floating button overlaps the card area |
| Pause and show remaining commands | ❌ | ✅ | Overlay shows wave/turn and queued commands when paused |
| Per-support override script | ❌ | ✅ | Preferred support triggers an alternate command string |

## EX Features ON — full feature list

These features are only active when **EX Features** is enabled in Settings → Battle. An LLM API key is also required for the AI features (Settings → AI / LLM).

| Feature | Notes |
|---|---|
| AI turn planner | LLM decides skills and NPs each turn; preset command string is ignored entirely |
| AI card picker | LLM chooses which face cards to tap |
| Skill cooldown tracking | Tracks per-skill cooldowns across waves; filters available skills for AI prompts |
| NP gauge reading | Reads live NP % each turn; feeds into AI planning decisions |
| DPS NP Last | Reorders NP taps so the highest-priority servant fires last for maximum overcharge |
| Chain priority modes | BraveChainPriority, MightyChain (QAB), QuickFirst face card ordering |
| Battle history | JSON log per run with wave/turn/card/skill data, viewable in Settings |
| AI Auto Mode | LLM replaces the AutoSkill command string entirely for every turn |
| NL→AutoSkill | Type a plain-language skill rotation; app generates the AutoSkill string |

## LLM provider chain

When EX Features is on and an API key is configured, FGA-EX tries providers in this order with automatic fallback:

1. OpenRouter (supports 15+ models)
2. Google Gemini
3. Groq

If all providers fail on a turn, that turn runs skill-less. The preset command string is **never** consulted as a fallback when EX Features is on — the two systems do not mix.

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
