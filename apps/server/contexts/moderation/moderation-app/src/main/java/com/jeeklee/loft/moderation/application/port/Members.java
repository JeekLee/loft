package com.jeeklee.loft.moderation.application.port;

import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** Users, read from identity (CONTEXT_MAP {@code moderation → identity}). */
public interface Members {

    /** The member, or empty for an unknown or deleted account. */
    Optional<Member> find(MemberId id);

    /** The members that still exist among {@code ids}; deleted accounts are absent from the map. */
    Map<MemberId, Member> findAll(Collection<MemberId> ids);
}
