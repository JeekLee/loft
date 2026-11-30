package com.jeeklee.loft.identity.application.port;

import com.jeeklee.loft.identity.application.dto.AuthAccount;
import java.util.Optional;

public interface AuthAccounts {
    Optional<AuthAccount> find(String userId);
}
