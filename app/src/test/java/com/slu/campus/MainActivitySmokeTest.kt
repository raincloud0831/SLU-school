package com.slu.campus

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Launches the real MainActivity with the default ViewModel factory and walks
 * through the unbound onboarding flow and bottom navigation with real clicks.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivitySmokeTest {

    private val composeRule = createAndroidComposeRule<MainActivity>()

    private val clearPreferencesRule = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs").forEach { name ->
                app.getSharedPreferences(name, 0).edit().clear().commit()
            }
        }
    }

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(clearPreferencesRule).around(composeRule)

    @Test
    fun unboundHomeOpensBindScreenAndBottomTabsWork() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("一个 App，搞定校园日常").assertIsDisplayed()

        composeRule.onNodeWithText("绑定趣智校园").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("登录并同步").assertIsDisplayed()
        composeRule.onNodeWithText("短信验证码").assertIsDisplayed()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("一个 App，搞定校园日常").assertIsDisplayed()

        composeRule.onNodeWithText("课表").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("绑定喜鹊儿，查看真实课表").assertIsDisplayed()

        composeRule.onNodeWithText("生活").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("登录趣智校园").assertIsDisplayed()

        composeRule.onNodeWithText("我的").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("账号与绑定").assertIsDisplayed()
    }
}
