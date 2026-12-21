# LLM and voice infrastructure test plan

## Provider and key handling
- Run against an Ollama OpenAI-compatible endpoint with no API key.
- Run against hosted LLM/STT endpoints with configured environment-variable credentials.
- Simulate 429, 401, 5xx, timeout, malformed JSON and missing transcription text.
- Verify no key or raw audio is included in logs, client payloads, crash reports or repository files.

## RAG and token budget
- Test actor isolation, expiry filtering, importance and query relevance.
- Measure actual input tokens with each selected model tokenizer; do not silently truncate required facts.

## Structured actions
- Fuzz unknown operation types, malformed targets and unauthorized player requests.
- Verify model output is only a proposal. Only the existing WALK_TO adapter currently executes.

## Voice
- Hold/release V while targeting an NPC; verify no dialogue screen opens.
- Verify capture is mono 16 kHz, 16-bit PCM WAV and that release sends one packet.
- Verify short clips, 8-second cap, 256 KiB cap, malformed WAV, wrong sample rate and unsupported WAV encodings are rejected.
- Verify the server checks NPC existence, range, line of sight and per-player cooldown before STT.
- Verify missing STT config, timeout, non-2xx response, malformed JSON and empty transcript fail without invoking the LLM.
- Verify transcript is routed into the same NPC dialogue flow as /fltalk.
- TTS chunk ordering, sentence IDs, interruption/barge-in and text/audio synchronization remain future tests.
- Measure p50/p95 for mic release→transcript, transcript→first LLM token, first token→first TTS chunk and mic release→first audio.
