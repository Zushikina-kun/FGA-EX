# FGA-EX Full Synergy Audit Brief

## Purpose
After all in-flight work lands (chain modes + NP overcharge ordering), audit every
feature FGA-EX added on top of upstream FGA for:
1. Conflicts / contradictions between EX features and each other
2. Conflicts between EX features and existing upstream FGA features
3. Features that exist but are not wired / surfaced / utilised
4. Logical gaps where two features SHOULD interact but don't

## Scope — EX features to audit

### Battle automation additions
- G1: 3-NP card-read skip (allSlotsCoveredByNps)
- AI card picker (AiCardPicker + ICardPicker)
- AI Auto Mode (IAiTurnPlanner + AiTurnPlanner)
- AI skill fallback / advisor (IAiSkillAdvisor + AiSkillAdvisor)
- Skill cooldown tracker (SkillCooldownTracker)
- Servant NP-type context in AI prompts
- Servant name fields (servantNameA/B/C)
- BraveChainPriority / MightyChainPriority / QuickFirst (new BraveChainEnum values)
- DPS NP Last / overcharge ordering (dpsNpLast pref)
- Battle intro tap-skip (skipBattleIntro)
- Start-at-wave/turn per config (startWave/startTurn)
- Skip card reads on 3-NP turns

### Support selection additions
- MLB CE fallback (mlbFallback)
- NP level preference (preferMinNpLevel)

### Run management additions
- Stop on bond level up (stopOnBondLevelUp)
- Auto-send friend request (autoSendFriendRequest)
- Manual recovery prompt (manualRecoveryOnScriptFailure)
- Play button placement warning
- NP tap toggle for BetterFGO (tapDuringNpAnimation)
- Battle history JSONL + per-turn recording (skillsUsed, npsFired, cardsChosen)
- Option C passive learning (ConfigLearningService → AI prompt injection)

### Infrastructure
- Multi-provider LLM client (LlmClient — 15 providers, auto-fallback)
- LLM key seeding from BuildConfig
- Option B calibration stubs (CalibrationService, NpGaugeReader)
- Downloadable support image packs
- GitHub Gist config backup/restore

## Key interaction questions to answer

1. **AI card picker + BraveChainPriority/MightyChainPriority/QuickFirst**: When AI card picker is ON, it bypasses ApplyBraveChains entirely (early return in pickCards). So BraveChainPriority/MightyChain/QuickFirst settings are silently ignored when AI card picker is active. Is this documented? Should there be a warning in UI? Or should AI card picker incorporate these strategies into its prompt?

2. **AI Auto Mode + existing AutoSkill command string**: When AI Auto Mode is ON, it replaces autoSkill.execute(). But the user may have a valid command string configured. Is there a clear UI indication that AI Auto Mode overrides the script? What happens to cardsBeforeNP if AI Auto Mode returns a command with NP tokens — does NPUsage get populated correctly?

3. **DPS NP Last + AI card picker**: DPS NP Last reorders NP taps in clickCommandCards. AI card picker only selects face cards, not NPs. So these two are independent and compatible. Confirm this doesn't cause any interaction.

4. **G1 3-NP skip + allSlotsCoveredByNps vs dpsNpLast**: When G1 fires (3 NPs queued), clickCommandCards returns early after tapping NPs. The dpsNpLast reordering happens inside this early return path. Confirm it applies correctly even in the G1 path.

5. **SkillCooldownTracker + AI Auto Mode**: The tracker records skills used by autoSkill.executeCommand(). When AI Auto Mode fires via planTurn() → executeCommand(), are those skills recorded in the tracker? Are they also used to build the availableSkills list passed to planTurn() on the next turn?

6. **Start-at-wave/turn + SkillCooldownTracker**: If the user sets startWave=2, the battle starts on wave 2 turn 1. The cooldown tracker starts at turn 0. Skills used on "wave 1" (which never happened) are not in the tracker. So the AI thinks all skills are available on wave 2 even if they would have been on cooldown. Document this known gap.

7. **Option C passive learning + AI Auto Mode**: ConfigLearningService injects a learning summary into AI prompts. Does it inject into AiTurnPlanner (Auto Mode) as well, or only AiCardPicker and AiSkillAdvisor?

8. **NP level preference (preferMinNpLevel) + support selection + MLB fallback**: Both are support selection filters. Can they conflict? e.g. MLB fallback retries without MLB filter — does it also respect preferMinNpLevel during the fallback retry?

9. **Servant name fields + AI context**: servantNameA/B/C fields enrich the npTypes map. But if the user leaves them blank AND servant NP types are populated, does the AI get useful context? Confirm the enrichNpDescription fallback gives meaningful output even with empty names.

10. **Battle history skillsUsed + AI Auto Mode**: skillsUsedThisTurn() reads from SkillCooldownTracker. When AI Auto Mode fires skills, are they tracked? So skillsUsed in TurnRecord would reflect AI-chosen skills, not user-scripted ones? Confirm this is correct behavior for learning.

11. **skipBattleIntro + isContinuing (repeatQuest)**: The battle intro skip taps during the initial quest start. On repeat runs (isContinuing=true), the intro is shorter/absent. Does the tap-loop cause issues on repeat runs where there's no intro to skip?

12. **ManualRecoveryNeeded + AI skill fallback**: If useAiSkillFallback is true, the advisor runs BEFORE ManualRecoveryNeeded. If the advisor succeeds, ManualRecoveryNeeded never fires. If advisor returns null, ManualRecoveryNeeded fires (if that pref is also on). Is this priority order correct and documented?

13. **QuickFirst + rearrange option**: The existing "Rearrange Cards" option moves the 2nd-highest priority card to last position for amplified effect. QuickFirst forces Quick to position 0. Do these interact correctly? What happens when both are on?

14. **BraveChainPriority + useChainPriority**: useChainPriority routes through AttackPriorityHandler, NOT ApplyBraveChains. So BraveChainPriority (which lives in ApplyBraveChains) is bypassed when useChainPriority is on. Is this the intended behavior? Should BraveChainPriority work alongside chain priority?

## Expected output
- Full findings report at c:\xampp\htdocs\FGA-EX\.agents\tasks\synergy-audit-report.md
- Rate each finding: CONFLICT (breaks something), GAP (feature not used/wired), OVERLAP (redundant), COMPATIBLE (confirmed fine)
- Prioritized fix list at the end
- After report is written, implement all CONFLICT and GAP fixes in one commit
