# Autonomous asset pipeline
Status: workflow specification, not a verified exporter or installed integration.
## Tool discovery (Windows)
Run Get-Command blender, Blockbench, codex -ErrorAction SilentlyContinue. Blender may be installed outside PATH; inspect Program Files/Blender Foundation or use an explicit local executable path. Do not commit machine-specific paths. Run blender --version when available. Check codex mcp list only if interactive tooling is needed. Never install software or enable external services without owner approval.
## Default workflow
1. Inspect existing resource layout, model loaders, renderer contracts and licenses. Reuse existing formats and style.
2. Prefer native Minecraft JSON for compatible block/item models. For entity geometry and animation, verify actual runtime format and exporter; .bbmodel is an authoring format, not necessarily a runtime asset.
3. For complex geometry use Blender Python in background mode: blender -b --python-exit-code 1 --python script.py -- arguments. Keep reusable scripts in a dedicated tools directory once implemented. Use explicit output paths and never overwrite unrelated assets. Blender need not remain open.
4. For Blockbench prefer deterministic file generation where the format is verified. Use installed MCP only when interactive editing or export is necessary. GUI plugins may require the editor and server running; if unavailable continue independent work.
5. Validate JSON, resource identifiers, texture references, UV bounds, animation bindings and runtime loading as applicable. Run targeted game checks and render representative views. Do not claim visual quality without inspection.
6. Commit source assets, reproducible scripts and necessary runtime exports; avoid large temporary renders and duplicate binary files. Record provenance and licenses. Update context map only for changed paths.
## Style and efficiency
Default to Minecraft-compatible pixel art and readable silhouettes, consistent scale and texture density with existing assets. No mandatory external AI services. Batch deterministic work, use compact validation reports and only a few representative renders. No repeated screenshots or GUI polling. Do not expose local MCP ports to the network.
## First implementation slice
When a feature actually needs assets, establish one end-to-end model fixture with a verified runtime format, reusable generator or exporter, automated validation and a game loading check. Record actual commands and paths here. Do not build a speculative asset framework before a real use case.
