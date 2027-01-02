package io.github.seijikohara.femto.testfixtures

import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource

@androidx.annotation.OptIn(UnstableApi::class)
internal fun httpPlaybackError(status: Int): PlaybackException =
    PlaybackException(
        null,
        HttpDataSource.InvalidResponseCodeException(
            status,
            null,
            null,
            emptyMap(),
            DataSpec.Builder().setUri("http://192.168.1.1/track").build(),
            byteArrayOf(),
        ),
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    )
