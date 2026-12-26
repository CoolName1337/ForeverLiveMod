# Screenless NPC dialogue

The player-facing dialogue flow is intentionally screenless.

## Text interaction

1. Start the client and server with this branch.
2. Set `config/foreverlive/providers.json` to `"enabled": true`.
3. Configure the Gemini key, model and endpoint as in the provider example.
4. Look directly at a loaded NPC within 8 blocks.
5. Enter `/fltalk Hello, how are you?` in chat.

The player's message and NPC response appear in normal chat; the NPC response is also rendered temporarily above its head.

## Voice interaction

1. Install Python and run `py -m pip install edge-tts` (or `python3 -m pip install edge-tts`).
2. Install FFmpeg and make sure the `ffmpeg` command is available on PATH.
3. Set `enabled=true`, configure `llm` and `stt` to Gemini, and set `tts.provider=edge`.
4. Look at a loaded NPC within 8 blocks.
5. Hold **V** to record, then release **V** to upload and transcribe.

The server sends the captured WAV to Gemini for transcription, routes the transcript through the same NPC dialogue pipeline as `/fltalk`, and uses Edge TTS for NPC audio. Default Russian voice is `ru-RU-DmitryNeural`; `ru-RU-SvetlanaNeural` is another option. If Python, edge-tts, FFmpeg or the upstream service is unavailable, the NPC text still appears but audio synthesis fails for that chunk.

## Provider configuration

The same Google AI Studio key can be supplied as top-level `googleApiKey`, or separately under `llm.apiKey` and `stt.apiKey`. Keep the key only in the local config. Do not commit or share the populated file.

Edge TTS is an unofficial Microsoft Edge Read Aloud client. It is free to use without a key, but it is not an official supported API and can change or become unavailable. The JAR does not bundle Python, edge-tts or FFmpeg.

## Current limitations

- STT is final-transcript only; partial hypotheses are not supported.
- LLM output streams over SSE and complete sentences are pipelined into TTS.
- Only `WALK_TO` currently executes; other operation types remain proposals.
- Manual in-game testing is required for microphone capture, target audio device, actual Google quota/model access and Edge network availability.
