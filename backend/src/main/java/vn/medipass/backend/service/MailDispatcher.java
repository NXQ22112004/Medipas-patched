package vn.medipass.backend.service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Sends e-mail on a background thread after the current transaction commits (OTP-02).
 * The HTTP request therefore answers at once, even when the SMTP provider takes many seconds,
 * and registered and unregistered addresses answer in the same time.
 */
@Component
public class MailDispatcher {
    private static final Logger log = LoggerFactory.getLogger(MailDispatcher.class);
    private final ObjectProvider<JavaMailSender> mail;
    private final ExecutorService executor;
    private final boolean usable;

    public MailDispatcher(
        ObjectProvider<JavaMailSender> mail,
        @Value("${spring.mail.host:}") String host,
        @Value("${spring.mail.username:}") String username,
        @Value("${spring.mail.properties.mail.smtp.auth:false}") boolean auth
    ) {
        this.mail = mail;
        // The local profile always defines spring.mail.host, possibly empty, and Spring then still creates a sender.
        // Without this check the server answered "sent" although no mail could ever leave (OTP-03).
        this.usable = !host.isBlank() && (!auth || !username.isBlank());
        if (!usable) log.warn("SMTP is not configured: e-mail OTP registration answers 503 until MEDIPASS_SMTP_* is set");
        AtomicInteger counter = new AtomicInteger();
        this.executor = new ThreadPoolExecutor(2, 4, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>(500), runnable -> {
            Thread thread = new Thread(runnable, "medipass-mail-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }, new ThreadPoolExecutor.AbortPolicy());
    }

    public boolean configured() {
        return usable && mail.getIfAvailable() != null;
    }

    /** Queues the message; onFailure runs on the mail thread when sending fails. */
    public void sendAfterCommit(SimpleMailMessage message, Runnable onFailure) {
        Runnable task = () -> {
            try {
                JavaMailSender sender = mail.getIfAvailable();
                if (sender == null) throw new IllegalStateException("SMTP chưa cấu hình");
                long started = System.currentTimeMillis();
                sender.send(message);
                log.info("Mail sent in {} ms", System.currentTimeMillis() - started);
            } catch (RuntimeException exception) {
                log.warn("Mail sending failed: {}", exception.getMessage());
                if (onFailure != null) {
                    try {
                        onFailure.run();
                    } catch (RuntimeException ignored) {
                        // Cleanup is best effort.
                    }
                }
            }
        };
        Runnable submit = () -> {
            try {
                executor.execute(task);
            } catch (RuntimeException rejected) {
                log.warn("Mail queue full, message dropped");
                if (onFailure != null) onFailure.run();
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submit.run();
                }
            });
        } else {
            submit.run();
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
