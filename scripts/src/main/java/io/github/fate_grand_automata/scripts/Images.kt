package io.github.fate_grand_automata.scripts

enum class Images(val path: String) {
    BattleScreen("battle.png"),
    ServantExist("servant_exist.png"),
    TargetDanger("target_danger.png"),
    TargetServant("target_servant.png"),
    Buster("buster.png"),
    Arts("art.png"),
    Quick("quick.png"),
    NpBuster("np_buster.png"),
    NpArts("np_art.png"),
    NpQuick("np_quick.png"),
    Weak("weak.png"),
    Resist("resist.png"),
    Friend("friend.png"),
    Guest("guest.png"),
    Follow("follow.png"),
    LimitBroken("limitbroken.png"),
    SupportScreen("support_screen.png"),
    SupportConfirmSetupButton("support_region_tool.png"),
    StorySkip("storyskip.png"),
    Menu("menu.png"),
    Stamina("stamina.png"),
    Result("result.png"),
    Bond("bond.png"),
    Bond10Reward("bond10.png"),
    CEDetails("ce_details.png"),
    Repeat("repeat.png"),
    QuestReward("questreward.png"),
    Retry("retry.png"),
    Withdraw("withdraw.png"),
    LotteryBoxFinished("lottery.png"),
    LotteryTransition("lottery_transition.png"),
    PresentBoxFull("StopGifts.png"),
    MasterExp("master_exp.png"),
    MasterLevelUp("master_lvl_up.png"),
    MatRewards("mat_rewards.png"),
    InventoryFull("inven_full.png"),
    FPSummonContinue("fp_continue.png"),
    SkillTen("skill_ten.png"),
    Stun("stun.png"),
    StunBuster("stun_buster.png"),
    StunArts("stun_arts.png"),
    StunQuick("stun_quick.png"),
    Immobilized("immobilized.png"),
    SelectedParty("selected_party.png"),
    SilverXP("SilverXP.png"),
    GoldXP("GoldXP.png"),
    Gold5StarXP("Gold5StarXP.png"),
    GiftBoxCheck("gift_box_check.png"),
    GiftBoxScrollEnd("gift_box_scroll_end.png"),
    DropCE("drop_ce.png"),
    DropCEStars("drop_ce_star.png"),
    FriendSummon("friend_summon.png"),
    DropScrollbar("drop_scrollbar.png"),
    SupportExtra("support_extra.png"),
    SupportNotFound("support_not_found.png"),
    Support("support.png"),
    SupportScrollBarTop("support_scrollbar_top.png"),
    SupportScrollBarMoved("support_scrollbar_moved.png"),
    SupportScrollBarBottom("support_scrollbar_bottom.png"),
    SupportRefresh("support_refresh.png"),
    ServantCheckSupport("servant_check_support.png"),
    BattleMenu("battle_menu.png"),
    EmptyEnhance("empty_enhance.png"),
    CEGloomLv1("gloom_0.png"),
    CEStarvationLv1("starvation_0.png"),
    CEAwakeningLv1("awakening_0.png"),
    CEBarrierLv1("barrier_0.png"),
    CECombatLv1("combat_0.png"),
    CEDeceptionLv1("deception_0.png"),
    CELinkageLv1("linkage_0.png"),
    CEMercyLv1("mercy_0.png"),
    CEProsperityLv1("prosperity_0.png"),
    CESynchronizationLv1("synchronization_0.png"),
    SkillUse("skill_use.png"),
    RankUp("rank_up.png"),
    Close("close.png"),
    SkillInsufficientQP("skill_insufficient_qp.png"),
    SkillInsufficientMaterials("skill_insufficient_mats.png"),
    SkillMenuBanner("skill_menu_banner.png"),
    SkillFormChange("skill_form_change.png"),
    ServantAutoSelect("servant_auto_select.png"),
    ServantAutoSelectOff("servant_auto_select_off.png"),
    ServantMaxLevel("servant_max_level.png"),
    ServantGrailRedirectFromMenu("servant_palingenesis_redirect_from_menu.png"),
    ServantAscensionRedirectFromMenu("servant_ascension_redirect_from_menu.png"),
    ServantGrailBanner("servant_palingenesis_banner.png"),
    ServantAscensionBanner("servant_ascension_banner.png"),
    ServantAscensionReturnToLevel("servant_ascension_return_to_level.png"),
    Ok("ok.png"),

