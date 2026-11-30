package com.jeeklee.loft.social.infrastructure.external.identity;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.dao.UserLookupDao;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.domain.model.user.*;
import com.jeeklee.loft.social.application.port.SocialMembers;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class IdentitySocialMembersTest {
    final UserRepository users = mock(UserRepository.class);
    final AvatarService avatars = mock(AvatarService.class);
    final UserLookupDao lookup = mock(UserLookupDao.class, CALLS_REAL_METHODS);
    final IdentitySocialMembers members =
            new IdentitySocialMembers(new com.jeeklee.loft.identity.api.internal.MemberDirectoryAdapter(
                    new com.jeeklee.loft.identity.application.service.UserQueries(users), avatars, lookup));
    final UserId identityId = new UserId(UUID.randomUUID().toString());
    final com.jeeklee.loft.social.domain.model.common.UserId id =
            com.jeeklee.loft.social.domain.model.common.UserId.of(identityId.value());
    final Nickname nickname = new Nickname(NicknameName.of("Some Name"), NicknameTag.of(42));

    User user(boolean onboarded) {
        return User.restore(
                identityId,
                "subject",
                "email@example.com",
                Role.USER,
                nickname,
                onboarded ? new AvatarAppearance("s", "h", "c", "o", "a") : null,
                Instant.EPOCH,
                Instant.EPOCH,
                0);
    }

    @Test
    void messageNicknameRequiresOnboardingWithoutResolvingAvatar() {
        when(users.findById(identityId)).thenReturn(Optional.of(user(false)));
        when(users.findAllById(List.of(identityId))).thenReturn(List.of(user(false)));
        assertThat(members.nicknames(List.of(id))).containsKey(id);
        assertThat(members.onboardedNickname(id)).isEmpty();

        when(users.findById(identityId)).thenReturn(Optional.of(user(true)));
        assertThat(members.onboardedNickname(id)).contains(new SocialMembers.Nickname("Some Name", "0042"));
        when(users.findById(identityId)).thenReturn(Optional.empty());
        assertThat(members.onboardedNickname(id)).isEmpty();
        verifyNoInteractions(avatars, lookup);
    }

    @Test
    void handleUsesIdentityNormalisationAndExactOnboardedLookup() {
        when(lookup.exactOnboardedId("Some Name", "0042")).thenReturn(Optional.of(identityId));
        assertThat(members.resolve(null, "  Some  Name  #0042")).contains(id);
        verify(lookup).exactOnboardedId("Some Name", "0042");
        assertThat(members.resolve(null, "Some#0042")).isEmpty();
        verify(lookup).exactOnboardedId("Some", "0042");
        verifyNoInteractions(users, avatars);
    }

    @Test
    void idSelectorTakesPrecedenceEvenOverMalformedHandle() {
        when(lookup.onboardedId(identityId)).thenReturn(Optional.of(identityId));
        assertThat(members.resolve(id, "malformed")).contains(id);
        when(lookup.onboardedId(identityId)).thenReturn(Optional.empty());
        assertThat(members.resolve(id, "Some Name#0042")).isEmpty();
        verifyNoInteractions(users, avatars);
        verify(lookup, never()).exactOnboardedId(anyString(), anyString());
    }

    @Test
    void invalidHandlesReportPortErrorWithoutLookingUpAccounts() {
        for (String handle : List.of("bad", "name#123", "name#abcd", "name#1234#5678", "admin#1234")) {
            assertThatThrownBy(() -> members.resolve(null, handle)).isInstanceOf(SocialMembers.InvalidHandle.class);
        }
        verifyNoInteractions(users, avatars, lookup);
    }
}
