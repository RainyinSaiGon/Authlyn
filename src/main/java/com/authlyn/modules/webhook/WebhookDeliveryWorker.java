package com.authlyn.modules.webhook;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.authlyn.modules.webhook.WebhookDeliveryJpaRepository.Due;

/** Sends the saved events and tries again when that fails. Several instances can run this at the same time. */
@Component
@EnableScheduling
class WebhookDeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryWorker.class);

    /** The wait after each failed attempt. After the last one the delivery has failed: 6 attempts in about 15 hours. */
    static final List<Duration> WAITS = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
            Duration.ofHours(2), Duration.ofHours(12));
    private static final int BATCH = 20;
    /** Longer than an attempt can take. */
    private static final Duration CLAIM = Duration.ofMinutes(2);
    private static final Duration KEPT = Duration.ofDays(30);

    private final WebhookDeliveryJpaRepository deliveries;
    private final WebhookSender sender;

    WebhookDeliveryWorker(WebhookDeliveryJpaRepository deliveries, WebhookSender sender) {
        this.deliveries = deliveries;
        this.sender = sender;
    }

    @Scheduled(initialDelayString = "${authlyn.webhooks.poll-interval:5s}", fixedDelayString = "${authlyn.webhooks.poll-interval:5s}")
    void deliverDue() {
        List<Due> due;
        do {
            due = deliveries.findDue(Instant.now(), Limit.of(BATCH));
            // Side by side, so one slow receiver doesn't hold up the others.
            try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
                due.forEach(row -> threads.execute(() -> attempt(row)));
            }
        } while (due.size() == BATCH);
    }

    private void attempt(Due due) {
        WebhookDeliveryEntity delivery = due.getDelivery();
        try {
            Instant now = Instant.now();
            if (deliveries.claim(delivery.getId(), delivery.getAttempts(), delivery.getNextAttemptAt(), now.plus(CLAIM)) == 0) {
                return;
            }
            int attempts = delivery.getAttempts() + 1;
            WebhookSender.Outcome outcome = send(due);
            Instant done = Instant.now();
            boolean retry = !outcome.delivered() && attempts <= WAITS.size();
            String status = outcome.delivered() ? WebhookDeliveryEntity.DELIVERED
                    : retry ? WebhookDeliveryEntity.PENDING : WebhookDeliveryEntity.FAILED;
            deliveries.finish(delivery.getId(), attempts, status, outcome.responseStatus(), outcome.error(),
                    retry ? done.plus(WAITS.get(attempts - 1)) : null, outcome.delivered() ? done : null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log.error("Could not process webhook delivery {}", delivery.getId(), e);
        }
    }

    private WebhookSender.Outcome send(Due due) throws InterruptedException {
        try {
            return sender.send(due.getUrl(), due.getDelivery());
        } catch (RuntimeException e) {
            log.error("Could not send webhook delivery {}", due.getDelivery().getId(), e);
            return new WebhookSender.Outcome(null, "internal_error");
        }
    }

    @Scheduled(initialDelayString = "PT1H", fixedDelayString = "P1D")
    void deleteOld() {
        deliveries.deleteOlderThan(Instant.now().minus(KEPT));
    }
}
