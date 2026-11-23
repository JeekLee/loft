package com.jeeklee.loft.studio.infrastructure.persistence;

import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;

/** Tells which named constraint (or unique index) a write violated. */
final class Constraints {

    private Constraints() {}

    static boolean violates(DataIntegrityViolationException e, String constraint) {
        for (@Nullable Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                return name != null && name.toLowerCase(Locale.ROOT).endsWith(constraint);
            }
        }
        return false;
    }
}
