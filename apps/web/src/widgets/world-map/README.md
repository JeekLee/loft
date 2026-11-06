# World rendering

`ui/engine.ts` is the Phaser renderer; `model/` owns renderer-neutral layout and lifecycle policies. The map session owns input and world subscriptions. Sprites use map coordinates and object-relative depth; prompts and name tags use their established overlay bands.

## Notification badges

`model/notification-badge.ts` exports `attachNotificationBadge(target, options)`. Supply a target with sprite bounds/depth and destroy events, a screen-sized visual, a boolean or `() => boolean` visibility source, and a Phaser tween factory. `anchor` defaults to `top-left`; `top-right`, `bottom-left`, and `bottom-right` are also supported. The badge centre overlaps that corner, scales by `1 / zoom`, and follows `target.depth + 0.1`, below text/window overlays. Optional `bounds` supplies visible-content bounds for padded textures.

Call `update(zoom, reducedMotion)` from the renderer's existing update pass. The helper owns a stationary 1.4s opacity pulse, destroys its tween when hidden or reduced motion is enabled, and restores full brightness for reduced motion. `destroy()` is idempotent and removes the target listener, tween, and visual; target destruction calls it automatically. The map/scene owner also calls it during clear/disposal. Do not add another animation loop.

The only current attachment is the unread board badge. It uses the actual `bulletin-board` image, not the interaction rectangle; `visibleSpriteBounds` trims transparent texture margins once so the badge overlaps the visible frame at every zoom. Opening 공지 still clears the existing unread store. Interaction prompts have no notification badge or reserved slot.
