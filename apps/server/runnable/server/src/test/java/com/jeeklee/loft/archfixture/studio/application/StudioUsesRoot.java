package com.jeeklee.loft.archfixture.studio.application;

import com.jeeklee.loft.archfixture.FixtureRootThing;

/** Violation: BCs must not depend on classes directly in the root package. */
public final class StudioUsesRoot {
    public int answer() {
        return FixtureRootThing.answer();
    }
}
