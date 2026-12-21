# Voice provider configuration

On first server start ForeverLive creates `config/foreverlive/providers.json`. The committed `providers.example.json` is a template; the live file is generated locally and is not committed.

Set secrets as environment variables on the Minecraft server process:
- `FOREVERLIVE_LLM_KEY_1` and `FOREVERLIVE_LLM_KEY_2`: optional LLM provider keys.
- `FOREVERLIVE_STT_KEY`: optional STT provider key for hosted endpoints.
- `FOREVERLIVE_TTS_KEY`: optional TTS provider key for hosted endpoints.

Example server profile:

```json
{
  "enabled": true,
  "llm": {
    "provider": "grok",
    "endpoint": "https://api.x.ai/v1/chat/completions",
    "model": "grok-4-fast",
    "apiKeyEnvs": ["FOREVERLIVE_LLM_KEY_1"],
    "timeoutSeconds": 12,
    "maxOutputTokens": 220
  },
  "stt": {
    "provider": "openai-compatible",
    "endpoint": "https://api.openai.com/v1/audio/transcriptions",
    "model": "whisper-1",
    "apiKeyEnv": "FOREVERLIVE_STT_KEY",
    "timeoutSeconds": 20
  },
  "tts": {
    "provider": "openai-compatible",
    "endpoint": "https://api.openai.com/v1/audio/speech",
    "model": "tts-1",
    "voice": "alloy",
    "apiKeyEnv": "FOREVERLIVE_TTS_KEY",
    "timeoutSeconds": 25
  }
}
```

## Streaming behavior

- LLM adapter sends `stream: true` to an OpenAI-compatible Chat Completions endpoint and consumes Server-Sent Events (`data: {...}`, `[DONE]`).
- The model still emits the structured JSON contract. The adapter incrementally extracts the `speech` JSON string, respecting JSON escapes, and emits complete sentence chunks as soon as punctuation or a newline closes them. The final JSON is parsed once to validate the operation proposals.
- Each complete sentence is sent to the configured TTS adapter while later LLM tokens are still arriving.
- The initial TTS adapter calls an OpenAI-compatible `/v1/audio/speech` endpoint requesting WAV. Each sentence is one synthesis request.
- Audio packets carry NPC entity ID, conversation ID, monotonically increasing sequence, the exact sentence text and a terminal marker. The client buffers/reorders by sequence, displays each sentence when its matching audio chunk begins, and plays WAV chunks sequentially on a dedicated audio thread.
- Failed TTS chunks send an empty sequence marker so playback cannot deadlock waiting for a missing sequence.
- This is sentence-level pipelining, not token-level speech synthesis. First audio still depends on STT completion, LLM time to first complete sentence and TTS synthesis latency.

## Provider support and limits

The LLM adapter requires OpenAI-compatible SSE delta events with `choices[0].delta.content`; it also requests JSON-object mode. A provider must support both streaming and JSON output for this path. Some OpenAI-compatible servers vary in their support; test the exact model/server combination.

STT accepts multipart WAV upload to an OpenAI-compatible `/v1/audio/transcriptions` endpoint and JSON `text`. TTS accepts an OpenAI-compatible `/v1/audio/speech` endpoint and expects WAV bytes. Credentials are resolved only by the server. Empty keys can be used for local compatible endpoints. Do not put keys in shared client config or commit them.

The current TTS chunk is limited to 500 input characters and 256 KiB WAV output. A failed/oversized chunk is skipped while later sequence numbers continue. Client playback uses the Java Sound audio device available to the client runtime.

## Push-to-talk

Client push-to-talk uses the V key while looking at an NPC. Audio is captured locally as mono 16 kHz, 16-bit PCM WAV; releasing V uploads the transient clip to the game server. The server validates WAV format, 8-second duration and 256 KiB packet limit before forwarding it to STT. Credentials stay on the server. A per-player voice cooldown is applied.

## Privacy and operational notes

Raw microphone audio and generated TTS audio are transient and are not persisted by the mod. Provider-side retention is governed by the configured provider's own policy. Key rotation is for resilience across legitimately provisioned credentials, not quota evasion. The <1 second first-audio goal is not guaranteed and has not yet been benchmarked.
