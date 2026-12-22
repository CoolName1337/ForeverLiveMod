# Voice provider configuration

On first server start ForeverLive creates `config/foreverlive/providers.json`. The committed `providers.example.json` is the template. The live file is local and gitignored.

## Named profiles and ordered failover

The configuration separates provider definitions from the runtime pipeline:

- `providers.llm`, `providers.stt`, and `providers.tts` contain named profiles.
- `pipeline.llm`, `pipeline.stt`, and `pipeline.tts` are ordered arrays of profile IDs.
- Each stage tries profiles in order and advances only after a provider error, timeout, rejected request or invalid/empty result. It does not broadcast one request to every provider.
- LLM failover only advances before any sentence has been emitted. If a stream breaks after partial speech, it is not replayed through another model (avoids duplicate NPC speech).
- Each profile owns its model, endpoint, timeout, voice and credentials. The same provider can be used in multiple stages with independent settings.

Example:

```json
{
  "enabled": true,
  "credentials": {
    "google": "FOREVERLIVE_GOOGLE_API_KEY",
    "openai": "OPENAI_API_KEY",
    "elevenlabs": "ELEVENLABS_API_KEY"
  },
  "providers": {
    "llm": {
      "gemini": {
        "type": "openai-compatible",
        "endpoint": "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        "model": "gemini-3.5-flash-lite",
        "apiKeyRef": "google"
      },
      "openai": {
        "type": "openai-compatible",
        "endpoint": "https://api.openai.com/v1/chat/completions",
        "model": "gpt-5.6-luna",
        "apiKeyRef": "openai"
      },
      "local": {
        "type": "local",
        "endpoint": "http://127.0.0.1:11434/v1/chat/completions",
        "model": "qwen2.5:7b"
      }
    },
    "stt": {
      "whisper": {
        "type": "whisper",
        "endpoint": "https://api.openai.com/v1/audio/transcriptions",
        "model": "gpt-transcribe",
        "apiKeyRef": "openai"
      },
      "gemini": {
        "type": "gemini",
        "model": "gemini-3.5-flash-lite",
        "apiKeyRef": "google"
      }
    },
    "tts": {
      "edge": {
        "type": "edge",
        "voice": "ru-RU-DmitryNeural",
        "pythonExecutable": "python",
        "ffmpegExecutable": "ffmpeg"
      },
      "elevenlabs": {
        "type": "elevenlabs",
        "voice": "YOUR_ELEVENLABS_VOICE_ID",
        "model": "eleven_flash_v2_5",
        "apiKeyRef": "elevenlabs"
      },
      "gemini": {
        "type": "gemini",
        "model": "gemini-3.8-flash-tts",
        "voice": "Kore",
        "apiKeyRef": "google"
      }
    }
  },
  "pipeline": {
    "llm": ["gemini", "openai", "local"],
    "stt": ["whisper", "gemini"],
    "tts": ["edge", "elevenlabs", "gemini"]
  }
}
```

## Credentials

The `credentials` map contains environment-variable names, not secret values. For example, `"google": "FOREVERLIVE_GOOGLE_API_KEY"` means the server reads that environment variable and profiles can reference it through `apiKeyRef`. A profile can alternatively use `apiKey`, `apiKeys`, `apiKeyEnv`, or `apiKeyEnvs`. Direct secrets in the local server config are supported for convenience but environment variables are preferred. Never commit or share a populated `providers.json`.

Old single-profile `llm` / `stt` / `tts` configurations and the deprecated top-level `googleApiKey` remain readable as a migration path. New installations use the named-profile format. The legacy field is not needed in the new format.

## Built-in adapter types

- LLM: `openai-compatible`, `openai`, `groq`, `local`, `ollama`, and `lm-studio` use the OpenAI-compatible Chat Completions SSE contract. The endpoint must support streaming deltas and JSON-object output.
- STT: `whisper`, `groq-whisper`, `openai-compatible`, and `openai` use multipart `/v1/audio/transcriptions`; `gemini` uses Gemini audio understanding with inline WAV.
- TTS: `edge` / `edge-tts`, `elevenlabs`, `gemini`, and OpenAI-compatible `/v1/audio/speech`.

A profile name is only an alias; its `type` selects the adapter. The registry validates missing aliases and required endpoints at startup. A compatible server may still differ in its support for SSE, JSON mode, WAV output or request formats.

## Edge TTS

Edge is intended as the default low-cost TTS choice and does not require an API key. The default chain then falls back to ElevenLabs (if a key and voice ID are configured), followed by Gemini (if its key is configured). The Edge provider is a native Java WebSocket client. It requests mono 24 kHz PCM from Microsoft's Read Aloud service and resamples it to ForeverLive's canonical mono 16 kHz PCM WAV format in Java. No Python, external package, FFmpeg, or API key is required. Default Russian voice: `ru-RU-DmitryNeural`; another option is `ru-RU-SvetlanaNeural`.

