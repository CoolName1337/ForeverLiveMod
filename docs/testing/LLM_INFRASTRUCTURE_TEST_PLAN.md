# LLM and voice infrastructure test plan

## Provider and key handling
- Test Gemini OpenAI-compatible Chat Completions with SSE and JSON-object response mode.
- Test Gemini `generateContent` transcription with valid WAV, malformed audio, no candidates, timeout, 429 and 5xx.
- Test OpenAI-compatible STT and TTS adapters for non-2xx responses and malformed output.
- Verify no key or raw audio is included in logs, client payloads, crash reports or repository files.
- Verify a direct local config key and environment-variable key both resolve correctly.

## Edge TTS
- Verify missing Python, missing edge-tts package, missing FFmpeg, timeout, upstream refusal and malformed/oversized WAV fail safely.
- Test Russian voices `ru-RU-DmitryNeural` and `ru-RU-SvetlanaNeural`.
- Confirm text still appears if audio synthesis fails.
- Verify temporary MP3/WAV files are deleted after success and failure.

## RAG and token budget
- Test actor isolation, expiry filtering, importance and query relevance.
- Measure actual input tokens with each selected model tokenizer; do not silently truncate required facts.

## Structured actions
- Fuzz unknown operation types, malformed targets and unauthorized player requests.
- Verify model output is only a proposal. Only the existing WALK_TO adapter currently executes.

## Voice
- Hold/release V while targeting an NPC; verify no dialogue screen opens.
- Verify capture is mono 16 kHz, 16-bit PCM WAV and release sends one packet.
- Verify short clips, 8-second cap, 256 KiB cap and malformed WAV are rejected.
- Verify server checks NPC existence, range, line of sight and cooldown before STT.
- Verify transcript is routed into the same NPC dialogue flow as `/fltalk`.
- Verify TTS chunk ordering, sequence markers, terminal packets and text/audio synchronization.
- Verify beginning a new push-to-talk or text turn stops local playback.
- Measure p50/p95 for microphone release→transcript, transcript→first LLM token, first sentence→first TTS chunk and microphone release→first audible audio.
- Manual testing on target OS/audio hardware remains mandatory.
