# FGA-EX vs Upstream FGA — Feature Comparison

| Feature | Upstream FGA | FGA-EX | Notes |
|---|:---:|:---:|---|
| **Standard FGA Features** | | | |
| Shizuku support | ✅ | ✅ | Inherited from upstream |
| BetterFGO support | ✅ | ✅ | Inherited from upstream |
| Auto Servant Level | ✅ | ✅ | Inherited from upstream |
| Auto Skill Level | ✅ | ✅ | Inherited from upstream |
| Auto CE (Craft Essence) bomb | ✅ | ✅ | Inherited from upstream |
| Auto Append Upgrade | ✅ | ✅ | Inherited from upstream |
| Support selection (image-based) | ✅ | ✅ | FGA-EX adds MLB CE fallback |
| CE bomb automation | ✅ | ✅ | Inherited from upstream |
| Lottery / gift box farming | ✅ | ✅ | Inherited from upstream |
| Raid farming | ✅ | ✅ | Inherited from upstream |
| Auto-login | ✅ | ✅ | Inherited from upstream |
| **FGA-EX Additions** | | | |
| LLM multi-provider chain (OpenAI / Anthropic / Google / local) | ❌ | ✅ | OpenRouter, Gemini, Groq with automatic fallback |
| AI card picker | ❌ | ✅ | "Smart Mode" — AI chooses command cards each turn |
| AI skill fallback | ❌ | ✅ | AI recovers when a scripted skill action cannot execute |
| NL→AutoSkill (natural language to skill commands) | ❌ | ✅ | Type a plain description; app generates the AutoSkill string |
| Battle history / stats | ❌ | ✅ | JSON log per run, viewable in Settings |
| Start-at-wave / turn per config | ❌ | ✅ | Resume automation from a specific wave and turn |
| Skip card reads on 3-NP turn | ❌ | ✅ | Saves time when all three cards are NPs |
| Battle intro skip | ❌ | ✅ | Taps through the opening animation before wave 1 |
| Bond-level stop | ❌ | ✅ | Ends the run when a servant reaches a new bond level |
| Friend-request auto-accept | ❌ | ✅ | Sends a friend request to the used support after battle |
| Pause-and-show remaining commands | ❌ | ✅ | Overlay shows current wave/turn and queued skill commands |
| MLB fallback for support CE | ❌ | ✅ | Falls back to non-MLB copy if no MLB copy is found |
| Manual recovery mode | ❌ | ✅ | Pauses on unknown state; resumes after you fix the screen |
| NP tap toggle (tapDuringNpAnimation) | ❌ | ✅ | Taps screen during NP animation to speed up playback |
| Play-button warning | ❌ | ✅ | Warns when the floating button overlaps the card area |
| Timing improvements (waitBeforeCards, waitBeforeTurn, raid turn delay) | ❌ | ✅ | Fine-grained per-phase wait controls |
| **General** | | | |
| Root screenshot support | ✅ | ✅ | Inherited from upstream |
| Custom templates per server | ✅ | ✅ | Per-server assets with En fallback |
| KR / JP / NA / TW server support | ✅ | ✅ | Inherited from upstream |
| Fine-tune settings (wait multiplier, similarity threshold) | ✅ | ✅ | Inherited from upstream |
