package com.devson.nvplayer.ui.screen

/**
 * Dedicated entry point for external ACTION_VIEW / ACTION_SEND video launches.
 * Runs in an isolated task (taskAffinity="com.devson.nvplayer.external", excludeFromRecents=true)
 * so external playback never opens or returns to MainActivity, while in-app playback via
 * PlayerActivity stays inside the single main app task.
 */
class ExternalPlayerActivity : PlayerActivity()
