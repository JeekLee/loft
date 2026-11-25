package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.*;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Primitive queries for identity's connectors; batching and existence-only queries are preserved. */
@Service
@RequiredArgsConstructor
public class UserQueries {
    private final UserRepository userRepository;

    public Optional<UserData> findById(String id) {
        return userRepository.findById(new UserId(id)).map(UserData::of);
    }

    public List<UserData> findAllById(Collection<String> ids) {
        return userRepository.findAllById(ids.stream().map(UserId::new).toList()).stream()
                .map(UserData::of)
                .toList();
    }

    public Optional<UserData> findExactNickname(String name, String tag) {
        return userRepository.findExactNickname(name, tag).map(UserData::of);
    }

    public void requireExisting(String id) {
        if (!userRepository.exists(new UserId(id))) throw ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND);
    }

    public static String nicknameName(String name) {
        return NicknameName.of(name).value();
    }

    public static String nicknameTag(String tag) {
        return NicknameTag.parse(tag).value();
    }
}
