package com.jeeklee.loft.playback.api;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.MediaUrls;
import com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia;
import com.jeeklee.loft.playback.application.port.PlaybackMembers;
import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.application.service.HallPlaylistService;
import com.jeeklee.loft.playback.application.service.ItemIdGenerator;
import com.jeeklee.loft.playback.application.service.PlaybackActors;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.playback.application.service.PlaybackMediaService;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.StudioKindView;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.target.HotSwappableTargetSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Playback's use cases, real, over in-memory fakes of their ports for the web slice tests: the caller's name and
 * role come from identity's in-memory users ({@code IdentityTestConfig}), the audience, studios, uploads, media and
 * SoundCloud are set by the test. Timers never fire.
 */
@TestConfiguration(proxyBeanMethods = false)
class PlaybackFakes {

    boolean metadataDown;

    private com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo metadata(
            com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl url) {
        if (metadataDown) throw ExceptionCreator.create(PlaybackErrorCode.SOUNDCLOUD_UNAVAILABLE);
        if (url.value().endsWith("/bbbbbbbbbbb") || url.value().endsWith("/abcdefghijk")) {
            throw ExceptionCreator.create(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL);
        }
        return new com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo(
                "12345", url.value(), "Track", "Artist", "https://i1.sndcdn.com/art.jpg");
    }

    final Channels channels = new Channels();
    final Audience audience = new Audience();
    final Studios studios = new Studios();
    final Map<UploadId, UploadLookup.UploadRef> uploads = new ConcurrentHashMap<>();
    final Map<UploadId, ItemMedia> media = new ConcurrentHashMap<>();

    private final Clock clock;
    private final HotSwappableTargetSource queueTarget;
    private final HotSwappableTargetSource hallTarget;

    PlaybackFakes(Clock clock) {
        this.clock = clock;
        PlaybackEngine engine = newEngine();
        this.queueTarget = new HotSwappableTargetSource(newQueue(engine));
        this.hallTarget = new HotSwappableTargetSource(newHall(engine));
    }

    /**
     * Forgets everything the previous test did. The engine keeps timelines and closed channels in memory for its
     * lifetime, so each test gets a new engine (and services on it) behind the same beans.
     */
    void reset() {
        metadataDown = false;
        channels.channels.clear();
        audience.inside.clear();
        studios.allocated.clear();
        uploads.clear();
        media.clear();
        PlaybackEngine engine = newEngine();
        queueTarget.swap(newQueue(engine));
        hallTarget.swap(newHall(engine));
    }

    @Bean
    PlaybackActors playbackActors(UserRepository users) {
        PlaybackMembers members = id -> users.findById(new UserId(id.value()))
                .flatMap(user -> user.nicknameIfSet()
                        .map(n -> new PlaybackMembers.Member(n.name().value(), user.role() == Role.ADMIN)));
        return new PlaybackActors(members);
    }

    @Bean
    com.jeeklee.loft.playback.application.service.SoundCloudResolveService soundCloudResolveService(
            QueueService queue) {
        return new com.jeeklee.loft.playback.application.service.SoundCloudResolveService(queue, this::metadata);
    }

    @Bean
    QueueService queueService() {
        return proxy(queueTarget, QueueService.class);
    }

    @Bean
    HallPlaylistService hallPlaylistService() {
        return proxy(hallTarget, HallPlaylistService.class);
    }

    @Bean
    PlaybackMediaService playbackMediaService() {
        MediaUrls urls = id -> Optional.ofNullable(media.get(id));
        return new PlaybackMediaService(channels, audience, urls);
    }

    private PlaybackEngine newEngine() {
        PlaybackScheduler never = new PlaybackScheduler() {
            @Override
            public Scheduled schedule(Instant at, Runnable task) {
                return () -> {};
            }

            @Override
            public Scheduled every(Duration period, Runnable task) {
                return () -> {};
            }
        };
        return com.jeeklee.loft.playback.application.service.TestPlaybackEngines.create(
                channels,
                audience,
                id -> Optional.ofNullable(uploads.get(id)),
                (channel, state) -> {},
                never,
                clock,
                new com.jeeklee.loft.playback.application.service.PlaybackChannelTransactions(channels));
    }

    private QueueService newQueue(PlaybackEngine engine) {
        return new QueueService(
                engine,
                studios,
                audience,
                id -> Optional.ofNullable(uploads.get(id)),
                this::metadata,
                new ItemIdGenerator(clock, new java.security.SecureRandom()),
                clock);
    }

