/**
 * Fixtures for {@code ArchitectureRules.PERSISTENCE_CONFIG_PER_BC}, under their own package root. Unlike the other
 * fixtures ({@code dev.jeeklee.loft.archfixture}) they must stay outside the application's component scan
 * ({@code dev.jeeklee.loft}): their {@code @Configuration} classes with {@code @EntityScan} would otherwise join every
 * integration test context and fail its schema validation.
 */
package dev.jeeklee.archfixture;
