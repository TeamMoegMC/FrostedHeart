# Fertilizer debugging

Status: Current. Last verified: 2026-11-30. Scope: read-only command inspection.
Code anchors: `FertilizerCommand.register`, `CropFertilization.soil`.

Use `/fh fertilizer inspect <x> <y> <z>` with operator permission level 2.
Coordinates support relative positions. Target a crop or fertilized soil.
The command prints target and resolved soil positions and block states, including
`fertilizer`, `grade`, and `storage` when present. Vertical crops use the production
soil resolver. Unloaded target positions are rejected. No blocks are changed.
The standard `frostedheart` and `fh` command roots are supported.
