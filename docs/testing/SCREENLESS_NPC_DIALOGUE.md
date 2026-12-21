# Screenless NPC dialogue

The player-facing dialogue flow is intentionally screenless. No NPC dialogue screen is opened.

## Text interaction

1. Start the client and server with this branch.
2. Set `config/foreverlive/providers.json` to `"enabled": true`.
3. Configure the LLM endpoint/model and the environment variables named by `llm.apiKeyEnvs`.
4. Look directly at a loaded NPC within 8 blocks.
5. Enter `/fltalk Hello, how are you?` in chat.

The player's message and NPC response are shown in normal Minecraft chat. The NPC's response is also rendered temporarily above its head.

## Voice interaction (push-to-talk)

1. Configure the `stt` profile in `config/foreverlive/providers.json` with an OpenAI-compatible `/v1/audio/transcriptions` endpoint and model.
2. For hosted STT, set the environment variable named by `stt.apiKeyEnv` on the **server** process (for the example profile: `FOREVERLIVE_STT_KEY`).
3. Look at a loaded NPC within 8 blocks.
4. Hold **V** to record, then release **V** to upload and transcribe.

The client captures mono 16 kHz / 16-bit PCM WAV. Clips are limited to 8 seconds and 256 KiB. The server validates the WAV before sending it to STT; the recognized transcript is shown in chat and passed to the same NPC dialogue pipeline as `/fltalk`. No dialogue screen is opened. If the microphone is unavailable, the client displays an error. If STT is not configured or fails, no NPC response is fabricated.

## Executable operation currently supported

The LLM may propose `WALK_TO` with a concrete `x,y,z` target. The server validates the destination against a 32-block radius, world bounds and world border before starting native navigation. Other operation kinds remain proposals only.

## Current limitations

- STT is a non-streaming final-transcript adapter; partial hypotheses are not supported.
- LLM output streams over SSE and complete sentences are pipelined into TTS; client WAV chunks are queued and played in sequence.
- Starting a new text or voice utterance interrupts current local playback and invalidates stale server-side results. Provider requests already in flight are not guaranteed to be physically cancelled.
- Partial/streaming STT and durable transcript-based dialogue history are not implemented.
- Dialogue memory is not yet a persistent transcript history; retrieval reads the NPC's existing domain memory.
- Only the player who sent the message receives the chat reply; NPC speech is rendered above its head.
