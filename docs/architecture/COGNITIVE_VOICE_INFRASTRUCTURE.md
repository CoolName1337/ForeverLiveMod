# ForeverLive Cognitive & Voice Infrastructure

## Product pipeline

`Push-to-talk → audio upload → STT → context retrieval → LLM → validated domain proposals → text + TTS`

The implemented voice path covers local push-to-talk capture, bounded WAV transport, server-side STT, streamed LLM sentence extraction, sentence-level TTS synthesis and ordered client WAV playback. The same stream also renders text in chat and above the NPC without a dialogue screen.

## Current voice vertical slice

- Hold **V** while looking at a loaded NPC within 8 blocks; release V to upload the recording.
- Capture format: mono, 16 kHz, signed 16-bit PCM WAV.
- Maximum recording duration: 8 seconds; maximum packet: 256 KiB.
- The server validates container, PCM format, sample rate, channels, byte rate, payload size and duration before contacting STT.
- STT is a pluggable `SttProvider`; the first adapter uses an OpenAI-compatible multipart `/v1/audio/transcriptions` endpoint.
- STT credentials are resolved from server environment variables. Raw audio is transient and is not written to disk or logged.
- Per-player voice cooldown: 5 seconds. NPC identity, alive state, distance and line of sight are checked server-side.
- Empty transcript, provider errors and unsupported configuration fail closed with a player-facing message.

## Implemented in this branch

- OpenAI-compatible TTS runtime adapter, client WAV playback and ordered sentence/chunk synchronization.
- OpenAI-compatible LLM SSE streaming with sentence extraction; each complete sentence can start TTS while later LLM output is still arriving.
- Barge-in: starting a new push-to-talk or text turn stops local playback and invalidates stale server-side turns. In-flight provider HTTP requests may still finish upstream, but stale results are discarded.

## Not yet implemented

- Partial/streaming STT and automatic language selection.
- Durable episodic dialogue history with player/NPC turn provenance.
- Executable quest lifecycle, relationship mutations and behavior changes from model proposals. Only `WALK_TO` currently executes.
- Provider-specific capability negotiation and model-tokenizer-based token accounting.
- End-to-end latency instrumentation and manual testing across target operating systems/audio devices.

## Latency design

The current stage starts TTS on each completed sentence while the LLM stream continues. Text and audio use the same sentence boundaries; audio packets carry ordered sequence numbers. A sub-second first-audio target is a best-effort SLO, not a guarantee across arbitrary hosted services. Measure p50/p95 for STT, first LLM token, first complete sentence, first TTS audio and end-to-end before claiming a latency target.

## Provider abstraction

Use OpenAI-compatible Chat Completions endpoints for the existing LLM adapter and an OpenAI-compatible multipart transcription endpoint for the initial STT adapter. Provider profiles own endpoint, model and timeout. Credentials stay server-side. Do not assume every provider supports JSON mode, streaming or identical audio APIs.

## Key rotation

Rotate across configured keys for resilience across legitimately provisioned credentials. Never treat rotation as a way to evade provider quotas, account limits or terms.

## Context/RAG

The model receives a compact snapshot, not the entity or full world. Retrieval currently ranks a small query-relevant slice from the NPC's existing domain memory and preserves mandatory live context under a character budget. The 500–1,500 input-token target is an optimization objective; token counts are not yet measured with provider tokenizers.

## Structured action contract

Model operations are untrusted proposals. Server validation is required. Only the existing `WALK_TO` adapter currently mutates gameplay; quest, relationship and behavior proposals are not executable.

## Privacy and security

- Explicit push-to-talk only; no background microphone capture.
- Audio is sent only to the game server and then to the configured STT endpoint.
- No raw audio or API keys in logs or repository files.
- Server enforces payload, duration, format, cooldown, NPC range and line-of-sight checks.
