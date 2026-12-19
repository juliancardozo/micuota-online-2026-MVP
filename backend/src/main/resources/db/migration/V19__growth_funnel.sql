-- Embudo: visita -> cuenta -> primer cobro enviado -> primer cobro pagado -> segundo mes.
-- Las visitas se guardan sumadas por dia y origen: sin IP, sin cookies y sin nada que identifique a una persona.
CREATE TABLE site_visits_daily (
    visit_day DATE NOT NULL,
    source VARCHAR(40) NOT NULL,
    visits BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (visit_day, source)
);

-- NULL = cuenta anterior a la medicion o creada por el administrador; no entra en el embudo.
ALTER TABLE tenants ADD COLUMN signup_source VARCHAR(40);

-- Primera vez que el profesional compartio el link (WhatsApp, copiar, QR). El envio por email ya queda en payment_events.
ALTER TABLE payment_operations ADD COLUMN shared_at TIMESTAMP WITH TIME ZONE;
