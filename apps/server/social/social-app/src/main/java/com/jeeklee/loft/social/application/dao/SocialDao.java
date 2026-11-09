package com.jeeklee.loft.social.application.dao;

import com.jeeklee.loft.social.domain.model.*;
import java.util.*;

/** Current relationship and setting reads; implemented by the social persistence adapter. */
public interface SocialDao {
    Set<UserId> friends(UserId me);

    List<FriendRequest> requests(UserId me);

    boolean accepts(UserId me);
}
