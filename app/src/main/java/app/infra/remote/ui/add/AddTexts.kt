package app.infra.remote.ui.add

import androidx.annotation.StringRes
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.remote.R

/**
 * Test-step copy choices for code sets that lack a Power key (strings in strings.xml, added by the lead
 * for the fallback keys).
 */
internal object AddTexts {

    /** A question string and whether it takes the inline device name as its only argument. */
    class Question(@StringRes val id: Int, val takesDevice: Boolean)

    /** The question after pressing the test key [testKey] (copy deck power questions for Power). */
    fun questionFor(category: DeviceCategory, testKey: String): Question = when {
        category == DeviceCategory.AC -> when (testKey) {
            Keys.POWER_OFF -> Question(R.string.test_q_ac_off, false)
            Keys.POWER, Keys.POWER_ON, Keys.AC_COOL, Keys.AC_AUTO, Keys.AC_HEAT, Keys.AC_DRY, Keys.AC_FAN ->
                Question(R.string.test_q_power_ac, false)
            else -> Question(R.string.test_q_ac_other, false)
        }
        testKey == Keys.POWER -> Question(R.string.test_q_power_tv, true)
        testKey == Keys.POWER_ON -> Question(R.string.test_q_power_on, true)
        testKey == Keys.POWER_OFF -> Question(R.string.test_q_power_off, true)
        testKey == Keys.VOL_UP -> Question(R.string.test_q_vol_up, false)
        testKey == Keys.MUTE -> Question(R.string.test_q_mute, false)
        testKey == Keys.CH_UP -> Question(R.string.test_q_channel, false)
        else -> Question(R.string.test_q_other, true)
    }

    /** "Remote i of n", with "· most likely first" for long runs (more than 12, DESIGN 6.12). */
    const val LONG_RUN = 12

    /** "No" answers after which the long-run hint shows. */
    const val LONG_HINT_AFTER = 10

}
