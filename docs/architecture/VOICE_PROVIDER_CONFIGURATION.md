# Voice provider configuration

On first server start ForeverLive creates `config/foreverlive/providers.json`. The committed `providers.example.json` is a template; the live file is generated locally and is not committed.

Set secrets as environment variables on the Minecraft server process:
- `FOREVERLIVE_LLM_KEY_1` and `FOREVERLIVE_LLM_KEY_2`: optional LLM provider keys.
- `FOREVERLIVE_STT_KEY`: optional STT provider key for hosted endpoints.
- `FOREVERLIVE_TTS_KEY`: reserved for the not-yet-implemented TTS adapter.

The current STT adapter accepts an OpenAI-compatible `/v1/audio/transcriptions` endpoint, multipart WAV upload and a JSON response containing `text`. Empty API keys are supported for local compatible endpoints. Do not put keys in shared client config or commit them.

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
  }
}
```

Client push-to-talk uses the V key while looking at an NPC. Audio is captured locally as mono 16 kHz, 16-bit PCM WAV; releasing V uploads the transient clip to the game server. The server validates the WAV format, 8-second duration and 256 KiB packet limit before forwarding it to STT. Credentials stay on the server. A per-player voice cooldown is applied.

Provider endpoint/model examples:
- Grok: `https://api.x.ai/v1/chat/completions` with a model supported by the account.
- Ollama: `http://127.0.0.1:11434/v1/chat/completions`, empty key, model installed locally.
- STT: an OpenAI-compatible audio transcriptions endpoint that accepts WAV and returns JSON `{"text":"..."}`.

TTS, LLM token streaming, chunked audio playback and text/audio synchronization are not implemented yet. Do not assume arbitrary providers share the same audio API.
