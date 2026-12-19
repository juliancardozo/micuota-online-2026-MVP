package com.micuota.mvp.service;

import java.util.Locale;
import java.util.regex.Pattern;

/** Origen de una visita. Solo acepta etiquetas cortas, para que nunca se guarde un email, un telefono o una URL. */
final class SiteSource {

    static final String DIRECT = "directo";
    static final String OTHER = "otro";
    /** Para probar sin ensuciar los numeros: micuota.online/?ref=prueba */
    static final String TEST = "prueba";

    private static final Pattern LABEL = Pattern.compile("[a-z0-9][a-z0-9_-]{0,39}");
    private static final Pattern LONG_NUMBER = Pattern.compile("\\d{6,}");

    private SiteSource() {
    }

    static String clean(String raw) {
        if (raw == null || raw.isBlank()) {
            return DIRECT;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        return LABEL.matcher(value).matches() && !LONG_NUMBER.matcher(value).find() ? value : OTHER;
    }

    static boolean isTest(String cleaned) {
        return cleaned.equals(TEST) || cleaned.endsWith("_" + TEST);
    }
}
