package io.github.fate_grand_automata.prefs.core

class AppendUpgradePrefsCore(maker: PrefMaker) {
    val shouldUnlock1 = maker.bool("append_should_unlock_1", default = false)
    val shouldUnlock2 = maker.bool("append_should_unlock_2", default = false)
    val shouldUnlock3 = maker.bool("append_should_unlock_3", default = false)

    /** JP only */
    val shouldUnlock4 = maker.bool("append_should_unlock_4", default = false)

    /** JP only */
    val shouldUnlock5 = maker.bool("append_should_unlock_5", default = false)

    /** 0 = do not upgrade */
    val upgradeTarget1 = maker.int("append_upgrade_target_1", default = 0)

    val upgradeTarget2 = maker.int("append_upgrade_target_2", default = 0)

    val upgradeTarget3 = maker.int("append_upgrade_target_3", default = 0)

    /** JP only */
    val upgradeTarget4 = maker.int("append_upgrade_target_4", default = 0)

    /** JP only */
    val upgradeTarget5 = maker.int("append_upgrade_target_5", default = 0)
}
