/**
 * The studio BC's web entry points (M4 S3): the viewer's studio and application ({@code /api/me/studio},
 * {@code /api/studio-applications}) and the admin screens ({@code /api/admin/studio-applications},
 * {@code /api/admin/studios}). Every controller here exists only while {@code loft.features.studios} is on
 * ({@link com.jeeklee.loft.studio.api.StudioFeature}); otherwise the paths answer 404 like any unknown path.
 */
package com.jeeklee.loft.studio.api;
