/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.motocortex.ui.theme.backdrop.effects

import androidx.compose.ui.graphics.RenderEffect
import com.motocortex.ui.theme.backdrop.BackdropEffectScope
import com.motocortex.ui.theme.backdrop.RuntimeShader
import com.motocortex.ui.theme.backdrop.internal.RuntimeShaderEffect
import com.motocortex.ui.theme.backdrop.internal.chain
import com.motocortex.ui.theme.backdrop.isRenderEffectSupported
import com.motocortex.ui.theme.backdrop.isRuntimeShaderSupported
import org.intellij.lang.annotations.Language

fun BackdropEffectScope.effect(effect: RenderEffect) {
    if (!isRenderEffectSupported()) return

    renderEffect = renderEffect.chain(effect)
}

fun BackdropEffectScope.runtimeShaderEffect(
    key: String,
    @Language("AGSL") shaderString: String,
    uniformShaderName: String,
    block: RuntimeShader.() -> Unit
) {
    if (!isRuntimeShaderSupported()) return

    val effect =
        RuntimeShaderEffect(
            runtimeShader = obtainRuntimeShader(key, shaderString).apply(block),
            uniformShaderName = uniformShaderName
        )
    renderEffect = renderEffect.chain(effect)
}
