package com.YemomBizGrow.common.email;

import com.YemomBizGrow.common.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailOutboxSmtpTest {

    @Test
    void deliversRealMimeEmailOverTcpSmtpSocket() throws Exception {
        CopyOnWriteArrayList<String> receivedLines = new CopyOnWriteArrayList<>();

        try (ServerSocket server = new ServerSocket(0)) {
            int port = server.getLocalPort();
            Thread smtpThread = new Thread(() -> {
                try (Socket client = server.accept();
                     BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter out = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
                    out.println("220 localhost ESMTP test");
                    String line;
                    boolean inData = false;
                    while ((line = in.readLine()) != null) {
                        receivedLines.add(line);
                        if (inData) {
                            if (".".equals(line)) {
                                inData = false;
                                out.println("250 OK queued");
                            }
                        } else if (line.startsWith("EHLO") || line.startsWith("HELO")) {
                            out.println("250 localhost");
                        } else if (line.startsWith("MAIL FROM:") || line.startsWith("RCPT TO:")) {
                            out.println("250 OK");
                        } else if (line.equals("DATA")) {
                            inData = true;
                            out.println("354 Start mail input");
                        } else if (line.equals("QUIT")) {
                            out.println("221 Bye");
                            break;
                        } else {
                            out.println("250 OK");
                        }
                    }
                } catch (Exception ignored) {
                }
            });
            smtpThread.start();

            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost("127.0.0.1");
            sender.setPort(port);

            EmailOutboxRepository repo = mock(EmailOutboxRepository.class);
            @SuppressWarnings("unchecked")
            ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
            when(provider.getIfAvailable()).thenReturn(sender);

            UUID id = UUID.randomUUID();
            EmailOutbox item = new EmailOutbox();
            item.setId(id);
            item.setEventType("VERIFICATION");
            item.setRecipient("customer@example.et");
            item.setSubject("Verify your YemomBizGrow account");
            item.setBodyHtml("<p>Click to verify</p>");
            item.setStatus(EmailOutboxStatus.PROCESSING);
            item.setAttemptCount(1);

            when(repo.findById(id)).thenReturn(Optional.of(item));
            when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            EmailOutboxService service = new EmailOutboxService(
                    repo, provider, new AppProperties(), "127.0.0.1", "no-reply@yemombizgrow.com");
            service.processClaimedItem(id);
            smtpThread.join(3000);

            assertThat(item.getStatus()).isEqualTo(EmailOutboxStatus.SENT);
            assertThat(receivedLines).anyMatch(l -> l.contains("RCPT TO:<customer@example.et>"));
            assertThat(receivedLines).anyMatch(l -> l.contains("Subject: Verify your YemomBizGrow account"));
        }
    }
}