    private HallPlaylistService newHall(PlaybackEngine engine) {
        return new HallPlaylistService(
                engine,
                id -> Optional.ofNullable(uploads.get(id)),
                this::metadata,
                new ItemIdGenerator(clock, new java.security.SecureRandom()),
                clock);
    }

    private static <T> T proxy(HotSwappableTargetSource target, Class<T> type) {
        ProxyFactory factory = new ProxyFactory();
        factory.setTargetSource(target);
        factory.setProxyTargetClass(true);
        return type.cast(factory.getProxy());
    }

    /** {@link PlaybackChannelRepository} in a map. */
    static final class Channels implements PlaybackChannelRepository {
        final Map<ChannelId, PlaybackChannel> channels = new ConcurrentHashMap<>();

        @Override
        public PlaybackChannel lock(ChannelId channel) {
            return channels.computeIfAbsent(channel, PlaybackChannel::empty);
        }

        @Override
        public PlaybackChannel peek(ChannelId channel) {
            return channels.getOrDefault(channel, PlaybackChannel.empty(channel));
        }

        @Override
        public void save(PlaybackChannel channel) {
            channels.put(channel.id(), channel);
        }

        @Override
        public void delete(ChannelId channel) {
            channels.remove(channel);
        }

        @Override
        public List<String> studioChannelsAfter(String after, int limit) {
            return channels.keySet().stream()
                    .filter(c -> !c.isHall() && c.value().compareTo(after) > 0)
                    .map(ChannelId::value)
                    .sorted()
                    .limit(limit)
                    .toList();
        }

        @Override
        public List<ChannelId> channelsWithUpload(UploadId uploadId) {
            return channels.values().stream()
                    .filter(c -> !c.itemsOfUpload(uploadId).isEmpty())
                    .map(PlaybackChannel::id)
                    .sorted(Comparator.comparing(ChannelId::value))
                    .toList();
        }

        @Override
        public List<UploadId> referencedUploads() {
            return channels.values().stream()
                    .flatMap(c -> c.items().stream())
                    .filter(i -> i.source() == com.jeeklee.loft.playback.domain.model.channel.ItemSource.UPLOAD)
                    .map(i -> new UploadId(i.sourceRef()))
                    .distinct()
                    .toList();
        }

        @Override
        public Optional<QueueItem> findItem(ItemId item) {
            return channels.values().stream()
                    .flatMap(c -> c.items().stream())
                    .filter(i -> i.id().equals(item))
                    .findFirst();
        }
    }

    /** Who is inside which channel. */
    static final class Audience implements ChannelAudience {
        final Map<ChannelId, Set<MemberId>> inside = new ConcurrentHashMap<>();

        void enter(String userId, ChannelId channel) {
            inside.computeIfAbsent(channel, c -> ConcurrentHashMap.newKeySet()).add(new MemberId(userId));
        }

        @Override
        public boolean isInside(MemberId member, ChannelId channel) {
            return inside.getOrDefault(channel, Set.of()).contains(member);
        }

        @Override
        public boolean isOccupied(ChannelId channel) {
            return !inside.getOrDefault(channel, Set.of()).isEmpty();
        }
    }

    /** public-1 and public-2, plus the allocated studios a test adds. */
    static final class Studios implements StudioDirectoryView {
        @Override
        public boolean isRegular(String studioId, MemberId member) {
            return false;
        }

        final Map<String, StudioRef> allocated = new ConcurrentHashMap<>();

        void allocate(String studioId, String ownerId) {
            allocated.put(studioId, new StudioRef(StudioKindView.ALLOCATED, new MemberId(ownerId)));
        }

        @Override
        public boolean wellFormed(String studioId) {
            return true;
        }

        @Override
        public Optional<StudioRef> studio(String studioId) {
            if (studioId.equals("public-1") || studioId.equals("public-2")) {
                return Optional.of(new StudioRef(StudioKindView.PUBLIC, null));
            }
            return Optional.ofNullable(allocated.get(studioId));
        }
    }

    @Bean
    com.jeeklee.loft.playback.application.service.StudioPlaylistService studioPlaylistService() {
        return new com.jeeklee.loft.playback.application.service.StudioPlaylistService(
                newEngine(),
                studios,
                audience,
                id -> Optional.ofNullable(uploads.get(id)),
                this::metadata,
                new ItemIdGenerator(clock, new java.security.SecureRandom()),
                clock);
    }
}
