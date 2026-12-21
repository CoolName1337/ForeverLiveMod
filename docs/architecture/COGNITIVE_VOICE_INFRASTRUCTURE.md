# ForeverLive Cognitive & Voice Infrastructure

## Product pipeline

`Push-to-talk → audio upload → STT → context retrieval → LLM → validated domain proposals → text + TTS`

The screenless voice path captures local push-to-talk audio, sends bounded WAV to the server, transcribes it, streams NPC text from the LLM, synthesizes sentence audio and plays ordered WAV packets on the client.

## Current voice vertical slice

- Hold **V** while looking at a loaded NPC within 8 blocks; release V to upload.
- Capture format: mono, 16 kHz, signed 16-bit PCM WAV; maximum 8 seconds / 256 KiB.
- Server validates WAV format, duration, NPC identity, range, line of sight and cooldown.
- STT providers: Gemini audio understanding (inline WAV) and OpenAI-compatible multipart transcription.
- LLM: OpenAI-compatible Chat Completions with SSE and JSON-object mode; Gemini OpenAI-compatible endpoint is supported.
- TTS providers: Edge TTS adapter and OpenAI-compatible WAV endpoint.
- Text/audio packets retain NPC ID, conversation ID and sequence number. Client playback is ordered and interruptible.
- Raw microphone audio is transient and is not persisted by the mod.

## Gemini configuration

The same Google AI Studio key can be placed in the top-level `googleApiKey`, or independently in `llm.apiKey` and `stt.apiKey`. The LLM endpoint is `https://generativelanguage.googleapis.com/v1beta/openai/chat/completions`; STT uses Gemini's `generateContent` audio input, not the OpenAI multipart endpoint. A compatible model such as `gemini-3.8-flash` must be enabled for the project.

## Edge TTS requirements and limitations

The Edge provider invokes the community Python `edge-tts` package and converts its MP3 output to the mod's PCM WAV format using FFmpeg. Install on the Minecraft server host:

```powershell
py -m pip install edge-tts
```

Install FFmpeg and ensure `ffmpeg` is available on PATH. On Linux/macOS, use `python3 -m pip install edge-tts` and configure `pythonExecutable` to `python3` if needed. Configure the voice, Python executable and FFmpeg executable in `providers.json`. Default Russian voice: `ru-RU-DmitryNeural`; alternative: `ru-RU-SvetlanaNeural`.

Edge TTS is an unofficial client for Microsoft's online Edge Read Aloud service, not a supported Microsoft API. It requires internet access, may be throttled or changed upstream, and has no availability guarantee. It does not require an API key. Python, the edge-tts package and FFmpeg are runtime prerequisites on the machine running the Minecraft server; the JAR does not bundle these tools. A failed Edge request skips that sentence's audio chunk while text remains available.

## Streaming and cancellation

- LLM SSE emits completed sentence boundaries; each sentence is synthesized while later LLM output may still be arriving.
- This is sentence-level pipelining, not token-level audio streaming.
- Starting a new text or voice utterance cancels local playback and invalidates stale server-side results. An already-running provider request may still complete upstream.
- Sub-second first-audio latency is not guaranteed and has not been benchmarked.

## Current gameplay limitations

Only validated `WALK_TO` proposals currently execute. Quest, relationship and behavior proposals remain non-executable. Persistent turn-by-turn dialogue history and partial STT are not implemented.

## Security

- Explicit push-to-talk only; no background microphone capture.
- API keys stay in the local server config or server environment, never in the repository or client packets.
- Do not commit a populated `providers.json`.
- Provider-side data retention is governed by the selected provider's own policy.
