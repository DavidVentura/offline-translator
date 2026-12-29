/*
 * Copyright (C) 2024 David V
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.davidv.translator

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import uniffi.bindings.speechSampleRate

private const val TAG = "SpeechMicrophone"

// Blocks until isListening says no. False when the microphone can't be opened or stops delivering, e.g. taken
// by a call.
fun recordSpeech(
  context: Context,
  isListening: () -> Boolean,
  onStarted: () -> Unit,
  onAudio: (List<Float>) -> Unit,
): Boolean {
  val sampleRate = speechSampleRate().toInt()
  val recorder = openSpeechMicrophone(context, sampleRate) ?: return false
  try {
    recorder.startRecording()
    if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) return false
    onStarted()
    val chunk = FloatArray(sampleRate / 10)
    while (isListening()) {
      val read = recorder.read(chunk, 0, chunk.size, AudioRecord.READ_BLOCKING)
      if (read < 0) return false
      onAudio(chunk.asList().subList(0, read))
    }
    return true
  } finally {
    recorder.release()
  }
}

@SuppressLint("MissingPermission")
private fun openSpeechMicrophone(
  context: Context,
  sampleRate: Int,
): AudioRecord? {
  val minBytes = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
  if (minBytes <= 0) return null
  val builder =
    AudioRecord
      .Builder()
      .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
      .setAudioFormat(
        AudioFormat
          .Builder()
          .setSampleRate(sampleRate)
          .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
          .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
          .build(),
      ).setBufferSizeInBytes(maxOf(minBytes, sampleRate * Float.SIZE_BYTES))
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setContext(context)
  return try {
    builder.build()
  } catch (e: UnsupportedOperationException) {
    Log.w(TAG, "The microphone could not be opened", e)
    null
  }
}