Edge Read Aloud is an unofficial service client, not a supported Microsoft API. It can be throttled or changed upstream and has no availability guarantee. If Edge fails, the next configured TTS profile is attempted. Text remains available even if every TTS provider fails.

## ElevenLabs profile\n\nThe native ElevenLabs adapter uses `POST /v1/text-to-speech/{voice_id}`, authenticates with `xi-api-key`, requests raw `pcm_24000`, and wraps the PCM as WAV in Java. Configure the API key through `credentials.elevenlabs` and set `voice` to a real ElevenLabs voice ID (not a display name). The example uses `eleven_flash_v2_5` for lower latency. No Python or FFmpeg is required for ElevenLabs. If the key or voice ID is missing, the optional profile is skipped rather than disabling the rest of the voice pipeline.\n\n## OpenAI profiles

OpenAI API access is billed separately from ChatGPT subscriptions. The example uses `gpt-5.6-luna` for LLM and `gpt-transcribe` for file transcription. GPT-5.6 Luna is listed at $0.20 per million input tokens and $1.20 per million output tokens; confirm the model is enabled for your API project before relying on it. Verify current model availability, project limits and pricing in the OpenAI platform before enabling these profiles. The STT adapter sends the completed WAV recording to `/v1/audio/transcriptions`; it is not a live/partial transcription session.

OpenAI's current `/v1/audio/speech` models (`tts-1`, `tts-1-hd`, and `gpt-4o-mini-tts`) are deprecated with a scheduled shutdown on January 6, 2027. Their replacement uses the Realtime API, not the simple WAV-returning endpoint this adapter currently expects. For that reason OpenAI TTS is not placed in the default pipeline; Edge remains primary and Gemini is the configured fallback. A future OpenAI Realtime TTS adapter will need a distinct session-based implementation.

## Streaming, limits and privacy

- LLM emits complete sentence chunks from the structured JSON speech field while the SSE stream continues.
- TTS synthesizes each sentence as a separate request; this is sentence-level pipelining, not token-level audio streaming.
- Audio packets carry NPC entity ID, conversation ID, sequence and terminal marker. The client plays ordered WAV chunks and displays the matching sentence at playback time.
- Push-to-talk uses mono 16 kHz, 16-bit PCM WAV. The server validates the 8-second / 256 KiB capture limits before STT.
- TTS chunks are limited to 500 input characters. Audio output is bounded by the transport packet limit.
- Raw microphone audio and generated audio are transient and are not persisted by the mod. Provider-side retention is governed by the selected provider's policy.
- API keys remain server-side. Failover is resilience across configured providers, not a mechanism to evade provider quotas or terms.
- Sub-second first-audio latency is not guaranteed and has not been benchmarked. Manual in-game tests remain necessary.


## Intelligent LLM routing

Each LLM profile may declare `routingTier` (`economy`, `balanced`, or `premium`) and `routingPriority` (lower numbers are preferred within a tier). The router estimates request complexity from the player's request and the bounded NPC context:

- Simple social replies prefer `economy`.
- Requests with moderate context or intent prefer `balanced`.
- Multi-step planning, projects, resource strategy, analysis and long context prefer `premium`.

If a tier has no configured profile, the nearest available tier is used. If the selected model fails before emitting speech, normal pipeline failover continues. Once speech has started, the stream is not replayed through another model. This is heuristic routing, not an LLM-based classifier; tune tiers and priorities to control spending. Set all profiles to `economy` to avoid selecting a paid tier, or remove paid profiles from `pipeline.llm`.

Example:
```json
{
  "providers": {
    "llm": {
      "free": { "type": "openai-compatible", "endpoint": "https://example/v1/chat/completions", "model": "free-model", "apiKeyRef": "free_key", "routingTier": "economy" },
      "strong": { "type": "openai-compatible", "endpoint": "https://example/v1/chat/completions", "model": "strong-model", "apiKeyRef": "paid_key", "routingTier": "premium" }
    }
  },
  "pipeline": { "llm": ["free", "strong"] }
}
```

## Shared credential pools

All authenticated stages use the same `CredentialPool` implementation. A profile can provide `apiKey`, `apiKeys`, `apiKeyEnv`, `apiKeyEnvs`, or `apiKeyRef`; credentials are deduplicated and rotated independently per profile. STT and TTS rebuild the selected adapter with the acquired credential and retry another credential on failure. HTTP 429 receives a longer cooldown, 401/403 a long authentication cooldown, and other failures a short transient cooldown. Keys become eligible again after cooldown or successful use. Pools are intentionally not shared between different profiles, so unrelated services do not consume one another's keys.

Edge TTS does not use a credential pool: it connects directly to Microsoft's unofficial Read Aloud WebSocket and requires no API key or external runtime tools.