    /**
     * 2nd OK button for FGO KR
     */
    OkKR("ok-kr.png"),
    Execute("execute.png"),
    SupportBlankCE("support_blank_ce.png"),
    StartQuest("start_quest.png"),
    StateON("state_on.png"),
    GrandCeLabel("grand_ce_label.png"),
    BondCeEffectDefault("bond_ce_effect_default.png"),
    BondCeEffectNP("bond_ce_effect_np.png"),
    CommandSpell("command_spell.png"),
    Cancel("cancel.png"),

    // TODO: replace filename with a real 720p capture of the Teapot AP-restore dialog.
    //       Capture on a device at native resolution, downscale to 720p game-area height,
    //       crop to a distinctive non-text region (button face or icon), place in app/src/main/assets/En/.
    Teapot("teapot_dialog.png"),

    // TODO: replace filename with a real 720p capture of the Storm Pod AP-restore dialog.
    //       Same capture and placement instructions as Teapot above.
    StormPod("storm_pod_dialog.png"),

    // TODO: Capture append_menu_banner.png from a device screenshot at 720p game-area height,
    //       place in app/src/main/assets/{En,Jp,Cn,Tw,Kr}/ per docs/agents/servers-and-assets.md.
    AppendMenuBanner("append_menu_banner.png"),

    // TODO: Capture append_unlock_button.png (the coin unlock button on the Append Enhancement screen).
    AppendUnlockButton("append_unlock_button.png"),

    // TODO: Capture append_insufficient_coins.png (Servant Coins insufficient warning on append screen).
    AppendInsufficientCoins("append_insufficient_coins.png"),

    // TODO: Capture append_insufficient_qp.png (QP insufficient warning on append screen).
    AppendInsufficientQP("append_insufficient_qp.png"),

    // TODO: Capture append_insufficient_mats.png (materials insufficient warning on append screen).
    AppendInsufficientMaterials("append_insufficient_mats.png"),

    // TODO: Capture append_locked.png (a locked append skill slot icon) for unlock-state detection.
    AppendLocked("append_locked.png"),

    // TODO: Capture append_unlocked.png (an unlocked but not leveled append skill slot) for unlock-state detection.
    AppendUnlocked("append_unlocked.png"),

    // TODO: Capture grail_insufficient_grails.png ("not enough Holy Grails" error dialog).
    GrailInsufficientGrails("grail_insufficient_grails.png"),

    // TODO: Capture grail_insufficient_coins.png ("not enough Servant Coins" error dialog on grail screen).
    GrailInsufficientCoins("grail_insufficient_coins.png"),

    // TODO: Capture raid_hp_bar.png (the shared raid boss HP bar visible at the top of the battle screen).
    //       Wider than a normal enemy HP bar; event-specific frame. Capture at 720p from each server.
    RaidHpBar("raid_hp_bar.png"),

    // TODO: Capture raid_banner.png (optional event banner above the shared HP bar in some raids).
    //       Not all raids have this; RaidHpBar is the primary detector.
    RaidBanner("raid_banner.png"),

    // TODO: Capture raid_end_reward.png (a distinctive element of the end-of-raid community reward screen).
    //       Capture a close button or unique icon, not text.
    RaidEndReward("raid_end_reward.png"),

    // Enemy class icons — small icons above each enemy portrait on the battle screen.
    // TODO: add real 720p PNG captured from device for each class icon.
    //       Capture on a device at native resolution, downscale to 720p game-area height,
    //       crop to the class icon region, place in app/src/main/assets/En/.
    EnemyClassSaber("enemy_class_saber.png"),
    EnemyClassArcher("enemy_class_archer.png"),
    EnemyClassLancer("enemy_class_lancer.png"),
    EnemyClassRider("enemy_class_rider.png"),
    EnemyClassCaster("enemy_class_caster.png"),
    EnemyClassAssassin("enemy_class_assassin.png"),
    EnemyClassBerserker("enemy_class_berserker.png"),
    EnemyClassRuler("enemy_class_ruler.png"),
    EnemyClassAvenger("enemy_class_avenger.png"),
    EnemyClassMoonCancer("enemy_class_moon_cancer.png"),
    EnemyClassAlterEgo("enemy_class_alter_ego.png"),
    EnemyClassForeigner("enemy_class_foreigner.png"),
    EnemyClassPretender("enemy_class_pretender.png"),
    EnemyClassBeast("enemy_class_beast.png"),
}
