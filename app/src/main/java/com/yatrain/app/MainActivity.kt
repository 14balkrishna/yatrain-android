package com.yatrain.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yatrain.app.i18n.LanguageViewModel
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.i18n.MlKitTranslator
import com.yatrain.app.i18n.stringsForCode
import com.yatrain.app.navigation.YatrainNavGraph
import com.yatrain.app.ui.components.TranslatingOverlay
import com.yatrain.app.ui.theme.YatrainTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val langVm: LanguageViewModel = viewModel()
            val langCode       by langVm.languageCode.collectAsStateWithLifecycle()
            // Observe overlay state from singleton so it works regardless of which
            // ViewModel instance calls setLanguage (NavBackStackEntry vs Activity scope)
            val isTranslating  by MlKitTranslator.isTranslating.collectAsStateWithLifecycle()
            val targetLangCode by MlKitTranslator.targetLangCode.collectAsStateWithLifecycle()

            CompositionLocalProvider(LocalStrings provides stringsForCode(langCode)) {
                YatrainTheme {
                    Box(Modifier.fillMaxSize()) {
                        YatrainNavGraph()
                        AnimatedVisibility(
                            visible = isTranslating,
                            enter   = fadeIn(tween(250)),
                            exit    = fadeOut(tween(500))
                        ) {
                            TranslatingOverlay(targetLangCode = targetLangCode)
                        }
                    }
                }
            }
        }
    }
}
