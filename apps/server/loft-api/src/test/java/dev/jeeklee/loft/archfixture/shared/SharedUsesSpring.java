package dev.jeeklee.loft.archfixture.shared;

import org.springframework.stereotype.Service;

/** Violation: the shared kernel has no Spring at all, not even a stereotype. */
@Service
public class SharedUsesSpring {}
