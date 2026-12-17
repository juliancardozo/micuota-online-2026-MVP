package com.micuota.mvp.web;

import com.micuota.mvp.service.BankTransferPaymentService;
import com.micuota.mvp.service.PaymentService;
import com.micuota.mvp.service.BankTransferPaymentService.BankAuthField;
import com.micuota.mvp.service.BankTransferPaymentService.BankOptions;
import com.micuota.mvp.service.BankTransferPaymentService.BankStep;
import com.micuota.mvp.service.BankTransferPaymentService.BankStepRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pago desde el banco del cliente (Prometeo Banking API). Publico como la pagina de pago: cada paso exige la
 * sesion opaca que devuelve el login, atada al cobro y con vencimiento de 10 minutos.
 */
@RestController
@RequestMapping("/api/public/payments/{publicToken}/bank")
@Tag(name = "Pago desde el banco", description = "El cliente entra a su banco via Prometeo y transfiere a la cuenta del profesional")
public class PublicBankPaymentController {

    private final BankTransferPaymentService bankTransferPaymentService;
    private final PaymentService paymentService;

    public PublicBankPaymentController(BankTransferPaymentService bankTransferPaymentService, PaymentService paymentService) {
        this.paymentService = paymentService;
        this.bankTransferPaymentService = bankTransferPaymentService;
    }

    @GetMapping
    @Operation(summary = "Disponibilidad y bancos", description = "Indica si este cobro se puede pagar desde el banco y lista los bancos.")
    public BankOptions options(@PathVariable String publicToken) {
        return bankTransferPaymentService.options(operationId(publicToken));
    }

    @GetMapping("/providers/{providerCode}/fields")
    @Operation(summary = "Datos para entrar al banco", description = "Campos que pide el banco elegido (usuario, contraseña, documento...).")
    public List<BankAuthField> fields(@PathVariable String publicToken, @PathVariable String providerCode) {
        return bankTransferPaymentService.providerFields(providerCode);
    }

    @PostMapping("/login")
    @Operation(summary = "Entrar al banco", description = "Reenvia las credenciales a Prometeo sin guardarlas. Limitado a 5 intentos por cobro cada 15 minutos.")
    public BankStep login(@PathVariable String publicToken, @RequestBody BankStepRequest request) {
        return bankTransferPaymentService.login(operationId(publicToken), request);
    }

    @PostMapping("/challenge")
    @Operation(summary = "Responder verificacion del banco", description = "OTP o pregunta de seguridad que pide el banco al entrar.")
    public BankStep challenge(@PathVariable String publicToken, @RequestBody BankStepRequest request) {
        return bankTransferPaymentService.answerChallenge(operationId(publicToken), request);
    }

    @PostMapping("/client")
    @Operation(summary = "Elegir cliente o empresa", description = "Para bancos que agrupan cuentas por cliente.")
    public BankStep client(@PathVariable String publicToken, @RequestBody BankStepRequest request) {
        return bankTransferPaymentService.selectClient(operationId(publicToken), request);
    }

    @PostMapping("/transfer")
    @Operation(summary = "Preparar la transferencia", description = "Desde la cuenta elegida hacia la cuenta del profesional, por el monto del cobro.")
    public BankStep transfer(@PathVariable String publicToken, @RequestBody BankStepRequest request) {
        return bankTransferPaymentService.transfer(operationId(publicToken), request);
    }

    @PostMapping("/confirm")
    @Operation(summary = "Confirmar la transferencia", description = "Con la autorizacion que pide el banco; al confirmarse el cobro queda pagado.")
    public BankStep confirm(@PathVariable String publicToken, @RequestBody BankStepRequest request) {
        return bankTransferPaymentService.confirm(operationId(publicToken), request);
    }

    @PostMapping("/cancel")
    @Operation(summary = "Cancelar", description = "Cierra la sesion con el banco.")
    public Map<String, Boolean> cancel(@PathVariable String publicToken, @RequestBody BankStepRequest request) {
        bankTransferPaymentService.cancel(operationId(publicToken), request.session());
        return Map.of("cancelled", true);
    }

    private Long operationId(String publicToken) {
        return paymentService.operationIdByPublicToken(publicToken);
    }
}
