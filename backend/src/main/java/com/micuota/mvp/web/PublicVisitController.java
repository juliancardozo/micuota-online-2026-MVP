package com.micuota.mvp.web;

import com.micuota.mvp.service.FunnelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/visits")
@Tag(name = "Visitas", description = "Cuenta visitas al sitio sumadas por dia y origen, sin datos personales")
public class PublicVisitController {

    public record VisitRequest(String source) {
    }

    private final FunnelService funnelService;

    public PublicVisitController(FunnelService funnelService) {
        this.funnelService = funnelService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Contar visita", description = "Suma uno al contador del dia. No guarda IP ni identificadores.")
    public void record(@RequestBody VisitRequest request, HttpServletRequest http) {
        // La ultima IP la agrega nuestro proxy; las anteriores las puede inventar el cliente.
        String forwarded = http.getHeader("X-Forwarded-For");
        String ip = forwarded == null || forwarded.isBlank()
            ? http.getRemoteAddr()
            : forwarded.substring(forwarded.lastIndexOf(',') + 1).trim();
        funnelService.recordVisit(request.source(), ip);
    }
}
