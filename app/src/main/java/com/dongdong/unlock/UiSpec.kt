package com.dongdong.unlock

/**
 * 1.9.0: one place for the surface metrics the settings pages share.
 *
 * Before this the card radius, the button height and the navigation rail width were repeated in
 * `MainActivity` and `SettingsRenderer` with slightly different values (52 dp buttons, 120 dp rail,
 * 300 dp minimum card), which is why the KPA and the phone drifted apart. Values here are dp / sp
 * as named; callers convert with their own density.
 */
internal object UiSpec {
    const val RADIUS_CARD = 18
    const val RADIUS_CONTROL = 12
    const val RADIUS_CHIP = 9
    const val RADIUS_PILL = 999

    /** Transparent ring kept inside every card for the hand-drawn shadow; also added to the padding. */
    const val CARD_SHADOW_INSET = 6

    const val BUTTON_HEIGHT = 44
    const val BUTTON_TEXT_SP = 14f

    const val RAIL_WIDTH = 96
    const val MIN_CARD_WIDTH = 232

    /** One item of the vertical rail / the floating bottom bar. */
    // 1.9.4 follow-up: 54 dp leaves the rail enough room for the 44 dp shortcut on a 640 px
    // window; at 56 dp the shortcut's last 7 px were clipped by the column edge.
    const val RAIL_ITEM_HEIGHT = 54
    const val NAV_HEIGHT = 60

    /**
     * 1.9.0 r2 (ID-109): the settings summary view carries this tag so the page builder can measure
     * how many lines it needs at one column and promote the card to a full row when it would
     * otherwise wrap into a crowded three-column cell.
     */
    const val SUMMARY_TAG = "dd_summary"
}
