package io.github.magisk317.mipush.feature.main

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.magisk317.mipush.feature.main.subpage.EventList
import io.github.magisk317.mipush.feature.ui.theme.Theme
import io.github.magisk317.uikit.surface.navigation.StandalonePage
import io.github.magisk317.uikit.surface.AppSurface
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.SystemBarsScrim
import io.github.magisk317.uikit.theme.appColor
import io.github.magisk317.uikit.theme.applyEdgeToEdge

open class RecentEventListPage : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        applyEdgeToEdge(this)
        val packageName = intent?.dataString
        if (packageName.isNullOrBlank()) {
            finish()
            return
        }
        setContent {
            Theme {
                StandalonePage {
                    RecentEventPage(packageName, onBack = ::finish)
                }
            }
        }
    }
}

@Composable
internal fun RecentEventPage(packageName: String, onBack: () -> Unit) {
    AppSurface(
        modifier = Modifier.fillMaxSize(),
        color = appColor(AppColorRole.Background),
    ) {
        Box(Modifier.fillMaxSize()) {
            EventList(
                packageName = packageName,
                onBack = onBack,
            )
            SystemBarsScrim(navBarAlpha = 0f)
        }
    }
}
