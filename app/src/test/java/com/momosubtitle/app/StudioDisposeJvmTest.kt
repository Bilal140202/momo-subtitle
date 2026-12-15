package com.momosubtitle.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.common.Player
import com.momosubtitle.feature.editor.TrackPlayerDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The player listener's lifetime, on the JVM.
 *
 * The teardown crash was a listener writing Compose state into a composition that
 * was being disposed: the editor released the player on dispose, the release fired
 * a playback-state change, and the listener wrote to a composition that was
 * already going away. This composes [TrackPlayerDuration] - the real code the
 * editor uses - hands it a player that reports a state change when it is
 * released, and takes the composition away. Nothing of ours may be listening by
 * then, and the player must actually be released.
 *
 * What it proves is the mechanism, not the crash: on the JVM the write after
 * dispose does not throw, so with the listener deliberately left attached this
 * test still passes. It fails only on the assertion that nothing of ours is
 * listening when the player is released, which is the thing the fix does.
 *
 * What it does not prove, and must never be read as proving: that the studio
 * renders, that a frame reaches the screen, or that video decodes. There is no
 * device here, no decoder and no surface. Those come from the device run, and
 * only from the device run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StudioDisposeJvmTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /**
     * A player that behaves like a real one at the moment that mattered: when it
     * is released it tells the listeners still attached that the playback state
     * changed. A dynamic proxy because Player is a hundred methods wide and five
     * of them are needed here.
     */
    private class ReleasingPlayer {
        private val listeners = mutableListOf<Player.Listener>()
        var released = false
            private set

        /** How many of our listeners were still attached when the player was released. */
        var listenersAtRelease = -1
            private set

        val player: Player = java.lang.reflect.Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "addListener" -> {
                    @Suppress("UNCHECKED_CAST")
                    listeners += (args!![0] as Player.Listener)
                    null
                }
                "removeListener" -> {
                    @Suppress("UNCHECKED_CAST")
                    listeners -= (args!![0] as Player.Listener)
                    null
                }
                "release" -> {
                    released = true
                    listenersAtRelease = listeners.size
                    listeners.toList().forEach { it.onPlaybackStateChanged(Player.STATE_ENDED) }
                    null
                }
                "getDuration" -> 4_000L
                "getCurrentPosition" -> 0L
                "isPlaying" -> false
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args!![0]
                "toString" -> "ReleasingPlayer"
                else -> when (method.returnType) {
                    java.lang.Long.TYPE -> 0L
                    java.lang.Integer.TYPE -> 0
                    java.lang.Boolean.TYPE -> false
                    java.lang.Float.TYPE -> 0f
                    java.lang.Double.TYPE -> 0.0
                    java.lang.Short.TYPE -> 0.toShort()
                    java.lang.Byte.TYPE -> 0.toByte()
                    java.lang.Character.TYPE -> '\u0000'
                    else -> null
                }
            }
        } as Player
    }

    @Test
    fun nothingOfOursIsListeningWhenTheCompositionGoes() {
        val fake = ReleasingPlayer()
        var showing by mutableStateOf(true)

        compose.setContent {
            if (showing) {
                // The editor's own composable: it tracks the duration and owns the
                // listener and the player's release, in that order.
                TrackPlayerDuration(fake.player)
            }
        }
        compose.waitForIdle()

        // Take the screen away. If the listener is still attached, the release
        // fires it and it writes state into a composition that is being disposed.
        compose.runOnIdle { showing = false }
        compose.waitForIdle()

        assertTrue("the screen must release the player it was given", fake.released)
        // The crash itself cannot be reproduced on the JVM: the write after dispose
        // does not throw here (measured - with the listener left attached this test
        // still passed). What can be checked is the mechanism the fix puts in place:
        // by the time the player is released, nothing of ours is listening.
        assertEquals(
            "no listener of ours may be attached when the player is released",
            0,
            fake.listenersAtRelease
        )
    }
}
