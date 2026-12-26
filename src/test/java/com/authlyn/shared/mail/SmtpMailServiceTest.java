package com.authlyn.shared.mail;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SmtpMailServiceTest {

    private static final MailMessage VERIFY = new MailMessage("maya@example.com", "Confirm", "verify-email",
            Map.of("token", "abc", "validHours", 24L));

    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final SmtpMailService service =
            new SmtpMailService(sender, Runnable::run, "Authlyn <no-reply@example.com>", "https://app.example.com/");

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "verify-email, token, https://app.example.com/auth/verify-email?token=abc",
            "password-reset, resetToken, https://app.example.com/auth/reset-password?token=abc"
    })
    void testTemplatesLinkToTheFrontendAndLeaveNoPlaceholders(String template, String tokenName, String link) {
        service.send(new MailMessage("maya@example.com", "Subject", template, Map.of(tokenName, "abc", "validHours", 24L)));

        ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(mail.capture());
        assertArrayEquals(new String[] {"maya@example.com"}, mail.getValue().getTo());
        assertTrue(mail.getValue().getText().contains(link));
        assertFalse(mail.getValue().getText().contains("{{"));
    }

    @Test
    void testInATransactionTheEmailWaitsForTheCommit() {
        TransactionSynchronizationManager.initSynchronization();
        service.send(VERIFY);
        verify(sender, never()).send(any(SimpleMailMessage.class));

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(sender).send(any(SimpleMailMessage.class));
    }

    @Test
    void testAMailServerFailureDoesNotReachTheCaller() {
        doThrow(new MailSendException("down")).when(sender).send(any(SimpleMailMessage.class));
        assertDoesNotThrow(() -> service.send(VERIFY));
    }
}
