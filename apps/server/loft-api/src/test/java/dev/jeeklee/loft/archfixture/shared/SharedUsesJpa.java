package dev.jeeklee.loft.archfixture.shared;

import jakarta.persistence.Embeddable;

/** Violation: the shared kernel has no Jakarta/JPA. */
@Embeddable
public class SharedUsesJpa {}
