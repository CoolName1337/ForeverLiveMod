# ForeverLive Cognitive & Voice Infrastructure

## Product pipeline

`Push-to-talk → audio upload → STT → context retrieval → LLM → validated domain proposals → text + TTS`

The first milestone is deliberately text-first. Voice transport and audio codecs are separate adapters so a provider outage or unsupported client does not affect the NPC simulation.

## Latency design

- Start STT as soon as the push-to-talk control is released; cap audio duration and payload size.
- On partial STT hypotheses, prefetch likely memory/context and warm the selected provider connection.
- Start LLM generation as soon as the final transcript is available.
- Forward the first complete sentence to TTS while the LLM continues generating; do not wait for the full response.
- Render text with sentence/chunk IDs and play matching audio chunks in order. If TTS lags, text may lead; if audio is ready first, hold it until its text chunk is committed.
- Keep a non-streaming fallback for providers without streaming support.

A sub-second first-audio target is a best-effort SLO, not a guarantee across arbitrary hosted services. Measure p50/p95 separately for STT, first LLM token, first TTS audio, and end-to-end.

## Provider abstraction

Use OpenAI-compatible Chat Completions endpoints as the initial common denominator:
- Grok/xAI-compatible endpoint
- Ollama local endpoint
- OpenAI-compatible gateways

Provider profiles own endpoint, model, timeout and key pool. Credentials must be stored locally/server-side and must never be sent to clients or committed. Do not assume every provider supports JSON mode, streaming, or identical audio APIs; capabilities must be negotiated per adapter.

## Key rotation

Rotate across configured keys. On HTTP 429, temporarily cool down that key; on authentication errors, quarantine it longer and report configuration failure. Never treat key rotation as a way to evade provider quotas, account limits, or terms. It improves resilience across legitimately provisioned credentials, not total quota.

## Context/RAG

The model receives a compact snapshot, not the entity or full world:
1. Always-on identity/personality/voice card.
2. Current needs, active objective/action and nearby situation.
3. Retrieval of a few relevant episodic and semantic memories.
4. Relationship facts for the current interlocutor.
5. Relevant known locations/faction/quest facts only when the query needs them.

Keep raw durable facts in the domain memory store. Retrieval ranks by query overlap, recency, importance and actor visibility. Cache stable identity and recent summaries. Target 500–1,500 input tokens is an optimization objective; token counts must be measured with the selected model tokenizer. Safety-critical facts must not be dropped to hit a budget.

## Structured action contract

The model may propose multiple operations alongside speech:
- `WALK_TO`
- `OFFER_QUEST` / `ACCEPT_QUEST`
- `CHANGE_RELATIONSHIP`
- `SET_BEHAVIOR`
- `NONE`

These are untrusted proposals. A server-side validator must check actor identity, permissions, target existence, distance, resource costs, quest schema, relationship policy and action availability. Only validated proposals are converted into existing domain intents/actions. No model text is executed as a command.

## Fallback bank

Store short, category-tagged responses that were explicitly approved or verified. Do not automatically promote arbitrary model output as truth. A fallback can answer conversationally but must never fabricate current location, inventory, quest state or relationship changes.

## Voice privacy and security

- Explicit opt-in microphone; push-to-talk only by default.
- Show recording/upload/transcription state and allow cancel.
- Limit duration, bytes, requests per player and per-actor concurrency.
- Do not log raw audio or API keys. Make retention configurable and default to transient processing.
- Prefer server-side provider credentials; client sends audio/transcript only to the game server.
- Validate packet ownership, NPC distance, world/dimension and rate limits.

## Implemented in the current branch

- Asynchronous OpenAI-compatible text requests with server-side environment-variable credentials and a rotating cooldown pool.
- Actor-scoped retrieval from the NPC's existing domain memory. The context assembler filters expired facts, ranks a small query-relevant slice and applies a hard character budget while preserving the mandatory live snapshot.
- RAG recency uses Minecraft game ticks (72,000 ticks per in-game hour), not wall-clock seconds.
- Fallback responses are no longer learned automatically from arbitrary model output. Trusted game/system code must explicitly call `rememberVerified`.
- The response contract carries speech plus a bounded list of proposed operations. The server validates proposals; only the existing `WALK_TO` adapter currently mutates gameplay.

## Still not implemented

- Client push-to-talk microphone capture, audio packets, STT and TTS runtime adapters, audio playback and sentence/chunk synchronization.
- Token-streamed LLM generation and first-audio latency instrumentation.
- Durable episodic dialogue history with player/NPC turn provenance. The current retrieval layer reads the NPC's existing domain memory; it does not yet persist dialogue turns.
- Executable quest lifecycle, relationship mutations and behavior changes from model proposals. They remain proposals, not gameplay.
- Provider-specific capability negotiation, model-tokenizer-based token accounting and an in-game provider/settings screen.

The 500–1,500 input-token target and sub-second first-audio target remain optimization goals, not measured guarantees. The existing text slice must not be described as a completed voice pipeline.
