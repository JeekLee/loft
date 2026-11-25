package com.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.support.security.dto.UserPrincipal;
import java.io.ObjectInputStream;
import java.io.ObjectStreamClass;
import java.util.Arrays;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class LoftOidcUserSessionCompatibilityTest {
    @Test
    void deserializesThePrincipalWrittenByMainBeforeTheSupportInterfaceExisted() throws Exception {
        // Generated with the unmodified LoftOidcUser source from main 875f8a7e, not this implementation.
        try (var stream =
                new ObjectInputStream(Objects.requireNonNull(getClass().getResourceAsStream("legacy-oidc-user.ser")))) {
            UserPrincipal caller = (UserPrincipal) stream.readObject();
            assertThat(caller.getUserId()).isEqualTo("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a01");
            assertThat(caller.getName()).isEqualTo(caller.getUserId());
            assertThat(caller.getAuthorities()).extracting("authority").contains("ROLE_USER", "ROLE_ADMIN");
            assertThat(((LoftOidcUser) caller).getSubject()).isEqualTo("provider-subject-distinct-from-user-id");
        }
    }

    @Test
    void retainsTheOriginalSerializedFieldAndVersion() {
        var descriptor = ObjectStreamClass.lookup(LoftOidcUser.class);
        assertThat(descriptor.getSerialVersionUID()).isEqualTo(1L);
        assertThat(Arrays.stream(descriptor.getFields())
                        .map(field -> field.getName() + ":" + field.getType().getName()))
                .containsExactly("userId:java.lang.String");
    }
}
