package com.jeeklee.loft.library.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LibraryBatchEnqueueTest {
    @Test
    void mapsEveryDocumentedReasonAndPreservesUnknownFailures() {
        assertThat(LibraryBatchEnqueue.reason("LIB-001").name()).isEqualTo("NOT_FOUND");
        assertThat(LibraryBatchEnqueue.reason("PLY-013").name()).isEqualTo("NOT_FOUND");
        assertThat(LibraryBatchEnqueue.reason("LIB-009").name()).isEqualTo("UNPLAYABLE");
        assertThat(LibraryBatchEnqueue.reason("PLY-014").name()).isEqualTo("UNPLAYABLE");
        assertThat(LibraryBatchEnqueue.reason("PLY-015").name()).isEqualTo("UNAVAILABLE");
        assertThat(LibraryBatchEnqueue.reason("PLY-004").name()).isEqualTo("QUEUE_FULL");
        assertThat(LibraryBatchEnqueue.reason("PLY-016").name()).isEqualTo("DUPLICATE");
        assertThat(LibraryBatchEnqueue.reason("COM-500").name()).isEqualTo("FAILED");
    }
}
