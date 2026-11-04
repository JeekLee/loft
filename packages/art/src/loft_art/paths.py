"""Repo-relative output paths shared by generators, the map tools and the preview."""

from __future__ import annotations

ART = "apps/web/public/assets/art"  # web assets (served as /assets/art/)
TILESETS = "maps/tilesets"  # Tiled tilesets (.tsj), next to the source maps
MAPS = "maps"  # source maps (.tmj), edited in Tiled
WEB_MAPS = f"{ART}/maps"  # web-ready maps, tilesets embedded (generated)
