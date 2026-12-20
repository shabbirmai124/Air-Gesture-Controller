package com.airgesture.controller.actions

import com.airgesture.controller.core.GameEntity
import com.airgesture.controller.core.GameProjectile
import com.airgesture.controller.core.GameUiState
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Built-in 60 FPS Vector Drift arcade engine driven by steer axis, quick pinch (fire/jump),
 * and two-finger upward flick (boost shockwave).
 */
class AirGameController(
    private val random: Random = Random.Default
) {
    var state: GameUiState = GameUiState()
        private set

    private var nextId: Long = 1L
    private var spawnAccumulatorSec: Float = 0f
    private var fireCooldownSec: Float = 0f
    private var boostRemainingSec: Float = 0f
    private var boostRechargeSec: Float = 0f

    fun setSteerAxis(axis: Float) {
        state = state.copy(steerAxis = axis.coerceIn(0f, 1f))
    }

    fun setActionPressed(pressed: Boolean) {
        if (pressed && !state.isActionPressed && state.isGameOver) {
            restart()
            return
        }
        state = state.copy(isActionPressed = pressed)
        if (pressed && fireCooldownSec <= 0f && !state.isGameOver) {
            spawnProjectile()
            fireCooldownSec = 0.22f
        }
    }

    fun triggerBoost() {
        if (state.isGameOver) {
            restart()
            return
        }
        if (state.boostCharge >= 0.4f && boostRemainingSec <= 0f) {
            boostRemainingSec = 1.1f
            boostRechargeSec = 0f
            // Boost shockwave clears nearby hazards for crisp feedback
            val surviving = state.entities.filter { entity ->
                entity.isEnergyOrb || entity.y < 0.35f
            }
            val clearedCount = state.entities.size - surviving.size
            state = state.copy(
                isBoosting = true,
                boostCharge = (state.boostCharge - 0.5f).coerceAtLeast(0f),
                entities = surviving,
                score = state.score + clearedCount * 15
            )
        }
    }

    fun step(dtSeconds: Float) {
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)
        if (state.isGameOver) return

        fireCooldownSec = (fireCooldownSec - dt).coerceAtLeast(0f)

        val currentBoost = if (boostRemainingSec > 0f) {
            boostRemainingSec = (boostRemainingSec - dt).coerceAtLeast(0f)
            boostRemainingSec > 0f
        } else {
            boostRechargeSec += dt
            false
        }

        val nextCharge = if (currentBoost) {
            state.boostCharge
        } else {
            (state.boostCharge + dt * 0.22f).coerceIn(0f, 1f)
        }

        // Smoothly steer toward target palm axis
        val targetX = (0.08f + state.steerAxis * 0.84f).coerceIn(0.08f, 0.92f)
        val lerpSpeed = if (currentBoost) 16f else 11f
        val newPlayerX = (state.playerX + (targetX - state.playerX) * (lerpSpeed * dt).coerceAtMost(1f))
            .coerceIn(0.08f, 0.92f)

        // Rapid fire while pinch held
        if (state.isActionPressed && fireCooldownSec <= 0f) {
            spawnProjectile()
            fireCooldownSec = 0.22f
        }

        spawnAccumulatorSec += dt
        val spawnInterval = if (currentBoost) 0.42f else 0.58f
        val currentEntities = state.entities.toMutableList()
        if (spawnAccumulatorSec >= spawnInterval) {
            spawnAccumulatorSec = 0f
            val isOrb = random.nextFloat() < 0.42f
            currentEntities.add(
                GameEntity(
                    id = nextId++,
                    x = 0.1f + random.nextFloat() * 0.8f,
                    y = -0.05f,
                    speed = (if (isOrb) 0.34f else 0.40f) + random.nextFloat() * 0.18f,
                    radius = if (isOrb) 0.032f else 0.038f,
                    isEnergyOrb = isOrb
                )
            )
        }

        val speedScale = if (currentBoost) 1.45f else 1.0f
        val movedProjectiles = state.projectTiles
            .map { it.copy(y = it.y - 1.1f * dt) }
            .filter { it.y > -0.08f }
            .toMutableList()

        val movedEntities = currentEntities
            .map { it.copy(y = it.y + it.speed * speedScale * dt) }
            .toMutableList()

        var score = state.score
        var lives = state.lives
        var gameOver = false

        // Projectile-to-hazard collisions
        val projIterator = movedProjectiles.iterator()
        while (projIterator.hasNext()) {
            val proj = projIterator.next()
            val hitIndex = movedEntities.indexOfFirst { entity ->
                !entity.isEnergyOrb && hypot(proj.x - entity.x, proj.y - entity.y) < (entity.radius + 0.03f)
            }
            if (hitIndex >= 0) {
                movedEntities.removeAt(hitIndex)
                projIterator.remove()
                score += 25
            }
        }

        // Player collisions
        val entityIterator = movedEntities.iterator()
        while (entityIterator.hasNext()) {
            val entity = entityIterator.next()
            if (entity.y > 1.08f) {
                entityIterator.remove()
                continue
            }
            val dist = hypot(newPlayerX - entity.x, state.playerY - entity.y)
            if (dist < (entity.radius + 0.048f)) {
                entityIterator.remove()
                if (entity.isEnergyOrb) {
                    score += if (currentBoost) 20 else 10
                } else if (currentBoost) {
                    score += 30
                } else {
                    lives -= 1
                    if (lives <= 0) {
                        gameOver = true
                        lives = 0
                    }
                }
            }
        }

        state = state.copy(
            playerX = newPlayerX,
            isBoosting = currentBoost,
            boostCharge = nextCharge,
            score = score,
            highScore = maxOf(state.highScore, score),
            lives = lives,
            isGameOver = gameOver,
            entities = movedEntities,
            projectTiles = movedProjectiles
        )
    }

    private fun spawnProjectile() {
        val updated = state.projectTiles + GameProjectile(
            id = nextId++,
            x = state.playerX,
            y = state.playerY - 0.055f
        )
        state = state.copy(projectTiles = updated)
    }

    fun releaseHeldInputs() {
        if (state.isActionPressed) {
            state = state.copy(isActionPressed = false)
        }
    }

    fun restart() {
        spawnAccumulatorSec = 0f
        fireCooldownSec = 0f
        boostRemainingSec = 0f
        boostRechargeSec = 0f
        state = GameUiState(highScore = state.highScore)
    }
}
