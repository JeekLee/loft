package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Parses boundary values before calling the proxied transactional GoogleLoginService. */
@Service
@RequiredArgsConstructor
public class GoogleLoginPresentationService {
    private final GoogleLoginService googleLoginService;

    public UserData loginAccount(String subject, String email, boolean verified, @Nullable String bootstrapEmail) {
        return UserData.of(googleLoginService.login(new GoogleAccount(subject, email, verified), bootstrapEmail));
    }
}
