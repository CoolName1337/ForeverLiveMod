# Voice provider configuration

On first server start ForeverLive creates `config/foreverlive/providers.json`. The committed `providers.example.json` is a template; the live file is generated locally and is not committed.

Set secrets as environment variables on the Minecraft server process:
- `FOREVERLIVE_LLM_KEY_1` and `FOREVERLIVE_LLM_KEY_2`: optional LLM provider keys (configure one or both)
- `FOREVERLIVE_STT_KEY`: STT provider key
- `FOREVERLIVE_TTS_KEY`: TTS provider key

Use an empty key for local endpoints such as Ollama. Do not put keys in shared client config or commit them.

The current connected dialogue path reads the `llm` profile only and supports OpenAI-compatible Chat Completions JSON responses. STT and TTS entries document the intended adapters but are not yet active: microphone capture, multipart audio upload, transcription and streaming speech playback are not included in this implementation slice. The current dialogue remains text input/output.

Provider endpoint/model examples:
- Grok: `https://api.x.ai/v1/chat/completions` with a model supported by the account.
- Ollama: `http://127.0.0.1:11434/v1/chat/completions`, empty key, model name installed locally.
- Other OpenAI-compatible gateways: their documented Chat Completions URL and model identifier.

Do not assume a model supports JSON mode just because its endpoint is OpenAI-compatible. Check provider capabilities and use a compatible model.
