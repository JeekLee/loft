package com.jeeklee.loft.identity.application.port;

import com.jeeklee.loft.identity.application.dto.AuthAccount;
import com.jeeklee.loft.identity.application.dto.IssuedToken;

public interface AccessTokens {
    IssuedToken access(AuthAccount account, String familyId);

    IssuedToken temporary(AuthAccount account);
}
