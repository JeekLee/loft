package com.jeeklee.loft.bulletin.application.port;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import java.util.Collection;
import java.util.Map;

public interface BulletinMembers {
    boolean isAdmin(AuthorId user);

    Map<AuthorId, Author> authors(Collection<AuthorId> ids);

    record Author(String name, String tag) {}
}
