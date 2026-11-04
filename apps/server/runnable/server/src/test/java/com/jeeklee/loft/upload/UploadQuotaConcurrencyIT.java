package com.jeeklee.loft.upload;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.upload.application.repository.UploadRepository;
import com.jeeklee.loft.upload.application.service.UploadMeta;
import com.jeeklee.loft.upload.application.service.UploadService;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import com.jeeklee.loft.upload.domain.model.AudioFacts;
import com.jeeklee.loft.upload.domain.model.Lyrics;
import com.jeeklee.loft.upload.domain.model.MemberId;
import com.jeeklee.loft.upload.domain.model.Upload;
import com.jeeklee.loft.upload.domain.model.UploadId;
import com.jeeklee.loft.upload.domain.model.UploadTitle;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The 200 MB quota holds when one person uploads twice at the same moment (plan P2, Review Focus 4): with 190 MB
 * stored, two concurrent 6 MB uploads both pass the pre-check, but the owner lock makes the second insert see the
 * first, so exactly one is stored.
 */
@IntegrationTest
class UploadQuotaConcurrencyIT {

    private static final long MIB = 1024L * 1024L;
    private static final MemberId LUNA = new MemberId("0190a000-0000-7000-8000-0000000000aa");

    @Autowired
    UploadService uploads;

    @Autowired
    UploadRepository repository;

    @Autowired
    PlatformTransactionManager transactionManager;

    @RepeatedTest(3)
    void twoConcurrentUploadsNeverPassTheQuota() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            for (int i = 0; i < 10; i++) {
                repository.add(Upload.create(
                        new UploadId(String.format("0190a000-0000-7000-8000-%012d", i)),
                        LUNA,
                        UploadTitle.of("seed " + i),
                        new AudioFacts(1_000, null, null),
                        19 * MIB,
                        Lyrics.none(),
                        null,
                        Instant.parse("2026-11-05T00:00:00Z")));
            }
        });
        byte[] mp3 = Mp3Fixtures.cbrOfSize(6 * MIB);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 2; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        uploads.upload(LUNA, new ByteArrayInputStream(mp3), "a.mp3", UploadMeta.empty(), null);
                        return "stored";
                    } catch (AbstractException e) {
                        return e.errorCode().code();
                    }
                }));
            }
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get());
            }

            assertThat(outcomes).containsExactlyInAnyOrder("stored", "UPL-003");
        }
        assertThat(repository.usedBytes(LUNA)).isEqualTo(196 * MIB).isLessThanOrEqualTo(200 * MIB);
    }
}
