/* Cuenta visitas sin cookies ni datos personales: manda solo una etiqueta de origen ("instagram", "musica_google").
   El origen dura lo que dura la pestaña, para saber de donde llego quien crea una cuenta.
   Probar sin contar: micuota.online/?ref=prueba */
(function () {
  var KEY = "micuota.origen";
  var KNOWN = [[/(^|\.)google\./, "google"], [/(^|\.)bing\.com$/, "bing"], [/(^|\.)instagram\.com$/, "instagram"], [/(^|\.)(facebook|fb)\.com$/, "facebook"],
    [/(^|\.)(t\.co|twitter\.com|x\.com)$/, "x"], [/(^|\.)linkedin\.com$|^lnkd\.in$/, "linkedin"], [/(^|\.)producthunt\.com$/, "producthunt"],
    [/(^|\.)whatsapp\.com$|^wa\.me$/, "whatsapp"], [/(^|\.)(youtube\.com|youtu\.be)$/, "youtube"], [/(^|\.)tiktok\.com$/, "tiktok"]];

  function read(key) { try { return sessionStorage.getItem(key); } catch (_e) { return null; } }
  function label(value) {
    value = (value || "").trim().toLowerCase();
    return /^[a-z0-9][a-z0-9_-]{0,24}$/.test(value) ? value : "";
  }
  function detect() {
    var params = new URLSearchParams(location.search);
    var from = label(params.get("ref")) || label(params.get("utm_source"));
    if (!from && document.referrer) {
      var host = "";
      try { host = new URL(document.referrer).hostname; } catch (_e) { /* sin origen */ }
      if (host && host !== location.hostname) {
        var match = KNOWN.filter(function (k) { return k[0].test(host); })[0];
        from = match ? match[1] : "otro";
      }
    }
    from = from || "directo";
    var page = document.documentElement.dataset.origen;
    return page ? page + "_" + from : from;
  }

  window.MicuotaOrigen = { get: function () { return read(KEY); } };
  if (read(KEY)) return; // una visita por pestaña
  var source = detect();
  try { sessionStorage.setItem(KEY, source); } catch (_e) { return; }
  // Solo el sitio real: ni pruebas locales ni vistas previas. Tampoco quien ya tiene cuenta, ni robots.
  var known = false;
  try { known = Boolean(localStorage.getItem("micuota.authToken") || localStorage.getItem("micuota.lastEmail")); } catch (_e) { /* modo privado */ }
  if (!/^(www\.)?micuota\.online$/.test(location.hostname) || known || navigator.webdriver) return;
  fetch("https://api.micuota.online/api/public/visits", {
    method: "POST", keepalive: true, credentials: "omit",
    headers: { "Content-Type": "application/json" }, body: JSON.stringify({ source: source })
  }).catch(function () { /* medir nunca molesta */ });
})();
