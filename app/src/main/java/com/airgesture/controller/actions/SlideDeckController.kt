package com.airgesture.controller.actions

import com.airgesture.controller.core.SlidesUiState

/**
 * Manages the built-in interactive slide deck and smoothed laser pointer coordinates.
 */
class SlideDeckController {
    var state: SlidesUiState = SlidesUiState()
        private set

    fun nextSlide() {
        val next = (state.currentSlide + 1).coerceAtMost(state.totalSlides - 1)
        state = state.copy(currentSlide = next)
    }

    fun previousSlide() {
        val prev = (state.currentSlide - 1).coerceAtLeast(0)
        state = state.copy(currentSlide = prev)
    }

    fun updateLaser(x: Float, y: Float, visible: Boolean) {
        state = state.copy(
            laserX = x.coerceIn(0f, 1f),
            laserY = y.coerceIn(0f, 1f),
            laserVisible = visible
        )
    }

    fun hideLaser() {
        if (state.laserVisible) {
            state = state.copy(laserVisible = false)
        }
    }

    fun reset() {
        state = SlidesUiState()
    }
}
