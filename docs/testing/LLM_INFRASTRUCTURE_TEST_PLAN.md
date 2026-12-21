# LLM and voice infrastructure test plan

## Provider and key handling
- Run against an Ollama OpenAI-compatible endpoint with no API key.
- Run against a hosted OpenAI-compatible endpoint with one and two configured keys.
- Simulate 429, 401, 5xx, timeout, malformed JSON and missing choices.
- Verify cooldown rotation does not bypass provider/account quota; test only legitimately provisioned keys.
- Verify no key is included in logs, payloads sent to clients, crash reports or repository files.

## RAG and token budget
- Test retrieval with identity, family, yesterday's activity, known kingdom/location, faction and current quest facts.
- Verify actor isolation: one NPC cannot retrieve another NPC's private memories unless a domain sharing rule explicitly permits it.
- Verify stale and low-relevance facts are omitted, and high-importance identity/safety facts survive.
- Measure actual input tokens with each selected model tokenizer. Target 500–1,500 tokens; do not silently truncate required facts.

## Structured actions
- Fuzz unknown operation types, malformed targets, oversized payloads, stale actor revisions and unauthorized player requests.
- Verify model output is only a proposal. No direct command execution or world mutation may happen in the provider adapter.
- Test quest multi-step schema, action preconditions, relationship policy and rollback on failed execution.

## Voice
- Push-to-talk opt-in, cancel, maximum duration and payload limits.
- STT partial/final transcript handling, language selection and transcription failure.
- TTS chunk ordering, sentence IDs, interruption/barge-in and text/audio synchronization.
- Measure p50/p95: mic release→transcript, transcript→first LLM token, first token→first TTS chunk, and mic release→first audio.
- Verify graceful text-only operation when STT/TTS is unavailable.
