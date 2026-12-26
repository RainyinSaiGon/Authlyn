package com.authlyn.shared.mail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Sends plain-text emails from {@code mail/<templateName>.txt}. Sending happens in the background,
 * after the caller's transaction commits: a rolled-back signup sends nothing, a slow mail server
 * does not hold up the request, and response times do not reveal whether an account exists.
 */
@Service
@ConditionalOnProperty(name = "authlyn.mail.enabled", havingValue = "true")
public class SmtpMailService implements MailService {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailService.class);

    private final JavaMailSender mailSender;
    private final TaskExecutor taskExecutor;
    private final String from;
    private final String frontendUrl;

    public SmtpMailService(JavaMailSender mailSender,
                           @Qualifier("applicationTaskExecutor") TaskExecutor taskExecutor,
                           @Value("${authlyn.mail.from}") String from,
                           @Value("${authlyn.web.frontend-url}") String frontendUrl) {
        this.mailSender = mailSender;
        this.taskExecutor = taskExecutor;
        this.from = from;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    @Override
    public void send(MailMessage message) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(message.to());
        mail.setSubject(message.subject());
        mail.setText(render(message));

        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            taskExecutor.execute(() -> deliver(mail, message.templateName()));
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                taskExecutor.execute(() -> deliver(mail, message.templateName()));
            }
        });
    }

    private void deliver(SimpleMailMessage mail, String templateName) {
        try {
            mailSender.send(mail);
        } catch (MailException e) {
            // Not the address or the text: the text holds a secret link.
            log.error("Could not send a {} email", templateName, e);
        }
    }

    private String render(MailMessage message) {
        Map<String, Object> variables = new HashMap<>(message.variables());
        variables.put("frontendUrl", frontendUrl);
        String text = readTemplate(message.templateName());
        for (Map.Entry<String, Object> variable : variables.entrySet()) {
            text = text.replace("{{" + variable.getKey() + "}}", String.valueOf(variable.getValue()));
        }
        return text;
    }

    private static String readTemplate(String templateName) {
        try {
            return new ClassPathResource("mail/" + templateName + ".txt").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing mail template " + templateName, e);
        }
    }
}
