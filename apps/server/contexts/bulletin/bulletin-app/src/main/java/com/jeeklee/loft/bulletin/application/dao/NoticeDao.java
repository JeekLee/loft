package com.jeeklee.loft.bulletin.application.dao;

import com.jeeklee.loft.bulletin.application.service.NoticeView;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Read models for member and admin lists; unread checks the entire table. */
public interface NoticeDao {
    List<NoticeView> latest(int limit);

    List<NoticeView> all();

    NoticeReader reader(AuthorId user);

    boolean anyCreatedAfter(@Nullable Instant seen);
}
