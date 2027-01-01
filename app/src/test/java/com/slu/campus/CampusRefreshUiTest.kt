package com.slu.campus

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.slu.campus.ui.components.CampusRefreshBox
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class CampusRefreshUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun shortListRefreshesOnlyOnceWhileFingerIsStillDown() {
        var calls = 0
        compose.setContent {
            CampusRefreshBox(false, { calls++ }, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                    item { Text("一条数据") }
                }
            }
        }
        val list = compose.onNodeWithTag("list")
        list.performTouchInput {
            down(Offset(160f, 100f))
            moveBy(Offset(0f, 180f))
            up()
        }
        compose.runOnIdle { assertEquals(0, calls) }
        list.performTouchInput {
            down(Offset(160f, 100f))
            moveBy(Offset(0f, 180f))
        }
        compose.runOnIdle { assertEquals(0, calls) }
        list.performTouchInput { moveBy(Offset(0f, 260f)) }
        compose.runOnIdle { assertEquals(1, calls) }
        list.performTouchInput {
            moveBy(Offset(0f, -220f))
            moveBy(Offset(0f, 260f))
            up()
        }
        compose.runOnIdle { assertEquals(1, calls) }
    }
}
