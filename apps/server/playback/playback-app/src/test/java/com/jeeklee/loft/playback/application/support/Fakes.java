package com.jeeklee.loft.playback.application.support;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.PlaybackPublisher;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import com.jeeklee.loft.playback.application.service.PlaybackStateView;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.StudioKindView;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.playback.domain.model.VideoId;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Hand-written fakes of playback's ports. */
public final class Fakes {

    private Fakes() {}

    /** Who is where: set by the test. A channel is occupied when someone is in it or the test says so. */
    public static final class Audience implements ChannelAudience {
        private final Map<ChannelId, Set<MemberId>> inside = new HashMap<>();
        private final Set<ChannelId> occupiedWithoutMembers = new HashSet<>();

        public void enter(MemberId member, ChannelId channel) {
            inside.computeIfAbsent(channel, c -> new HashSet<>()).add(member);
        }

        public void leave(MemberId member, ChannelId channel) {
            inside.getOrDefault(channel, new HashSet<>()).remove(member);
        }

        public void occupy(ChannelId channel) {
            occupiedWithoutMembers.add(channel);
        }

        @Override
        public synchronized boolean isInside(MemberId member, ChannelId channel) {
            return inside.getOrDefault(channel, Set.of()).contains(member);
        }

        @Override
        public synchronized boolean isOccupied(ChannelId channel) {
            return occupiedWithoutMembers.contains(channel)
                    || !inside.getOrDefault(channel, Set.of()).isEmpty();
        }
    }

    public static final class Studios implements StudioDirectoryView {
        private final Map<String, StudioRef> studios = new HashMap<>();

        public Studios() {
            studios.put("public-1", new StudioRef(StudioKindView.PUBLIC, null));
            studios.put("public-2", new StudioRef(StudioKindView.PUBLIC, null));
        }

        public void allocate(String studioId, MemberId owner) {
            studios.put(studioId, new StudioRef(StudioKindView.ALLOCATED, owner));
        }

        public void remove(String studioId) {
            studios.remove(studioId);
        }

        @Override
        public Optional<StudioRef> studio(String studioId) {
            return Optional.ofNullable(studios.get(studioId));
        }
    }

    public static final class Uploads implements UploadLookup {
        private final Map<UploadId, UploadRef> uploads = new java.util.concurrent.ConcurrentHashMap<>();
        public Runnable afterLookup = () -> {};

        public void remove(UploadId id) {
            uploads.remove(id);
        }

        private volatile boolean failing;

        public void put(UploadId id, UploadRef upload) {
            uploads.put(id, upload);
        }

        /** From now on every lookup throws (the upload BC's database is down). */
        public void fail(boolean fail) {
            failing = fail;
        }

        @Override
        public Optional<UploadRef> find(UploadId uploadId) {
            if (failing) {
                throw new IllegalStateException("upload lookup failed");
            }
            Optional<UploadRef> result = Optional.ofNullable(uploads.get(uploadId));
            afterLookup.run();
            return result;
        }
    }

    /** Answers from a map; an unknown video or a configured error code is thrown. */
    public static final class YouTube implements YouTubeMetadata {
        private final Map<VideoId, VideoInfo> videos = new HashMap<>();
        private final List<VideoId> lookups = new ArrayList<>();
        private @Nullable AbstractException failure;

        public void put(VideoId id, VideoInfo info) {
            videos.put(id, info);
        }

        public void failWith(AbstractException e) {
            failure = e;
        }

        public List<VideoId> lookups() {
            return lookups;
        }

        @Override
        public VideoInfo lookup(VideoId video) {
            lookups.add(video);
            if (failure != null) {
                throw failure;
            }
            VideoInfo info = videos.get(video);
            if (info == null) {
                throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                        com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode.VIDEO_NOT_PLAYABLE);
            }
            return info;
        }
    }

    public static final class Publisher implements PlaybackPublisher {
        private final List<PlaybackStateView> published = new ArrayList<>();

        @Override
        public synchronized void publish(ChannelId channel, PlaybackStateView state) {
            if (!state.channelId().equals(channel)) {
                throw new AssertionError("published " + state.channelId() + " as " + channel);
            }
            published.add(state);
        }

        public synchronized List<PlaybackStateView> published() {
            return List.copyOf(published);
        }

        public synchronized List<PlaybackStateView> of(ChannelId channel) {
            return published.stream().filter(s -> s.channelId().equals(channel)).toList();
        }

        public synchronized PlaybackStateView last(ChannelId channel) {
            List<PlaybackStateView> states = of(channel);
            if (states.isEmpty()) {
                throw new AssertionError("nothing published for " + channel);
            }
            return states.get(states.size() - 1);
        }
    }
}
