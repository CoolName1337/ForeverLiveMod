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
- Verify TTS chunk ordering, sentence IDs, terminal packets and text/audio synchronization.
- Verify beginning a new push-to-talk or text turn stops active client playback.
- Verify a late STT result from a cancelled voice turn is ignored and cannot supersede a newer turn.
- Verify stale LLM/TTS completions from a cancelled turn are not delivered to the client. Provider-side HTTP work may still complete; only its result is discarded.
- Measure p50/p95 for mic release→transcript, transcript→first LLM token, first token→first TTS chunk and mic release→first audio.


## Streaming LLM → TTS
- Use an OpenAI-compatible endpoint that supports Chat Completions SSE and JSON-object mode; verify the response contains `data:` delta events and a final `[DONE]`.
- Verify JSON-escaped quotes, backslashes and newline characters in the streamed `speech` field do not produce duplicated or malformed sentence text.
- Verify no TTS request starts before a complete sentence boundary; verify the first sentence is synthesized before the LLM stream finishes when the provider emits multiple sentences.
- Verify TTS calls remain ordered even if the provider responds at different speeds; client audio sequence numbers must play in order.
- Verify TTS 4xx/5xx, timeout, malformed/oversized WAV and empty audio skip only the failed chunk and do not block later chunks.
- Verify the terminal packet closes playback and a new conversation ID creates a new playback queue.
- Test the client audio device on the target runtime; Java Sound device availability can differ by operating system and packaged runtime.
- Measure microphone release→STT transcript, transcript→first LLM token, first token→first complete sentence, sentence→first TTS WAV and microphone release→first audible audio. Record p50/p95; do not claim sub-second first audio without measurements.
