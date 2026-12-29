package com.micuota.mvp.service;

import com.micuota.mvp.domain.PaymentOperation;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class PaymentNotificationService {

    private static final Logger log = LoggerFactory.getLogger(PaymentNotificationService.class);

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:no-reply@micuota.online}")
    private String fromEmail;

    @Value("${app.mail.ops-alert:}")
    private String opsAlertEmail;

    @Value("${app.frontend-base-url:${app.base-url:http://localhost:8080}}")
    private String frontendBaseUrl;

    public PaymentNotificationService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void sendPaymentCreatedEmail(String payerEmail, String teacherName, PaymentOperation operation) {
        if (payerEmail == null || payerEmail.isBlank()) {
            return;
        }

        try {
            var mime = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(mime, "UTF-8");

            helper.setFrom(fromEmail);
            helper.setTo(payerEmail);
            helper.setSubject("MiCuota | Nuevo link de pago disponible");
            helper.setText(buildHtmlTemplate(teacherName, operation), true);

            mailSender.send(mime);
        } catch (Exception ex) {
            log.warn("No se pudo enviar mail de pago operationId={}: {}", operation.getId(), ex.getClass().getSimpleName());
        }
    }

      /** Devuelve si el mail salio: solo entonces cuenta como recordatorio. */
      public boolean sendDunningReminderEmail(String payerEmail, String teacherName, PaymentOperation operation, String subject, String body) {
        if (payerEmail == null || payerEmail.isBlank()) {
          return false;
        }

        try {
          var mime = mailSender.createMimeMessage();
          var helper = new MimeMessageHelper(mime, "UTF-8");

          helper.setFrom(fromEmail);
          helper.setTo(payerEmail);
          helper.setSubject(subject);
          helper.setText(buildReminderTemplate(teacherName, operation, body), true);

          mailSender.send(mime);
          return true;
        } catch (Exception ex) {
          log.warn("No se pudo enviar recordatorio operationId={}: {}", operation.getId(), ex.getClass().getSimpleName());
          return false;
        }
      }

      public void sendOpsReconciliationAlert(int mismatches, String sample) {
        if (opsAlertEmail == null || opsAlertEmail.isBlank()) {
          log.warn("Reconciliation mismatch detected ({}), sin app.mail.ops-alert configurado", mismatches);
          return;
        }
        try {
          var mime = mailSender.createMimeMessage();
          var helper = new MimeMessageHelper(mime, "UTF-8");

          helper.setFrom(fromEmail);
          helper.setTo(opsAlertEmail);
          helper.setSubject("MiCuota | Alerta de descalce en reconciliacion");
          helper.setText(buildOpsAlertTemplate(mismatches, sample), true);
          mailSender.send(mime);
        } catch (Exception ex) {
          log.warn("No se pudo enviar alerta de reconciliacion: {}", ex.getMessage());
        }
      }

    private String buildHtmlTemplate(String teacherName, PaymentOperation operation) {
        String displayTeacher = (teacherName == null || teacherName.isBlank()) ? "Tu profesional" : teacherName;
        // La pagina de pago de MiCuota muestra todas las formas de pago (Mercado Pago, transferencia, etc.).
        String encodedCheckout = URLEncoder.encode(publicLink(operation), StandardCharsets.UTF_8);
        String qrUrl = "https://api.qrserver.com/v1/create-qr-code/?size=260x260&data=" + encodedCheckout;

        return """
            <!doctype html>
            <html lang="es">
              <head>
                <meta charset="UTF-8" />
                <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                <title>Nuevo pago MiCuota</title>
              </head>
              <body style="margin:0;padding:24px;background:#f3f7ff;font-family:Arial,sans-serif;color:#1f2937;">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:640px;margin:0 auto;background:#ffffff;border-radius:16px;border:1px solid #dbe7ff;overflow:hidden;">
                  <tr>
                    <td style="padding:24px;background:linear-gradient(135deg,#0f3d6e,#0b7ec2);color:#ffffff;">
                      <h1 style="margin:0;font-size:24px;line-height:1.2;">Tenés un pago para hacer</h1>
                      <p style="margin:8px 0 0;opacity:.92;">%s te mandó un cobro por MiCuota.</p>
                    </td>
                  </tr>
                  <tr>
                    <td style="padding:24px;">
                      <p style="margin:0 0 12px;">Concepto: <strong>%s</strong></p>
                      <p style="margin:0 0 20px;">Monto: <strong>%s %s</strong></p>
                      <p style="margin:0 0 14px;">Entrá al link o escaneá el QR para ver cómo pagar:</p>
                      <p style="margin:0 0 16px;">
                        <a href="%s" style="display:inline-block;padding:12px 18px;border-radius:999px;background:#0f3d6e;color:#ffffff;text-decoration:none;font-weight:700;">Ver cómo pagar</a>
                      </p>
                      <p style="margin:0 0 8px;"><img src="%s" alt="QR de pago" width="220" height="220" style="display:block;border-radius:12px;border:1px solid #dbe7ff;" /></p>
                      <p style="margin:18px 0 0;font-size:12px;color:#6b7280;">Operacion #%d · Estado inicial: %s</p>
                    </td>
                  </tr>
                </table>
              </body>
            </html>
            """.formatted(
            escapeHtml(displayTeacher),
            escapeHtml(operation.getDescription()),
            operation.getCurrency(),
            operation.getAmount(),
            publicLink(operation),
            qrUrl,
            operation.getId(),
            operation.getStatus()
        );
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }

    private String publicLink(PaymentOperation operation) {
        return frontendBaseUrl + "/pago.html?c=" + operation.getPublicToken();
    }

    private String buildReminderTemplate(String teacherName, PaymentOperation operation, String body) {
        String displayTeacher = (teacherName == null || teacherName.isBlank()) ? "Tu profesional" : teacherName;
        return """
            <!doctype html>
            <html lang="es">
              <body style="margin:0;padding:24px;background:#fff9f0;font-family:Arial,sans-serif;color:#1f2937;">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:620px;margin:0 auto;background:#ffffff;border-radius:14px;border:1px solid #f1dcc5;overflow:hidden;">
                  <tr>
                    <td style="padding:20px 24px;background:linear-gradient(135deg,#c04e11,#ef9a2b);color:#fff;">
                      <h1 style="margin:0;font-size:22px;line-height:1.2;">Recordatorio de cobro pendiente</h1>
                      <p style="margin:8px 0 0;opacity:.95;">%s te recuerda un pago pendiente en MiCuota.</p>
                    </td>
                  </tr>
                  <tr>
                    <td style="padding:22px 24px;">
                      <p style="margin:0 0 10px;"><strong>%s</strong></p>
                      <p style="margin:0 0 8px;">Monto: <strong>%s %s</strong></p>
                      <p style="margin:0 0 18px;color:#5f4f3c;line-height:1.55;">%s</p>
                      <p style="margin:0;">
                        <a href="%s" style="display:inline-block;padding:12px 18px;border-radius:999px;background:#c04e11;color:#fff;text-decoration:none;font-weight:700;">Ver cómo pagar</a>
                      </p>
                      <p style="margin:22px 0 0;font-size:12px;color:#6b7280;">
                        ¿No querés más avisos de este pago? <a href="%s" style="color:#6b7280;">Dejar de recibir recordatorios</a>
                      </p>
                    </td>
                  </tr>
                </table>
              </body>
            </html>
            """.formatted(
            escapeHtml(displayTeacher),
            escapeHtml(operation.getDescription()),
            operation.getCurrency(),
            operation.getAmount(),
            escapeHtml(body),
            publicLink(operation),
            publicLink(operation) + "&amp;recordatorios=no"
        );
    }

    private String buildOpsAlertTemplate(int mismatches, String sample) {
        return """
            <!doctype html>
            <html lang="es">
              <body style="margin:0;padding:20px;background:#f7fafc;font-family:Arial,sans-serif;color:#111827;">
                <h2 style="margin:0 0 10px;">Alerta de reconciliacion MiCuota</h2>
                <p style="margin:0 0 8px;">Se detectaron <strong>%d</strong> operaciones con descalce en la corrida diaria.</p>
                <p style="margin:0;color:#4b5563;">Muestra: %s</p>
              </body>
            </html>
            """.formatted(mismatches, escapeHtml(sample));
    }
}
