package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Parses boundary values before calling the proxied transactional AccountService. */
@Service
@RequiredArgsConstructor
public class AccountPresentationService {
    private final AccountService accountService;

    public java.util.Optional<UserData> find(String id) {
        return accountService.find(id);
    }

    public java.util.Optional<UserData> findUser(String id) {
        return accountService.findUser(id);
    }

    public static RuntimeException onboardingRequired() {
        return AccountService.onboardingRequired();
    }

    public UserData getUser(String rawId) {
        return UserData.of(accountService.get(new UserId(rawId)));
    }

    public void deleteAccount(String rawId) {
        accountService.delete(new UserId(rawId));
    }
}
