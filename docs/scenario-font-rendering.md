# Scenario font rendering

- Status `Current` for source behavior. In-game visual verification is pending.
- Last verified `2026-12-15`
- Scope covers HUD and full-screen Scenario layers, text layout and resource reload.
- Code anchors include `ClientControl.addText`, `GLLayerContent.render`, `GLTextContent.renderContents`, `RenderParams.clip` and `FHClientEventsMod.registerReloadListeners`.

## Drawing text

`TextLayer` and `textElement` both parse styled components through `StringTextComponentParser.parse`. The Minecraft client font handles glyph selection, formatting, fallback and shadow rendering. Scenario no longer loads its own bitmap or Unihex providers. Ordinary dialogue lines and clickable choices keep their separate dialogue layout.

The [layer viewport](scenario/developer-guide.md#客户端图层与资源) maps a 2048 × 1152 logical canvas to the GUI. Text starts at the specified top-left position. For a requested line height `resize` in logical pixels, the pose scale is `resize / font.lineHeight`. Omitted and nonpositive sizes use 9 logical pixels. The line width passed to `Font.split` is the logical box width divided by that scale, rounded down with a minimum of one font unit. `GuiGraphics.drawString` draws the resulting lines with a scissor matching the text box.

The alpha byte is `round(255 × opacity × transitionOpacity)`, with both factors in [0, 1]. Values below 4 skip the draw because Minecraft treats those alpha values as opaque. Font metrics and shading follow the active Minecraft resources and can differ from the former Java2D output.

## Lifetime and configuration

Each `GLTextContent` retains its wrapped lines across frames and window resizes. `FHClientEventsMod.registerReloadListeners` calls `GLLayerContent.invalidateResources` on resource reload. On the next draw, text wraps again and `GLImageContent` reloads its texture and source dimensions. Minecraft owns the glyph atlases.

The OpenGL layer path has no Java2D prerender pool, full-canvas image upload or independent raster resolution. The former client settings `Scenario.scenarioRenderQuality`, `Scenario.scenarioRenderThread` and `Scenario.scenarioAntiAliasing` have been removed.
