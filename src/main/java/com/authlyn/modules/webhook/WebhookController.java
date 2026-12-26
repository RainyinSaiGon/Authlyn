package com.authlyn.modules.webhook;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.admin.dto.AdminPageResponse;

/** Webhooks in the admin console (api-endpoints.md section 6A.11). */
@RestController
@RequestMapping("/api/admin/webhooks")
@PreAuthorize("hasAuthority('SCOPE_admin')")
public class WebhookController {

    private final WebhookService webhookService;

    public WebhookController(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @GetMapping
    public List<WebhookResponse> list() {
        return webhookService.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WebhookResponse create(@Valid @RequestBody WebhookRequest request, @AuthenticationPrincipal Jwt jwt) {
        return webhookService.create(adminId(jwt), request);
    }

    @PutMapping("/{webhookId}")
    public WebhookResponse update(@PathVariable UUID webhookId, @Valid @RequestBody WebhookRequest request,
                                  @AuthenticationPrincipal Jwt jwt) {
        return webhookService.update(adminId(jwt), webhookId, request);
    }

    @DeleteMapping("/{webhookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID webhookId, @AuthenticationPrincipal Jwt jwt) {
        webhookService.delete(adminId(jwt), webhookId);
    }

    @PostMapping("/{webhookId}/test")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void sendTest(@PathVariable UUID webhookId) {
        webhookService.sendTest(webhookId);
    }

    @GetMapping("/{webhookId}/deliveries")
    public AdminPageResponse<WebhookDeliveryResponse> listDeliveries(
            @PathVariable UUID webhookId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return webhookService.listDeliveries(webhookId, page, size);
    }

    @PostMapping("/{webhookId}/deliveries/{deliveryId}/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void sendAgain(@PathVariable UUID webhookId, @PathVariable UUID deliveryId) {
        webhookService.sendAgain(webhookId, deliveryId);
    }

    private static UUID adminId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
