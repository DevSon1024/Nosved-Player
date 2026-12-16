package com.devson.nvplayer.player.model

enum class StereoMode(
    val displayName: String,
    val subtitle: String
) {
    STEREO("Stereo", "Standard left and right channel output"),
    MONO("Mono", "Mix left and right channels into mono"),
    REVERSE_STEREO("Reverse stereo", "Swap left and right audio channels"),
    AUTO_REVERSE_STEREO("Auto reverse stereo", "Swap channels automatically when video is flipped")
}
