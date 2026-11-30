package com.jeeklee.loft.identity.api.internal;

import com.jeeklee.loft.identity.application.dao.UserLookupDao;
import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.application.service.UserQueries;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Delegates existing queries without changing batching, parsing, lookup or transaction behavior. */
@Component
@RequiredArgsConstructor
public class MemberDirectoryAdapter implements MemberDirectory {
    private final UserQueries userQueries;
    private final AvatarService avatarService;
    private final UserLookupDao userLookupDao;

    @Override
    public Optional<MemberData> findById(String id) {
        return userQueries.findById(id).map(MemberDirectoryAdapter::member);
    }

    @Override
    public List<MemberData> findAllById(Collection<String> ids) {
        return userQueries.findAllById(ids).stream()
                .map(MemberDirectoryAdapter::member)
                .toList();
    }

    @Override
    public Optional<MemberData> findExactNickname(String name, String tag) {
        return userQueries.findExactNickname(name, tag).map(MemberDirectoryAdapter::member);
    }

    @Override
    public void requireExisting(String id) {
        userQueries.requireExisting(id);
    }

    @Override
    public Optional<String> onboardedUserId(String id) {
        return userLookupDao.onboardedUserId(id);
    }

    @Override
    public Optional<String> exactOnboardedUserId(String name, String tag) {
        return userLookupDao.exactOnboardedUserId(name, tag);
    }

    @Override
    public String nicknameName(String name) {
        return UserQueries.nicknameName(name);
    }

    @Override
    public String nicknameTag(String tag) {
        return UserQueries.nicknameTag(tag);
    }

    @Override
    public MemberAvatar resolveAvatar(MemberAvatar avatar) {
        return avatar(avatarService.resolveAvatar(new UserData.AvatarData(
                avatar.skin(), avatar.hairStyle(), avatar.hairColor(), avatar.outfit(), avatar.accessory())));
    }

    private static MemberData member(UserData user) {
        return new MemberData(
                user.id(),
                user.role(),
                user.nicknameIfSet()
                        .map(n -> new MemberNickname(n.name(), n.tag(), n.display()))
                        .orElse(null),
                user.avatarIfSet().map(MemberDirectoryAdapter::avatar).orElse(null),
                user.onboarding());
    }

    private static MemberAvatar avatar(UserData.AvatarData value) {
        return new MemberAvatar(value.skin(), value.hairStyle(), value.hairColor(), value.outfit(), value.accessory());
    }
}
