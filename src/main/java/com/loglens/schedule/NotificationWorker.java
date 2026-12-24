package com.loglens.schedule;

import com.loglens.client.firebase.PushClient;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.helper.AdaptivePoll;
import com.loglens.helper.QueueWorkAvailable;
import org.springframework.transaction.event.TransactionalEventListener;
import com.loglens.service.notification.model.object.PushDelivery;
import com.loglens.service.notification.NotificationDeliveryService;
import lombok.extern.log4j.Log4j2;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.Optional;

@Component
@Log4j2
public class NotificationWorker {
    private final PushClient client;
    private final NotificationDeliveryService deliveries;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AdaptivePoll poll = new AdaptivePoll();


    public NotificationWorker(PushClient client, NotificationDeliveryService deliveries) {
        this.client = client;
        this.deliveries = deliveries;
    }

    @TransactionalEventListener
    public void wake(QueueWorkAvailable event) {
        if (event.getQueue() == QueueWorkAvailable.Queue.PUSH) poll.wake();
    }

    @Scheduled(fixedDelayString = "${loglens.push.poll-delay-ms:1000}")
    public void processNext() {
        if (!client.isReady() || !poll.ready() || !running.compareAndSet(false, true)) return;
        PushDelivery delivery = null;
        long started = System.nanoTime();
        try {
            Optional<PushDelivery> next = deliveries.claimNext();
            log.info("QUEUE_SCAN PUSH result={}", next.isPresent() ? "WORK" : "EMPTY");
            if (!next.isPresent()) {
                poll.idle(5000, 60000);
                return;
            }
            poll.busy();
            delivery = next.get();

            if (!delivery.eligible) {
                boolean saved = deliveries.skipped(delivery);
                log.warn("PUSH_SKIPPED notificationId={} attempt={} reason=DEVICE_OR_ACCOUNT_NOT_AVAILABLE saved={}",
                        delivery.id, delivery.attempt, saved);
                return;
            }
            log.info("PUSH_START notificationId={} attempt={}", delivery.id, delivery.attempt);
            client.send(delivery.token, delivery.id, delivery.logId, delivery.recipientId,
                    deliveries.preview(delivery));
            boolean saved = deliveries.sent(delivery);
            log.info("PUSH_FCM_ACCEPTED notificationId={} attempt={} durationMs={} stateSaved={}", delivery.id,
                    delivery.attempt, (System.nanoTime() - started) / 1000000, saved);
        } catch (RuntimeException failure) {
            ProcessingFailure provider = failure instanceof ProcessingFailure ? (ProcessingFailure) failure : new ProcessingFailure(
                    "PUSH_INTERNAL_ERROR");
            if (delivery != null && !provider.isPermanent())
                poll.retryAfter(Math.max(30, provider.getRetryAfterSeconds()));
            if (delivery != null) {
                if ("REMINDER_ALREADY_READ".equals(provider.getMessage()) ||
                        "REMINDER_SUPERSEDED".equals(provider.getMessage()) ||
                        "REMINDER_NO_LONGER_DUE".equals(provider.getMessage())) {
                    log.info("PUSH_SKIPPED notificationId={} reason={}", delivery.id, provider.getMessage());
                } else {
                    log.warn(
                            "PUSH_FAILED notificationId={} attempt={} code={} permanent={} retryAfterSeconds={} durationMs={}",
                            delivery.id, delivery.attempt, provider.getMessage(), provider.isPermanent(),
                            provider.getRetryAfterSeconds(), (System.nanoTime() - started) / 1000000, failure);
                }
                try {
                    if (!deliveries.failed(delivery, provider))
                        log.warn("PUSH_FAILURE_LEASE_EXPIRED notificationId={}", delivery.id);
                } catch (RuntimeException storage) {
                    long delay = poll.failed();
                    if (poll.logFailure()) log.error("PUSH_FAILURE_SAVE_UNAVAILABLE notificationId={} retrySeconds={}",
                            delivery.id, delay, storage);
                }
            } else {
                long delay = poll.failed();
                if (poll.logFailure()) log.error("PUSH_QUEUE_UNAVAILABLE retrySeconds={}", delay, failure);
            }
        } finally {
            running.set(false);
        }
    }
}
