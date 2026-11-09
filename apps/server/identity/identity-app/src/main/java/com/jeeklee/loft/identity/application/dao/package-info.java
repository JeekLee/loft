/**
 * Read-only query ports ({@code XxxDao}) for list and read screens: they return application DTOs, never aggregates,
 * and are implemented in identity-infra ({@code XxxDaoImpl}). Aggregate persistence stays in {@code repository}
 * (one port per aggregate), outbound calls in {@code port}. ID-only account lookups support privacy checks without loading profiles (ADR-0011).
 */
@org.jspecify.annotations.NullMarked
package com.jeeklee.loft.identity.application.dao;
