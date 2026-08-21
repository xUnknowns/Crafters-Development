package dev.xunknown.crafterslogin.services;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;

import javax.mail.*;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import java.util.Properties;
import java.util.logging.Level;

public class MailerService {

    private final CraftersLogin plugin;
    private Session mailSession;

    private boolean enabled;
    private String host;
    private int port;
    private String username;
    private String password;
    private String senderEmail;
    private String senderName;
    private boolean useTls;
    private boolean useSsl;

    /** Set to false if the startup SMTP test fails, to avoid silently broken recovery. */
    private volatile boolean smtpReachable = true;

    public MailerService(CraftersLogin plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        this.enabled = plugin.getConfig().getBoolean("recovery.email.enabled", false);
        if (!enabled) return;

        this.host        = plugin.getConfig().getString("recovery.email.host", "smtp.gmail.com");
        this.port        = plugin.getConfig().getInt("recovery.email.port", 587);
        this.username    = plugin.getConfig().getString("recovery.email.username", "youremail@gmail.com");
        this.password    = plugin.getConfig().getString("recovery.email.password", "your-app-password");
        this.senderEmail = plugin.getConfig().getString("recovery.email.sender-email", "noreply@yourserver.com");
        this.senderName  = plugin.getConfig().getString("recovery.email.sender-name", "CraftersLogin Security");
        this.useTls      = plugin.getConfig().getBoolean("recovery.email.use-tls", true);
        this.useSsl      = plugin.getConfig().getBoolean("recovery.email.use-ssl", false);

        Properties props = new Properties();
        props.put("mail.smtp.host", host);
        props.put("mail.smtp.port", port);
        props.put("mail.smtp.auth", "true");
        if (useTls) {
            props.put("mail.smtp.starttls.enable", "true");
        }
        if (useSsl) {
            props.put("mail.smtp.ssl.enable", "true");
            props.put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory");
        }

        // Short timeouts — we don't want startup to hang if SMTP is unreachable
        props.put("mail.smtp.connectiontimeout", "5000");
        props.put("mail.smtp.timeout", "5000");
        props.put("mail.smtp.writetimeout", "5000");

        mailSession = Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(username, password);
            }
        });

        plugin.getLogger().info("MailerService initialized (SMTP: " + host + ":" + port + ")");

        // Validate credentials asynchronously so we don't block server startup.
        // If this fails, recovery commands will warn the admin instead of silently failing.
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::testSmtpConnection);
    }

    /**
     * Opens a real Transport connection to the SMTP server to verify credentials.
     * Sets smtpReachable to false and logs a clear ERROR if it fails.
     * Runs once at startup only.
     */
    private void testSmtpConnection() {
        try (Transport transport = mailSession.getTransport("smtp")) {
            transport.connect(host, port, username, password);
            plugin.getLogger().info("[MailerService] SMTP connection test passed — recovery emails are operational.");
            smtpReachable = true;
        } catch (AuthenticationFailedException e) {
            smtpReachable = false;
            plugin.getLogger().severe(
                "[MailerService] SMTP authentication FAILED for user '" + username + "' on " + host + ":" + port + ". " +
                "Password recovery will NOT work until this is fixed. " +
                "If using Gmail, make sure you are using an App Password, not your account password. " +
                "Error: " + e.getMessage()
            );
        } catch (MessagingException e) {
            smtpReachable = false;
            plugin.getLogger().severe(
                "[MailerService] Could not connect to SMTP server " + host + ":" + port + ". " +
                "Password recovery will NOT work until this is fixed. " +
                "Check that the host/port are correct and that the server is reachable. " +
                "Error: " + e.getMessage()
            );
        }
    }

    /**
     * Sends an email asynchronously.
     * @param toRecipient The email address of the player.
     * @param subject     The email subject.
     * @param htmlContent The HTML body of the email.
     */
    public void sendEmailAsync(String toRecipient, String subject, String htmlContent) {
        if (!enabled || mailSession == null) {
            plugin.getLogger().warning("[MailerService] Cannot send email — service is disabled or not configured.");
            return;
        }

        if (!smtpReachable) {
            plugin.getLogger().warning(
                "[MailerService] Attempted to send email to " + toRecipient +
                " but SMTP is unreachable (startup test failed). Check your config.yml recovery settings."
            );
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Message message = new MimeMessage(mailSession);
                message.setFrom(new InternetAddress(senderEmail, senderName));
                message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(toRecipient));
                message.setSubject(subject);
                message.setContent(htmlContent, "text/html; charset=utf-8");

                Transport.send(message);
                plugin.getLogger().info("[MailerService] Recovery email sent to: " + toRecipient);
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "[MailerService] Failed to send email to " + toRecipient, e);
            }
        });
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** True only if the startup SMTP test passed successfully. */
    public boolean isSmtpReachable() {
        return smtpReachable;
    }
}
