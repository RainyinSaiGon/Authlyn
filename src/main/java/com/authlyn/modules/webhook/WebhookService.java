package com.authlyn.modules.webhook;

import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.admin.dto.AdminPageResponse;
import com.authlyn.modules.platform.domain.AuditLogEntity;
import com.authlyn.modules.platform.service.AuditLogService;

@Service
public class WebhookService {

    /** Every event is checked against, and saved for, each webhook while its action waits. */
    static final int MAX_WEBHOOKS = 20;

    private final WebhookJpaRepository webhooks;
    private final WebhookDeliveryJpaRepository deliveries;
    private final WebhookAddressPolicy addressPolicy;
    private final AuditLogService auditLogService;

    WebhookService(WebhookJpaRepository webhooks, WebhookDeliveryJpaRepository deliveries,
                   WebhookAddressPolicy addressPolicy, AuditLogService auditLogService) {
        this.webhooks = webhooks;
        this.deliveries = deliveries;
        this.addressPolicy = addressPolicy;
        this.auditLogService = auditLogService;
    }

    /**
     * Saves the event for the webhooks that want it, in the transaction of the action it is about: an event is sent if
     * and only if the action happened. {@link WebhookDeliveryWorker} sends it later.
     */
    @EventListener
    void queue(AuditLogEntity event) {
        Map<String, Object> payload = new HashMap<>(Map.of("details", event.getDetails()));
        payload.put("userId", text(event.getTargetUserId()));
        payload.put("actorId", text(event.getActorUserId()));
        payload.put("organizationId", text(event.getOrgId()));
        deliveries.saveAll(webhooks.findByEnabledTrue().stream()
                .filter(webhook -> webhook.wants(event.getEventType()))
                .map(webhook -> new WebhookDeliveryEntity(webhook.getId(), event.getEventType(), event.getCreatedAt(), payload))
                .toList());
    }

    private static String text(UUID id) {
        return Objects.toString(id, null);
    }

    @Transactional(readOnly = true)
    public List<WebhookResponse> list() {
        return webhooks.findAllByOrderByCreatedAtAsc().stream().map(this::response).toList();
    }

    @Transactional
    public WebhookResponse create(UUID adminId, WebhookRequest request) {
        requireValidAddress(request);
        if (webhooks.count() >= MAX_WEBHOOKS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Too many webhooks");
        }
        WebhookEntity webhook = webhooks.save(new WebhookEntity(request));
        audit(adminId, webhook, "webhook.created");
        return response(webhook);
    }

    @Transactional
    public WebhookResponse update(UUID adminId, UUID id, WebhookRequest request) {
        requireValidAddress(request);
        WebhookEntity webhook = find(id);
        webhook.change(request);
        audit(adminId, webhook, "webhook.updated");
        return response(webhook);
    }

    @Transactional
    public void delete(UUID adminId, UUID id) {
        WebhookEntity webhook = find(id);
        // The database deletes its deliveries with it.
        webhooks.delete(webhook);
        audit(adminId, webhook, "webhook.deleted");
    }

    /** Sends a {@code webhook.test} event, whatever the webhook is subscribed to. */
    @Transactional
    public void sendTest(UUID id) {
        WebhookEntity webhook = find(id);
        if (!webhook.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The webhook is paused");
        }
        deliveries.save(new WebhookDeliveryEntity(id, "webhook.test", Instant.now(), Map.of()));
    }

    @Transactional(readOnly = true)
    public AdminPageResponse<WebhookDeliveryResponse> listDeliveries(UUID id, int page, int size) {
        find(id);
        var rows = deliveries.findByWebhookIdOrderByCreatedAtDescId(id, PageRequest.of(page, size));
        return AdminPageResponse.of(rows, rows.stream().map(WebhookDeliveryResponse::of).toList());
    }

    @Transactional
    public void sendAgain(UUID id, UUID deliveryId) {
        deliveries.findById(deliveryId).filter(delivery -> delivery.getWebhookId().equals(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery not found"));
        if (deliveries.sendAgain(deliveryId, Instant.now()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Still on its way");
        }
    }

    private WebhookEntity find(UUID id) {
        return webhooks.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Webhook not found"));
    }

    private void requireValidAddress(WebhookRequest request) {
        if (!addressPolicy.isValid(request.url())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not an address that events can be sent to");
        }
    }

    private WebhookResponse response(WebhookEntity webhook) {
        return WebhookResponse.of(webhook, deliveries.findFirstByWebhookIdOrderByCreatedAtDescId(webhook.getId())
                .map(WebhookDeliveryEntity::getStatus).orElse(null));
    }

    /** Only the host: the rest of the address can hold a token. */
    private void audit(UUID adminId, WebhookEntity webhook, String eventType) {
        auditLogService.record(adminId, null, eventType, Map.of("host", URI.create(webhook.getTargetUrl()).getHost()));
    }
}
