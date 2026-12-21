# Screenless NPC dialogue

The player-facing dialogue flow is intentionally screenless. No NPC dialogue screen is opened.

## Try it

1. Start the client and server with this branch.
2. On the server, set `config/foreverlive/providers.json` to `"enabled": true`.
3. Configure the provider endpoint/model and place API keys in the environment variables named by `llm.apiKeyEnvs`.
4. Look directly at a loaded NPC within 8 blocks.
5. Enter `/fltalk Hello, how are you?` in chat.

The player's message and NPC response are shown in the normal Minecraft chat. The NPC's response is also rendered temporarily above its head. The command targets the NPC under the crosshair; it does not open a screen.

## Executable operation currently supported

The LLM may propose `WALK_TO` with a concrete `x,y,z` target. The server validates the destination against a 32-block radius, world bounds and world border before starting the NPC's native navigation. The NPC's speech is not treated as proof that an action started: the response is augmented only when navigation accepts the request.

Other operation kinds remain validated proposals and are deliberately not executed yet. Do not interpret `OFFER_QUEST`, `ACCEPT_QUEST`, `CHANGE_RELATIONSHIP` or `SET_BEHAVIOR` as implemented gameplay.

## Current limitations

- This commit provides text chat, not microphone capture or push-to-talk.
- STT and TTS profiles are not wired to runtime adapters; there is no audio playback or streaming.
- Dialogue memory is currently bounded to the context assembled for each request; persistent episodic conversation history and semantic RAG are not complete.
- Replies are asynchronous but not token-streamed.
- Only the player who sent the message receives the chat reply; the overhead speech is synchronized through the NPC entity's custom-name data.

## Safety

The server is authoritative. It checks NPC identity, alive state, distance, line of sight, per-player cooldown, operation allow-list and navigation destination bounds. LLM output is never interpreted as a Minecraft command.
