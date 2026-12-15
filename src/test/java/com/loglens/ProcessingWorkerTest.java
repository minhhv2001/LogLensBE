package com.loglens;

import com.loglens.client.ai.LogAnalysisClient;
import com.loglens.client.firebase.PushClient;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.schedule.AnalysisWorker;
import com.loglens.schedule.NotificationWorker;
import com.loglens.service.analysis.AnalysisQueueService;
import com.loglens.service.analysis.model.object.AnalysisClaim;
import com.loglens.service.notification.model.object.PushDelivery;
import com.loglens.service.notification.NotificationDeliveryService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProcessingWorkerTest {
    @Test
    void missingAiKeyDoesNotClaimOrConsumeAnyJob() {
        LogAnalysisClient client = mock(LogAnalysisClient.class);
        AnalysisQueueService queue = mock(AnalysisQueueService.class);
        new AnalysisWorker(client, queue).processNext();
        verifyNoInteractions(queue);
    }

    @Test
    void providerFailureSchedulesRetryAndNeverCompletes() {
        LogAnalysisClient client = mock(LogAnalysisClient.class);
        AnalysisQueueService queue = mock(AnalysisQueueService.class);
        when(client.isReady()).thenReturn(true);
        AnalysisClaim claim = new AnalysisClaim(1L, "token", new LlErrorLog(), false);
        when(queue.claimNext()).thenReturn(Optional.of(claim));
        ProcessingFailure quota = new ProcessingFailure("AI_HTTP_429", 60, false);
        when(client.analyze(any())).thenThrow(quota);
        new AnalysisWorker(client, queue).processNext();
        verify(queue).fail(claim, quota);
        verify(queue, never()).complete(any(), any());
    }

    @Test
    void quotaCooldownDoesNotClaimAnotherMessageImmediately() {
        LogAnalysisClient client = mock(LogAnalysisClient.class);
        AnalysisQueueService queue = mock(AnalysisQueueService.class);
        when(client.isReady()).thenReturn(true);
        when(queue.claimNext()).thenReturn(
                Optional.of(new AnalysisClaim(1L, "token", new LlErrorLog(), false)));
        when(client.analyze(any())).thenThrow(new ProcessingFailure("AI_HTTP_429", 120, false));
        AnalysisWorker worker = new AnalysisWorker(client, queue);
        worker.processNext();
        worker.processNext();
        verify(queue, times(1)).claimNext();
    }

    @Test
    void oneWorkerProcessesOneMessageAtATime() throws Exception {
        LogAnalysisClient client = mock(LogAnalysisClient.class);
        AnalysisQueueService queue = mock(AnalysisQueueService.class);
        when(client.isReady()).thenReturn(true);
        when(queue.claimNext()).thenReturn(
                Optional.of(new AnalysisClaim(1L, "token", new LlErrorLog(), false)));
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        when(client.analyze(any())).thenAnswer(i -> {
            started.countDown();
            if (!release.await(3, TimeUnit.SECONDS)) throw new AssertionError();
            return null;
        });
        AnalysisWorker worker = new AnalysisWorker(client, queue);
        Thread running = new Thread(worker::processNext);
        running.start();
        try {
            assertThat(started.await(3, TimeUnit.SECONDS)).isTrue();
            worker.processNext();
            verify(queue, times(1)).claimNext();
        } finally {
            release.countDown();
            running.join(4000);
        }
        assertThat(running.isAlive()).isFalse();
    }

    @Test
    void previouslySavedAnalysisDoesNotCallProviderAgain() {
        LogAnalysisClient client = mock(LogAnalysisClient.class);
        AnalysisQueueService queue = mock(AnalysisQueueService.class);
        when(client.isReady()).thenReturn(true);
        AnalysisClaim claim = new AnalysisClaim(1L, "token", new LlErrorLog(), true);
        when(queue.claimNext()).thenReturn(Optional.of(claim));
        new AnalysisWorker(client, queue).processNext();
        verify(client, never()).analyze(any());
        verify(queue).complete(claim, null);
    }

    @Test
    void unconfiguredFirebaseDoesNotConsumePendingNotifications() {
        PushClient client = mock(PushClient.class);
        NotificationDeliveryService queue = mock(NotificationDeliveryService.class);
        new NotificationWorker(client, queue).processNext();
        verifyNoInteractions(queue);
    }

    @Test
    void pushIsMarkedSentOnlyAfterProviderAccepts() {
        PushClient client = mock(PushClient.class);
        NotificationDeliveryService queue = mock(NotificationDeliveryService.class);
        when(client.isReady()).thenReturn(true);
        PushDelivery delivery = new PushDelivery(1L, 3L, 1,
                Instant.now().plusSeconds(180), "fixture-device-token", true);
        when(queue.claimNext()).thenReturn(Optional.of(delivery));
        new NotificationWorker(client, queue).processNext();
        InOrder order = inOrder(client, queue);
        order.verify(client).isReady();
        order.verify(queue).claimNext();
        order.verify(client).send("fixture-device-token", 1L, 3L);
        order.verify(queue).sent(delivery);
    }

    @Test
    void inactiveAccountOrMissingDeviceSkipsPushButKeepsInbox() {
        PushClient client = mock(PushClient.class);
        NotificationDeliveryService queue = mock(NotificationDeliveryService.class);
        when(client.isReady()).thenReturn(true);
        PushDelivery delivery = new PushDelivery(1L, 3L, 1,
                Instant.now().plusSeconds(180), null, false);
        when(queue.claimNext()).thenReturn(Optional.of(delivery));
        new NotificationWorker(client, queue).processNext();
        verify(client, never()).send(any(), any(), any());
        verify(queue).skipped(delivery);
    }

    @Test
    void networkFailureNeverClaimsPushWasDelivered() {
        PushClient client = mock(PushClient.class);
        NotificationDeliveryService queue = mock(NotificationDeliveryService.class);
        when(client.isReady()).thenReturn(true);
        PushDelivery delivery = new PushDelivery(1L, 3L, 1,
                Instant.now().plusSeconds(180), "fixture-device-token", true);
        when(queue.claimNext()).thenReturn(Optional.of(delivery));
        ProcessingFailure network = new ProcessingFailure("PROVIDER_NETWORK_ERROR");
        doThrow(network).when(client).send(any(), any(), any());
        new NotificationWorker(client, queue).processNext();
        verify(queue).failed(delivery, network);
        verify(queue, never()).sent(any());
    }
}
