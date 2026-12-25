package dev.ilamparithi.aournalpp.ui.animation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Standardized wrapper around [AnimatedContent] respecting [LocalMotionPreferences].
 * Defaults to M3's clean sequential **Top level** fade ([M3Transitions.topLevel]).
 * When reduce motion is enabled, replaces transitions with [M3Transitions.reducedFade].
 */
@Composable
fun <S> AppAnimatedContent(
    targetState: S,
    modifier: Modifier = Modifier,
    transitionSpec: AnimatedContentTransitionScope<S>.() -> ContentTransform = M3Transitions.topLevel(),
    contentAlignment: Alignment = Alignment.TopStart,
    label: String = "AppAnimatedContent",
    contentKey: ((targetState: S) -> Any?) = { it },
    content: @Composable AnimatedContentScope.(targetState: S) -> Unit
) {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            if (reduceMotion) {
                M3Transitions.reducedFade<S>()(this)
            } else {
                transitionSpec(this)
            }
        },
        contentAlignment = contentAlignment,
        label = label,
        contentKey = contentKey,
        content = content
    )
}
